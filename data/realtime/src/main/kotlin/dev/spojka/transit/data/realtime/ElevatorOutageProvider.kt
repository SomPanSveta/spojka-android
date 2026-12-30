package dev.spojka.transit.data.realtime

import dev.spojka.transit.core.model.ElevatorOutage
import dev.spojka.transit.core.model.TextNormalizer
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

/**
 * Fetches metro/station elevator outages (e.g. Prague PID / DPP barrier-free lift status)
 * with a 5-minute in-memory cache and resilient parsing for both JSON feeds and the official
 * DPP barrier-free status HTML page (`dpp.cz/cestovani/bezbarierove-cestovani/stav-vytahu-a-plosin`).
 */
class ElevatorOutageProvider(
    private val httpClient: HttpClient,
    private val cacheTtlMs: Long = 5 * 60_000L,
    private val clockMs: () -> Long = { System.currentTimeMillis() },
) {
    private val json = Json { ignoreUnknownKeys = true }
    private val cacheMutex = Mutex()
    private val cacheByUrl = HashMap<String, Pair<Long, List<ElevatorOutage>>>()

    suspend fun fetchOutages(url: String?): Result<List<ElevatorOutage>> {
        val targetUrl = url?.trim()?.takeIf { it.isNotEmpty() }
            ?: return Result.success(emptyList())

        return cacheMutex.withLock {
            val now = clockMs()
            val cached = cacheByUrl[targetUrl]
            if (cached != null && cacheTtlMs > 0L && (now - cached.first) < cacheTtlMs) {
                return@withLock Result.success(cached.second)
            }

            val parsed = runCatching {
                val response = httpClient.get(targetUrl)
                check(response.status.isSuccess()) {
                    "Elevator outage feed $targetUrl returned HTTP ${response.status.value}"
                }
                val body = response.bodyAsText()
                parsePayload(body)
            }

            if (parsed.isSuccess) {
                val outages = parsed.getOrThrow()
                cacheByUrl[targetUrl] = now to outages
                Result.success(outages)
            } else {
                // Fail gracefully without poisoning the cache
                Result.success(emptyList())
            }
        }
    }

    suspend fun clearCache() {
        cacheMutex.withLock { cacheByUrl.clear() }
    }

    internal fun parsePayload(body: String): List<ElevatorOutage> {
        val trimmed = body.trim()
        if (trimmed.isEmpty()) return emptyList()
        return if (trimmed.startsWith("{") || trimmed.startsWith("[")) {
            parseJsonOutages(trimmed)
        } else {
            parseDppHtmlOutages(trimmed)
        }
    }

    private fun parseJsonOutages(payload: String): List<ElevatorOutage> {
        val root = json.parseToJsonElement(payload)
        val items: JsonArray = when (root) {
            is JsonArray -> root
            is JsonObject -> {
                root["outages"] as? JsonArray
                    ?: root["elevators"] as? JsonArray
                    ?: root["items"] as? JsonArray
                    ?: root["data"] as? JsonArray
                    ?: root["features"] as? JsonArray
                    ?: return emptyList()
            }
            else -> return emptyList()
        }

        val result = mutableListOf<ElevatorOutage>()
        items.forEachIndexed { idx, element ->
            val rawObj = element as? JsonObject ?: return@forEachIndexed
            val obj = (rawObj["properties"] as? JsonObject)
                ?: (rawObj["attributes"] as? JsonObject)
                ?: rawObj

            // Skip items explicitly marked operational in combined status feeds
            if (isExplicitlyOperational(obj)) return@forEachIndexed

            val stationName = obj.firstString(
                "stationName", "station_name", "station", "stanice", "stopName", "stop_name", "name",
            )?.trim()?.takeIf { it.isNotEmpty() } ?: return@forEachIndexed

            val description = obj.firstString(
                "description", "desc", "text", "message", "reason", "note", "detail", "label",
            )?.trim()?.takeIf { it.isNotEmpty() } ?: stationName

            val id = obj.firstString("id", "outageId", "outage_id", "elevatorId", "elevator_id")
                ?.trim()
                ?.takeIf { it.isNotEmpty() }
                ?: "outage_${idx}_${TextNormalizer.toAsciiLowercase(stationName).replace(' ', '_')}"

            val validFrom = obj.firstString(
                "validFromIso", "valid_from", "validFrom", "from", "since", "start", "start_time",
            )?.trim()?.takeIf { it.isNotEmpty() }

            val validTo = obj.firstString(
                "validToIso", "valid_to", "validTo", "to", "until", "end", "end_time",
            )?.trim()?.takeIf { it.isNotEmpty() }

            result.add(
                ElevatorOutage(
                    id = id,
                    stationName = stationName,
                    description = description,
                    validFromIso = validFrom,
                    validToIso = validTo,
                )
            )
        }
        return result
    }

    /**
     * Parses DPP's official live metro elevator status page
     * (`https://www.dpp.cz/cestovani/bezbarierove-cestovani/stav-vytahu-a-plosin`),
     * extracting any non-operational `Liftlist-item` entries grouped under `<div class="js-filterName" data-text="...">`.
     */
    private fun parseDppHtmlOutages(html: String): List<ElevatorOutage> {
        val result = mutableListOf<ElevatorOutage>()
        val stationMatches = DPP_STATION_BLOCK_REGEX.findAll(html).toList()
        for (i in stationMatches.indices) {
            val match = stationMatches[i]
            val stationName = decodeHtmlEntities(match.groupValues[1]).trim()
            if (stationName.isEmpty()) continue

            val blockStart = match.range.last + 1
            val blockEnd = if (i + 1 < stationMatches.size) {
                stationMatches[i + 1].range.first
            } else {
                html.length
            }
            val block = html.substring(blockStart, blockEnd)

            var itemIndex = 0
            for (liMatch in DPP_LIFT_ITEM_REGEX.findAll(block)) {
                val classes = liMatch.groupValues[1]
                val innerHtml = liMatch.groupValues[2]
                val cleanText = cleanHtmlText(innerHtml)
                if (cleanText.isEmpty()) continue

                val normalizedText = TextNormalizer.toAsciiLowercase(cleanText)
                val isGreen = classes.contains("Liftlist-item--green", ignoreCase = true)
                val hasOutageKeyword = OUTAGE_KEYWORDS.any { normalizedText.contains(it) }

                if (isGreen && !hasOutageKeyword) continue

                val id = "dpp_${TextNormalizer.toAsciiLowercase(stationName).replace(Regex("[^a-z0-9]+"), "_")}_${itemIndex++}"
                result.add(
                    ElevatorOutage(
                        id = id,
                        stationName = stationName,
                        description = cleanText,
                        validFromIso = null,
                        validToIso = null,
                    )
                )
            }
        }
        return result
    }

    private fun isExplicitlyOperational(obj: JsonObject): Boolean {
        val outOfService = (obj["isOutOfService"] as? JsonPrimitive)?.booleanOrNull
            ?: (obj["is_out_of_service"] as? JsonPrimitive)?.booleanOrNull
        if (outOfService == false) return true

        val operational = (obj["isOperational"] as? JsonPrimitive)?.booleanOrNull
            ?: (obj["operational"] as? JsonPrimitive)?.booleanOrNull
        if (operational == true) return true

        val status = obj.firstString("status", "state")?.let(TextNormalizer::toAsciiLowercase)
        return status in OPERATIONAL_STATUS_VALUES
    }

    private fun JsonObject.firstString(vararg keys: String): String? {
        for (key in keys) {
            val el: JsonElement = this[key] ?: continue
            val primitive = el as? JsonPrimitive ?: continue
            if (!primitive.isString && primitive.content == "null") continue
            if (primitive.content.isNotBlank()) return primitive.content
        }
        return null
    }

    private fun cleanHtmlText(fragment: String): String {
        val withoutSvg = SVG_BLOCK_REGEX.replace(fragment, " ")
        val withoutTags = HTML_TAG_REGEX.replace(withoutSvg, " ")
        return decodeHtmlEntities(withoutTags)
            .replace(MULTI_WHITESPACE_REGEX, " ")
            .trim()
    }

    private fun decodeHtmlEntities(input: String): String = input
        .replace("&nbsp;", " ")
        .replace("&#160;", " ")
        .replace("&amp;", "&")
        .replace("&quot;", "\"")
        .replace("&#39;", "'")
        .replace("&lt;", "<")
        .replace("&gt;", ">")

    companion object {
        private val DPP_STATION_BLOCK_REGEX = Regex(
            """<div\s+class="js-filterName"\s+data-text="([^"]+)">""",
            setOf(RegexOption.IGNORE_CASE),
        )
        private val DPP_LIFT_ITEM_REGEX = Regex(
            """<li\s+class="([^"]*Liftlist-item[^"]*)">(.*?)</li>""",
            setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL),
        )
        private val SVG_BLOCK_REGEX = Regex(
            """<svg[^>]*>.*?</svg>""",
            setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL),
        )
        private val HTML_TAG_REGEX = Regex("""<[^>]+>""")
        private val MULTI_WHITESPACE_REGEX = Regex("""\s+""")

        private val OUTAGE_KEYWORDS = listOf(
            "mimo provoz",
            "nefunkc",
            "poruch",
            "omezen",
            "vyluk",
            "out of service",
            "closed",
        )

        private val OPERATIONAL_STATUS_VALUES = setOf(
            "ok",
            "operational",
            "working",
            "in_service",
            "v provozu",
            "active",
        )

        /**
         * Matches elevator outages to a transit stop name using diacritic-insensitive ASCII
         * normalization ([TextNormalizer.toAsciiLowercase]). Handles metro platform/direction
         * suffixes such as `"Muzeum - A"` or `"Nemocnice Motol do centra"`.
         */
        fun forStationName(outages: List<ElevatorOutage>, stopName: String): List<ElevatorOutage> {
            val normalizedStop = normalizeStationKey(stopName)
            if (normalizedStop.isEmpty() || outages.isEmpty()) return emptyList()

            return outages.filter { outage ->
                val normalizedOutage = normalizeStationKey(outage.stationName)
                if (normalizedOutage.isEmpty()) return@filter false
                matchesStationKey(normalizedOutage, normalizedStop)
            }
        }

        private fun normalizeStationKey(raw: String): String =
            TextNormalizer.toAsciiLowercase(raw)
                .replace(Regex("[^a-z0-9\\s]+"), " ")
                .replace(MULTI_WHITESPACE_REGEX, " ")
                .trim()

        private fun matchesStationKey(outageKey: String, stopKey: String): Boolean {
            if (outageKey == stopKey) return true
            if (outageKey.length >= 4 && (stopKey.startsWith("$outageKey ") || stopKey.endsWith(" $outageKey"))) {
                return true
            }
            if (stopKey.length >= 4 && (outageKey.startsWith("$stopKey ") || outageKey.endsWith(" $stopKey"))) {
                return true
            }
            return false
        }
    }
}
