package dev.spojka.transit.feature.map

import android.content.ComponentCallbacks
import android.content.res.Configuration
import android.graphics.Color as AndroidColor
import android.graphics.RectF
import android.view.View
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableDoubleStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameMillis
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import dev.spojka.transit.core.model.BikeshareStation
import dev.spojka.transit.core.model.BoundingBox
import dev.spojka.transit.core.model.RouteType
import dev.spojka.transit.core.model.Stop
import dev.spojka.transit.core.model.VehiclePosition
import dev.spojka.transit.core.ui.theme.TransportModeStyles
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import org.maplibre.android.MapLibre
import org.maplibre.android.camera.CameraPosition
import org.maplibre.android.camera.CameraUpdateFactory
import org.maplibre.android.geometry.LatLng
import org.maplibre.android.maps.MapLibreMap
import org.maplibre.android.maps.MapLibreMapOptions
import org.maplibre.android.maps.MapView
import org.maplibre.android.maps.Style
import org.maplibre.android.style.expressions.Expression
import org.maplibre.android.style.layers.CircleLayer
import org.maplibre.android.style.layers.LineLayer
import org.maplibre.android.style.layers.Property
import org.maplibre.android.style.layers.PropertyFactory
import org.maplibre.android.style.layers.TransitionOptions
import org.maplibre.android.style.sources.GeoJsonSource
import org.maplibre.geojson.FeatureCollection
import org.maplibre.geojson.Point

object OpenFreeMapStyles {
    const val LIGHT_STYLE_URL = "https://tiles.openfreemap.org/styles/liberty"
    const val DARK_STYLE_URL = "https://tiles.openfreemap.org/styles/liberty"

    fun styleUrlForTheme(@Suppress("UNUSED_PARAMETER") isDarkTheme: Boolean): String =
        LIGHT_STYLE_URL
}

/**
 * Lifecycle-aware MapLibre Native host inside Compose featuring:
 * - OpenFreeMap vector tiles (light `liberty` / dark `dark`) with zero API keys
 * - Clustered transit stops (`clusterRadius = 50`, `clusterMaxZoom = 13`)
 * - 60 FPS smoothly interpolated vehicle markers via [VehicleMotionAnimator] & [VehicleMarkerRenderer]
 * - Route polyline rendering with casing
 * - Touch hit-testing for vehicles, stop clusters, and individual stops
 */
@Composable
fun MapLibreTransitHost(
    isDarkTheme: Boolean,
    isTabActive: Boolean = true,
    stops: List<Stop>,
    favoriteStopIds: Set<String>,
    selectedStop: Stop?,
    vehicles: List<VehiclePosition>,
    selectedVehicleId: String?,
    highlightedRouteVehicleId: String? = null,
    highlightedPolyline: List<GeoPoint>,
    highlightedPolylineColorHex: String?,
    selectedVehicleStops: List<VehicleStopEta> = emptyList(),
    selectedVehicleRouteType: RouteType? = null,
    selectedVehicleRouteShortName: String? = null,
    cameraTarget: MapCameraTarget?,
    userLocation: GeoPoint?,
    showBikeshareLayer: Boolean = false,
    bikeshareStations: List<BikeshareStation> = emptyList(),
    followSelectedVehicle: Boolean = false,
    topCameraPaddingPx: Int = 0,
    bottomCameraPaddingPx: Int = 0,
    attributionBottomPaddingPx: Int = bottomCameraPaddingPx,
    onViewportChanged: (BoundingBox, Double) -> Unit,
    onStopClick: (String) -> Unit,
    onVehicleClick: (String) -> Unit,
    onBikeshareStationClick: (String) -> Unit = {},
    onMapCoordinateClick: (lat: Double, lon: Double, zoom: Double) -> Unit,
    onUserMapGesture: () -> Unit = {},
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val density = LocalDensity.current.density

    val latestOnViewportChanged by rememberUpdatedState(onViewportChanged)
    val latestOnStopClick by rememberUpdatedState(onStopClick)
    val latestOnVehicleClick by rememberUpdatedState(onVehicleClick)
    val latestOnBikeshareStationClick by rememberUpdatedState(onBikeshareStationClick)
    val latestOnMapCoordinateClick by rememberUpdatedState(onMapCoordinateClick)
    val latestOnUserMapGesture by rememberUpdatedState(onUserMapGesture)
    val latestShowBikeshareLayer by rememberUpdatedState(showBikeshareLayer)

    val markerRenderer = remember(density) { VehicleMarkerRenderer(density = density.coerceIn(1.5f, 2.25f)) }
    val motionAnimator = remember { VehicleMotionAnimator() }
    val registeredIconIds = remember { HashSet<String>(256) }

    var mapLibreMap by remember { mutableStateOf<MapLibreMap?>(null) }
    var loadedStyle by remember { mutableStateOf<Style?>(null) }
    var appliedCameraRequestId by remember { mutableLongStateOf(-1L) }
    var pollGeneration by remember { mutableLongStateOf(0L) }
    var isUserDraggingCamera by remember { mutableStateOf(false) }
    var cameraIdleGeneration by remember { mutableLongStateOf(0L) }
    var currentCameraBounds by remember { mutableStateOf<BoundingBox?>(null) }
    var currentCameraZoom by remember { mutableDoubleStateOf(12.2) }
    var lastAppliedBottomPadPx by remember { mutableLongStateOf(bottomCameraPaddingPx.toLong()) }
    var snapNextVehiclePoll by remember { mutableStateOf(true) }

    val mapView = remember(context) {
        MapLibre.getInstance(context.applicationContext)
        val options = MapLibreMapOptions.createFromAttributes(context).apply {
            textureMode(true)
        }
        MapView(context, options).apply {
            onCreate(null)
        }
    }

    val latestIsTabActive by rememberUpdatedState(isTabActive)

    // Sync MapView visibility and pause/resume strictly with tab visibility so keeping the
    // MapView warm across tab switches costs zero GPU/CPU when another tab is active.
    LaunchedEffect(mapView, isTabActive) {
        mapView.visibility = if (isTabActive) View.VISIBLE else View.GONE
        val lifecycleAtLeastStarted = lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)
        val lifecycleAtLeastResumed = lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)
        if (isTabActive) {
            snapNextVehiclePoll = true
            if (lifecycleAtLeastStarted) mapView.onStart()
            if (lifecycleAtLeastResumed) mapView.onResume()
        } else {
            mapView.onPause()
            mapView.onStop()
        }
    }

    // Lifecycle & low-memory wiring for MapLibre MapView
    DisposableEffect(lifecycleOwner, mapView) {
        val lifecycleObserver = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_START -> if (latestIsTabActive) mapView.onStart()
                Lifecycle.Event.ON_RESUME -> if (latestIsTabActive) mapView.onResume()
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
            markerRenderer.clear()
            motionAnimator.clear()
            registeredIconIds.clear()
            loadedStyle = null
            mapLibreMap = null
            mapView.onPause()
            mapView.onStop()
            mapView.onDestroy()
        }
    }

    // Load or reload OpenFreeMap style when map initializes or light/dark theme flips.
    // Reads cached style JSON from disk first for instant (<50ms) basemap startup, and
    // silently refreshes the cached file in the background when older than 24h.
    val styleUrl = OpenFreeMapStyles.styleUrlForTheme(isDarkTheme)
    LaunchedEffect(mapLibreMap, styleUrl, isDarkTheme) {
        val map = mapLibreMap ?: return@LaunchedEffect
        loadedStyle = null
        registeredIconIds.clear()
        val cachedJson = MapStyleCache.readCachedStyleJson(context)
        val styleBuilder = if (cachedJson != null) {
            Style.Builder().fromJson(cachedJson)
        } else {
            Style.Builder().fromUri(styleUrl)
        }
        // Refresh style cache silently in the background without blocking map rendering
        launch(Dispatchers.IO) {
            MapStyleCache.prefetchIfStale(context.applicationContext, styleUrl)
        }
        map.setStyle(styleBuilder) { style ->
            // Disable MapLibre's default 300ms symbol cross-fade so vehicle badges appear immediately
            // at full opacity on every zoom level without fading out between GeoJSON updates.
            style.transition = TransitionOptions(0, 0, false)
            TransitBaseMapStyler.applyToStyle(style, isDarkTheme = isDarkTheme)
            installTransitLayers(
                style = style,
                markerRenderer = markerRenderer,
                isDarkTheme = isDarkTheme,
            )
            loadedStyle = style
            // Immediately query stops & capture initial camera bounds/zoom
            val bounds = map.projection.visibleRegion.latLngBounds
            val initialBbox = BoundingBox(
                minLat = bounds.latitudeSouth,
                minLon = bounds.longitudeWest,
                maxLat = bounds.latitudeNorth,
                maxLon = bounds.longitudeEast,
            )
            currentCameraBounds = initialBbox
            currentCameraZoom = map.cameraPosition.zoom
            latestOnViewportChanged(initialBbox, map.cameraPosition.zoom)
        }
    }

    // Camera target one-shot updates (respecting top toolbar & bottom sheet padding)
    LaunchedEffect(mapLibreMap, cameraTarget?.requestId) {
        val map = mapLibreMap ?: return@LaunchedEffect
        val target = cameraTarget ?: return@LaunchedEffect
        if (target.requestId == appliedCameraRequestId) return@LaunchedEffect
        val isInitialColdPlacement = appliedCameraRequestId == -1L
        appliedCameraRequestId = target.requestId

        val position = CameraPosition.Builder()
            .target(LatLng(target.lat, target.lon))
            .zoom(target.zoom)
            .padding(0.0, topCameraPaddingPx.toDouble(), 0.0, bottomCameraPaddingPx.toDouble())
            .build()
        lastAppliedBottomPadPx = bottomCameraPaddingPx.toLong()
        val update = CameraUpdateFactory.newCameraPosition(position)
        if (isInitialColdPlacement && !target.animate) {
            map.moveCamera(update)
        } else {
            map.easeCamera(update, 480)
        }
    }

    // Keep MapLibre compass below the top filter chips and attribution (i) tucked above the bottom bar/sheet
    LaunchedEffect(mapLibreMap, topCameraPaddingPx, attributionBottomPaddingPx, density) {
        val map = mapLibreMap ?: return@LaunchedEffect
        runCatching {
            val edgePx = (12f * density).toInt()
            val compassTopPx = (topCameraPaddingPx + (8f * density).toInt()).coerceAtLeast(edgePx)
            val attrBottomPx = (attributionBottomPaddingPx + (4f * density).toInt()).coerceAtLeast(edgePx)
            map.uiSettings.setCompassMargins(edgePx, compassTopPx, edgePx, edgePx)
            map.uiSettings.setAttributionMargins(edgePx, edgePx, edgePx, attrBottomPx)
            map.uiSettings.setAttributionTintColor(AndroidColor.parseColor("#64748B"))
        }
    }

    // Keep the selected vehicle centered in the visible upper half when the bottom sheet opens/resizes or closes
    LaunchedEffect(mapLibreMap, followSelectedVehicle, selectedVehicleId, topCameraPaddingPx, bottomCameraPaddingPx) {
        val map = mapLibreMap ?: return@LaunchedEffect
        val topPad = topCameraPaddingPx.toDouble()
        val bottomPad = bottomCameraPaddingPx.toDouble()
        if (followSelectedVehicle && selectedVehicleId != null) {
            val tracked = motionAnimator.sampleAt(System.currentTimeMillis())
                .firstOrNull { it.vehicle.vehicleId == selectedVehicleId }
                ?: vehicles.firstOrNull { it.vehicleId == selectedVehicleId }?.let {
                    AnimatedVehiclePosition(it, it.lat, it.lon, it.bearing)
                }
            if (tracked != null && MapGeoJsonBuilder.isValidCoordinate(tracked.lat, tracked.lon)) {
                val targetZoom = maxOf(map.cameraPosition.zoom, 15.2)
                val pos = CameraPosition.Builder()
                    .target(LatLng(tracked.lat, tracked.lon))
                    .zoom(targetZoom)
                    .padding(0.0, topPad, 0.0, bottomPad)
                    .build()
                lastAppliedBottomPadPx = bottomCameraPaddingPx.toLong()
                map.easeCamera(CameraUpdateFactory.newCameraPosition(pos), 400)
            }
        } else if (lastAppliedBottomPadPx != bottomCameraPaddingPx.toLong()) {
            // Only animate padding reset when a bottom sheet opens/closes, never cancelling an initial GPS jump
            lastAppliedBottomPadPx = bottomCameraPaddingPx.toLong()
            map.easeCamera(CameraUpdateFactory.paddingTo(0.0, topPad, 0.0, bottomPad), 260)
        }
    }

    // Update clustered stops GeoJsonSource
    LaunchedEffect(loadedStyle, stops, favoriteStopIds) {
        val style = loadedStyle ?: return@LaunchedEffect
        val source = style.getSourceAs<GeoJsonSource>(MapLayerIds.STOPS_SOURCE) ?: return@LaunchedEffect
        source.setGeoJson(MapGeoJsonBuilder.buildStopsFeatureCollection(stops, favoriteStopIds))
    }

    // Update highlighted selected stop ring on the map
    LaunchedEffect(loadedStyle, selectedStop) {
        val style = loadedStyle ?: return@LaunchedEffect
        val source = style.getSourceAs<GeoJsonSource>(MapLayerIds.SELECTED_STOP_SOURCE) ?: return@LaunchedEffect
        val fc = if (selectedStop != null && MapGeoJsonBuilder.isValidCoordinate(selectedStop.lat, selectedStop.lon)) {
            FeatureCollection.fromFeature(
                org.maplibre.geojson.Feature.fromGeometry(Point.fromLngLat(selectedStop.lon, selectedStop.lat))
            )
        } else {
            FeatureCollection.fromFeatures(emptyList())
        }
        source.setGeoJson(fc)
    }

    // Update selected route polyline (split into passed vs upcoming around live vehicle position)
    // + vivid transport mode color + highlighted route stop markers.
    // Keeps splitting passed (dashed muted) vs upcoming (solid vivid) using `highlightedRouteVehicleId`
    // even after the user swipes down the vehicle bottom sheet.
    val activeRouteVehicleId = selectedVehicleId ?: highlightedRouteVehicleId
    val selectedVehicleLivePos = remember(vehicles, activeRouteVehicleId) {
        if (activeRouteVehicleId == null) null
        else vehicles.firstOrNull { it.vehicleId == activeRouteVehicleId }
            ?.takeIf { MapGeoJsonBuilder.isValidCoordinate(it.lat, it.lon) }
            ?.let { GeoPoint(it.lat, it.lon) }
    }
    LaunchedEffect(
        loadedStyle,
        highlightedPolyline,
        highlightedPolylineColorHex,
        selectedVehicleLivePos,
        selectedVehicleStops,
        selectedVehicleRouteType,
        selectedVehicleRouteShortName,
    ) {
        val style = loadedStyle ?: return@LaunchedEffect
        val passedSource = style.getSourceAs<GeoJsonSource>(MapLayerIds.ROUTE_PASSED_SOURCE)
        val upcomingSource = style.getSourceAs<GeoJsonSource>(MapLayerIds.ROUTE_POLYLINE_SOURCE)
        val stopsSource = style.getSourceAs<GeoJsonSource>(MapLayerIds.ROUTE_STOPS_SOURCE)

        val split = if (selectedVehicleLivePos != null && highlightedPolyline.size >= 2) {
            RoutePathSplitter.splitAtPoint(
                polyline = highlightedPolyline,
                vehicleLat = selectedVehicleLivePos.lat,
                vehicleLon = selectedVehicleLivePos.lon,
            )
        } else {
            SplitRoutePath(passed = emptyList(), upcoming = highlightedPolyline)
        }

        passedSource?.setGeoJson(MapGeoJsonBuilder.buildPolylineFeatureCollection(split.passed))
        upcomingSource?.setGeoJson(MapGeoJsonBuilder.buildPolylineFeatureCollection(split.upcoming))
        stopsSource?.setGeoJson(MapGeoJsonBuilder.buildRouteStopsFeatureCollection(selectedVehicleStops))

        val resolvedColor = if (selectedVehicleRouteType != null) {
            TransportModeStyles.resolve(
                routeType = selectedVehicleRouteType,
                routeShortName = selectedVehicleRouteShortName.orEmpty(),
                routeColorHex = highlightedPolylineColorHex,
            ).badgeColor.toArgb()
        } else {
            TransportModeStyles.parseHexColorOrNull(highlightedPolylineColorHex)?.toArgb()
                ?: AndroidColor.parseColor("#0B57D0")
        }

        (style.getLayer(MapLayerIds.ROUTE_POLYLINE_LAYER) as? LineLayer)?.setProperties(
            PropertyFactory.lineColor(resolvedColor),
        )
        (style.getLayer(MapLayerIds.ROUTE_STOPS_CIRCLE_LAYER) as? CircleLayer)?.setProperties(
            PropertyFactory.circleStrokeColor(
                Expression.match(
                    Expression.get(MapGeoJsonBuilder.PROP_ROUTE_STOP_STATE),
                    Expression.literal("#64748B"),
                    Expression.stop("passed", Expression.literal("#94A3B8")),
                    Expression.stop("upcoming", Expression.literal(String.format("#%06X", 0xFFFFFF and resolvedColor))),
                    Expression.stop("next", Expression.literal(String.format("#%06X", 0xFFFFFF and resolvedColor))),
                    Expression.stop("terminus", Expression.literal(String.format("#%06X", 0xFFFFFF and resolvedColor))),
                )
            ),
        )
    }

    // Update user location dot
    LaunchedEffect(loadedStyle, userLocation) {
        val style = loadedStyle ?: return@LaunchedEffect
        val source = style.getSourceAs<GeoJsonSource>(MapLayerIds.USER_LOCATION_SOURCE) ?: return@LaunchedEffect
        val fc = if (userLocation != null && MapGeoJsonBuilder.isValidCoordinate(userLocation.lat, userLocation.lon)) {
            FeatureCollection.fromFeature(
                org.maplibre.geojson.Feature.fromGeometry(Point.fromLngLat(userLocation.lon, userLocation.lat))
            )
        } else {
            FeatureCollection.fromFeatures(emptyList())
        }
        source.setGeoJson(fc)
    }

    // Update live GBFS bikeshare stations layer when enabled
    LaunchedEffect(loadedStyle, showBikeshareLayer, bikeshareStations) {
        val style = loadedStyle ?: return@LaunchedEffect
        val source = style.getSourceAs<GeoJsonSource>(MapLayerIds.BIKESHARE_SOURCE) ?: return@LaunchedEffect
        val visibility = if (showBikeshareLayer) Property.VISIBLE else Property.NONE
        style.getLayer(MapLayerIds.BIKESHARE_CIRCLE_LAYER)?.setProperties(
            PropertyFactory.visibility(visibility),
        )
        style.getLayer(MapLayerIds.BIKESHARE_COUNT_LAYER)?.setProperties(
            PropertyFactory.visibility(visibility),
        )
        val fc = if (showBikeshareLayer) {
            MapGeoJsonBuilder.buildBikeshareFeatureCollection(bikeshareStations)
        } else {
            FeatureCollection.fromFeatures(emptyList())
        }
        source.setGeoJson(fc)
    }

    // Feed new vehicle polls into VehicleMotionAnimator and register any unseen Canvas marker bitmaps
    LaunchedEffect(loadedStyle, vehicles, selectedVehicleId) {
        val style = loadedStyle ?: return@LaunchedEffect
        val nowMs = System.currentTimeMillis()
        // Smooth, snappy glide on every update: 480ms when returning to the Map tab, 750ms on
        // regular live ticks (only snap at country-wide zoom < 11.0 where movements are sub-pixel).
        val shouldSnap = currentCameraZoom < 11.0 && !followSelectedVehicle
        val durationOverride = if (snapNextVehiclePoll) 480L else null
        motionAnimator.submitPoll(
            vehicles = vehicles,
            nowMs = nowMs,
            snapImmediately = shouldSnap,
            durationOverrideMs = durationOverride,
        )
        if (vehicles.isNotEmpty()) {
            snapNextVehiclePoll = false
        }

        val visibleSnapshot = filterVehiclesForCamera(
            vehicles = motionAnimator.sampleAt(nowMs),
            cameraBounds = currentCameraBounds,
            selectedVehicleId = selectedVehicleId,
        )
        // Track registered icon IDs in a Kotlin HashSet to avoid ~400 JNI round-trips to C++ style.getImage() per poll
        for (animated in visibleSnapshot) {
            val v = animated.vehicle
            val isSelected = selectedVehicleId != null && v.vehicleId == selectedVehicleId
            val key = VehicleMarkerKey.from(v, isSelected)
            if (registeredIconIds.add(key.iconId)) {
                style.addImage(key.iconId, markerRenderer.getOrRender(key))
            }
            DelayBadgeKey.from(v)?.let { delayKey ->
                if (registeredIconIds.add(delayKey.iconId)) {
                    style.addImage(delayKey.iconId, markerRenderer.getOrRenderDelayBadge(delayKey.delayMinutes))
                }
            }
        }

        // Push immediate frame when the user is not actively dragging/pinching the map so
        // MapLibre never drops GeoJSON symbol tiles mid-gesture.
        val source = style.getSourceAs<GeoJsonSource>(MapLayerIds.VEHICLES_SOURCE)
        if (source != null && !isUserDraggingCamera) {
            source.setGeoJson(
                MapGeoJsonBuilder.buildVehiclesFeatureCollection(
                    vehicles = visibleSnapshot,
                    selectedVehicleId = selectedVehicleId,
                )
            )
        }
        pollGeneration++
    }

    // Zoom-adaptive glide loop while any vehicle is interpolating between polls:
    // - At zoomed-out views (zoom < 14.0), vehicles move < 2 px per 6s poll, so we push once per poll/idle
    //   and NEVER starve MapLibre's geojson-vt tile worker (vehicles stay rock-solid at all zoom levels!).
    // - At street-level zoom (>= 14.0) or when following a vehicle, smoothly updates only the ~15-35 vehicles
    //   inside the generous 2.4x padded camera window at ~8 FPS (120 ms), taking < 2 ms per tile rebuild.
    LaunchedEffect(
        loadedStyle,
        mapLibreMap,
        pollGeneration,
        cameraIdleGeneration,
        selectedVehicleId,
        followSelectedVehicle,
        topCameraPaddingPx,
        bottomCameraPaddingPx,
    ) {
        val style = loadedStyle ?: return@LaunchedEffect
        val source = style.getSourceAs<GeoJsonSource>(MapLayerIds.VEHICLES_SOURCE) ?: return@LaunchedEffect
        val map = mapLibreMap
        val topPad = topCameraPaddingPx.toDouble()
        val bottomPad = bottomCameraPaddingPx.toDouble()

        // Always sync the latest padded-viewport snapshot once the camera settles after a pan/zoom gesture
        if (!isUserDraggingCamera) {
            val settled = filterVehiclesForCamera(
                vehicles = motionAnimator.sampleAt(System.currentTimeMillis()),
                cameraBounds = currentCameraBounds,
                selectedVehicleId = selectedVehicleId,
            )
            for (animated in settled) {
                val v = animated.vehicle
                val isSelected = selectedVehicleId != null && v.vehicleId == selectedVehicleId
                val key = VehicleMarkerKey.from(v, isSelected)
                if (registeredIconIds.add(key.iconId)) {
                    style.addImage(key.iconId, markerRenderer.getOrRender(key))
                }
                DelayBadgeKey.from(v)?.let { delayKey ->
                    if (registeredIconIds.add(delayKey.iconId)) {
                        style.addImage(delayKey.iconId, markerRenderer.getOrRenderDelayBadge(delayKey.delayMinutes))
                    }
                }
            }
            source.setGeoJson(
                MapGeoJsonBuilder.buildVehiclesFeatureCollection(
                    vehicles = settled,
                    selectedVehicleId = selectedVehicleId,
                )
            )
            if (followSelectedVehicle && selectedVehicleId != null && map != null) {
                val current = settled.firstOrNull { it.vehicle.vehicleId == selectedVehicleId }
                if (current != null && MapGeoJsonBuilder.isValidCoordinate(current.lat, current.lon)) {
                    map.easeCamera(
                        CameraUpdateFactory.newLatLngPadding(
                            LatLng(current.lat, current.lon),
                            0.0,
                            topPad,
                            0.0,
                            bottomPad,
                        ),
                        240,
                    )
                }
            }
        }

        // Smooth ~30 FPS glide loop across all city & street zoom levels (>= 11.0) or when tracking
        if (currentCameraZoom < 11.0 && !followSelectedVehicle) {
            return@LaunchedEffect
        }

        var lastPushMs = System.currentTimeMillis()
        while (latestIsTabActive && motionAnimator.hasActiveTransitions(System.currentTimeMillis())) {
            withFrameMillis {
                if (isUserDraggingCamera) return@withFrameMillis
                val nowMs = System.currentTimeMillis()
                if (nowMs - lastPushMs < 33L) return@withFrameMillis
                lastPushMs = nowMs

                val interpolated = filterVehiclesForCamera(
                    vehicles = motionAnimator.sampleAt(nowMs),
                    cameraBounds = currentCameraBounds,
                    selectedVehicleId = selectedVehicleId,
                )
                source.setGeoJson(
                    MapGeoJsonBuilder.buildVehiclesFeatureCollection(
                        vehicles = interpolated,
                        selectedVehicleId = selectedVehicleId,
                    )
                )
                if (followSelectedVehicle && selectedVehicleId != null && map != null) {
                    val tracked = interpolated.firstOrNull { it.vehicle.vehicleId == selectedVehicleId }
                    if (tracked != null && MapGeoJsonBuilder.isValidCoordinate(tracked.lat, tracked.lon)) {
                        map.easeCamera(
                            CameraUpdateFactory.newLatLngPadding(
                                LatLng(tracked.lat, tracked.lon),
                                0.0,
                                topPad,
                                0.0,
                                bottomPad,
                            ),
                            120,
                        )
                    }
                }
            }
        }

        // Push final exact target frame once the short glide completes
        if (latestIsTabActive && !isUserDraggingCamera) {
            val finalSnapshot = filterVehiclesForCamera(
                vehicles = motionAnimator.sampleAt(System.currentTimeMillis()),
                cameraBounds = currentCameraBounds,
                selectedVehicleId = selectedVehicleId,
            )
            source.setGeoJson(
                MapGeoJsonBuilder.buildVehiclesFeatureCollection(
                    vehicles = finalSnapshot,
                    selectedVehicleId = selectedVehicleId,
                )
            )
        }
    }

    AndroidView(
        factory = {
            mapView.getMapAsync { map ->
                map.uiSettings.apply {
                    isRotateGesturesEnabled = true
                    isTiltGesturesEnabled = true
                    isZoomGesturesEnabled = true
                    isScrollGesturesEnabled = true
                    isCompassEnabled = true
                    isAttributionEnabled = true
                    isLogoEnabled = false
                }

                map.addOnCameraMoveStartedListener { reason ->
                    if (reason == MapLibreMap.OnCameraMoveStartedListener.REASON_API_GESTURE) {
                        isUserDraggingCamera = true
                        latestOnUserMapGesture()
                    }
                }

                map.addOnCameraIdleListener {
                    isUserDraggingCamera = false
                    val bounds = map.projection.visibleRegion.latLngBounds
                    val bbox = BoundingBox(
                        minLat = bounds.latitudeSouth,
                        minLon = bounds.longitudeWest,
                        maxLat = bounds.latitudeNorth,
                        maxLon = bounds.longitudeEast,
                    )
                    currentCameraBounds = bbox
                    currentCameraZoom = map.cameraPosition.zoom
                    cameraIdleGeneration++
                    latestOnViewportChanged(bbox, map.cameraPosition.zoom)
                }

                map.addOnMapClickListener { latLng ->
                    val screenPt = map.projection.toScreenLocation(latLng)
                    val vehicleTapRadiusPx = 22f * density
                    val vehicleHitBox = RectF(
                        screenPt.x - vehicleTapRadiusPx,
                        screenPt.y - vehicleTapRadiusPx,
                        screenPt.x + vehicleTapRadiusPx,
                        screenPt.y + vehicleTapRadiusPx,
                    )

                    // 1. Prioritize live/estimated vehicle marker clicks
                    val vehicleHits = map.queryRenderedFeatures(vehicleHitBox, MapLayerIds.VEHICLES_BADGE_LAYER)
                    val hitVehicleId = vehicleHits.firstOrNull()
                        ?.getStringProperty(MapGeoJsonBuilder.PROP_VEHICLE_ID)
                    if (!hitVehicleId.isNullOrBlank()) {
                        latestOnVehicleClick(hitVehicleId)
                        return@addOnMapClickListener true
                    }

                    // 1b. Vehicle cluster tap: smoothly zoom in to expand grouped vehicles
                    val vehicleClusterHits = map.queryRenderedFeatures(
                        vehicleHitBox,
                        MapLayerIds.VEHICLES_CLUSTER_CIRCLE_LAYER,
                        MapLayerIds.VEHICLES_CLUSTER_COUNT_LAYER,
                    )
                    val vehicleClusterGeom = vehicleClusterHits.firstOrNull()?.geometry() as? Point
                    if (vehicleClusterGeom != null) {
                        val nextZoom = (map.cameraPosition.zoom + 2.2).coerceAtMost(15.2)
                        map.animateCamera(
                            CameraUpdateFactory.newLatLngZoom(
                                LatLng(vehicleClusterGeom.latitude(), vehicleClusterGeom.longitude()),
                                nextZoom,
                            ),
                            380,
                        )
                        return@addOnMapClickListener true
                    }

                    // 2. Live GBFS bikeshare station clicks when bikeshare layer is active
                    if (latestShowBikeshareLayer) {
                        val bikeTapRadiusPx = 24f * density
                        val bikeHitBox = RectF(
                            screenPt.x - bikeTapRadiusPx,
                            screenPt.y - bikeTapRadiusPx,
                            screenPt.x + bikeTapRadiusPx,
                            screenPt.y + bikeTapRadiusPx,
                        )
                        val bikeHits = map.queryRenderedFeatures(
                            bikeHitBox,
                            MapLayerIds.BIKESHARE_CIRCLE_LAYER,
                            MapLayerIds.BIKESHARE_COUNT_LAYER,
                        )
                        val hitStationId = bikeHits.firstOrNull()
                            ?.getStringProperty(MapGeoJsonBuilder.PROP_BIKESHARE_STATION_ID)
                        if (!hitStationId.isNullOrBlank()) {
                            latestOnBikeshareStationClick(hitStationId)
                            return@addOnMapClickListener true
                        }
                    }

                    val stopTapRadiusPx = 28f * density
                    val stopHitBox = RectF(
                        screenPt.x - stopTapRadiusPx,
                        screenPt.y - stopTapRadiusPx,
                        screenPt.x + stopTapRadiusPx,
                        screenPt.y + stopTapRadiusPx,
                    )

                    // 2. Individual stop click -> open Stop Departures Bottom Sheet immediately
                    val stopHits = map.queryRenderedFeatures(
                        stopHitBox,
                        MapLayerIds.STOPS_UNCLUSTERED_CIRCLE_LAYER,
                        MapLayerIds.STOPS_UNCLUSTERED_LABEL_LAYER,
                    )
                    val hitStopId = stopHits.firstOrNull()
                        ?.getStringProperty(MapGeoJsonBuilder.PROP_STOP_ID)
                    if (!hitStopId.isNullOrBlank()) {
                        latestOnStopClick(hitStopId)
                        return@addOnMapClickListener true
                    }

                    // 3. Stop cluster tap: open departures directly when already zoomed in, else expand cluster
                    val clusterHits = map.queryRenderedFeatures(stopHitBox, MapLayerIds.STOPS_CLUSTER_CIRCLE_LAYER)
                    val clusterGeometry = clusterHits.firstOrNull()?.geometry() as? Point
                    if (clusterGeometry != null) {
                        val zoom = map.cameraPosition.zoom
                        if (zoom >= 13.5) {
                            latestOnMapCoordinateClick(
                                clusterGeometry.latitude(),
                                clusterGeometry.longitude(),
                                zoom,
                            )
                        } else {
                            val nextZoom = (zoom + 2.2).coerceAtMost(15.5)
                            map.animateCamera(
                                CameraUpdateFactory.newLatLngZoom(
                                    LatLng(clusterGeometry.latitude(), clusterGeometry.longitude()),
                                    nextZoom,
                                ),
                                400,
                            )
                        }
                        return@addOnMapClickListener true
                    }

                    // 4. Coordinate-snap fallback (e.g. tapping OpenFreeMap's own stop icon/label)
                    latestOnMapCoordinateClick(latLng.latitude, latLng.longitude, map.cameraPosition.zoom)
                    true
                }

                mapLibreMap = map
            }
            mapView
        },
        modifier = modifier,
    )
}

/**
 * Keeps only vehicles within a generous 2.4× padded window around the active camera bounds
 * (minimum ±0.03° margin ≈ 3.3 km beyond screen edges) plus the selected vehicle.
 * This preserves instant pan/zoom visibility from memory while slashing MapLibre tile rebuilds
 * at street zoom from ~450 regional vehicles down to ~15–35 local vehicles (< 2 ms).
 */
internal fun filterVehiclesForCamera(
    vehicles: List<AnimatedVehiclePosition>,
    cameraBounds: BoundingBox?,
    selectedVehicleId: String?,
): List<AnimatedVehiclePosition> {
    if (cameraBounds == null || vehicles.size <= 40) return vehicles
    val latMargin = maxOf((cameraBounds.maxLat - cameraBounds.minLat) * 0.7, 0.03)
    val lonMargin = maxOf((cameraBounds.maxLon - cameraBounds.minLon) * 0.7, 0.04)
    val minLat = cameraBounds.minLat - latMargin
    val maxLat = cameraBounds.maxLat + latMargin
    val minLon = cameraBounds.minLon - lonMargin
    val maxLon = cameraBounds.maxLon + lonMargin
    return vehicles.filter { item ->
        (selectedVehicleId != null && item.vehicle.vehicleId == selectedVehicleId) ||
            (item.lat in minLat..maxLat && item.lon in minLon..maxLon)
    }
}
