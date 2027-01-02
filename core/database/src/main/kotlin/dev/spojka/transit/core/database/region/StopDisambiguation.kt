package dev.spojka.transit.core.database.region

import dev.spojka.transit.core.model.Stop
import dev.spojka.transit.core.model.TextNormalizer

/**
 * Formats concise 1-line disambiguation subtitles for stops and platforms sharing the same
 * normalized name or carrying platform/direction metadata (e.g. `Nást. A · smer Centrum`).
 */
object StopDisambiguationFormatter {

    fun normalizedNameKey(stop: Stop): String {
        val ascii = stop.stopNameAscii.trim().lowercase()
        return if (ascii.isNotEmpty()) ascii else TextNormalizer.toAsciiLowercase(stop.stopName)
    }

    /**
     * Returns the set of normalized stop names that appear more than once across [groups].
     */
    fun findDuplicateNormalizedNames(groups: List<StopGroup>): Set<String> {
        if (groups.size < 2) return emptySet()
        val counts = HashMap<String, Int>(groups.size)
        for (group in groups) {
            val key = normalizedNameKey(group.primaryStop)
            if (key.isNotEmpty()) {
                counts[key] = (counts[key] ?: 0) + 1
            }
        }
        return counts.filterValues { it > 1 }.keys
    }

    /**
     * Builds a concise 1-line disambiguation subtitle for a [StopGroup], combining platform code(s)
     * and up to 2 typical headsigns (e.g. `Nást. A · smer Centrum` or
     * `Nást. 2 · smer Hlavní nádraží, Stará osada`).
     *
     * Returns `null` when there is no useful disambiguation metadata to display.
     */
    fun formatGroupSubtitle(
        group: StopGroup,
        isDuplicateName: Boolean,
        platformPrefix: String,
        directionPrefix: String,
    ): String? {
        val platformCodes = buildList {
            group.primaryStop.platformCode?.trim()?.takeIf { it.isNotEmpty() }?.let { add(it) }
            for (platform in group.platforms) {
                platform.platformCode?.trim()?.takeIf { it.isNotEmpty() }?.let { add(it) }
            }
        }.distinct()

        val headsigns = group.typicalHeadsigns
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .distinct()
            .take(2)

        val parts = ArrayList<String>(2)
        if (platformCodes.size == 1) {
            parts.add("$platformPrefix ${platformCodes.first()}")
        } else if (isDuplicateName && platformCodes.size in 2..3) {
            parts.add("$platformPrefix ${platformCodes.joinToString(", ")}")
        }

        if (headsigns.isNotEmpty() && (isDuplicateName || platformCodes.size <= 1)) {
            parts.add("$directionPrefix ${headsigns.joinToString(", ")}")
        }

        if (parts.isEmpty() && isDuplicateName) {
            group.primaryStop.zoneId?.trim()?.takeIf { it.isNotEmpty() }?.let { zone ->
                parts.add(zone)
            }
        }

        return parts.takeIf { it.isNotEmpty() }?.joinToString(" · ")
    }

    /**
     * Builds a concise 1-line label for an individual expanded platform inside a [StopGroup],
     * e.g. `Nást. A · smer Centrum, Stará osada`.
     */
    fun formatPlatformSubtitle(
        platform: Stop,
        headsigns: List<String>,
        platformPrefix: String,
        directionPrefix: String,
    ): String {
        val platLabel = platform.platformCode?.trim()?.takeIf { it.isNotEmpty() } ?: platform.stopId
        val cleanHeadsigns = headsigns
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .distinct()
            .take(2)
        return if (cleanHeadsigns.isNotEmpty()) {
            "$platformPrefix $platLabel · $directionPrefix ${cleanHeadsigns.joinToString(", ")}"
        } else {
            "$platformPrefix $platLabel"
        }
    }
}
