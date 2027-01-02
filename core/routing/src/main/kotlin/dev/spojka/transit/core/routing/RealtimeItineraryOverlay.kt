package dev.spojka.transit.core.routing

/**
 * Applies live trip delays, cancellations, and skipped stops to planned [Itinerary] instances,
 * recalculating live departure/arrival times, timeline proportions, and transfer connection risks
 * ([TransferRisk.SAFE], [TransferRisk.TIGHT], [TransferRisk.MISSED]).
 */
object RealtimeItineraryOverlay {

    /**
     * Convenience overload accepting `tripId -> delaySeconds` (positive = late, negative = early).
     */
    fun applyDelays(
        itinerary: Itinerary,
        delaysByTripId: Map<String, Int>,
        minTransferTimeSec: Int = 180,
    ): Itinerary {
        val updates = delaysByTripId.mapValues { (tripId, delay) ->
            RealtimeTripUpdate(
                tripId = tripId,
                delaySeconds = delay,
                status = RealtimeTripStatus.LIVE,
            )
        }
        return applyUpdates(itinerary, updates, minTransferTimeSec)
    }

    /**
     * Applies [delaysByTripId] to a list of itineraries.
     */
    fun applyDelays(
        itineraries: List<Itinerary>,
        delaysByTripId: Map<String, Int>,
        minTransferTimeSec: Int = 180,
    ): List<Itinerary> = itineraries.map { applyDelays(it, delaysByTripId, minTransferTimeSec) }

    /**
     * Applies both live delays ([delaysByTripId]) and canceled trips ([canceledTripIds],
     * GTFS-RT `ScheduleRelationship.CANCELED`) to [itinerary]. Cancellations take precedence
     * over delays when a trip appears in both maps.
     */
    fun applyDelaysAndCancellations(
        itinerary: Itinerary,
        delaysByTripId: Map<String, Int>,
        canceledTripIds: Set<String>,
        minTransferTimeSec: Int = 180,
    ): Itinerary {
        if (delaysByTripId.isEmpty() && canceledTripIds.isEmpty()) return itinerary
        val updates = HashMap<String, RealtimeTripUpdate>(delaysByTripId.size + canceledTripIds.size)
        for ((tripId, delay) in delaysByTripId) {
            updates[tripId] = RealtimeTripUpdate(
                tripId = tripId,
                delaySeconds = delay,
                status = RealtimeTripStatus.LIVE,
            )
        }
        for (tripId in canceledTripIds) {
            updates[tripId] = RealtimeTripUpdate(
                tripId = tripId,
                delaySeconds = 0,
                status = RealtimeTripStatus.CANCELED,
            )
        }
        return applyUpdates(itinerary, updates, minTransferTimeSec)
    }

    /**
     * Applies both live delays and canceled trips to a list of itineraries.
     */
    fun applyDelaysAndCancellations(
        itineraries: List<Itinerary>,
        delaysByTripId: Map<String, Int>,
        canceledTripIds: Set<String>,
        minTransferTimeSec: Int = 180,
    ): List<Itinerary> = itineraries.map {
        applyDelaysAndCancellations(it, delaysByTripId, canceledTripIds, minTransferTimeSec)
    }

    /**
     * Applies rich [RealtimeTripUpdate]s (delays, `CANCELED`, `SKIPPED` stops) to [itinerary].
     */
    fun applyUpdates(
        itinerary: Itinerary,
        updatesByTripId: Map<String, RealtimeTripUpdate>,
        minTransferTimeSec: Int = 180,
    ): Itinerary {
        if (itinerary.legs.isEmpty()) return itinerary

        val safeMinTransfer = minTransferTimeSec.coerceAtLeast(0)
        val updatedLegs = itinerary.legs.toMutableList()
        var hasCanceled = false

        // 1. Shift each transit leg according to its realtime update.
        for (i in updatedLegs.indices) {
            val leg = updatedLegs[i]
            if (leg !is ItineraryLeg.TransitLeg) continue
            val update = updatesByTripId[leg.tripId]
            if (update == null) {
                updatedLegs[i] = leg.copy(
                    transferRisk = TransferRisk.SAFE,
                    transferMarginSec = null,
                )
                continue
            }

            val isSkippedEndpoint = leg.fromStopId in update.skippedStopIds ||
                leg.toStopId in update.skippedStopIds
            val effectiveStatus = when {
                update.status == RealtimeTripStatus.CANCELED -> RealtimeTripStatus.CANCELED
                update.status == RealtimeTripStatus.SKIPPED || isSkippedEndpoint -> RealtimeTripStatus.SKIPPED
                else -> update.status
            }

            if (effectiveStatus == RealtimeTripStatus.CANCELED || effectiveStatus == RealtimeTripStatus.SKIPPED) {
                hasCanceled = true
            }

            val delay = update.delaySeconds
            val shiftedIntermediates = leg.intermediateStops.map { mid ->
                mid.copy(
                    arrivalSec = mid.arrivalSec + delay,
                    departureSec = mid.departureSec + delay,
                )
            }

            updatedLegs[i] = leg.copy(
                startTimeSec = leg.scheduledStartTimeSec + delay,
                endTimeSec = leg.scheduledEndTimeSec + delay,
                intermediateStops = shiftedIntermediates,
                delaySeconds = delay,
                realtimeStatus = effectiveStatus,
                transferRisk = TransferRisk.SAFE,
                transferMarginSec = null,
            )
        }

        // 2. Evaluate transfers between every consecutive pair of transit legs.
        val transitIndices = updatedLegs.indices.filter { updatedLegs[it] is ItineraryLeg.TransitLeg }
        var hasAtRisk = hasCanceled

        for (tPos in 0 until transitIndices.size - 1) {
            val prevIdx = transitIndices[tPos]
            val nextIdx = transitIndices[tPos + 1]
            val prevLeg = updatedLegs[prevIdx] as ItineraryLeg.TransitLeg
            val nextLeg = updatedLegs[nextIdx] as ItineraryLeg.TransitLeg

            // Check if there is an intervening TransferLeg (or WalkLeg) between prevIdx and nextIdx.
            val transferIdx = ((prevIdx + 1) until nextIdx).firstOrNull {
                updatedLegs[it] is ItineraryLeg.TransferLeg || updatedLegs[it] is ItineraryLeg.WalkLeg
            }
            val walkDurationSec = if (transferIdx != null) updatedLegs[transferIdx].durationSec else 0

            val totalGapSec = nextLeg.startTimeSec - prevLeg.endTimeSec
            val availableAfterWalkSec = totalGapSec - walkDurationSec
            val requiredSafeGapSec = maxOf(
                safeMinTransfer,
                walkDurationSec + minOf(safeMinTransfer, 60),
            )

            val prevInvalid = prevLeg.realtimeStatus == RealtimeTripStatus.CANCELED ||
                prevLeg.realtimeStatus == RealtimeTripStatus.SKIPPED
            val nextInvalid = nextLeg.realtimeStatus == RealtimeTripStatus.CANCELED ||
                nextLeg.realtimeStatus == RealtimeTripStatus.SKIPPED

            val isBrnoNightSync = BrnoNightHubHelper.isSynchronizedBrnoNightTransfer(prevLeg, nextLeg)

            val risk = when {
                prevInvalid || nextInvalid -> TransferRisk.MISSED
                availableAfterWalkSec < 0 -> TransferRisk.MISSED
                isBrnoNightSync -> TransferRisk.SAFE
                totalGapSec < requiredSafeGapSec -> TransferRisk.TIGHT
                else -> TransferRisk.SAFE
            }

            if (risk != TransferRisk.SAFE) {
                hasAtRisk = true
            }

            if (transferIdx != null) {
                when (val midLeg = updatedLegs[transferIdx]) {
                    is ItineraryLeg.TransferLeg -> {
                        val newStart = prevLeg.endTimeSec
                        val newEnd = newStart + walkDurationSec
                        updatedLegs[transferIdx] = midLeg.copy(
                            startTimeSec = newStart,
                            endTimeSec = newEnd,
                            waitDurationSec = availableAfterWalkSec.coerceAtLeast(0),
                            transferMarginSec = availableAfterWalkSec,
                            transferRisk = risk,
                        )
                    }
                    is ItineraryLeg.WalkLeg -> {
                        val newStart = prevLeg.endTimeSec
                        val newEnd = newStart + walkDurationSec
                        updatedLegs[transferIdx] = midLeg.copy(
                            startTimeSec = newStart,
                            endTimeSec = newEnd,
                            transferRisk = risk,
                        )
                    }
                    is ItineraryLeg.TransitLeg -> Unit
                }
            }

            updatedLegs[nextIdx] = nextLeg.copy(
                transferRisk = risk,
                transferMarginSec = availableAfterWalkSec,
            )
        }

        // 3. Re-align leading access WalkLeg and trailing egress WalkLeg to live transit times.
        if (transitIndices.isNotEmpty()) {
            val firstTransitIdx = transitIndices.first()
            val firstTransit = updatedLegs[firstTransitIdx]
            if (firstTransitIdx > 0) {
                val lead = updatedLegs[0]
                if (lead is ItineraryLeg.WalkLeg) {
                    val dur = lead.durationSec
                    updatedLegs[0] = lead.copy(
                        startTimeSec = firstTransit.startTimeSec - dur,
                        endTimeSec = firstTransit.startTimeSec,
                    )
                }
            }

            val lastTransitIdx = transitIndices.last()
            val lastTransit = updatedLegs[lastTransitIdx]
            if (lastTransitIdx < updatedLegs.lastIndex) {
                val tail = updatedLegs[updatedLegs.lastIndex]
                if (tail is ItineraryLeg.WalkLeg) {
                    val dur = tail.durationSec
                    updatedLegs[updatedLegs.lastIndex] = tail.copy(
                        startTimeSec = lastTransit.endTimeSec,
                        endTimeSec = lastTransit.endTimeSec + dur,
                    )
                }
            }
        }

        val newDeparture = updatedLegs.first().startTimeSec
        val newArrival = updatedLegs.last().endTimeSec
        val (durations, segments, polyline) = computeTimelineSummary(updatedLegs, newDeparture, newArrival)

        return itinerary.copy(
            legs = updatedLegs,
            departureTimeSec = newDeparture,
            arrivalTimeSec = newArrival,
            totalWalkSec = durations[0],
            totalTransitSec = durations[1],
            totalWaitSec = durations[2],
            timelineSegments = segments,
            hasAtRiskTransfer = hasAtRisk,
            hasCanceledLeg = hasCanceled,
            polylineCoordinates = polyline,
        )
    }

    /**
     * Applies [updatesByTripId] to a list of itineraries.
     */
    fun applyUpdates(
        itineraries: List<Itinerary>,
        updatesByTripId: Map<String, RealtimeTripUpdate>,
        minTransferTimeSec: Int = 180,
    ): List<Itinerary> = itineraries.map { applyUpdates(it, updatesByTripId, minTransferTimeSec) }
}
