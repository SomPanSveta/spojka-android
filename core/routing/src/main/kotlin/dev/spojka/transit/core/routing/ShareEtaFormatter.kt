package dev.spojka.transit.core.routing

import dev.spojka.transit.core.model.GtfsTime
import kotlin.math.abs

/**
 * Formats a concise, human-friendly 1-sentence ETA message for instant sharing via
 * WhatsApp, SMS, or Messenger (e.g., "Idem linkou 1 (smer Semilasso), na zastávke Semilasso budem o 14:32 (+3 min meškanie).").
 */
object ShareEtaFormatter {

    fun format(
        itinerary: Itinerary,
        locale: SummaryLocale = SummaryLocale.SK,
    ): String {
        val transitLegs = itinerary.transitLegs
        val arrivalTime = GtfsTime.formatToDisplayTime(itinerary.arrivalTimeSec)
        val destinationName = transitLegs.lastOrNull()?.toStopName?.takeIf { it.isNotBlank() }
            ?: itinerary.legs.lastOrNull()?.let { leg ->
                when (leg) {
                    is ItineraryLeg.TransitLeg -> leg.toStopName
                    is ItineraryLeg.WalkLeg -> leg.toName
                    is ItineraryLeg.TransferLeg -> leg.toStopName
                }
            }?.takeIf { it.isNotBlank() }
            ?: when (locale) {
                SummaryLocale.CS -> "cíli"
                SummaryLocale.SK -> "cieli"
            }

        val maxDelaySec = transitLegs
            .mapNotNull { it.delaySeconds }
            .maxByOrNull { abs(it) }
            ?: 0
        val delayMin = if (abs(maxDelaySec) >= 60) maxDelaySec / 60 else 0

        val delaySuffix = when {
            delayMin > 0 -> when (locale) {
                SummaryLocale.CS -> " (+$delayMin min zpoždění)"
                SummaryLocale.SK -> " (+$delayMin min meškanie)"
            }
            delayMin < 0 -> when (locale) {
                SummaryLocale.CS -> " (${delayMin} min napřed)"
                SummaryLocale.SK -> " (${delayMin} min vopred)"
            }
            else -> ""
        }

        val linePrefix = when {
            transitLegs.isEmpty() -> when (locale) {
                SummaryLocale.CS -> "Jdu pěšky"
                SummaryLocale.SK -> "Idem pešo"
            }
            transitLegs.size == 1 -> {
                val leg = transitLegs.first()
                val headsignPart = leg.headsign.takeIf { it.isNotBlank() }?.let { hs ->
                    when (locale) {
                        SummaryLocale.CS -> " (směr $hs)"
                        SummaryLocale.SK -> " (smer $hs)"
                    }
                }.orEmpty()
                when (locale) {
                    SummaryLocale.CS -> "Jedu linkou ${leg.routeShortName}$headsignPart"
                    SummaryLocale.SK -> "Idem linkou ${leg.routeShortName}$headsignPart"
                }
            }
            else -> {
                val chain = transitLegs.joinToString(" → ") { it.routeShortName }
                when (locale) {
                    SummaryLocale.CS -> "Jedu linkami $chain"
                    SummaryLocale.SK -> "Idem linkami $chain"
                }
            }
        }

        return when (locale) {
            SummaryLocale.CS -> "$linePrefix, na zastávce $destinationName budu v $arrivalTime$delaySuffix."
            SummaryLocale.SK -> "$linePrefix, na zastávke $destinationName budem o $arrivalTime$delaySuffix."
        }
    }
}
