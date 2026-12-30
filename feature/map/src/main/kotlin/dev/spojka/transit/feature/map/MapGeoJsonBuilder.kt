package dev.spojka.transit.feature.map

import dev.spojka.transit.core.model.BikeshareStation
import dev.spojka.transit.core.model.GeoCoordinates
import dev.spojka.transit.core.model.Stop
import dev.spojka.transit.core.model.VehiclePosition
import org.maplibre.geojson.Feature
import org.maplibre.geojson.FeatureCollection
import org.maplibre.geojson.LineString
import org.maplibre.geojson.Point

/**
 * Pure Kotlin GeoJSON builder for MapLibre sources (clustered stops, animated vehicles,
 * and selected route polylines). Strictly filters out sentinel coordinates such as (-1, -1).
 */
object MapGeoJsonBuilder {

    const val PROP_STOP_ID = "stop_id"
    const val PROP_STOP_NAME = "stop_name"
    const val PROP_PLATFORM_CODE = "platform_code"
    const val PROP_IS_FAVORITE = "is_favorite"
    const val PROP_LOCATION_TYPE = "location_type"
    const val PROP_DISPLAY_LABEL = "display_label"

    const val PROP_VEHICLE_ID = "vehicle_id"
    const val PROP_TRIP_ID = "trip_id"
    const val PROP_ROUTE_SHORT_NAME = "route_short_name"
    const val PROP_ROUTE_TYPE = "route_type"
    const val PROP_HEADSIGN = "headsign"
    const val PROP_SOURCE = "source"
    const val PROP_DELAY_SECONDS = "delay_seconds"
    const val PROP_BEARING = "bearing"
    const val PROP_HAS_BEARING = "has_bearing"
    const val PROP_ICON_ID = "icon_id"
    const val PROP_ARROW_ICON_ID = "arrow_icon_id"
    const val PROP_DELAY_BADGE_ICON_ID = "delay_badge_icon_id"
    const val PROP_IS_SELECTED = "is_selected"
    const val PROP_SORT_KEY = "sort_key"

    const val PROP_BIKESHARE_STATION_ID = "station_id"
    const val PROP_BIKESHARE_NAME = "name"
    const val PROP_BIKESHARE_PROVIDER = "provider_name"
    const val PROP_BIKESHARE_BIKES_AVAILABLE = "bikes_available"
    const val PROP_BIKESHARE_DOCKS_AVAILABLE = "docks_available"
    const val PROP_BIKESHARE_LABEL = "bikes_label"
    const val PROP_BIKESHARE_IS_FREE_FLOATING = "is_free_floating"

    const val PROP_ROUTE_STOP_STATE = "route_stop_state"

    const val ARROW_ICON_LIVE = "spoj_vehicle_arrow_live"
    const val ARROW_ICON_ESTIMATED = "spoj_vehicle_arrow_est"
    const val ROUTE_CHEVRON_ICON = "spoj_route_chevron"

    /**
     * Rejects non-finite coordinates, out-of-range WGS84 values, and GTFS sentinel placeholders
     * like Trenčín's (-1.0, -1.0) or (0.0, 0.0).
     */
    fun isValidCoordinate(lat: Double, lon: Double): Boolean =
        GeoCoordinates.isValid(lat, lon)

    fun buildStopsFeatureCollection(
        stops: List<Stop>,
        favoriteStopIds: Set<String> = emptySet(),
    ): FeatureCollection {
        val features = ArrayList<Feature>(stops.size)
        for (stop in stops) {
            if (!isValidCoordinate(stop.lat, stop.lon)) continue
            val feature = Feature.fromGeometry(Point.fromLngLat(stop.lon, stop.lat))
            val platform = stop.platformCode?.trim()?.takeIf { it.isNotEmpty() }
            val label = if (platform != null) "${stop.stopName} [$platform]" else stop.stopName
            feature.addStringProperty(PROP_STOP_ID, stop.stopId)
            feature.addStringProperty(PROP_STOP_NAME, stop.stopName)
            feature.addStringProperty(PROP_PLATFORM_CODE, platform.orEmpty())
            feature.addStringProperty(PROP_DISPLAY_LABEL, label)
            feature.addBooleanProperty(PROP_IS_FAVORITE, stop.stopId in favoriteStopIds)
            feature.addNumberProperty(PROP_LOCATION_TYPE, stop.locationType)
            features.add(feature)
        }
        return FeatureCollection.fromFeatures(features)
    }

    fun buildVehiclesFeatureCollection(
        vehicles: List<AnimatedVehiclePosition>,
        selectedVehicleId: String? = null,
        iconIdResolver: (VehiclePosition, Boolean) -> String = { v, selected ->
            VehicleMarkerKey.from(v, selected).iconId
        },
    ): FeatureCollection {
        val features = ArrayList<Feature>(vehicles.size)
        for (animated in vehicles) {
            if (!isValidCoordinate(animated.lat, animated.lon)) continue
            val v = animated.vehicle
            val isSelected = selectedVehicleId != null && v.vehicleId == selectedVehicleId
            val feature = Feature.fromGeometry(Point.fromLngLat(animated.lon, animated.lat))
            feature.addStringProperty(PROP_VEHICLE_ID, v.vehicleId)
            v.tripId?.let { feature.addStringProperty(PROP_TRIP_ID, it) }
            feature.addStringProperty(PROP_ROUTE_SHORT_NAME, v.routeShortName)
            feature.addStringProperty(PROP_ROUTE_TYPE, v.routeType.name)
            v.headsign?.let { feature.addStringProperty(PROP_HEADSIGN, it) }
            feature.addStringProperty(PROP_SOURCE, v.source.name)
            v.delaySeconds?.let { feature.addNumberProperty(PROP_DELAY_SECONDS, it) }
            feature.addNumberProperty(PROP_BEARING, animated.bearing ?: 0f)
            feature.addBooleanProperty(PROP_HAS_BEARING, animated.bearing != null)
            feature.addStringProperty(PROP_ICON_ID, iconIdResolver(v, isSelected))
            feature.addStringProperty(PROP_DELAY_BADGE_ICON_ID, DelayBadgeKey.iconIdFor(v).orEmpty())
            feature.addStringProperty(
                PROP_ARROW_ICON_ID,
                if (v.source == dev.spojka.transit.core.model.VehiclePositionSource.LIVE_GPS) {
                    ARROW_ICON_LIVE
                } else {
                    ARROW_ICON_ESTIMATED
                },
            )
            feature.addBooleanProperty(PROP_IS_SELECTED, isSelected)
            val sortKey = when {
                isSelected -> 2.0
                v.source == dev.spojka.transit.core.model.VehiclePositionSource.LIVE_GPS -> 1.0
                else -> 0.0
            }
            feature.addNumberProperty(PROP_SORT_KEY, sortKey)
            features.add(feature)
        }
        return FeatureCollection.fromFeatures(features)
    }

    fun buildPolylineFeatureCollection(points: List<GeoPoint>): FeatureCollection {
        val validPoints = points.filter { isValidCoordinate(it.lat, it.lon) }
        if (validPoints.size < 2) {
            return FeatureCollection.fromFeatures(emptyList())
        }
        val lngLats = validPoints.map { Point.fromLngLat(it.lon, it.lat) }
        val feature = Feature.fromGeometry(LineString.fromLngLats(lngLats))
        return FeatureCollection.fromFeature(feature)
    }

    fun buildRouteStopsFeatureCollection(stops: List<VehicleStopEta>): FeatureCollection {
        if (stops.isEmpty()) return FeatureCollection.fromFeatures(emptyList())
        val lastIdx = stops.lastIndex
        val features = ArrayList<Feature>(stops.size)
        stops.forEachIndexed { idx, stop ->
            if (!isValidCoordinate(stop.lat, stop.lon)) return@forEachIndexed
            val state = when {
                stop.isNextStop -> "next"
                idx == lastIdx -> "terminus"
                stop.isPassed -> "passed"
                else -> "upcoming"
            }
            val feature = Feature.fromGeometry(Point.fromLngLat(stop.lon, stop.lat))
            feature.addStringProperty(PROP_STOP_ID, stop.stopId)
            feature.addStringProperty(PROP_STOP_NAME, stop.stopName)
            feature.addStringProperty(PROP_ROUTE_STOP_STATE, state)
            features.add(feature)
        }
        return FeatureCollection.fromFeatures(features)
    }

    fun buildBikeshareFeatureCollection(
        stations: List<BikeshareStation>,
    ): FeatureCollection {
        val features = ArrayList<Feature>(stations.size)
        for (station in stations) {
            if (!isValidCoordinate(station.lat, station.lon)) continue
            val feature = Feature.fromGeometry(Point.fromLngLat(station.lon, station.lat))
            feature.addStringProperty(PROP_BIKESHARE_STATION_ID, station.stationId)
            feature.addStringProperty(PROP_BIKESHARE_NAME, station.name)
            feature.addStringProperty(PROP_BIKESHARE_PROVIDER, station.providerName)
            feature.addNumberProperty(PROP_BIKESHARE_BIKES_AVAILABLE, station.bikesAvailable)
            feature.addStringProperty(PROP_BIKESHARE_LABEL, station.bikesAvailable.toString())
            station.docksAvailable?.let { docks ->
                feature.addNumberProperty(PROP_BIKESHARE_DOCKS_AVAILABLE, docks)
            }
            feature.addBooleanProperty(PROP_BIKESHARE_IS_FREE_FLOATING, station.isFreeFloating)
            features.add(feature)
        }
        return FeatureCollection.fromFeatures(features)
    }
}
