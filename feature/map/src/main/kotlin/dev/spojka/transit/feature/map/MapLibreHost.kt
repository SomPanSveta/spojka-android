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
import dev.spojka.transit.core.model.VehiclePositionSource
import dev.spojka.transit.core.ui.theme.TransportModeStyles
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.maplibre.android.MapLibre
import org.maplibre.android.camera.CameraPosition
import org.maplibre.android.camera.CameraUpdateFactory
import org.maplibre.android.geometry.LatLng
import org.maplibre.android.maps.MapLibreMap
import org.maplibre.android.maps.MapLibreMapOptions
import org.maplibre.android.maps.MapView
import org.maplibre.android.maps.Style
import org.maplibre.android.style.expressions.Expression
import org.maplibre.android.style.layers.BackgroundLayer
import org.maplibre.android.style.layers.CircleLayer
import org.maplibre.android.style.layers.FillExtrusionLayer
import org.maplibre.android.style.layers.FillLayer
import org.maplibre.android.style.layers.Layer
import org.maplibre.android.style.layers.LineLayer
import org.maplibre.android.style.layers.Property
import org.maplibre.android.style.layers.PropertyFactory
import org.maplibre.android.style.layers.SymbolLayer
import org.maplibre.android.style.layers.TransitionOptions
import org.maplibre.android.style.sources.GeoJsonOptions
import org.maplibre.android.style.sources.GeoJsonSource
import org.maplibre.geojson.FeatureCollection
import org.maplibre.geojson.Point

object OpenFreeMapStyles {
    const val LIGHT_STYLE_URL = "https://tiles.openfreemap.org/styles/liberty"
    const val DARK_STYLE_URL = "https://tiles.openfreemap.org/styles/liberty"

    fun styleUrlForTheme(@Suppress("UNUSED_PARAMETER") isDarkTheme: Boolean): String =
        LIGHT_STYLE_URL
}

private object MapLayerIds {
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

internal enum class BaseLayerKind {
    BACKGROUND,
    FILL,
    FILL_EXTRUSION,
    LINE,
    SYMBOL,
    CIRCLE,
    OTHER,
}

internal sealed interface BaseLayerTuning {
    data object Untouched : BaseLayerTuning
    data object Hide : BaseLayerTuning
    data class DeEmphasizeSymbol(
        val iconOpacity: Float,
        val textOpacity: Float,
    ) : BaseLayerTuning
    data class RecolorBackground(
        val colorHex: String,
    ) : BaseLayerTuning
    data class RecolorFill(
        val fillColorHex: String,
        val fillOpacity: Float? = null,
        val fillOutlineColorHex: String? = null,
    ) : BaseLayerTuning
    data class RecolorFillExtrusion(
        val colorHex: String,
        val opacity: Float,
    ) : BaseLayerTuning
    data class RecolorLine(
        val lineColorHex: String,
        val lineOpacity: Float? = null,
        val ensureVisible: Boolean = false,
    ) : BaseLayerTuning
}

/**
 * Pure-Kotlin rule engine and safe MapLibre [Style] post-processor that transforms OpenFreeMap
 * `liberty` into a calm, desaturated "transit-first" canvas:
 * - Hides dense commercial POI clutter (`poi_r7`, `poi_r20`) and gently mutes rank-1 civic POIs
 *   (`poi_r1`) while keeping `poi_transit`, `airport`, city/neighborhood labels, road names,
 *   water names, and parks crisp and legible.
 * - Softens loud yellow/orange motorway, trunk, primary, secondary, and link road fills & casings
 *   into a neutral architectural slate palette (`#D7DFE9` / `#E2E6EC` / `#ECEFF4`) and calms 2D/3D
 *   building footprints so Spojka's colored route polylines and live vehicle badges pop with maximum contrast.
 * - Enhances base railway & tram track lines (`*rail*` / `*transit*` [LineLayer]s) so trains and
 *   trams visibly ride on crisp steel-slate rails.
 * - Explicitly ignores all Spojka custom layers (`"spoj-*"` / `"spoj_*"`).
 */
internal object TransitBaseMapStyler {
    const val CALM_BACKGROUND_HEX = "#F4F6F9"
    const val CALM_RESIDENTIAL_FILL_HEX = "#ECEFF4"
    const val CALM_BUILDING_FILL_HEX = "#E7EBF0"
    const val CALM_BUILDING_OUTLINE_HEX = "#D9DFE7"
    const val CALM_BUILDING_3D_HEX = "#E5E9F0"

    const val CALM_MOTORWAY_FILL_HEX = "#D7DFE9"
    const val CALM_MOTORWAY_TUNNEL_HEX = "#E5E9F0"
    const val CALM_MOTORWAY_CASING_HEX = "#C2CAD6"

    const val CALM_PRIMARY_FILL_HEX = "#E2E6EC"
    const val CALM_PRIMARY_TUNNEL_HEX = "#ECEFF4"
    const val CALM_PRIMARY_CASING_HEX = "#C9D1DC"

    const val CALM_SECONDARY_FILL_HEX = "#ECEFF4"
    const val CALM_SECONDARY_TUNNEL_HEX = "#F1F4F8"
    const val CALM_SECONDARY_CASING_HEX = "#D0D7E0"

    const val CRISP_RAIL_TRACK_HEX = "#7E8DA1"
    const val CRISP_RAIL_TUNNEL_HEX = "#9AA7B8"

    const val MUTED_LANDMARK_POI_ICON_OPACITY = 0.30f
    const val MUTED_LANDMARK_POI_TEXT_OPACITY = 0.35f
    const val MUTED_HIGHWAY_SHIELD_ICON_OPACITY = 0.50f
    const val MUTED_HIGHWAY_SHIELD_TEXT_OPACITY = 0.55f

    private val TOKEN_SPLIT_REGEX = Regex("[^a-z0-9]+")

    private val TRANSIT_SYMBOL_TOKENS = setOf(
        "transit",
        "rail",
        "railway",
        "train",
        "tram",
        "subway",
        "metro",
        "lightrail",
        "monorail",
        "funicular",
        "ferry",
        "bus",
        "trolleybus",
        "station",
        "stop",
        "platform",
        "halt",
        "aeroway",
        "aerodrome",
        "airport",
        "heliport",
    )

    private val HIDEABLE_COMMERCIAL_POI_TOKENS = setOf(
        "r7",
        "r15",
        "r20",
        "r30",
        "commercial",
        "shop",
        "shops",
        "retail",
        "food",
        "restaurant",
        "cafe",
        "bar",
        "entertainment",
        "lodging",
        "detail",
        "minor",
    )

    private val RAIL_TRACK_LINE_TOKENS = setOf(
        "rail",
        "railway",
        "tram",
        "subway",
        "metro",
        "transit",
        "lightrail",
        "funicular",
    )

    fun isSpojkaCustomLayer(layerId: String): Boolean {
        val normalized = layerId.trim().lowercase(Locale.ROOT)
        return normalized.startsWith("spoj-") || normalized.startsWith("spoj_")
    }

    fun resolveTuning(layerId: String, kind: BaseLayerKind): BaseLayerTuning {
        val normalized = layerId.trim().lowercase(Locale.ROOT)
        if (normalized.isEmpty() || isSpojkaCustomLayer(normalized)) {
            return BaseLayerTuning.Untouched
        }
        val tokens = normalized.split(TOKEN_SPLIT_REGEX).filter { it.isNotEmpty() }
        if (tokens.isEmpty()) return BaseLayerTuning.Untouched

        return when (kind) {
            BaseLayerKind.BACKGROUND -> {
                if (normalized == "background" || tokens.first() == "background") {
                    BaseLayerTuning.RecolorBackground(CALM_BACKGROUND_HEX)
                } else {
                    BaseLayerTuning.Untouched
                }
            }

            BaseLayerKind.FILL -> resolveFillTuning(normalized, tokens)

            BaseLayerKind.FILL_EXTRUSION -> {
                if ("building" in tokens) {
                    BaseLayerTuning.RecolorFillExtrusion(
                        colorHex = CALM_BUILDING_3D_HEX,
                        opacity = 0.50f,
                    )
                } else {
                    BaseLayerTuning.Untouched
                }
            }

            BaseLayerKind.LINE -> resolveLineTuning(tokens)

            BaseLayerKind.SYMBOL -> resolveSymbolTuning(tokens)

            BaseLayerKind.CIRCLE,
            BaseLayerKind.OTHER -> BaseLayerTuning.Untouched
        }
    }

    private fun resolveFillTuning(normalized: String, tokens: List<String>): BaseLayerTuning {
        if (normalized == "building" || tokens.first() == "building") {
            return BaseLayerTuning.RecolorFill(
                fillColorHex = CALM_BUILDING_FILL_HEX,
                fillOpacity = 0.72f,
                fillOutlineColorHex = CALM_BUILDING_OUTLINE_HEX,
            )
        }
        if ("landuse" in tokens && "residential" in tokens) {
            return BaseLayerTuning.RecolorFill(
                fillColorHex = CALM_RESIDENTIAL_FILL_HEX,
                fillOpacity = 0.45f,
            )
        }
        return BaseLayerTuning.Untouched
    }

    private fun resolveLineTuning(tokens: List<String>): BaseLayerTuning {
        val isTunnel = "tunnel" in tokens
        val isCasing = "casing" in tokens

        // 1. Keep and crisp up railway & tram track alignments (`road_major_rail`, `road_transit_rail`, etc.)
        if (tokens.any { it in RAIL_TRACK_LINE_TOKENS }) {
            return if (isTunnel) {
                BaseLayerTuning.RecolorLine(
                    lineColorHex = CRISP_RAIL_TUNNEL_HEX,
                    lineOpacity = 0.72f,
                    ensureVisible = true,
                )
            } else {
                BaseLayerTuning.RecolorLine(
                    lineColorHex = CRISP_RAIL_TRACK_HEX,
                    lineOpacity = 0.95f,
                    ensureVisible = true,
                )
            }
        }

        // 2. Desaturate loud orange/yellow highway, arterial, and secondary road casings & fills
        if ("motorway" in tokens) {
            return when {
                isCasing -> BaseLayerTuning.RecolorLine(lineColorHex = CALM_MOTORWAY_CASING_HEX)
                isTunnel -> BaseLayerTuning.RecolorLine(lineColorHex = CALM_MOTORWAY_TUNNEL_HEX)
                else -> BaseLayerTuning.RecolorLine(lineColorHex = CALM_MOTORWAY_FILL_HEX)
            }
        }
        if ("trunk" in tokens || "primary" in tokens) {
            return when {
                isCasing -> BaseLayerTuning.RecolorLine(lineColorHex = CALM_PRIMARY_CASING_HEX)
                isTunnel -> BaseLayerTuning.RecolorLine(lineColorHex = CALM_PRIMARY_TUNNEL_HEX)
                else -> BaseLayerTuning.RecolorLine(lineColorHex = CALM_PRIMARY_FILL_HEX)
            }
        }
        if ("secondary" in tokens || "tertiary" in tokens || "link" in tokens) {
            return when {
                isCasing -> BaseLayerTuning.RecolorLine(lineColorHex = CALM_SECONDARY_CASING_HEX)
                isTunnel -> BaseLayerTuning.RecolorLine(lineColorHex = CALM_SECONDARY_TUNNEL_HEX)
                else -> BaseLayerTuning.RecolorLine(lineColorHex = CALM_SECONDARY_FILL_HEX)
            }
        }

        return BaseLayerTuning.Untouched
    }

    private fun resolveSymbolTuning(tokens: List<String>): BaseLayerTuning {
        // 1. Always preserve transit, rail, station, bus, tram, subway, ferry, and airport labels
        if (tokens.any { it in TRANSIT_SYMBOL_TOKENS }) {
            return BaseLayerTuning.Untouched
        }

        // 2. De-clutter non-transit commercial POI layers (`poi_r20`, `poi_r7`, `poi-level-2/3`, `poi_r1`)
        if ("poi" in tokens || "pois" in tokens) {
            val isSubtleLandmarkLevel = "level" in tokens && ("2" in tokens || "3" in tokens)
            return if (isSubtleLandmarkLevel || tokens.any { it in HIDEABLE_COMMERCIAL_POI_TOKENS }) {
                BaseLayerTuning.Hide
            } else {
                BaseLayerTuning.DeEmphasizeSymbol(
                    iconOpacity = MUTED_LANDMARK_POI_ICON_OPACITY,
                    textOpacity = MUTED_LANDMARK_POI_TEXT_OPACITY,
                )
            }
        }

        // 3. Soften highway shields so car route numbers don't compete with Spojka transit LineBadges
        if ("shield" in tokens) {
            return BaseLayerTuning.DeEmphasizeSymbol(
                iconOpacity = MUTED_HIGHWAY_SHIELD_ICON_OPACITY,
                textOpacity = MUTED_HIGHWAY_SHIELD_TEXT_OPACITY,
            )
        }

        // 4. Keep place/neighborhood/city names, road names, house numbers, water names, and park labels crisp
        return BaseLayerTuning.Untouched
    }

    fun applyToStyle(style: Style) {
        val layers = runCatching { style.layers }.getOrDefault(emptyList())
        for (layer in layers) {
            runCatching {
                applyToLayer(layer)
            }
        }
    }

    private fun applyToLayer(layer: Layer) {
        val layerId = layer.id ?: return
        val kind = when (layer) {
            is BackgroundLayer -> BaseLayerKind.BACKGROUND
            is FillLayer -> BaseLayerKind.FILL
            is FillExtrusionLayer -> BaseLayerKind.FILL_EXTRUSION
            is LineLayer -> BaseLayerKind.LINE
            is SymbolLayer -> BaseLayerKind.SYMBOL
            is CircleLayer -> BaseLayerKind.CIRCLE
            else -> BaseLayerKind.OTHER
        }
        when (val tuning = resolveTuning(layerId, kind)) {
            BaseLayerTuning.Untouched -> Unit
            BaseLayerTuning.Hide -> {
                layer.setProperties(PropertyFactory.visibility(Property.NONE))
            }
            is BaseLayerTuning.DeEmphasizeSymbol -> {
                (layer as? SymbolLayer)?.setProperties(
                    PropertyFactory.iconOpacity(tuning.iconOpacity),
                    PropertyFactory.textOpacity(tuning.textOpacity),
                )
            }
            is BaseLayerTuning.RecolorBackground -> {
                (layer as? BackgroundLayer)?.setProperties(
                    PropertyFactory.backgroundColor(tuning.colorHex),
                )
            }
            is BaseLayerTuning.RecolorFill -> {
                val fillLayer = layer as? FillLayer ?: return
                fillLayer.setProperties(PropertyFactory.fillColor(tuning.fillColorHex))
                if (tuning.fillOpacity != null) {
                    fillLayer.setProperties(PropertyFactory.fillOpacity(tuning.fillOpacity))
                }
                if (tuning.fillOutlineColorHex != null) {
                    fillLayer.setProperties(PropertyFactory.fillOutlineColor(tuning.fillOutlineColorHex))
                }
            }
            is BaseLayerTuning.RecolorFillExtrusion -> {
                (layer as? FillExtrusionLayer)?.setProperties(
                    PropertyFactory.fillExtrusionColor(tuning.colorHex),
                    PropertyFactory.fillExtrusionOpacity(tuning.opacity),
                )
            }
            is BaseLayerTuning.RecolorLine -> {
                val lineLayer = layer as? LineLayer ?: return
                if (tuning.ensureVisible) {
                    lineLayer.setProperties(PropertyFactory.visibility(Property.VISIBLE))
                }
                lineLayer.setProperties(PropertyFactory.lineColor(tuning.lineColorHex))
                if (tuning.lineOpacity != null) {
                    lineLayer.setProperties(PropertyFactory.lineOpacity(tuning.lineOpacity))
                }
            }
        }
    }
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
    LaunchedEffect(mapLibreMap, styleUrl) {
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
            TransitBaseMapStyler.applyToStyle(style)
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

private fun installTransitLayers(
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
            PropertyFactory.lineColor(AndroidColor.WHITE),
            PropertyFactory.lineWidth(6.5f),
            PropertyFactory.lineOpacity(0.65f),
            PropertyFactory.lineCap(Property.LINE_CAP_ROUND),
            PropertyFactory.lineJoin(Property.LINE_JOIN_ROUND),
        )
    )
    style.addLayer(
        LineLayer(MapLayerIds.ROUTE_PASSED_LAYER, MapLayerIds.ROUTE_PASSED_SOURCE).withProperties(
            PropertyFactory.lineColor(AndroidColor.parseColor("#64748B")),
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
            PropertyFactory.lineColor(if (isDarkTheme) AndroidColor.parseColor("#111318") else AndroidColor.WHITE),
            PropertyFactory.lineWidth(10.0f),
            PropertyFactory.lineOpacity(0.98f),
            PropertyFactory.lineCap(Property.LINE_CAP_ROUND),
            PropertyFactory.lineJoin(Property.LINE_JOIN_ROUND),
        )
    )
    style.addLayer(
        LineLayer(MapLayerIds.ROUTE_POLYLINE_LAYER, MapLayerIds.ROUTE_POLYLINE_SOURCE).withProperties(
            PropertyFactory.lineColor(AndroidColor.parseColor("#0B57D0")),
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
            PropertyFactory.circleColor(AndroidColor.WHITE),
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
            PropertyFactory.circleStrokeColor(AndroidColor.parseColor("#0B57D0")),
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

    val clusterColor = if (isDarkTheme) "#3B82F6" else "#0B57D0"
    val clusterLargeColor = if (isDarkTheme) "#00897B" else "#006A60"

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
                PropertyFactory.circleStrokeColor(if (isDarkTheme) "#111318" else "#FFFFFF"),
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
                        Expression.literal(if (isDarkTheme) "#93C5FD" else "#0B57D0"),
                    )
                ),
                PropertyFactory.circleStrokeWidth(2.4f),
                PropertyFactory.circleStrokeColor(if (isDarkTheme) "#111318" else "#FFFFFF"),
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
            PropertyFactory.textColor(if (isDarkTheme) "#E2E2E9" else "#1A1C1E"),
            PropertyFactory.textHaloColor(if (isDarkTheme) "#111318" else "#FFFFFF"),
            PropertyFactory.textHaloWidth(1.6f),
        )
    stopLabelLayer.minZoom = 14.0f
    style.addLayer(stopLabelLayer)

    // Selected stop highlight ring so the active stop stands out immediately on the map
    style.addSource(GeoJsonSource(MapLayerIds.SELECTED_STOP_SOURCE))
    style.addLayer(
        CircleLayer(MapLayerIds.SELECTED_STOP_HALO_LAYER, MapLayerIds.SELECTED_STOP_SOURCE).withProperties(
            PropertyFactory.circleRadius(18f),
            PropertyFactory.circleColor("#0B57D0"),
            PropertyFactory.circleOpacity(0.24f),
        )
    )
    style.addLayer(
        CircleLayer(MapLayerIds.SELECTED_STOP_DOT_LAYER, MapLayerIds.SELECTED_STOP_SOURCE).withProperties(
            PropertyFactory.circleRadius(10f),
            PropertyFactory.circleColor("#0B57D0"),
            PropertyFactory.circleStrokeWidth(3.0f),
            PropertyFactory.circleStrokeColor("#FFFFFF"),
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
