package dev.spojka.transit.feature.map

import dev.spojka.transit.core.model.RouteType
import dev.spojka.transit.core.model.Stop
import dev.spojka.transit.core.model.VehiclePosition

/**
 * Pure Kotlin filtering logic for live/estimated transit vehicles and stops on the map.
 */
object MapVehicleFilter {

    fun filter(
        vehicles: List<VehiclePosition>,
        filterState: MapFilterState,
        favoriteRouteShortNames: Set<String> = emptySet(),
        favoriteStopIds: Set<String> = emptySet(),
    ): List<VehiclePosition> {
        val targetLine = filterState.routeShortName?.trim()?.takeIf { it.isNotEmpty() }
        val normalizedFavRoutes = favoriteRouteShortNames.map { it.trim().lowercase() }.toSet()

        return vehicles.filter { vehicle ->
            if (targetLine != null && !vehicle.routeShortName.equals(targetLine, ignoreCase = true)) {
                return@filter false
            }

            when (filterState.category) {
                MapFilterCategory.ALL -> true
                MapFilterCategory.TRAM ->
                    vehicle.routeType == RouteType.TRAM || vehicle.routeType == RouteType.CABLE_TRAM
                MapFilterCategory.BUS ->
                    vehicle.routeType == RouteType.BUS
                MapFilterCategory.TROLLEYBUS ->
                    vehicle.routeType == RouteType.TROLLEYBUS
                MapFilterCategory.RAIL ->
                    vehicle.routeType == RouteType.RAIL || vehicle.routeType == RouteType.SUBWAY
                MapFilterCategory.FAVORITES -> {
                    val routeMatches = vehicle.routeShortName.trim().lowercase() in normalizedFavRoutes
                    val nextStopMatches = vehicle.nextStopId != null && vehicle.nextStopId in favoriteStopIds
                    val lastStopMatches = vehicle.lastStopId != null && vehicle.lastStopId in favoriteStopIds
                    routeMatches || nextStopMatches || lastStopMatches
                }
            }
        }
    }

    /**
     * Returns the set of [MapFilterCategory] chips that actually apply to [vehicles] in the
     * active region (hiding e.g. TRAM / TROLLEYBUS / RAIL in bus-only cities like Trenčín).
     * Always includes [MapFilterCategory.ALL], [MapFilterCategory.FAVORITES], and [currentSelection].
     */
    fun availableCategories(
        vehicles: List<VehiclePosition>,
        currentSelection: MapFilterCategory = MapFilterCategory.ALL,
    ): Set<MapFilterCategory> {
        if (vehicles.isEmpty()) return MapFilterCategory.entries.toSet()
        val result = linkedSetOf(MapFilterCategory.ALL, MapFilterCategory.FAVORITES, currentSelection)
        for (v in vehicles) {
            when (v.routeType) {
                RouteType.TRAM, RouteType.CABLE_TRAM -> result.add(MapFilterCategory.TRAM)
                RouteType.BUS -> result.add(MapFilterCategory.BUS)
                RouteType.TROLLEYBUS -> result.add(MapFilterCategory.TROLLEYBUS)
                RouteType.RAIL, RouteType.SUBWAY -> result.add(MapFilterCategory.RAIL)
                else -> {}
            }
        }
        return result
    }

    fun filterStops(
        stops: List<Stop>,
        filterState: MapFilterState,
        favoriteStopIds: Set<String>,
    ): List<Stop> {
        val validStops = stops.filter {
            it.locationType == 0 && MapGeoJsonBuilder.isValidCoordinate(it.lat, it.lon)
        }
        return if (filterState.category == MapFilterCategory.FAVORITES) {
            validStops.filter { it.stopId in favoriteStopIds }
        } else {
            validStops
        }
    }
}
