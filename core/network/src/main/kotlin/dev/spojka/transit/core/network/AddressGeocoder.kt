package dev.spojka.transit.core.network

import dev.spojka.transit.core.model.BoundingBox
import dev.spojka.transit.core.model.TextNormalizer
import io.ktor.client.HttpClient
import io.ktor.client.call.body
import io.ktor.client.request.get
import io.ktor.client.request.parameter
import io.ktor.http.isSuccess
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

enum class GeocoderSource {
    PHOTON,
    NOMINATIM,
}

data class GeocodedAddress(
    val label: String,
    val street: String? = null,
    val houseNumber: String? = null,
    val city: String? = null,
    val postcode: String? = null,
    val countryCode: String? = null,
    val lat: Double,
    val lon: Double,
    val source: GeocoderSource,
)

sealed interface GeocoderResult {
    data class Success(val addresses: List<GeocodedAddress>, val fromCache: Boolean = false) : GeocoderResult
    data class OfflineOrError(val message: String, val cause: Throwable? = null) : GeocoderResult
}

@Serializable
internal data class PhotonResponseDto(
    val features: List<PhotonFeatureDto> = emptyList(),
)

@Serializable
internal data class PhotonFeatureDto(
    val geometry: PhotonGeometryDto? = null,
    val properties: PhotonPropertiesDto? = null,
)

@Serializable
internal data class PhotonGeometryDto(
    val coordinates: List<Double> = emptyList(), // [lon, lat]
)

@Serializable
internal data class PhotonPropertiesDto(
    val name: String? = null,
    val street: String? = null,
    @SerialName("housenumber")
    val houseNumber: String? = null,
    val city: String? = null,
    val postcode: String? = null,
    @SerialName("countrycode")
    val countryCode: String? = null,
)

@Serializable
internal data class NominatimPlaceDto(
    @SerialName("display_name")
    val displayName: String? = null,
    val lat: String? = null,
    val lon: String? = null,
    val address: NominatimAddressDto? = null,
)

@Serializable
internal data class NominatimAddressDto(
    val road: String? = null,
    @SerialName("house_number")
    val houseNumber: String? = null,
    val city: String? = null,
    val town: String? = null,
    val village: String? = null,
    val postcode: String? = null,
    @SerialName("country_code")
    val countryCode: String? = null,
)

/**
 * Address & POI geocoder backed by OpenStreetMap Photon with Nominatim fallback,
 * scoped to the active region bounding box, with an in-memory LRU cache and offline-safe error handling.
 */
class AddressGeocoder(
    private val httpClient: HttpClient,
    private val photonBaseUrl: String = DEFAULT_PHOTON_URL,
    private val nominatimBaseUrl: String = DEFAULT_NOMINATIM_URL,
    private val maxCacheEntries: Int = 64,
) {
    private val cacheLock = Any()
    private val lruCache = object : LinkedHashMap<String, List<GeocodedAddress>>(maxCacheEntries, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, List<GeocodedAddress>>?): Boolean =
            size > maxCacheEntries
    }

    suspend fun search(
        query: String,
        bbox: BoundingBox? = null,
        limit: Int = 6,
    ): GeocoderResult {
        val trimmed = query.trim()
        if (trimmed.length < 2) {
            return GeocoderResult.Success(emptyList())
        }

        val cacheKey = buildCacheKey(trimmed, bbox, limit)
        synchronized(cacheLock) {
            lruCache[cacheKey]?.let { cached ->
                return GeocoderResult.Success(cached, fromCache = true)
            }
        }

        val photonAttempt = runCatching { queryPhoton(trimmed, bbox, limit) }
        if (photonAttempt.isSuccess) {
            val hits = photonAttempt.getOrThrow()
            putCache(cacheKey, hits)
            return GeocoderResult.Success(hits, fromCache = false)
        }

        val nominatimAttempt = runCatching { queryNominatim(trimmed, bbox, limit) }
        if (nominatimAttempt.isSuccess) {
            val hits = nominatimAttempt.getOrThrow()
            putCache(cacheKey, hits)
            return GeocoderResult.Success(hits, fromCache = false)
        }

        val cause = nominatimAttempt.exceptionOrNull() ?: photonAttempt.exceptionOrNull()
        return GeocoderResult.OfflineOrError(
            message = cause?.message ?: "Geocoding unavailable offline",
            cause = cause,
        )
    }

    fun clearCache() {
        synchronized(cacheLock) {
            lruCache.clear()
        }
    }

    private suspend fun queryPhoton(
        query: String,
        bbox: BoundingBox?,
        limit: Int,
    ): List<GeocodedAddress> {
        val response = httpClient.get(photonBaseUrl) {
            parameter("q", query)
            parameter("limit", limit)
            if (bbox != null) {
                parameter("bbox", "${bbox.minLon},${bbox.minLat},${bbox.maxLon},${bbox.maxLat}")
            }
        }
        check(response.status.isSuccess()) {
            "Photon returned HTTP ${response.status.value}"
        }
        val dto: PhotonResponseDto = response.body()
        return deduplicateAddresses(
            dto.features.mapNotNull { feature ->
                val coords = feature.geometry?.coordinates ?: return@mapNotNull null
                if (coords.size < 2) return@mapNotNull null
                val lon = coords[0]
                val lat = coords[1]
                val props = feature.properties
                val label = formatPhotonLabel(props)
                if (label.isBlank()) return@mapNotNull null
                GeocodedAddress(
                    label = label,
                    street = props?.street,
                    houseNumber = props?.houseNumber,
                    city = props?.city,
                    postcode = props?.postcode,
                    countryCode = props?.countryCode?.uppercase(),
                    lat = lat,
                    lon = lon,
                    source = GeocoderSource.PHOTON,
                )
            }
        )
    }

    private suspend fun queryNominatim(
        query: String,
        bbox: BoundingBox?,
        limit: Int,
    ): List<GeocodedAddress> {
        val response = httpClient.get(nominatimBaseUrl) {
            parameter("q", query)
            parameter("format", "jsonv2")
            parameter("addressdetails", 1)
            parameter("limit", limit)
            if (bbox != null) {
                parameter("viewbox", "${bbox.minLon},${bbox.maxLat},${bbox.maxLon},${bbox.minLat}")
                parameter("bounded", 1)
            }
        }
        check(response.status.isSuccess()) {
            "Nominatim returned HTTP ${response.status.value}"
        }
        val places: List<NominatimPlaceDto> = response.body()
        return deduplicateAddresses(
            places.mapNotNull { place ->
                val lat = place.lat?.toDoubleOrNull() ?: return@mapNotNull null
                val lon = place.lon?.toDoubleOrNull() ?: return@mapNotNull null
                val addr = place.address
                val city = addr?.city ?: addr?.town ?: addr?.village
                val label = place.displayName?.trim().takeIf { !it.isNullOrEmpty() }
                    ?: listOfNotNull(addr?.road, addr?.houseNumber, city).joinToString(" ")
                if (label.isBlank()) return@mapNotNull null
                GeocodedAddress(
                    label = label,
                    street = addr?.road,
                    houseNumber = addr?.houseNumber,
                    city = city,
                    postcode = addr?.postcode,
                    countryCode = addr?.countryCode?.uppercase(),
                    lat = lat,
                    lon = lon,
                    source = GeocoderSource.NOMINATIM,
                )
            }
        )
    }

    private fun formatPhotonLabel(props: PhotonPropertiesDto?): String {
        if (props == null) return ""
        val streetLine = listOfNotNull(
            props.street?.takeIf { it.isNotBlank() },
            props.houseNumber?.takeIf { it.isNotBlank() },
        ).joinToString(" ")
        val primary = listOfNotNull(
            props.name?.takeIf { it.isNotBlank() && it != props.street },
            streetLine.takeIf { it.isNotBlank() },
        ).joinToString(", ")
        val locality = props.city?.takeIf { it.isNotBlank() }
        return listOfNotNull(
            primary.takeIf { it.isNotBlank() },
            locality?.takeIf { !primary.contains(it, ignoreCase = true) },
        ).joinToString(", ")
    }

    private fun deduplicateAddresses(addresses: List<GeocodedAddress>): List<GeocodedAddress> {
        if (addresses.size <= 1) return addresses
        val seen = LinkedHashSet<String>(addresses.size)
        return addresses.filter { addr ->
            val key = "${TextNormalizer.toAsciiLowercase(addr.label)}|${(addr.lat * 10_000).toLong()}|${(addr.lon * 10_000).toLong()}"
            seen.add(key)
        }
    }

    private fun buildCacheKey(query: String, bbox: BoundingBox?, limit: Int): String {
        val norm = TextNormalizer.toAsciiLowercase(query)
        val bboxPart = bbox?.let { "${it.minLat},${it.minLon},${it.maxLat},${it.maxLon}" } ?: "global"
        return "$norm|$bboxPart|$limit"
    }

    private fun putCache(key: String, value: List<GeocodedAddress>) {
        synchronized(cacheLock) {
            lruCache[key] = value
        }
    }

    companion object {
        const val DEFAULT_PHOTON_URL = "https://photon.komoot.io/api/"
        const val DEFAULT_NOMINATIM_URL = "https://nominatim.openstreetmap.org/search"
    }
}
