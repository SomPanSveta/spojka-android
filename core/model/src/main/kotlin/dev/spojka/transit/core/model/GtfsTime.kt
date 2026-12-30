package dev.spojka.transit.core.model

import java.time.DayOfWeek
import java.time.LocalDate
import java.time.format.DateTimeFormatter

/**
 * GTFS time utilities supporting extended service hours >= 24:00:00 (e.g., "25:15:00" -> 90900).
 */
object GtfsTime {
    const val SECONDS_PER_MINUTE = 60
    const val SECONDS_PER_HOUR = 3600
    const val SECONDS_PER_DAY = 86_400

    /**
     * Parses a GTFS HH:MM:SS (or H:MM:SS) time string into seconds since service-day midnight.
     * Supports values >= 24:00:00 (e.g. "25:15:00" -> 90900).
     *
     * @throws IllegalArgumentException if the string is malformed.
     */
    fun parseToSeconds(raw: String): Int {
        val trimmed = raw.trim()
        require(trimmed.isNotEmpty()) { "GTFS time string must not be blank" }

        val firstColon = trimmed.indexOf(':')
        val secondColon = if (firstColon >= 0) trimmed.indexOf(':', firstColon + 1) else -1
        require(firstColon > 0 && secondColon > firstColon + 1 && trimmed.indexOf(':', secondColon + 1) == -1) {
            "Invalid GTFS time format: '$raw'"
        }

        val hours = trimmed.substring(0, firstColon).toIntOrNull()
            ?: throw IllegalArgumentException("Invalid hours in GTFS time: '$raw'")
        val minutes = trimmed.substring(firstColon + 1, secondColon).toIntOrNull()
            ?: throw IllegalArgumentException("Invalid minutes in GTFS time: '$raw'")
        val seconds = trimmed.substring(secondColon + 1).toIntOrNull()
            ?: throw IllegalArgumentException("Invalid seconds in GTFS time: '$raw'")

        require(hours >= 0 && minutes in 0..59 && seconds in 0..59) {
            "Out-of-range GTFS time components: '$raw'"
        }

        return hours * SECONDS_PER_HOUR + minutes * SECONDS_PER_MINUTE + seconds
    }

    /**
     * Lenient variant returning null for empty or invalid values.
     */
    fun parseToSecondsOrNull(raw: String?): Int? {
        if (raw.isNullOrBlank()) return null
        return runCatching { parseToSeconds(raw) }.getOrNull()
    }

    /**
     * Formats seconds since service-day midnight back to GTFS HH:MM:SS (preserving hours >= 24).
     */
    fun formatToGtfsTime(totalSeconds: Int): String {
        require(totalSeconds >= 0) { "GTFS seconds must be non-negative: $totalSeconds" }
        val hours = totalSeconds / SECONDS_PER_HOUR
        val minutes = (totalSeconds % SECONDS_PER_HOUR) / SECONDS_PER_MINUTE
        val seconds = totalSeconds % SECONDS_PER_MINUTE
        return "%02d:%02d:%02d".format(hours, minutes, seconds)
    }

    /**
     * Formats seconds into 24-hour wall-clock "HH:MM" (wraps >= 24:00:00 via modulo 24h).
     */
    fun formatToDisplayTime(totalSeconds: Int): String {
        val wrapped = ((totalSeconds % SECONDS_PER_DAY) + SECONDS_PER_DAY) % SECONDS_PER_DAY
        val hours = wrapped / SECONDS_PER_HOUR
        val minutes = (wrapped % SECONDS_PER_HOUR) / SECONDS_PER_MINUTE
        return "%02d:%02d".format(hours, minutes)
    }

    /**
     * Returns true if this GTFS time belongs to the early hours of the following calendar day (>= 24:00:00).
     */
    fun isNextServiceDay(totalSeconds: Int): Boolean = totalSeconds >= SECONDS_PER_DAY
}

/**
 * GTFS date conversion helpers between YYYYMMDD integers and java.time.LocalDate.
 */
object GtfsDate {
    private val compactFormatter: DateTimeFormatter = DateTimeFormatter.BASIC_ISO_DATE

    fun toInt(date: LocalDate): Int =
        date.year * 10_000 + date.monthValue * 100 + date.dayOfMonth

    fun toLocalDate(yyyymmdd: Int): LocalDate {
        require(yyyymmdd in 19000101..29991231) { "Invalid GTFS date int: $yyyymmdd" }
        val year = yyyymmdd / 10_000
        val month = (yyyymmdd % 10_000) / 100
        val day = yyyymmdd % 100
        return LocalDate.of(year, month, day)
    }

    fun parse(raw: String): Int {
        val cleaned = raw.trim()
        require(cleaned.length == 8 && cleaned.all { it.isDigit() }) {
            "Invalid GTFS YYYYMMDD date: '$raw'"
        }
        val parsed = LocalDate.parse(cleaned, compactFormatter)
        return toInt(parsed)
    }

    fun parseFlexible(raw: String): Int {
        val cleaned = raw.trim().replace("-", "")
        if (cleaned.isEmpty()) return 0
        return parse(cleaned)
    }

    fun previousDay(yyyymmdd: Int): Int = toInt(toLocalDate(yyyymmdd).minusDays(1))

    fun nextDay(yyyymmdd: Int): Int = toInt(toLocalDate(yyyymmdd).plusDays(1))

    fun dayOfWeek(yyyymmdd: Int): DayOfWeek = toLocalDate(yyyymmdd).dayOfWeek
}
