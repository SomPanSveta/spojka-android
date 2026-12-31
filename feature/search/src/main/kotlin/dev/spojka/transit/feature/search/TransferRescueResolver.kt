package dev.spojka.transit.feature.search

import dev.spojka.transit.core.routing.Itinerary
import dev.spojka.transit.core.routing.ItineraryLeg
import dev.spojka.transit.core.routing.RoutePlace
import dev.spojka.transit.core.routing.RouteQuery
import dev.spojka.transit.core.routing.TransferRisk
import java.time.LocalDate

/**
 * Target transfer stop where a delayed leg jeopardizes or breaks an onward connection.
 */
data class DisruptedTransferTarget(
    val stopId: String,
    val stopName: String,
    val lat: Double,
    val lon: Double,
    val delayedArrivalSec: Int,
    val risk: TransferRisk,
)

/**
 * Pure helper (DB Navigator style) that locates the exact disrupted transfer stop on an
 * itinerary and builds a rescue [RouteQuery] departing directly from that transfer stop at
 * `delayedArrivalSec + minTransferTimeSec` toward the original destination.
 */
object TransferRescueResolver {

    fun findDisruptedTransfer(itinerary: Itinerary): DisruptedTransferTarget? {
        var lastTransit: ItineraryLeg.TransitLeg? = null
        for (leg in itinerary.legs) {
            when (leg) {
                is ItineraryLeg.TransferLeg -> {
                    val prev = lastTransit
                    if (prev != null && leg.transferRisk != TransferRisk.SAFE) {
                        val delayedArrival = prev.endTimeSec + (prev.delaySeconds ?: 0).coerceAtLeast(0)
                        return DisruptedTransferTarget(
                            stopId = prev.toStopId,
                            stopName = prev.toStopName,
                            lat = prev.toLat,
                            lon = prev.toLon,
                            delayedArrivalSec = delayedArrival,
                            risk = leg.transferRisk,
                        )
                    }
                }
                is ItineraryLeg.TransitLeg -> {
                    val prev = lastTransit
                    if (prev != null && leg.transferRisk != TransferRisk.SAFE) {
                        val delayedArrival = prev.endTimeSec + (prev.delaySeconds ?: 0).coerceAtLeast(0)
                        return DisruptedTransferTarget(
                            stopId = prev.toStopId,
                            stopName = prev.toStopName,
                            lat = prev.toLat,
                            lon = prev.toLon,
                            delayedArrivalSec = delayedArrival,
                            risk = leg.transferRisk,
                        )
                    }
                    lastTransit = leg
                }
                is ItineraryLeg.WalkLeg -> Unit
            }
        }
        return null
    }

    fun buildRescueQuery(
        baseQuery: RouteQuery,
        itinerary: Itinerary,
        serviceDate: LocalDate,
        nowDate: LocalDate,
        nowSec: Int,
    ): RouteQuery? {
        val target = findDisruptedTransfer(itinerary) ?: return null
        val bufferSec = baseQuery.preferences.minTransferTimeSec.coerceAtLeast(60)
        val rawSec = target.delayedArrivalSec + bufferSec
        val dayCarry = rawSec / 86_400
        val normalizedDate = serviceDate.plusDays(dayCarry.toLong())
        val normalizedSec = rawSec % 86_400

        val (effectiveDate, effectiveSec) = when {
            normalizedDate.isAfter(nowDate) -> normalizedDate to normalizedSec
            normalizedDate.isBefore(nowDate) -> nowDate to nowSec
            else -> nowDate to maxOf(nowSec, normalizedSec)
        }

        return baseQuery.copy(
            origin = RoutePlace.StopPlace(
                stopId = target.stopId,
                stopName = target.stopName,
                lat = target.lat,
                lon = target.lon,
            ),
            serviceDate = effectiveDate,
            departureTimeSec = effectiveSec,
            isArriveBy = false,
        )
    }
}
