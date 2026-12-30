package dev.spojka.transit.core.routing

/**
 * Replaces a single [ItineraryLeg.TransitLeg] inside an existing [Itinerary] independently
 * (e.g. when the user swipes left/right on a line to pick an earlier or later departure)
 * and recalculates all transfer wait times, transfer risks, access/egress walk alignment,
 * total duration, timeline proportions, and polyline coordinates.
 */
object ItineraryLegShifter {

    fun replaceTransitLeg(
        itinerary: Itinerary,
        legIndex: Int,
        replacementLeg: ItineraryLeg.TransitLeg,
        minTransferTimeSec: Int = 180,
    ): Itinerary {
        if (legIndex !in itinerary.legs.indices) return itinerary
        if (itinerary.legs[legIndex] !is ItineraryLeg.TransitLeg) return itinerary

        val updatedLegs = itinerary.legs.toMutableList()
        updatedLegs[legIndex] = replacementLeg

        // Preserve any already-applied live delays/status on all legs (including untouched ones)
        val existingUpdates = HashMap<String, RealtimeTripUpdate>()
        for (leg in updatedLegs) {
            if (leg is ItineraryLeg.TransitLeg &&
                (leg.delaySeconds != null || leg.realtimeStatus != RealtimeTripStatus.SCHEDULED)
            ) {
                existingUpdates[leg.tripId] = RealtimeTripUpdate(
                    tripId = leg.tripId,
                    delaySeconds = leg.delaySeconds ?: 0,
                    status = leg.realtimeStatus,
                )
            }
        }

        // Recalculate transfer wait times, transfer risk (SAFE / TIGHT / MISSED), walk alignment,
        // total departure/arrival, timeline proportions, and polyline via RealtimeItineraryOverlay.
        val replaced = itinerary.copy(legs = updatedLegs)
        val recalculated = RealtimeItineraryOverlay.applyUpdates(
            itinerary = replaced,
            updatesByTripId = existingUpdates,
            minTransferTimeSec = minTransferTimeSec,
        )

        // Refresh union of fare zones across all current transit legs
        val zones = LinkedHashSet<String>()
        for (leg in recalculated.legs) {
            if (leg is ItineraryLeg.TransitLeg) {
                leg.fromZoneId?.takeIf { it.isNotBlank() }?.let { zones.add(it) }
                for (mid in leg.intermediateStops) {
                    mid.zoneId?.takeIf { it.isNotBlank() }?.let { zones.add(it) }
                }
                leg.toZoneId?.takeIf { it.isNotBlank() }?.let { zones.add(it) }
            }
        }

        return recalculated.copy(zoneIds = zones.toList())
    }
}
