package dev.spojka.transit.feature.map

import android.graphics.Color as AndroidColor
import dev.spojka.transit.core.model.VehiclePositionSource
import org.maplibre.android.maps.Style
import org.maplibre.android.style.expressions.Expression
import org.maplibre.android.style.layers.CircleLayer
import org.maplibre.android.style.layers.LineLayer
import org.maplibre.android.style.layers.Property
import org.maplibre.android.style.layers.PropertyFactory
import org.maplibre.android.style.layers.SymbolLayer
import org.maplibre.android.style.sources.GeoJsonOptions
import org.maplibre.android.style.sources.GeoJsonSource

internal object MapLayerIds {
    const val ROUTE_PASSED_SOURCE = "spoj-route-passed-source"
    const val ROUTE_PASSED_CASING_LAYER = "spoj-route-passed-casing"
    const val ROUTE_PASSED_LAYER = "spoj-route-passed-layer"

    const val ROUTE_POLYLINE_SOURCE = "spoj-route-polyline-source"
    const val ROUTE_POLYLINE_SHADOW_LAYER = "spoj-route-polyline-shadow"
    const val ROUTE_POLYLINE_CASING_LAYER = "spoj-route-polyline-casing"
    const val ROUTE_POLYLINE_LAYER = "spoj-route-polyline-layer"
    const val ROUTE_CHEVRON_LAYER = "spoj-route-chevron-layer"

    const val ROUTE_STOPS_SOURCE = "spoj-route-stops-source"
    const val ROUTE_STOPS_CIRCLE_LAYER = "spoj-route-stops-circle-layer"

    const val STOPS_SOURCE = "spoj-stops-source"
    const val STOPS_CLUSTER_CIRCLE_LAYER = "spoj-stops-cluster-circle"
    const val STOPS_CLUSTER_COUNT_LAYER = "spoj-stops-cluster-count"
    const val STOPS_UNCLUSTERED_CIRCLE_LAYER = "spoj-stops-unclustered-circle"
    const val STOPS_UNCLUSTERED_LABEL_LAYER = "spoj-stops-unclustered-label"

    const val SELECTED_STOP_SOURCE = "spoj-selected-stop-source"
    const val SELECTED_STOP_HALO_LAYER = "spoj-selected-stop-halo"
    const val SELECTED_STOP_DOT_LAYER = "spoj-selected-stop-dot"

    const val BIKESHARE_SOURCE = "spoj-bikeshare-source"
    const val BIKESHARE_CIRCLE_LAYER = "spoj-bikeshare-circle-layer"
    const val BIKESHARE_COUNT_LAYER = "spoj-bikeshare-count-layer"

    const val VEHICLES_SOURCE = "spoj-vehicles-source"
    const val VEHICLES_CLUSTER_CIRCLE_LAYER = "spoj-vehicles-cluster-circle"
    const val VEHICLES_CLUSTER_COUNT_LAYER = "spoj-vehicles-cluster-count"
    const val VEHICLES_BEARING_LAYER = "spoj-vehicles-bearing-layer"
    const val VEHICLES_BADGE_LAYER = "spoj-vehicles-badge-layer"
    const val VEHICLES_DELAY_BADGE_LAYER = "spoj-vehicles-delay-badge-layer"

    const val USER_LOCATION_SOURCE = "spoj-user-location-source"
    const val USER_LOCATION_HALO_LAYER = "spoj-user-location-halo"
    const val USER_LOCATION_DOT_LAYER = "spoj-user-location-dot"
}

internal fun installTransitLayers(
    style: Style,
    markerRenderer: VehicleMarkerRenderer,
    isDarkTheme: Boolean,
) {
    // Register directional bearing arrows & route chevron once per style load
    style.addImage(
        MapGeoJsonBuilder.ARROW_ICON_LIVE,
        markerRenderer.getOrRenderBearingArrow(VehiclePositionSource.LIVE_GPS),
    )
    style.addImage(
        MapGeoJsonBuilder.ARROW_ICON_ESTIMATED,
        markerRenderer.getOrRenderBearingArrow(VehiclePositionSource.SCHEDULE_ESTIMATED),
    )
    style.addImage(
        MapGeoJsonBuilder.ROUTE_CHEVRON_ICON,
        markerRenderer.getOrRenderRouteChevron(),
    )

    // 1a. Passed portion of the active route (subtle dashed trail behind the vehicle)
    style.addSource(GeoJsonSource(MapLayerIds.ROUTE_PASSED_SOURCE))
    style.addLayer(
        LineLayer(MapLayerIds.ROUTE_PASSED_CASING_LAYER, MapLayerIds.ROUTE_PASSED_SOURCE).withProperties(
            PropertyFactory.lineColor(if (isDarkTheme) AndroidColor.parseColor("#0B1120") else AndroidColor.WHITE),
            PropertyFactory.lineWidth(6.5f),
            PropertyFactory.lineOpacity(0.65f),
            PropertyFactory.lineCap(Property.LINE_CAP_ROUND),
            PropertyFactory.lineJoin(Property.LINE_JOIN_ROUND),
        )
    )
    style.addLayer(
        LineLayer(MapLayerIds.ROUTE_PASSED_LAYER, MapLayerIds.ROUTE_PASSED_SOURCE).withProperties(
            PropertyFactory.lineColor(if (isDarkTheme) AndroidColor.parseColor("#94A3B8") else AndroidColor.parseColor("#64748B")),
            PropertyFactory.lineWidth(4.0f),
            PropertyFactory.lineOpacity(0.65f),
            PropertyFactory.lineDasharray(arrayOf(2.0f, 1.8f)),
            PropertyFactory.lineCap(Property.LINE_CAP_ROUND),
            PropertyFactory.lineJoin(Property.LINE_JOIN_ROUND),
        )
    )

    // 1b. Upcoming active route ahead of vehicle (shadow + crisp white casing + vivid mode core + chevrons)
    style.addSource(GeoJsonSource(MapLayerIds.ROUTE_POLYLINE_SOURCE))
    style.addLayer(
        LineLayer(MapLayerIds.ROUTE_POLYLINE_SHADOW_LAYER, MapLayerIds.ROUTE_POLYLINE_SOURCE).withProperties(
            PropertyFactory.lineColor(AndroidColor.parseColor("#0F172A")),
            PropertyFactory.lineWidth(13.0f),
            PropertyFactory.lineOpacity(0.24f),
            PropertyFactory.lineCap(Property.LINE_CAP_ROUND),
            PropertyFactory.lineJoin(Property.LINE_JOIN_ROUND),
        )
    )
    style.addLayer(
        LineLayer(MapLayerIds.ROUTE_POLYLINE_CASING_LAYER, MapLayerIds.ROUTE_POLYLINE_SOURCE).withProperties(
            PropertyFactory.lineColor(if (isDarkTheme) AndroidColor.parseColor("#0B1120") else AndroidColor.WHITE),
            PropertyFactory.lineWidth(10.0f),
            PropertyFactory.lineOpacity(0.98f),
            PropertyFactory.lineCap(Property.LINE_CAP_ROUND),
            PropertyFactory.lineJoin(Property.LINE_JOIN_ROUND),
        )
    )
    style.addLayer(
        LineLayer(MapLayerIds.ROUTE_POLYLINE_LAYER, MapLayerIds.ROUTE_POLYLINE_SOURCE).withProperties(
            PropertyFactory.lineColor(AndroidColor.parseColor("#1D4ED8")),
            PropertyFactory.lineWidth(6.2f),
            PropertyFactory.lineOpacity(1.0f),
            PropertyFactory.lineCap(Property.LINE_CAP_ROUND),
            PropertyFactory.lineJoin(Property.LINE_JOIN_ROUND),
        )
    )
    style.addLayer(
        SymbolLayer(MapLayerIds.ROUTE_CHEVRON_LAYER, MapLayerIds.ROUTE_POLYLINE_SOURCE).withProperties(
            PropertyFactory.symbolPlacement(Property.SYMBOL_PLACEMENT_LINE),
            PropertyFactory.symbolSpacing(68f),
            PropertyFactory.iconImage(MapGeoJsonBuilder.ROUTE_CHEVRON_ICON),
            PropertyFactory.iconRotationAlignment(Property.ICON_ROTATION_ALIGNMENT_MAP),
            PropertyFactory.iconAllowOverlap(true),
            PropertyFactory.iconIgnorePlacement(true),
            PropertyFactory.iconKeepUpright(false),
        )
    )

    // 1c. Highlighted stop rings directly along the selected vehicle's route
    style.addSource(GeoJsonSource(MapLayerIds.ROUTE_STOPS_SOURCE))
    style.addLayer(
        CircleLayer(MapLayerIds.ROUTE_STOPS_CIRCLE_LAYER, MapLayerIds.ROUTE_STOPS_SOURCE).withProperties(
            PropertyFactory.circleColor(if (isDarkTheme) AndroidColor.parseColor("#0B1120") else AndroidColor.WHITE),
            PropertyFactory.circleRadius(
                Expression.match(
                    Expression.get(MapGeoJsonBuilder.PROP_ROUTE_STOP_STATE),
                    Expression.literal(5.2f),
                    Expression.stop("passed", Expression.literal(3.8f)),
                    Expression.stop("upcoming", Expression.literal(5.2f)),
                    Expression.stop("next", Expression.literal(7.2f)),
                    Expression.stop("terminus", Expression.literal(6.8f)),
                )
            ),
            PropertyFactory.circleStrokeWidth(
                Expression.match(
                    Expression.get(MapGeoJsonBuilder.PROP_ROUTE_STOP_STATE),
                    Expression.literal(2.6f),
                    Expression.stop("passed", Expression.literal(1.8f)),
                    Expression.stop("upcoming", Expression.literal(2.6f)),
                    Expression.stop("next", Expression.literal(3.4f)),
                    Expression.stop("terminus", Expression.literal(3.2f)),
                )
            ),
            PropertyFactory.circleStrokeColor(AndroidColor.parseColor(if (isDarkTheme) "#60A5FA" else "#1D4ED8")),
            PropertyFactory.circleOpacity(
                Expression.match(
                    Expression.get(MapGeoJsonBuilder.PROP_ROUTE_STOP_STATE),
                    Expression.literal(1.0f),
                    Expression.stop("passed", Expression.literal(0.68f)),
                    Expression.stop("upcoming", Expression.literal(1.0f)),
                    Expression.stop("next", Expression.literal(1.0f)),
                    Expression.stop("terminus", Expression.literal(1.0f)),
                )
            ),
        )
    )

    // 2. Dynamic Clustered Stops source & layers
    val clusterOptions = GeoJsonOptions()
        .withCluster(true)
        .withClusterRadius(42)
        .withClusterMaxZoom(12)
    style.addSource(GeoJsonSource(MapLayerIds.STOPS_SOURCE, clusterOptions))

    val clusterColor = if (isDarkTheme) "#60A5FA" else "#1D4ED8"
    val clusterLargeColor = if (isDarkTheme) "#0369A1" else "#075985"

    style.addLayer(
        CircleLayer(MapLayerIds.STOPS_CLUSTER_CIRCLE_LAYER, MapLayerIds.STOPS_SOURCE)
            .withFilter(Expression.has("point_count"))
            .withProperties(
                PropertyFactory.circleColor(
                    Expression.step(
                        Expression.get("point_count"),
                        Expression.literal(clusterColor),
                        Expression.stop(25, Expression.literal(clusterLargeColor)),
                    )
                ),
                PropertyFactory.circleRadius(
                    Expression.step(
                        Expression.get("point_count"),
                        Expression.literal(15f),
                        Expression.stop(10, Expression.literal(18f)),
                        Expression.stop(40, Expression.literal(22f)),
                    )
                ),
                PropertyFactory.circleStrokeWidth(2.2f),
                PropertyFactory.circleStrokeColor(if (isDarkTheme) "#0B1120" else "#FFFFFF"),
                PropertyFactory.circleOpacity(0.92f),
            )
    )

    style.addLayer(
        SymbolLayer(MapLayerIds.STOPS_CLUSTER_COUNT_LAYER, MapLayerIds.STOPS_SOURCE)
            .withFilter(Expression.has("point_count"))
            .withProperties(
                PropertyFactory.textField(Expression.toString(Expression.get("point_count"))),
                PropertyFactory.textFont(arrayOf("Noto Sans Bold")),
                PropertyFactory.textSize(12f),
                PropertyFactory.textColor(AndroidColor.WHITE),
                PropertyFactory.textAllowOverlap(true),
                PropertyFactory.textIgnorePlacement(true),
            )
    )

    // Unclustered individual stop/platform circles (crisp & clearly tappable from zoom 13+)
    style.addLayer(
        CircleLayer(MapLayerIds.STOPS_UNCLUSTERED_CIRCLE_LAYER, MapLayerIds.STOPS_SOURCE)
            .withFilter(Expression.not(Expression.has("point_count")))
            .withProperties(
                PropertyFactory.circleRadius(
                    Expression.switchCase(
                        Expression.eq(Expression.get(MapGeoJsonBuilder.PROP_IS_FAVORITE), Expression.literal(true)),
                        Expression.literal(9.0f),
                        Expression.literal(7.0f),
                    )
                ),
                PropertyFactory.circleColor(
                    Expression.switchCase(
                        Expression.eq(Expression.get(MapGeoJsonBuilder.PROP_IS_FAVORITE), Expression.literal(true)),
                        Expression.literal("#F59E0B"),
                        Expression.literal(if (isDarkTheme) "#60A5FA" else "#1D4ED8"),
                    )
                ),
                PropertyFactory.circleStrokeWidth(2.4f),
                PropertyFactory.circleStrokeColor(if (isDarkTheme) "#0B1120" else "#FFFFFF"),
            )
    )

    // Stop name + platform code labels using OpenFreeMap Liberty's Noto Sans font stack
    val stopLabelLayer = SymbolLayer(MapLayerIds.STOPS_UNCLUSTERED_LABEL_LAYER, MapLayerIds.STOPS_SOURCE)
        .withFilter(Expression.not(Expression.has("point_count")))
        .withProperties(
            PropertyFactory.textField(Expression.get(MapGeoJsonBuilder.PROP_DISPLAY_LABEL)),
            PropertyFactory.textFont(arrayOf("Noto Sans Regular")),
            PropertyFactory.textSize(11.5f),
            PropertyFactory.textOffset(arrayOf(0f, 1.35f)),
            PropertyFactory.textAnchor(Property.TEXT_ANCHOR_TOP),
            PropertyFactory.textColor(if (isDarkTheme) "#E2E8F0" else "#0F172A"),
            PropertyFactory.textHaloColor(if (isDarkTheme) "#0B1120" else "#FFFFFF"),
            PropertyFactory.textHaloWidth(1.6f),
        )
    stopLabelLayer.minZoom = 14.0f
    style.addLayer(stopLabelLayer)

    // Selected stop highlight ring so the active stop stands out immediately on the map
    style.addSource(GeoJsonSource(MapLayerIds.SELECTED_STOP_SOURCE))
    style.addLayer(
        CircleLayer(MapLayerIds.SELECTED_STOP_HALO_LAYER, MapLayerIds.SELECTED_STOP_SOURCE).withProperties(
            PropertyFactory.circleRadius(18f),
            PropertyFactory.circleColor(if (isDarkTheme) "#60A5FA" else "#1D4ED8"),
            PropertyFactory.circleOpacity(0.24f),
        )
    )
    style.addLayer(
        CircleLayer(MapLayerIds.SELECTED_STOP_DOT_LAYER, MapLayerIds.SELECTED_STOP_SOURCE).withProperties(
            PropertyFactory.circleRadius(10f),
            PropertyFactory.circleColor(if (isDarkTheme) "#60A5FA" else "#1D4ED8"),
            PropertyFactory.circleStrokeWidth(3.0f),
            PropertyFactory.circleStrokeColor(if (isDarkTheme) "#0B1120" else "#FFFFFF"),
        )
    )

    // 3. User location indicator (prominent blue GPS dot with crisp white stroke and soft halo)
    style.addSource(GeoJsonSource(MapLayerIds.USER_LOCATION_SOURCE))
    style.addLayer(
        CircleLayer(MapLayerIds.USER_LOCATION_HALO_LAYER, MapLayerIds.USER_LOCATION_SOURCE).withProperties(
            PropertyFactory.circleRadius(22f),
            PropertyFactory.circleColor("#1A73E8"),
            PropertyFactory.circleOpacity(0.24f),
        )
    )
    style.addLayer(
        CircleLayer(MapLayerIds.USER_LOCATION_DOT_LAYER, MapLayerIds.USER_LOCATION_SOURCE).withProperties(
            PropertyFactory.circleRadius(8.5f),
            PropertyFactory.circleColor("#1A73E8"),
            PropertyFactory.circleStrokeWidth(3.0f),
            PropertyFactory.circleStrokeColor("#FFFFFF"),
        )
    )

    // 3b. Live GBFS Bikeshare stations (teal circles with white stroke + bold bike count)
    style.addSource(GeoJsonSource(MapLayerIds.BIKESHARE_SOURCE))
    style.addLayer(
        CircleLayer(MapLayerIds.BIKESHARE_CIRCLE_LAYER, MapLayerIds.BIKESHARE_SOURCE).withProperties(
            PropertyFactory.circleRadius(13f),
            PropertyFactory.circleColor("#00897B"),
            PropertyFactory.circleStrokeWidth(2.4f),
            PropertyFactory.circleStrokeColor("#FFFFFF"),
            PropertyFactory.circleOpacity(0.95f),
            PropertyFactory.visibility(Property.NONE),
        )
    )
    style.addLayer(
        SymbolLayer(MapLayerIds.BIKESHARE_COUNT_LAYER, MapLayerIds.BIKESHARE_SOURCE).withProperties(
            PropertyFactory.textField(Expression.get(MapGeoJsonBuilder.PROP_BIKESHARE_LABEL)),
            PropertyFactory.textFont(arrayOf("Noto Sans Bold")),
            PropertyFactory.textSize(11.5f),
            PropertyFactory.textColor(AndroidColor.WHITE),
            PropertyFactory.textAllowOverlap(true),
            PropertyFactory.textIgnorePlacement(true),
            PropertyFactory.visibility(Property.NONE),
        )
    )

    // 4. Live & Estimated Vehicles (zoom-based clustering at <= 13 so the base map stays readable,
    // expanding into compact directional pills at street-level zoom >= 14)
    val vehicleSourceOptions = GeoJsonOptions()
        .withBuffer(128)
        .withTolerance(0f)
        .withMaxZoom(16)
        .withCluster(true)
        .withClusterRadius(48)
        .withClusterMaxZoom(13)
    style.addSource(GeoJsonSource(MapLayerIds.VEHICLES_SOURCE, vehicleSourceOptions))

    // 4a. Vehicle clusters at wide zoom levels (keeps roads, neighborhoods & labels clearly visible)
    style.addLayer(
        CircleLayer(MapLayerIds.VEHICLES_CLUSTER_CIRCLE_LAYER, MapLayerIds.VEHICLES_SOURCE)
            .withFilter(Expression.has("point_count"))
            .withProperties(
                PropertyFactory.circleColor(
                    Expression.step(
                        Expression.get("point_count"),
                        Expression.literal("#1E293B"),
                        Expression.stop(10, Expression.literal("#0F4C81")),
                        Expression.stop(30, Expression.literal("#0F766E")),
                    )
                ),
                PropertyFactory.circleRadius(
                    Expression.step(
                        Expression.get("point_count"),
                        Expression.literal(13.5f),
                        Expression.stop(10, Expression.literal(16.5f)),
                        Expression.stop(30, Expression.literal(19.5f)),
                    )
                ),
                PropertyFactory.circleStrokeWidth(2.2f),
                PropertyFactory.circleStrokeColor(AndroidColor.WHITE),
                PropertyFactory.circleOpacity(0.93f),
            )
    )
    style.addLayer(
        SymbolLayer(MapLayerIds.VEHICLES_CLUSTER_COUNT_LAYER, MapLayerIds.VEHICLES_SOURCE)
            .withFilter(Expression.has("point_count"))
            .withProperties(
                PropertyFactory.textField(Expression.toString(Expression.get("point_count"))),
                PropertyFactory.textFont(arrayOf("Noto Sans Bold")),
                PropertyFactory.textSize(11.5f),
                PropertyFactory.textColor(AndroidColor.WHITE),
                PropertyFactory.textAllowOverlap(true),
                PropertyFactory.textIgnorePlacement(true),
            )
    )

    // 4b. Unclustered individual vehicle bearing arrow + compact pill badge
    val vehicleIconScale = Expression.interpolate(
        Expression.linear(),
        Expression.zoom(),
        Expression.stop(11.0, 0.84f),
        Expression.stop(14.5, 1.0f),
    )
    style.addLayer(
        SymbolLayer(MapLayerIds.VEHICLES_BEARING_LAYER, MapLayerIds.VEHICLES_SOURCE)
            .withFilter(
                Expression.all(
                    Expression.not(Expression.has("point_count")),
                    Expression.eq(Expression.get(MapGeoJsonBuilder.PROP_HAS_BEARING), Expression.literal(true)),
                )
            )
            .withProperties(
                PropertyFactory.iconImage(Expression.get(MapGeoJsonBuilder.PROP_ARROW_ICON_ID)),
                PropertyFactory.iconSize(vehicleIconScale),
                PropertyFactory.iconRotate(Expression.get(MapGeoJsonBuilder.PROP_BEARING)),
                PropertyFactory.iconRotationAlignment(Property.ICON_ROTATION_ALIGNMENT_MAP),
                PropertyFactory.iconAllowOverlap(true),
                PropertyFactory.iconIgnorePlacement(true),
                PropertyFactory.symbolSortKey(Expression.get(MapGeoJsonBuilder.PROP_SORT_KEY)),
                PropertyFactory.symbolZOrder(Property.SYMBOL_Z_ORDER_AUTO),
            )
    )
    style.addLayer(
        SymbolLayer(MapLayerIds.VEHICLES_BADGE_LAYER, MapLayerIds.VEHICLES_SOURCE)
            .withFilter(Expression.not(Expression.has("point_count")))
            .withProperties(
                PropertyFactory.iconImage(Expression.get(MapGeoJsonBuilder.PROP_ICON_ID)),
                PropertyFactory.iconSize(vehicleIconScale),
                PropertyFactory.iconPitchAlignment(Property.ICON_PITCH_ALIGNMENT_VIEWPORT),
                PropertyFactory.iconAllowOverlap(true),
                PropertyFactory.iconIgnorePlacement(true),
                PropertyFactory.symbolSortKey(Expression.get(MapGeoJsonBuilder.PROP_SORT_KEY)),
                PropertyFactory.symbolZOrder(Property.SYMBOL_Z_ORDER_AUTO),
            )
    )
    // Zoom-revealed compact delay pill (+2 red / -1 blue) at top-right of delayed/early live buses
    val delayBadgeLayer = SymbolLayer(MapLayerIds.VEHICLES_DELAY_BADGE_LAYER, MapLayerIds.VEHICLES_SOURCE)
        .withFilter(
            Expression.all(
                Expression.not(Expression.has("point_count")),
                Expression.neq(
                    Expression.get(MapGeoJsonBuilder.PROP_DELAY_BADGE_ICON_ID),
                    Expression.literal(""),
                ),
            )
        )
        .withProperties(
            PropertyFactory.iconImage(Expression.get(MapGeoJsonBuilder.PROP_DELAY_BADGE_ICON_ID)),
            PropertyFactory.iconOffset(arrayOf(15f, -11f)),
            PropertyFactory.iconPitchAlignment(Property.ICON_PITCH_ALIGNMENT_VIEWPORT),
            PropertyFactory.iconAllowOverlap(true),
            PropertyFactory.iconIgnorePlacement(true),
            PropertyFactory.symbolSortKey(Expression.get(MapGeoJsonBuilder.PROP_SORT_KEY)),
            PropertyFactory.symbolZOrder(Property.SYMBOL_Z_ORDER_AUTO),
        )
    delayBadgeLayer.minZoom = 14.5f
    style.addLayer(delayBadgeLayer)
}
