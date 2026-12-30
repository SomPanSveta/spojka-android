package dev.spojka.transit.data.realtime

import dev.spojka.transit.core.model.BikeshareStation
import dev.spojka.transit.core.model.BoundingBox
import io.ktor.client.HttpClient
import io.ktor.client.request.get
import io.ktor.client.statement.bodyAsText
import io.ktor.http.isSuccess
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import java.net.URI

/**
 * Fetches live bikeshare station and free-floating vehicle availability from public GBFS v2/v3
 * discovery endpoints (`gbfs.json`), joining `station_information` + `station_status` and optional
 * `free_bike_status`.
 *
 * Caches normalized station lists per region for [cacheTtlMs] (default 60 seconds) and fails
 * gracefully if any or all upstream feeds are unavailable or malformed.
 */
class GbfsBikeshareProvider(
    private val httpClient: HttpClient,
    private val cacheTtlMs: Long = 60_000L,
    private val clockMs: () -> Long = { System.currentTimeMillis() },
) {
    private val json = Json { ignoreUnknownKeys = true }
    private val cacheMutex = Mutex()
    private val cacheByRegion = HashMap<String, CachedStations>()

    private data class CachedStations(
        val discoveryKey: List<String>,
        val fetchedAtMs: Long,
        val stations: List<BikeshareStation>,
    )

    suspend fun fetchStations(
        regionId: String,
        discoveryUrls: List<String>,
        bbox: BoundingBox? = null,
    ): Result<List<BikeshareStation>> {
        val cleanedUrls = discoveryUrls.map { it.trim() }.filter { it.isNotEmpty() }.distinct()
        if (cleanedUrls.isEmpty()) {
            return Result.success(emptyList())
        }

        val allStations = cacheMutex.withLock {
            val now = clockMs()
            val cached = cacheByRegion[regionId]
            if (cached != null &&
                cached.discoveryKey == cleanedUrls &&
                cacheTtlMs > 0L &&
                (now - cached.fetchedAtMs) < cacheTtlMs
            ) {
                cached.stations
            } else {
                var anySucceeded = false
                val aggregated = mutableListOf<BikeshareStation>()
                for (discoveryUrl in cleanedUrls) {
                    val feedResult = runCatching { fetchSingleDiscovery(discoveryUrl) }
                    if (feedResult.isSuccess) {
                        anySucceeded = true
                        aggregated.addAll(feedResult.getOrThrow())
                    }
                }
                if (anySucceeded) {
                    cacheByRegion[regionId] = CachedStations(
                        discoveryKey = cleanedUrls,
                        fetchedAtMs = now,
                        stations = aggregated,
                    )
                }
                aggregated
            }
        }

        val filtered = if (bbox == null) {
            allStations
        } else {
            allStations.filter { bbox.contains(it.lat, it.lon) }
        }
        return Result.success(filtered)
    }

    suspend fun clearCache() {
        cacheMutex.withLock { cacheByRegion.clear() }
    }

    private suspend fun fetchSingleDiscovery(discoveryUrl: String): List<BikeshareStation> {
        val discoveryRoot = fetchJsonObject(discoveryUrl)
        val feedsByName = extractFeedUrls(discoveryRoot)
        if (feedsByName.isEmpty()) return emptyList()

        val providerName = feedsByName["system_information"]
            ?.let { url -> runCatching { fetchSystemName(url) }.getOrNull() }
            ?.takeIf { it.isNotBlank() }
            ?: inferProviderNameFromUrl(discoveryUrl)

        val stations = mutableListOf<BikeshareStation>()
        val knownStationIds = hashSetOf<String>()

        val stationInfoUrl = feedsByName["station_information"]
        val stationStatusUrl = feedsByName["station_status"]
        if (stationInfoUrl != null && stationStatusUrl != null) {
            val infoRoot = fetchJsonObject(stationInfoUrl)
            val statusRoot = fetchJsonObject(stationStatusUrl)

            val statusById = parseStationStatuses(statusRoot)
            val infoStations = infoRoot["data"]
                ?.asJsonObjectOrNull()
                ?.get("stations")
                ?.asJsonArrayOrNull()
                .orEmpty()

            for (element in infoStations) {
                val obj = element.asJsonObjectOrNull() ?: continue
                val stationId = obj.string("station_id")?.takeIf { it.isNotBlank() } ?: continue
                val lat = obj.double("lat") ?: continue
                val lon = obj.double("lon") ?: continue
                if (!SchedulePositionInterpolator.isValidCoordinate(lat, lon)) continue

                val status = statusById[stationId]
                if (status != null && status.isInstalled == false) continue

                knownStationIds.add(stationId)
                val stationName = obj.string("name")?.trim()?.takeIf { it.isNotEmpty() } ?: stationId
                stations.add(
                    BikeshareStation(
                        stationId = stationId,
                        providerName = providerName,
                        name = stationName,
                        lat = lat,
                        lon = lon,
                        bikesAvailable = (status?.bikesAvailable ?: 0).coerceAtLeast(0),
                        docksAvailable = status?.docksAvailable?.coerceAtLeast(0),
                        isFreeFloating = false,
                    )
                )
            }
        }

        val freeBikeUrl = feedsByName["free_bike_status"]
        if (freeBikeUrl != null) {
            runCatching { fetchJsonObject(freeBikeUrl) }.getOrNull()?.let { freeRoot ->
                val dataObj = freeRoot["data"]?.asJsonObjectOrNull()
                val bikes = dataObj?.get("bikes")?.asJsonArrayOrNull()
                    ?: dataObj?.get("vehicles")?.asJsonArrayOrNull()
                    ?: JsonArray(emptyList())

                for (element in bikes) {
                    val obj = element.asJsonObjectOrNull() ?: continue
                    if (obj.flexibleBoolean("is_reserved") == true) continue
                    if (obj.flexibleBoolean("is_disabled") == true) continue

                    // Avoid duplicating bikes already counted inside a docked station.
                    val linkedStationId = obj.string("station_id")?.takeIf { it.isNotBlank() }
                    if (linkedStationId != null && (linkedStationId in knownStationIds || knownStationIds.isNotEmpty())) {
                        continue
                    }

                    val lat = obj.double("lat") ?: continue
                    val lon = obj.double("lon") ?: continue
                    if (!SchedulePositionInterpolator.isValidCoordinate(lat, lon)) continue

                    val bikeId = obj.string("bike_id")?.takeIf { it.isNotBlank() }
                        ?: obj.string("vehicle_id")?.takeIf { it.isNotBlank() }
                        ?: "free_${lat}_${lon}"
                    val name = obj.string("name")?.trim()?.takeIf { it.isNotEmpty() } ?: providerName

                    stations.add(
                        BikeshareStation(
                            stationId = bikeId,
                            providerName = providerName,
                            name = name,
                            lat = lat,
                            lon = lon,
                            bikesAvailable = 1,
                            docksAvailable = null,
                            isFreeFloating = true,
                        )
                    )
                }
            }
        }

        return stations
    }

    private data class RawStationStatus(
        val bikesAvailable: Int,
        val docksAvailable: Int?,
        val isInstalled: Boolean?,
    )

    private fun parseStationStatuses(statusRoot: JsonObject): Map<String, RawStationStatus> {
        val array = statusRoot["data"]
            ?.asJsonObjectOrNull()
            ?.get("stations")
            ?.asJsonArrayOrNull()
            ?: return emptyMap()

        val result = HashMap<String, RawStationStatus>(array.size)
        for (element in array) {
            val obj = element.asJsonObjectOrNull() ?: continue
            val stationId = obj.string("station_id")?.takeIf { it.isNotBlank() } ?: continue
            val bikes = obj.int("num_bikes_available")
                ?: obj.int("num_vehicles_available")
                ?: 0
            val docks = obj.int("num_docks_available")
            val installed = obj.flexibleBoolean("is_installed")
            result[stationId] = RawStationStatus(
                bikesAvailable = bikes,
                docksAvailable = docks,
                isInstalled = installed,
            )
        }
        return result
    }

    private fun extractFeedUrls(discoveryRoot: JsonObject): Map<String, String> {
        val dataObj = discoveryRoot["data"]?.asJsonObjectOrNull() ?: return emptyMap()

        // GBFS v3: data.feeds directly
        val directFeeds = dataObj["feeds"]?.asJsonArrayOrNull()
        if (directFeeds != null) {
            return parseFeedArray(directFeeds)
        }

        // GBFS v2: data.<lang>.feeds — auto-detect preferred language or first valid feed list
        val preferredLanguages = listOf("sk", "cs", "en")
        for (lang in preferredLanguages) {
            val matchingKey = dataObj.keys.firstOrNull { it.equals(lang, ignoreCase = true) }
            val feeds = matchingKey?.let { dataObj[it]?.asJsonObjectOrNull()?.get("feeds")?.asJsonArrayOrNull() }
            if (!feeds.isNullOrEmpty()) {
                return parseFeedArray(feeds)
            }
        }

        for ((_, langValue) in dataObj) {
            val feeds = langValue.asJsonObjectOrNull()?.get("feeds")?.asJsonArrayOrNull()
            if (!feeds.isNullOrEmpty()) {
                return parseFeedArray(feeds)
            }
        }

        return emptyMap()
    }

    private fun parseFeedArray(feeds: JsonArray): Map<String, String> {
        val out = LinkedHashMap<String, String>()
        for (element in feeds) {
            val obj = element.asJsonObjectOrNull() ?: continue
            val name = obj.string("name")?.trim()?.takeIf { it.isNotEmpty() } ?: continue
            val url = obj.string("url")?.trim()?.takeIf { it.isNotEmpty() } ?: continue
            out[name] = url
        }
        return out
    }

    private suspend fun fetchSystemName(url: String): String? {
        val root = fetchJsonObject(url)
        val data = root["data"]?.asJsonObjectOrNull() ?: return null
        val nameEl = data["name"] ?: return null
        return when (nameEl) {
            is JsonPrimitive -> nameEl.content.takeIf { it.isNotBlank() }
            is JsonArray -> nameEl.firstOrNull()?.asJsonObjectOrNull()?.string("text")
            else -> null
        }
    }

    private suspend fun fetchJsonObject(url: String): JsonObject {
        val response = httpClient.get(url)
        check(response.status.isSuccess()) {
            "GBFS endpoint $url returned HTTP ${response.status.value}"
        }
        return json.parseToJsonElement(response.bodyAsText()).jsonObject
    }

    private fun inferProviderNameFromUrl(url: String): String = runCatching {
        URI(url).host?.removePrefix("www.") ?: "Bikeshare"
    }.getOrDefault("Bikeshare")

    private fun JsonElement.asJsonObjectOrNull(): JsonObject? = this as? JsonObject

    private fun JsonElement.asJsonArrayOrNull(): JsonArray? = this as? JsonArray

    private fun JsonObject.string(key: String): String? {
        val primitive = this[key] as? JsonPrimitive ?: return null
        if (!primitive.isString && primitive.content == "null") return null
        return primitive.content
    }

    private fun JsonObject.double(key: String): Double? =
        (this[key] as? JsonPrimitive)?.doubleOrNull

    private fun JsonObject.int(key: String): Int? =
        (this[key] as? JsonPrimitive)?.intOrNull

    private fun JsonObject.flexibleBoolean(key: String): Boolean? {
        val primitive = this[key] as? JsonPrimitive ?: return null
        primitive.booleanOrNull?.let { return it }
        primitive.intOrNull?.let { return it != 0 }
        return null
    }
}
