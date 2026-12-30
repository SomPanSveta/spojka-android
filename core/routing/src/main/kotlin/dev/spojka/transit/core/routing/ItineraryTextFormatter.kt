package dev.spojka.transit.core.routing

import dev.spojka.transit.core.model.GtfsTime
import dev.spojka.transit.core.model.RouteType
import kotlinx.serialization.Serializable
import java.time.LocalDate
import java.time.ZoneId
import kotlin.math.abs
import kotlin.math.roundToInt

@Serializable
enum class SummaryLocale {
    SK,
    CS,
}

@Serializable
data class CalendarEventSpec(
    val title: String,
    val description: String,
    val location: String?,
    val startEpochMillis: Long,
    val endEpochMillis: Long,
    val timezone: String,
)

/**
 * Produces localized Slovak (`SK`) and Czech (`CS`) shareable itinerary summaries
 * and [CalendarEventSpec] payloads for "Add to Calendar" actions.
 */
object ItineraryTextFormatter {

    fun formatSummary(
        itinerary: Itinerary,
        locale: SummaryLocale = SummaryLocale.SK,
    ): String {
        val originName = extractOriginName(itinerary)
        val destName = extractDestinationName(itinerary)
        val depStr = GtfsTime.formatToDisplayTime(itinerary.departureTimeSec)
        val arrStr = GtfsTime.formatToDisplayTime(itinerary.arrivalTimeSec)
        val totalMin = ((itinerary.totalDurationSec + 30) / 60).coerceAtLeast(1)
        val transferLabel = formatTransferCount(itinerary.transferCount, locale)

        return buildString {
            val headerPrefix = if (locale == SummaryLocale.SK) "Spoj" else "Spojení"
            append("$headerPrefix: $originName → $destName\n")
            append("$depStr – $arrStr ($totalMin min, $transferLabel)")
            if (itinerary.zoneIds.isNotEmpty()) {
                val zoneLabel = if (locale == SummaryLocale.SK) "Zóny" else "Zóny"
                append(" | $zoneLabel: ${itinerary.zoneIds.joinToString(", ")}")
            }
            if (itinerary.hasCanceledLeg) {
                val canceledBanner = if (locale == SummaryLocale.SK) {
                    "UPOZORNENIE: Obsahuje zrušený spoj"
                } else {
                    "UPOZORNĚNÍ: Obsahuje zrušený spoj"
                }
                append("\n$canceledBanner")
            } else if (itinerary.hasAtRiskTransfer) {
                val riskBanner = if (locale == SummaryLocale.SK) {
                    "UPOZORNENIE: Ohrozený prestup"
                } else {
                    "UPOZORNĚNÍ: Ohrožený přestup"
                }
                append("\n$riskBanner")
            }

            for (leg in itinerary.legs) {
                append('\n')
                append(formatLegLine(leg, locale))
            }
        }
    }

    fun toCalendarEventSpec(
        itinerary: Itinerary,
        serviceDate: LocalDate,
        locale: SummaryLocale = SummaryLocale.SK,
    ): CalendarEventSpec {
        val originName = extractOriginName(itinerary)
        val destName = extractDestinationName(itinerary)
        val lineSummary = itinerary.transitLegs.joinToString(" → ") { it.routeShortName }
        val title = if (lineSummary.isNotEmpty()) {
            "$originName → $destName ($lineSummary)"
        } else {
            "$originName → $destName"
        }

        val zone = runCatching { ZoneId.of(itinerary.timezone) }.getOrElse { ZoneId.of("Europe/Prague") }
        val startEpochMillis = gtfsSecToEpochMillis(serviceDate, itinerary.departureTimeSec, zone)
        val endEpochMillis = gtfsSecToEpochMillis(serviceDate, itinerary.arrivalTimeSec, zone)

        return CalendarEventSpec(
            title = title,
            description = formatSummary(itinerary, locale),
            location = originName.takeIf { it.isNotBlank() },
            startEpochMillis = startEpochMillis,
            endEpochMillis = endEpochMillis.coerceAtLeast(startEpochMillis),
            timezone = zone.id,
        )
    }

    /**
     * Converts `(serviceDate, gtfsTimeSec)` to epoch millis in [zone], properly handling
     * extended GTFS hours (`>= 86400`, e.g. `24:15:00` -> `00:15` on `serviceDate + 1 day`).
     */
    fun gtfsSecToEpochMillis(
        serviceDate: LocalDate,
        gtfsTimeSec: Int,
        zone: ZoneId,
    ): Long {
        val dayOffset = Math.floorDiv(gtfsTimeSec, GtfsTime.SECONDS_PER_DAY).toLong()
        val secInDay = Math.floorMod(gtfsTimeSec, GtfsTime.SECONDS_PER_DAY).toLong()
        val targetDate = serviceDate.plusDays(dayOffset)
        val zdt = targetDate.atStartOfDay(zone).plusSeconds(secInDay)
        return zdt.toInstant().toEpochMilli()
    }

    private fun formatLegLine(leg: ItineraryLeg, locale: SummaryLocale): String {
        val start = GtfsTime.formatToDisplayTime(leg.startTimeSec)
        val end = GtfsTime.formatToDisplayTime(leg.endTimeSec)
        return when (leg) {
            is ItineraryLeg.WalkLeg -> {
                val walkWord = if (locale == SummaryLocale.SK) "Pešo" else "Pěšky"
                val mins = ((leg.durationSec + 30) / 60).coerceAtLeast(1)
                "• $start–$end $walkWord ${leg.distanceMeters} m (~$mins min): ${leg.fromName} → ${leg.toName}"
            }
            is ItineraryLeg.TransferLeg -> {
                val transferWord = if (locale == SummaryLocale.SK) "Prestup" else "Přestup"
                val riskSuffix = formatTransferRiskSuffix(leg.transferRisk, locale)
                val distPart = if (leg.distanceMeters > 0) " (${leg.distanceMeters} m)" else ""
                val routePart = if (leg.fromStopName.isNotBlank() && leg.toStopName.isNotBlank() && leg.fromStopName != leg.toStopName) {
                    ": ${leg.fromStopName} → ${leg.toStopName}"
                } else {
                    ""
                }
                "• $start–$end $transferWord$distPart$routePart$riskSuffix"
            }
            is ItineraryLeg.TransitLeg -> {
                val modeName = formatRouteType(leg.routeType, locale)
                val dirWord = if (locale == SummaryLocale.SK) "smer" else "směr"
                val platWord = "nást."
                val fromPlat = leg.fromPlatformCode?.takeIf { it.isNotBlank() }?.let { " ($platWord $it)" }.orEmpty()
                val toPlat = leg.toPlatformCode?.takeIf { it.isNotBlank() }?.let { " ($platWord $it)" }.orEmpty()
                val delayPart = formatDelayPart(leg.delaySeconds)
                val statusPart = when (leg.realtimeStatus) {
                    RealtimeTripStatus.CANCELED -> if (locale == SummaryLocale.SK) " [ZRUŠENÝ]" else " [ZRUŠENO]"
                    RealtimeTripStatus.SKIPPED -> if (locale == SummaryLocale.SK) " [VYNECHANÁ ZASTÁVKA]" else " [VYNECHANÁ ZASTÁVKA]"
                    else -> ""
                }
                val riskSuffix = formatTransferRiskSuffix(leg.transferRisk, locale)
                "• $start–$end $modeName ${leg.routeShortName} ($dirWord ${leg.headsign}): " +
                    "${leg.fromStopName}$fromPlat → ${leg.toStopName}$toPlat$delayPart$statusPart$riskSuffix"
            }
        }
    }

    private fun formatRouteType(type: RouteType, locale: SummaryLocale): String = when (type) {
        RouteType.TRAM -> if (locale == SummaryLocale.SK) "Električka" else "Tramvaj"
        RouteType.TROLLEYBUS -> "Trolejbus"
        RouteType.BUS -> "Autobus"
        RouteType.RAIL -> "Vlak"
        RouteType.SUBWAY -> "Metro"
        RouteType.FERRY -> if (locale == SummaryLocale.SK) "Loď" else "Přívoz"
        RouteType.FUNICULAR, RouteType.AERIAL_LIFT, RouteType.CABLE_TRAM ->
            if (locale == SummaryLocale.SK) "Lanovka" else "Lanovka"
        RouteType.MONORAIL, RouteType.OTHER -> if (locale == SummaryLocale.SK) "Spoj" else "Spoj"
    }

    private fun formatTransferCount(count: Int, locale: SummaryLocale): String = when (locale) {
        SummaryLocale.SK -> when (count) {
            0 -> "priamy spoj"
            1 -> "1 prestup"
            in 2..4 -> "$count prestupy"
            else -> "$count prestupov"
        }
        SummaryLocale.CS -> when (count) {
            0 -> "přímý spoj"
            1 -> "1 přestup"
            in 2..4 -> "$count přestupy"
            else -> "$count přestupů"
        }
    }

    private fun formatDelayPart(delaySeconds: Int?): String {
        if (delaySeconds == null || abs(delaySeconds) < 30) return ""
        val mins = (delaySeconds / 60.0).roundToInt()
        if (mins == 0) return ""
        return if (mins > 0) " [+$mins min]" else " [$mins min]"
    }

    private fun formatTransferRiskSuffix(risk: TransferRisk, locale: SummaryLocale): String = when (risk) {
        TransferRisk.SAFE -> ""
        TransferRisk.TIGHT -> if (locale == SummaryLocale.SK) " [Tesný prestup]" else " [Těsný přestup]"
        TransferRisk.MISSED -> if (locale == SummaryLocale.SK) " [Zmeškaný prestup]" else " [Zmeškaný přestup]"
    }

    private fun extractOriginName(itinerary: Itinerary): String = when (val first = itinerary.legs.firstOrNull()) {
        is ItineraryLeg.WalkLeg -> first.fromName
        is ItineraryLeg.TransitLeg -> first.fromStopName
        is ItineraryLeg.TransferLeg -> first.fromStopName.ifBlank { first.fromStopId }
        null -> ""
    }

    private fun extractDestinationName(itinerary: Itinerary): String = when (val last = itinerary.legs.lastOrNull()) {
        is ItineraryLeg.WalkLeg -> last.toName
        is ItineraryLeg.TransitLeg -> last.toStopName
        is ItineraryLeg.TransferLeg -> last.toStopName.ifBlank { last.toStopId }
        null -> ""
    }
}
