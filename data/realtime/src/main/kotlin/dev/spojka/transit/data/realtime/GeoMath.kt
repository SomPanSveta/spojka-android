package dev.spojka.transit.data.realtime

import dev.spojka.transit.core.model.GeoCoordinates

/**
 * Geographic math facade delegating to canonical [GeoCoordinates] in `:core:model`.
 */
object GeoMath {
    fun haversineMeters(lat1: Double, lon1: Double, lat2: Double, lon2: Double): Double =
        GeoCoordinates.haversineMeters(lat1, lon1, lat2, lon2)

    fun bearingDegrees(lat1: Double, lon1: Double, lat2: Double, lon2: Double): Float =
        GeoCoordinates.bearingDegrees(lat1, lon1, lat2, lon2)
}
