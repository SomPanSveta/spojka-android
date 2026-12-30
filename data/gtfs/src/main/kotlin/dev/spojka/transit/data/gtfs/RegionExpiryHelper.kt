package dev.spojka.transit.data.gtfs

import dev.spojka.transit.core.model.GtfsDate
import dev.spojka.transit.core.model.InstalledRegionInfo
import dev.spojka.transit.core.model.RegionDataStatus
import java.time.LocalDate
import java.time.temporal.ChronoUnit

data class RegionExpiryAssessment(
    val status: RegionDataStatus,
    val daysRemaining: Long?,
    val validToDate: LocalDate?,
    val needsWarning: Boolean,
)

/**
 * Evaluates whether an installed region's GTFS feed is valid, expiring soon (default <= 3 days),
 * or expired.
 */
object RegionExpiryHelper {
    const val DEFAULT_WARNING_DAYS: Int = 3

    fun assess(
        installed: InstalledRegionInfo?,
        today: LocalDate = LocalDate.now(),
        warningDays: Int = DEFAULT_WARNING_DAYS,
    ): RegionExpiryAssessment {
        if (installed == null) {
            return RegionExpiryAssessment(
                status = RegionDataStatus.NOT_INSTALLED,
                daysRemaining = null,
                validToDate = null,
                needsWarning = false,
            )
        }
        if (installed.validTo <= 0) {
            return RegionExpiryAssessment(
                status = RegionDataStatus.READY,
                daysRemaining = null,
                validToDate = null,
                needsWarning = false,
            )
        }

        val validToDate = runCatching { GtfsDate.toLocalDate(installed.validTo) }.getOrNull()
            ?: return RegionExpiryAssessment(
                status = RegionDataStatus.READY,
                daysRemaining = null,
                validToDate = null,
                needsWarning = false,
            )

        val daysRemaining = ChronoUnit.DAYS.between(today, validToDate)
        return when {
            daysRemaining < 0 -> RegionExpiryAssessment(
                status = RegionDataStatus.EXPIRED,
                daysRemaining = daysRemaining,
                validToDate = validToDate,
                needsWarning = true,
            )
            daysRemaining <= warningDays -> RegionExpiryAssessment(
                status = RegionDataStatus.EXPIRING_SOON,
                daysRemaining = daysRemaining,
                validToDate = validToDate,
                needsWarning = true,
            )
            else -> RegionExpiryAssessment(
                status = RegionDataStatus.READY,
                daysRemaining = daysRemaining,
                validToDate = validToDate,
                needsWarning = false,
            )
        }
    }
}
