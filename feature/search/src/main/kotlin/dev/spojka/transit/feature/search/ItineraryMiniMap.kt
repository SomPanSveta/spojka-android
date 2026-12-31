package dev.spojka.transit.feature.search

import android.content.ComponentCallbacks
import android.content.res.Configuration
import android.graphics.Color as AndroidColor
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Map
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import dev.spojka.transit.core.routing.GeoPoint
import dev.spojka.transit.core.routing.Itinerary
import dev.spojka.transit.core.routing.ItineraryLeg
import dev.spojka.transit.core.ui.theme.TransportModeStyles
import org.maplibre.android.MapLibre
import org.maplibre.android.camera.CameraUpdateFactory
import org.maplibre.android.geometry.LatLng
import org.maplibre.android.geometry.LatLngBounds
import org.maplibre.android.maps.MapLibreMap
import org.maplibre.android.maps.MapView
import org.maplibre.android.maps.Style
import org.maplibre.android.style.expressions.Expression
import org.maplibre.android.style.layers.CircleLayer
import org.maplibre.android.style.layers.LineLayer
import org.maplibre.android.style.layers.Property
import org.maplibre.android.style.layers.PropertyFactory
import org.maplibre.android.style.sources.GeoJsonSource
import org.maplibre.geojson.Feature
import org.maplibre.geojson.FeatureCollection
import org.maplibre.geojson.LineString
import org.maplibre.geojson.Point
import kotlin.math.abs

private object MiniMapStyles {
    const val LIGHT_STYLE_URL = "https://tiles.openfreemap.org/styles/liberty"

    fun styleUrlForTheme(@Suppress("UNUSED_PARAMETER") isDarkTheme: Boolean): String =
        LIGHT_STYLE_URL
}

private object MiniMapLayerIds {
    const val TRANSIT_SOURCE = "spoj-mini-transit-source"
    const val TRANSIT_CASING_LAYER = "spoj-mini-transit-casing"
    const val TRANSIT_LINE_LAYER = "spoj-mini-transit-line"

    const val WALK_SOURCE = "spoj-mini-walk-source"
    const val WALK_LINE_LAYER = "spoj-mini-walk-line"

    const val MARKERS_SOURCE = "spoj-mini-markers-source"
    const val MARKERS_CIRCLE_LAYER = "spoj-mini-markers-circle"

    const val PROP_COLOR = "color"
    const val PROP_KIND = "kind"
}

enum class ItineraryStopMarkerKind {
    BOARDING,
    TRANSFER,
    ALIGHTING,
}

data class ItineraryTransitSegment(
    val coordinates: List<GeoPoint>,
    val colorHex: String,
)

data class ItineraryWalkSegment(
    val coordinates: List<GeoPoint>,
)

data class ItineraryStopMarker(
    val point: GeoPoint,
    val kind: ItineraryStopMarkerKind,
    val label: String,
)

data class ItineraryMiniMapGeometry(
    val transitSegments: List<ItineraryTransitSegment>,
    val walkSegments: List<ItineraryWalkSegment>,
    val markers: List<ItineraryStopMarker>,
    val allCoordinates: List<GeoPoint>,
) {
    val hasRenderableGeometry: Boolean
        get() = allCoordinates.isNotEmpty()
}

/**
 * Pure-Kotlin geometry extractor turning an [Itinerary] into colored transit segments,
 * dashed walk segments, and boarding/transfer/alighting markers for [ItineraryMiniMap].
 */
object ItineraryMiniMapBuilder {

    fun isValidCoordinate(lat: Double, lon: Double): Boolean =
        lat in -90.0..90.0 &&
            lon in -180.0..180.0 &&
            (abs(lat) > 0.01 || abs(lon) > 0.01)

    fun build(itinerary: Itinerary): ItineraryMiniMapGeometry {
        val transitSegments = mutableListOf<ItineraryTransitSegment>()
        val walkSegments = mutableListOf<ItineraryWalkSegment>()
        val markers = mutableListOf<ItineraryStopMarker>()
        val allCoordinates = mutableListOf<GeoPoint>()

        fun recordCoords(points: List<GeoPoint>) {
            for (pt in points) {
                if (isValidCoordinate(pt.lat, pt.lon)) {
                    allCoordinates.add(pt)
                }
            }
        }

        val transitLegs = itinerary.transitLegs

        for (leg in itinerary.legs) {
            when (leg) {
                is ItineraryLeg.TransitLeg -> {
                    val pts = extractTransitLegPoints(leg)
                    if (pts.size >= 2) {
                        val style = TransportModeStyles.resolve(
                            routeType = leg.routeType,
                            routeShortName = leg.routeShortName,
                            routeColorHex = leg.routeColor,
                            routeTextColorHex = leg.routeTextColor,
                        )
                        val colorHex = String.format("#%06X", 0xFFFFFF and style.badgeColor.toArgb())
                        transitSegments.add(ItineraryTransitSegment(pts, colorHex))
                        recordCoords(pts)
                    } else if (pts.size == 1) {
                        recordCoords(pts)
                    }
                }

                is ItineraryLeg.WalkLeg -> {
                    val pts = listOf(
                        GeoPoint(leg.fromLat, leg.fromLon),
                        GeoPoint(leg.toLat, leg.toLon),
                    ).filter { isValidCoordinate(it.lat, it.lon) }
                    if (pts.size == 2 && pts[0] != pts[1]) {
                        walkSegments.add(ItineraryWalkSegment(pts))
                    }
                    recordCoords(pts)
                }

                is ItineraryLeg.TransferLeg -> {
                    val pts = listOf(
                        GeoPoint(leg.fromLat, leg.fromLon),
                        GeoPoint(leg.toLat, leg.toLon),
                    ).filter { isValidCoordinate(it.lat, it.lon) }
                    if (pts.size == 2 && pts[0] != pts[1]) {
                        walkSegments.add(ItineraryWalkSegment(pts))
                    }
                    recordCoords(pts)
                }
            }
        }

        // Boarding, transfer, and alighting markers from transit legs
        if (transitLegs.isNotEmpty()) {
            val firstLeg = transitLegs.first()
            val firstPts = extractTransitLegPoints(firstLeg)
            firstPts.firstOrNull()?.let { pt ->
                markers.add(
                    ItineraryStopMarker(
                        point = pt,
                        kind = ItineraryStopMarkerKind.BOARDING,
                        label = firstLeg.fromStopName,
                    )
                )
            }

            for (i in 0 until transitLegs.lastIndex) {
                val transferLeg = transitLegs[i]
                val transferPt = extractTransitLegPoints(transferLeg).lastOrNull()
                if (transferPt != null) {
                    markers.add(
                        ItineraryStopMarker(
                            point = transferPt,
                            kind = ItineraryStopMarkerKind.TRANSFER,
                            label = transferLeg.toStopName,
                        )
                    )
                }
            }

            val lastLeg = transitLegs.last()
            val lastPts = extractTransitLegPoints(lastLeg)
            lastPts.lastOrNull()?.let { pt ->
                markers.add(
                    ItineraryStopMarker(
                        point = pt,
                        kind = ItineraryStopMarkerKind.ALIGHTING,
                        label = lastLeg.toStopName,
                    )
                )
            }
        }

        // Fallback if individual legs had no coordinates but top-level itinerary polyline does
        if (allCoordinates.isEmpty()) {
            val fallback = itinerary.polylineCoordinates.filter { isValidCoordinate(it.lat, it.lon) }
            if (fallback.size >= 2) {
                transitSegments.add(ItineraryTransitSegment(fallback, "#0B57D0"))
                markers.add(ItineraryStopMarker(fallback.first(), ItineraryStopMarkerKind.BOARDING, ""))
                markers.add(ItineraryStopMarker(fallback.last(), ItineraryStopMarkerKind.ALIGHTING, ""))
                recordCoords(fallback)
            } else if (fallback.size == 1) {
                markers.add(ItineraryStopMarker(fallback.first(), ItineraryStopMarkerKind.BOARDING, ""))
                recordCoords(fallback)
            }
        }

        return ItineraryMiniMapGeometry(
            transitSegments = transitSegments,
            walkSegments = walkSegments,
            markers = markers,
            allCoordinates = allCoordinates,
        )
    }

    private fun extractTransitLegPoints(leg: ItineraryLeg.TransitLeg): List<GeoPoint> {
        val poly = leg.polylineCoordinates.filter { isValidCoordinate(it.lat, it.lon) }
        if (poly.size >= 2) return poly

        val pts = mutableListOf<GeoPoint>()
        fun addIfValid(lat: Double, lon: Double) {
            if (!isValidCoordinate(lat, lon)) return
            val pt = GeoPoint(lat, lon)
            if (pts.lastOrNull() != pt) {
                pts.add(pt)
            }
        }
        addIfValid(leg.fromLat, leg.fromLon)
        for (mid in leg.intermediateStops) {
            addIfValid(mid.lat, mid.lon)
        }
        addIfValid(leg.toLat, leg.toLon)
        return pts
    }
}

/**
 * Lifecycle-aware interactive MapLibre mini-map preview for [ConnectionDetailScreen].
 * Renders OpenFreeMap Liberty/Dark vector tiles, colored transit legs, dashed walk legs,
 * boarding/transfer/alighting stop markers, and a crisp overlay CTA to open the full map.
 */
@Composable
fun ItineraryMiniMap(
    itinerary: Itinerary,
    onShowItineraryOnMap: () -> Unit,
    modifier: Modifier = Modifier,
    isDarkTheme: Boolean = isSystemInDarkTheme(),
) {
    val geometry = remember(itinerary) { ItineraryMiniMapBuilder.build(itinerary) }

    Card(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
        ),
    ) {
        if (!geometry.hasRenderableGeometry) {
            EmptyItineraryMiniMapFallback(onShowItineraryOnMap = onShowItineraryOnMap)
        } else {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(210.dp)
                    .clip(RoundedCornerShape(16.dp)),
            ) {
                MapLibreMiniMapHost(
                    geometry = geometry,
                    isDarkTheme = false,
                    modifier = Modifier.fillMaxSize(),
                )

                FilledTonalButton(
                    onClick = onShowItineraryOnMap,
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(10.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Map,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp),
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(
                        text = stringResource(R.string.detail_show_full_map),
                        style = MaterialTheme.typography.labelLarge,
                    )
                }
            }
        }
    }
}

@Composable
private fun EmptyItineraryMiniMapFallback(
    onShowItineraryOnMap: () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Surface(
            shape = RoundedCornerShape(12.dp),
            color = MaterialTheme.colorScheme.surface.copy(alpha = 0.6f),
            modifier = Modifier
                .fillMaxWidth()
                .height(84.dp),
        ) {
            Box(contentAlignment = Alignment.Center) {
                Text(
                    text = stringResource(R.string.detail_mini_map_title),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        OutlinedButton(
            onClick = onShowItineraryOnMap,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Icon(Icons.Rounded.Map, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(8.dp))
            Text(stringResource(R.string.detail_show_full_map))
        }
    }
}

@Composable
private fun MapLibreMiniMapHost(
    geometry: ItineraryMiniMapGeometry,
    isDarkTheme: Boolean,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val density = LocalDensity.current.density

    var mapLibreMap by remember { mutableStateOf<MapLibreMap?>(null) }
    var loadedStyle by remember { mutableStateOf<Style?>(null) }

    val mapView = remember(context) {
        MapLibre.getInstance(context.applicationContext)
        object : MapView(context) {
            // Inline preview inside a vertical LazyColumn: pass all touch events through so
            // scrolling over the mini-map scrolls the Detail screen instead of panning off-route.
            override fun dispatchTouchEvent(ev: android.view.MotionEvent?): Boolean = false
            override fun onTouchEvent(event: android.view.MotionEvent?): Boolean = false
        }.apply {
            isClickable = false
            isFocusable = false
            onCreate(null)
        }
    }

    DisposableEffect(lifecycleOwner, mapView) {
        val lifecycleObserver = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_START -> mapView.onStart()
                Lifecycle.Event.ON_RESUME -> mapView.onResume()
                Lifecycle.Event.ON_PAUSE -> mapView.onPause()
                Lifecycle.Event.ON_STOP -> mapView.onStop()
                else -> Unit
            }
        }
        val lowMemoryCallbacks = object : ComponentCallbacks {
            override fun onConfigurationChanged(newConfig: Configuration) = Unit
            override fun onLowMemory() {
                mapView.onLowMemory()
            }
        }

        lifecycleOwner.lifecycle.addObserver(lifecycleObserver)
        context.applicationContext.registerComponentCallbacks(lowMemoryCallbacks)

        onDispose {
            lifecycleOwner.lifecycle.removeObserver(lifecycleObserver)
            context.applicationContext.unregisterComponentCallbacks(lowMemoryCallbacks)
            loadedStyle = null
            mapLibreMap = null
            mapView.onPause()
            mapView.onStop()
            mapView.onDestroy()
        }
    }

    val styleUrl = MiniMapStyles.styleUrlForTheme(isDarkTheme)
    LaunchedEffect(mapLibreMap, styleUrl) {
        val map = mapLibreMap ?: return@LaunchedEffect
        loadedStyle = null
        map.setStyle(Style.Builder().fromUri(styleUrl)) { style ->
            installMiniMapLayers(style, isDarkTheme)
            loadedStyle = style
        }
    }

    LaunchedEffect(loadedStyle, mapLibreMap, geometry) {
        val style = loadedStyle ?: return@LaunchedEffect
        val map = mapLibreMap ?: return@LaunchedEffect

        updateMiniMapSources(style, geometry)
        fitCameraToGeometry(map, geometry, density)
    }

    AndroidView(
        factory = {
            mapView.getMapAsync { map ->
                map.uiSettings.apply {
                    isRotateGesturesEnabled = false
                    isTiltGesturesEnabled = false
                    isZoomGesturesEnabled = false
                    isScrollGesturesEnabled = false
                    isDoubleTapGesturesEnabled = false
                    isQuickZoomGesturesEnabled = false
                    isCompassEnabled = false
                    isAttributionEnabled = false
                    isLogoEnabled = false
                }
                mapLibreMap = map
            }
            mapView
        },
        modifier = modifier,
    )
}

private fun installMiniMapLayers(style: Style, isDarkTheme: Boolean) {
    // 1. Dashed walk legs
    style.addSource(GeoJsonSource(MiniMapLayerIds.WALK_SOURCE))
    style.addLayer(
        LineLayer(MiniMapLayerIds.WALK_LINE_LAYER, MiniMapLayerIds.WALK_SOURCE).withProperties(
            PropertyFactory.lineColor(if (isDarkTheme) "#94A3B8" else "#475569"),
            PropertyFactory.lineWidth(3.5f),
            PropertyFactory.lineDasharray(arrayOf(2.0f, 1.5f)),
            PropertyFactory.lineCap(Property.LINE_CAP_ROUND),
            PropertyFactory.lineJoin(Property.LINE_JOIN_ROUND),
            PropertyFactory.lineOpacity(0.9f),
        )
    )

    // 2. Colored transit legs with contrast casing
    style.addSource(GeoJsonSource(MiniMapLayerIds.TRANSIT_SOURCE))
    style.addLayer(
        LineLayer(MiniMapLayerIds.TRANSIT_CASING_LAYER, MiniMapLayerIds.TRANSIT_SOURCE).withProperties(
            PropertyFactory.lineColor(if (isDarkTheme) AndroidColor.parseColor("#111318") else AndroidColor.WHITE),
            PropertyFactory.lineWidth(8.0f),
            PropertyFactory.lineCap(Property.LINE_CAP_ROUND),
            PropertyFactory.lineJoin(Property.LINE_JOIN_ROUND),
            PropertyFactory.lineOpacity(0.9f),
        )
    )
    style.addLayer(
        LineLayer(MiniMapLayerIds.TRANSIT_LINE_LAYER, MiniMapLayerIds.TRANSIT_SOURCE).withProperties(
            PropertyFactory.lineColor(Expression.get(MiniMapLayerIds.PROP_COLOR)),
            PropertyFactory.lineWidth(4.8f),
            PropertyFactory.lineCap(Property.LINE_CAP_ROUND),
            PropertyFactory.lineJoin(Property.LINE_JOIN_ROUND),
            PropertyFactory.lineOpacity(0.98f),
        )
    )

    // 3. Boarding / Transfer / Alighting stop markers
    style.addSource(GeoJsonSource(MiniMapLayerIds.MARKERS_SOURCE))
    style.addLayer(
        CircleLayer(MiniMapLayerIds.MARKERS_CIRCLE_LAYER, MiniMapLayerIds.MARKERS_SOURCE).withProperties(
            PropertyFactory.circleRadius(
                Expression.switchCase(
                    Expression.eq(
                        Expression.get(MiniMapLayerIds.PROP_KIND),
                        Expression.literal(ItineraryStopMarkerKind.TRANSFER.name),
                    ),
                    Expression.literal(6.0f),
                    Expression.literal(7.5f),
                )
            ),
            PropertyFactory.circleColor(
                Expression.switchCase(
                    Expression.eq(
                        Expression.get(MiniMapLayerIds.PROP_KIND),
                        Expression.literal(ItineraryStopMarkerKind.BOARDING.name),
                    ),
                    Expression.literal("#16A34A"),
                    Expression.eq(
                        Expression.get(MiniMapLayerIds.PROP_KIND),
                        Expression.literal(ItineraryStopMarkerKind.TRANSFER.name),
                    ),
                    Expression.literal("#F59E0B"),
                    Expression.literal("#DC2626"),
                )
            ),
            PropertyFactory.circleStrokeWidth(2.4f),
            PropertyFactory.circleStrokeColor(if (isDarkTheme) "#111318" else "#FFFFFF"),
        )
    )
}

private fun updateMiniMapSources(style: Style, geometry: ItineraryMiniMapGeometry) {
    val transitFeatures = geometry.transitSegments.map { seg ->
        val points = seg.coordinates.map { Point.fromLngLat(it.lon, it.lat) }
        Feature.fromGeometry(LineString.fromLngLats(points)).apply {
            addStringProperty(MiniMapLayerIds.PROP_COLOR, seg.colorHex)
        }
    }
    style.getSourceAs<GeoJsonSource>(MiniMapLayerIds.TRANSIT_SOURCE)
        ?.setGeoJson(FeatureCollection.fromFeatures(transitFeatures))

    val walkFeatures = geometry.walkSegments.map { seg ->
        val points = seg.coordinates.map { Point.fromLngLat(it.lon, it.lat) }
        Feature.fromGeometry(LineString.fromLngLats(points))
    }
    style.getSourceAs<GeoJsonSource>(MiniMapLayerIds.WALK_SOURCE)
        ?.setGeoJson(FeatureCollection.fromFeatures(walkFeatures))

    val markerFeatures = geometry.markers.map { marker ->
        Feature.fromGeometry(Point.fromLngLat(marker.point.lon, marker.point.lat)).apply {
            addStringProperty(MiniMapLayerIds.PROP_KIND, marker.kind.name)
        }
    }
    style.getSourceAs<GeoJsonSource>(MiniMapLayerIds.MARKERS_SOURCE)
        ?.setGeoJson(FeatureCollection.fromFeatures(markerFeatures))
}

private fun fitCameraToGeometry(
    map: MapLibreMap,
    geometry: ItineraryMiniMapGeometry,
    density: Float,
) {
    val coords = geometry.allCoordinates
    if (coords.isEmpty()) return

    val distinct = coords.distinct()
    val hasSpan = distinct.size >= 2 && (
        distinct.maxOf { it.lat } - distinct.minOf { it.lat } > 1e-5 ||
            distinct.maxOf { it.lon } - distinct.minOf { it.lon } > 1e-5
        )

    if (!hasSpan) {
        val pt = distinct.first()
        map.moveCamera(CameraUpdateFactory.newLatLngZoom(LatLng(pt.lat, pt.lon), 15.0))
        return
    }

    val boundsBuilder = LatLngBounds.Builder()
    for (pt in distinct) {
        boundsBuilder.include(LatLng(pt.lat, pt.lon))
    }
    val padPx = (36f * density).toInt()
    val bottomPadPx = (56f * density).toInt()
    runCatching {
        map.moveCamera(
            CameraUpdateFactory.newLatLngBounds(
                boundsBuilder.build(),
                padPx,
                padPx,
                padPx,
                bottomPadPx,
            )
        )
    }
}
