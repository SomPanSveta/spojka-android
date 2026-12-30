package dev.spojka.transit.core.model

/**
 * Zero-regex, allocation-light normalizer for Czech/Slovak GTFS & GTFS-RT stop identifiers.
 *
 * Specifically normalizes zero-padded KORDIS JMK stop IDs (`U01664Z01` / `u01664z01` -> `U1664Z1`)
 * without compiling or matching regular expressions inside tight timeline/departure loops.
 */
object GtfsStopIdNormalizer {

    fun normalize(rawStopId: String?): String {
        if (rawStopId.isNullOrBlank()) return ""
        val trimmed = rawStopId.trim()
        val len = trimmed.length
        if (len < 4) return trimmed

        val first = trimmed[0]
        if (first != 'U' && first != 'u') return trimmed

        // Find 'Z' / 'z' separator ensuring all chars between 'U' and 'Z' (and after 'Z') are ASCII digits
        var zIndex = -1
        for (i in 1 until len) {
            val ch = trimmed[i]
            if (ch == 'Z' || ch == 'z') {
                if (zIndex != -1 || i == 1 || i == len - 1) return trimmed
                zIndex = i
            } else if (ch !in '0'..'9') {
                return trimmed
            }
        }
        if (zIndex == -1) return trimmed

        var uDigitsStart = 1
        while (uDigitsStart < zIndex - 1 && trimmed[uDigitsStart] == '0') {
            uDigitsStart++
        }
        var zDigitsStart = zIndex + 1
        while (zDigitsStart < len - 1 && trimmed[zDigitsStart] == '0') {
            zDigitsStart++
        }

        // Fast path: already normalized uppercase "U<digits>Z<digits>" with no leading zeros
        if (first == 'U' && trimmed[zIndex] == 'Z' && uDigitsStart == 1 && zDigitsStart == zIndex + 1) {
            return trimmed
        }

        return buildString(len) {
            append('U')
            append(trimmed, uDigitsStart, zIndex)
            append('Z')
            append(trimmed, zDigitsStart, len)
        }
    }

    fun areEquivalent(idA: String?, idB: String?): Boolean {
        if (idA.isNullOrBlank() || idB.isNullOrBlank()) return false
        if (idA == idB) return true
        return normalize(idA).equals(normalize(idB), ignoreCase = true)
    }

    fun candidateIds(rawStopId: String): List<String> {
        val trimmed = rawStopId.trim()
        if (trimmed.isEmpty()) return emptyList()
        val normalized = normalize(trimmed)
        return if (normalized != trimmed) listOf(trimmed, normalized) else listOf(trimmed)
    }
}
