package dev.spojka.transit.core.model

import java.text.Normalizer

/**
 * Cleans malformed GTFS stop and headsign strings (such as double commas "Trenčín,, Hasičská"
 * or "Bánovce nad Bebravou,, AS" from regional bus feeds) and computes canonical deduplication keys
 * so sibling MHD + regional stops at the same physical location merge into one nearby card.
 */
object StopNameSanitizer {
    private val MULTI_COMMA_REGEX = Regex("\\s*,\\s*(?:,\\s*)+")
    private val SPACE_BEFORE_COMMA_REGEX = Regex("\\s+,")
    private val COMMA_WITHOUT_SPACE_REGEX = Regex(",(\\S)")
    private val MULTI_SPACE_REGEX = Regex("\\s{2,}")
    private val DIACRITICS_REGEX = Regex("\\p{InCombiningDiacriticalMarks}+")

    fun cleanDisplayName(raw: String): String {
        if (raw.isEmpty()) return raw
        var s = raw.trim()
        if (s.isEmpty()) return s
        s = MULTI_COMMA_REGEX.replace(s, ", ")
        s = SPACE_BEFORE_COMMA_REGEX.replace(s, ",")
        s = COMMA_WITHOUT_SPACE_REGEX.replace(s, ", $1")
        s = MULTI_SPACE_REGEX.replace(s, " ")
        s = s.trim().trim(',').trim()
        return s
    }

    /**
     * Produces a diacritic-free lowercase key for deduplicating nearby stops that represent
     * the same physical stop across MHD and regional feeds (e.g., "Trenčín, Hasičská",
     * "Trenčín,, Hasičská", and "Hasičská" all resolve to `"hasicska"`).
     */
    fun nearbyStopKey(rawStopName: String): String {
        val cleaned = cleanDisplayName(rawStopName)
        if (cleaned.isEmpty()) return ""
        val afterCityComma = cleaned.substringAfterLast(',').trim().ifEmpty { cleaned }
        val normalized = Normalizer.normalize(afterCityComma, Normalizer.Form.NFD)
        return DIACRITICS_REGEX.replace(normalized, "")
            .lowercase()
            .replace(Regex("[^a-z0-9]+"), " ")
            .trim()
    }
}
