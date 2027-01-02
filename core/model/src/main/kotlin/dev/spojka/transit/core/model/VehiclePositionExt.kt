package dev.spojka.transit.core.model

/**
 * Null-safe helpers for indexing realtime vehicles by GTFS `trip_id` (replaces scattered
 * `filter { !it.tripId.isNullOrBlank() }.associateBy { it.tripId!! }` non-null assertions).
 */

/** Vehicles that carry a non-blank `tripId`, keyed by it (later entries win on duplicates). */
fun List<VehiclePosition>.associateByTripId(): Map<String, VehiclePosition> =
    mapNotNull { v -> v.tripId?.takeIf { it.isNotBlank() }?.let { it to v } }.toMap()

/** `tripId -> delaySeconds` for live-GPS vehicles that have BOTH a non-blank `tripId` and a known delay. */
fun List<VehiclePosition>.liveGpsDelaysByTripId(): Map<String, Int> =
    mapNotNull { v ->
        val tripId = v.tripId
        val delay = v.delaySeconds
        if (v.source == VehiclePositionSource.LIVE_GPS && !tripId.isNullOrBlank() && delay != null) {
            tripId to delay
        } else {
            null
        }
    }.toMap()

/** Set of non-blank `tripId`s reported as canceled (`ScheduleRelationship.CANCELED`) by live telemetry. */
fun List<VehiclePosition>.liveGpsCanceledTripIds(): Set<String> =
    mapNotNull { v ->
        val tripId = v.tripId
        if (v.source == VehiclePositionSource.LIVE_GPS && v.isCanceled && !tripId.isNullOrBlank()) {
            tripId
        } else {
            null
        }
    }.toSet()
