package dev.spojka.transit.pass

import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.format.DateTimeParseException
import java.time.temporal.ChronoUnit

/**
 * Local transit pass / season ticket ("električenka", "šalinkarta", "mesačník") stored
 * offline in SharedPreferences, with optional locally cached QR / ticket image attachment.
 */
data class TransitPass(
    val id: String,
    val name: String,
    val expiryDate: LocalDate,
    val mediaPath: String? = null,
)

enum class PassExpiryStatus {
    ACTIVE,
    EXPIRING_SOON,
    EXPIRES_TODAY,
    EXPIRED,
}

object TransitPassLogic {

    const val WARNING_DAYS_THRESHOLD: Long = 3L
    const val MAX_MEDIA_DIMENSION_PX: Int = 2048
    const val MEDIA_JPEG_QUALITY: Int = 92

    private val displayDateFormatter: DateTimeFormatter = DateTimeFormatter.ofPattern("dd.MM.yyyy")
    private val flexibleFormatters: List<DateTimeFormatter> = listOf(
        DateTimeFormatter.ISO_LOCAL_DATE,
        DateTimeFormatter.ofPattern("d.M.yyyy"),
        DateTimeFormatter.ofPattern("dd.MM.yyyy"),
        DateTimeFormatter.ofPattern("d/M/yyyy"),
        DateTimeFormatter.ofPattern("dd/MM/yyyy"),
    )

    fun daysRemaining(
        expiryDate: LocalDate,
        today: LocalDate = LocalDate.now(),
    ): Long = ChronoUnit.DAYS.between(today, expiryDate)

    fun statusFor(
        expiryDate: LocalDate,
        today: LocalDate = LocalDate.now(),
    ): PassExpiryStatus {
        val days = daysRemaining(expiryDate, today)
        return when {
            days < 0L -> PassExpiryStatus.EXPIRED
            days == 0L -> PassExpiryStatus.EXPIRES_TODAY
            days <= WARNING_DAYS_THRESHOLD -> PassExpiryStatus.EXPIRING_SOON
            else -> PassExpiryStatus.ACTIVE
        }
    }

    /**
     * Returns true when a pass has `0..WARNING_DAYS_THRESHOLD` days left before expiry
     * and has not yet triggered a notification on [today].
     */
    fun shouldNotify(
        pass: TransitPass,
        today: LocalDate,
        lastNotifiedDate: LocalDate?,
    ): Boolean {
        val days = daysRemaining(pass.expiryDate, today)
        if (days < 0L || days > WARNING_DAYS_THRESHOLD) return false
        return lastNotifiedDate != today
    }

    fun sortByExpiry(passes: List<TransitPass>): List<TransitPass> =
        passes.sortedWith(compareBy<TransitPass> { it.expiryDate }.thenBy { it.name.lowercase() })

    fun formatDisplayDate(date: LocalDate): String = date.format(displayDateFormatter)

    fun parseFlexibleDate(raw: String): LocalDate? {
        val trimmed = raw.trim().replace(" ", "")
        if (trimmed.isEmpty()) return null
        for (formatter in flexibleFormatters) {
            try {
                return LocalDate.parse(trimmed, formatter)
            } catch (_: DateTimeParseException) {
                // Try next accepted date format
            }
        }
        return null
    }

    fun serializePasses(passes: List<TransitPass>): String =
        passes.joinToString(separator = "\n") { pass ->
            val fields = buildList {
                add(escapeField(pass.id))
                add(escapeField(pass.name))
                add(pass.expiryDate.toString())
                val cleanMedia = pass.mediaPath?.trim()?.takeIf { it.isNotEmpty() }
                if (cleanMedia != null) {
                    add(escapeField(cleanMedia))
                }
            }
            fields.joinToString(separator = "\t")
        }

    fun deserializePasses(raw: String?): List<TransitPass> {
        if (raw.isNullOrBlank()) return emptyList()
        val parsed = mutableListOf<TransitPass>()
        raw.lineSequence().forEach { line ->
            if (line.isBlank()) return@forEach
            val parts = line.split('\t')
            if (parts.size < 3) return@forEach
            val id = unescapeField(parts[0]).trim()
            val name = unescapeField(parts[1]).trim()
            val date = runCatching { LocalDate.parse(parts[2].trim()) }.getOrNull()
            val mediaPath = parts.getOrNull(3)
                ?.let { unescapeField(it).trim() }
                ?.takeIf { it.isNotEmpty() }
            if (id.isNotEmpty() && name.isNotEmpty() && date != null) {
                parsed += TransitPass(
                    id = id,
                    name = name,
                    expiryDate = date,
                    mediaPath = mediaPath,
                )
            }
        }
        return sortByExpiry(parsed)
    }

    fun computeInSampleSize(
        width: Int,
        height: Int,
        maxDimension: Int = MAX_MEDIA_DIMENSION_PX,
    ): Int {
        if (width <= 0 || height <= 0 || maxDimension <= 0) return 1
        var sampleSize = 1
        val largest = maxOf(width, height)
        while (largest / (sampleSize * 2) >= maxDimension) {
            sampleSize *= 2
        }
        return sampleSize
    }

    fun computeScaledDimensions(
        width: Int,
        height: Int,
        maxDimension: Int = MAX_MEDIA_DIMENSION_PX,
    ): Pair<Int, Int> {
        if (width <= 0 || height <= 0 || maxDimension <= 0) return width to height
        val largest = maxOf(width, height)
        if (largest <= maxDimension) return width to height
        val scale = maxDimension.toDouble() / largest.toDouble()
        val scaledWidth = (width * scale).toInt().coerceAtLeast(1)
        val scaledHeight = (height * scale).toInt().coerceAtLeast(1)
        return scaledWidth to scaledHeight
    }

    fun sanitizeMediaFileId(passId: String): String =
        passId.trim()
            .replace(Regex("[^A-Za-z0-9._-]"), "_")
            .ifEmpty { "pass" }

    private fun escapeField(value: String): String =
        value
            .replace("\\", "\\\\")
            .replace("\t", "\\t")
            .replace("\n", "\\n")
            .replace("\r", "")

    private fun unescapeField(value: String): String {
        val out = StringBuilder(value.length)
        var i = 0
        while (i < value.length) {
            val ch = value[i]
            if (ch == '\\' && i + 1 < value.length) {
                when (value[i + 1]) {
                    '\\' -> out.append('\\')
                    't' -> out.append('\t')
                    'n' -> out.append('\n')
                    else -> out.append(value[i + 1])
                }
                i += 2
            } else {
                out.append(ch)
                i++
            }
        }
        return out.toString()
    }
}
