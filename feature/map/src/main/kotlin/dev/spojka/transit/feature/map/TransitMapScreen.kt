package dev.spojka.transit.feature.map

import android.Manifest
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.os.Bundle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.spojka.transit.core.model.RouteType
import dev.spojka.transit.core.model.Stop
import dev.spojka.transit.core.model.VehiclePositionSource
import org.koin.androidx.compose.koinViewModel
import kotlin.math.roundToInt

/**
 * Vertical clearance above the system navigation bar inset for floating map controls,
 * the highlighted-vehicle mini-pill, and tucked contextual bottom sheets so they sit cleanly
 * above `SpojAppShell`'s ~76.dp Floating Pill Bottom Navigation bar on the full-bleed map.
 */
internal const val FLOATING_BOTTOM_NAV_CLEARANCE_DP = 84
internal const val MIN_HOST_BOTTOM_CLEARANCE_DP = 16

internal fun computeFloatingOverlayBottomPaddingPx(
    navBarInsetPx: Int,
    pillClearancePx: Int,
    minClearancePx: Int,
    alreadyInsetFromWindowBottomPx: Int,
): Int {
    val targetFromWindowBottomPx = navBarInsetPx.coerceAtLeast(0) + pillClearancePx.coerceAtLeast(0)
    val effectiveHostInsetPx = alreadyInsetFromWindowBottomPx.coerceAtLeast(0)
    return if (effectiveHostInsetPx == 0) {
        targetFromWindowBottomPx
    } else {
        (targetFromWindowBottomPx - effectiveHostInsetPx).coerceAtLeast(minClearancePx.coerceAtLeast(0))
    }
}

/**
 * Interactive Phase 3 Transit Map Screen built on MapLibre Native + OpenFreeMap vector tiles.
 */
@Composable
fun TransitMapScreen(
    viewModel: MapViewModel = koinViewModel(),
    navArgs: MapNavArgs = MapNavArgs(),
    isDarkTheme: Boolean = false,
    isTabActive: Boolean = true,
    onNavigateFromStop: (regionId: String, stop: Stop) -> Unit = { _, _ -> },
    onNavigateToStop: (regionId: String, stop: Stop) -> Unit = { _, _ -> },
    onNavigateHomeFromStop: ((regionId: String, stop: Stop) -> Unit)? = null,
    onNavigateHomeFromCurrentLocation: (() -> Unit)? = null,
    onOpenDepartures: (regionId: String, stop: Stop) -> Unit = { _, _ -> },
    onRequestUserLocation: (() -> GeoPoint?)? = null,
    onToggleMapTheme: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val haptics = LocalHapticFeedback.current
    val lifecycleOwner = LocalLifecycleOwner.current
    var showRegionSwitcher by remember { mutableStateOf(false) }

    val hasExplicitMapFocus = !navArgs.focusStopId.isNullOrBlank() ||
        !navArgs.trackTripId.isNullOrBlank() ||
        navArgs.highlightRoutePolyline.isNotEmpty()

    var hasLocationPermission by remember(context) {
        mutableStateOf(hasLocationPermission(context))
    }
    var hasAutoCenteredOnUser by remember(navArgs) {
        mutableStateOf(false)
    }
    var hasRequestedPermissionOnce by remember { mutableStateOf(false) }
    var pendingRecenterAfterGrant by remember { mutableStateOf(false) }

    val locationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions(),
    ) { results ->
        val granted = results[Manifest.permission.ACCESS_FINE_LOCATION] == true ||
            results[Manifest.permission.ACCESS_COARSE_LOCATION] == true ||
            hasLocationPermission(context)
        hasLocationPermission = granted
        if (granted) {
            val loc = onRequestUserLocation?.invoke() ?: readBestLastKnownLocation(context)
            if (loc != null) {
                val shouldMove = pendingRecenterAfterGrant || (!hasExplicitMapFocus && !hasAutoCenteredOnUser)
                viewModel.onUserLocationUpdated(loc.lat, loc.lon, moveCamera = shouldMove)
                if (shouldMove) hasAutoCenteredOnUser = true
            }
        }
        pendingRecenterAfterGrant = false
    }

    // Apply incoming navigation arguments once per distinct navArgs payload
    LaunchedEffect(navArgs) {
        if (hasExplicitMapFocus || navArgs.regionId != null || !navArgs.filterRouteShortName.isNullOrBlank()) {
            viewModel.applyNavArgs(navArgs)
        }
    }

    // Always force-refresh live vehicles, delays, alerts & open stop departures on every Map tab click
    LaunchedEffect(isTabActive, navArgs.recenterOnUserNonce) {
        if (isTabActive) {
            viewModel.refreshVehiclesOnce(forceFresh = true)
        }
    }

    // Immediately show & jump to user GPS location whenever the user opens/taps the Map tab
    LaunchedEffect(hasLocationPermission, navArgs.recenterOnUserNonce, hasExplicitMapFocus) {
        if (hasLocationPermission) {
            val loc = onRequestUserLocation?.invoke()
                ?: readBestLastKnownLocation(context)
                ?: uiState.userLocation
            if (loc != null) {
                val shouldMove = !hasExplicitMapFocus && !hasAutoCenteredOnUser
                viewModel.onUserLocationUpdated(
                    lat = loc.lat,
                    lon = loc.lon,
                    moveCamera = shouldMove,
                    animate = hasAutoCenteredOnUser,
                )
                if (shouldMove) hasAutoCenteredOnUser = true
            }
        } else if (!hasRequestedPermissionOnce) {
            hasRequestedPermissionOnce = true
            locationPermissionLauncher.launch(
                arrayOf(
                    Manifest.permission.ACCESS_FINE_LOCATION,
                    Manifest.permission.ACCESS_COARSE_LOCATION,
                )
            )
        }
    }

    // Keep user's live GPS marker continuously updated while viewing the Map
    DisposableEffect(context, isTabActive, hasLocationPermission, hasExplicitMapFocus) {
        if (!isTabActive || !hasLocationPermission) {
            onDispose { }
        } else {
            val manager = context.getSystemService(android.content.Context.LOCATION_SERVICE) as? LocationManager
            val listener = object : LocationListener {
                override fun onLocationChanged(location: Location) {
                    if (!MapGeoJsonBuilder.isValidCoordinate(location.latitude, location.longitude)) return
                    val shouldMove = !hasExplicitMapFocus && !hasAutoCenteredOnUser
                    viewModel.onUserLocationUpdated(
                        lat = location.latitude,
                        lon = location.longitude,
                        moveCamera = shouldMove,
                    )
                    if (shouldMove) hasAutoCenteredOnUser = true
                }

                @Deprecated("Deprecated in Java")
                override fun onStatusChanged(provider: String?, status: Int, extras: Bundle?) = Unit
                override fun onProviderEnabled(provider: String) = Unit
                override fun onProviderDisabled(provider: String) = Unit
            }

            if (manager != null) {
                registerLiveLocationUpdates(manager, listener)
            }

            onDispose {
                if (manager != null) {
                    runCatching { manager.removeUpdates(listener) }
                }
            }
        }
    }

    // Drive 6-second polling loop strictly while the map tab is visible AND RESUMED
    DisposableEffect(lifecycleOwner, viewModel, isTabActive) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_RESUME -> viewModel.setMapActive(isTabActive)
                Lifecycle.Event.ON_PAUSE -> viewModel.setMapActive(false)
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        if (isTabActive && lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) {
            viewModel.setMapActive(true)
        } else {
            viewModel.setMapActive(false)
        }
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            viewModel.setMapActive(false)
        }
    }

    val filteredStops = remember(uiState.visibleStops, uiState.filter, uiState.favoriteStopIds) {
        MapVehicleFilter.filterStops(
            stops = uiState.visibleStops,
            filterState = uiState.filter,
            favoriteStopIds = uiState.favoriteStopIds,
        )
    }

    val hasBottomSheet = uiState.selectedStop != null ||
        uiState.selectedVehicle != null ||
        uiState.selectedBikeshareStation != null
    val canExpandSheet = uiState.selectedStop != null || uiState.selectedVehicle != null
    var isBottomSheetExpanded by remember { mutableStateOf(false) }
    var isFollowingSelectedVehicle by remember { mutableStateOf(false) }
    var topOverlayHeightPx by remember { mutableIntStateOf(0) }
    var bottomSheetHeightPx by remember { mutableIntStateOf(0) }

    val rootView = LocalView.current
    val density = LocalDensity.current
    val navBarBottomPx = WindowInsets.navigationBars.getBottom(density)
    val pillClearancePx = with(density) { FLOATING_BOTTOM_NAV_CLEARANCE_DP.dp.roundToPx() }
    val minClearancePx = with(density) { MIN_HOST_BOTTOM_CLEARANCE_DP.dp.roundToPx() }
    val highlightedPillExtraPx = with(density) { 58.dp.roundToPx() }
    var alreadyInsetFromWindowBottomPx by remember { mutableIntStateOf(0) }

    val floatingOverlayBottomPaddingPx = computeFloatingOverlayBottomPaddingPx(
        navBarInsetPx = navBarBottomPx,
        pillClearancePx = pillClearancePx,
        minClearancePx = minClearancePx,
        alreadyInsetFromWindowBottomPx = alreadyInsetFromWindowBottomPx,
    )
    val floatingOverlayBottomPaddingDp = with(density) { floatingOverlayBottomPaddingPx.toDp() }
    val consumedNavBarPadding = PaddingValues(bottom = with(density) { navBarBottomPx.toDp() })

    val highlightedLiveVehicle = remember(uiState.allVehicles, uiState.highlightedVehicleId) {
        uiState.highlightedVehicleId?.let { vid ->
            uiState.allVehicles.firstOrNull { it.vehicleId == vid }
        }
    }
    val showHighlightedVehiclePill = !hasBottomSheet &&
        uiState.highlightedPolyline.isNotEmpty() &&
        !uiState.highlightedRouteShortName.isNullOrBlank()

    val selectedVehicleId = uiState.selectedVehicle?.vehicle?.vehicleId
    LaunchedEffect(selectedVehicleId) {
        isFollowingSelectedVehicle = selectedVehicleId != null
    }
    LaunchedEffect(hasBottomSheet, canExpandSheet) {
        if (!hasBottomSheet) {
            bottomSheetHeightPx = 0
            isBottomSheetExpanded = false
        } else if (!canExpandSheet) {
            isBottomSheetExpanded = false
        }
    }

    val effectiveBottomCameraPaddingPx = if (hasBottomSheet && bottomSheetHeightPx > 0) {
        bottomSheetHeightPx
    } else {
        floatingOverlayBottomPaddingPx
    }
    val effectiveAttributionBottomPaddingPx = when {
        hasBottomSheet && bottomSheetHeightPx > 0 -> bottomSheetHeightPx
        showHighlightedVehiclePill -> floatingOverlayBottomPaddingPx + highlightedPillExtraPx
        else -> floatingOverlayBottomPaddingPx
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .onGloballyPositioned { coords ->
                val windowHeight = rootView.height
                if (windowHeight > 0 && coords.size.height > 0) {
                    val bottomInWindow = (coords.positionInWindow().y + coords.size.height).roundToInt()
                    val inset = (windowHeight - bottomInWindow).coerceAtLeast(0)
                    if (inset != alreadyInsetFromWindowBottomPx) {
                        alreadyInsetFromWindowBottomPx = inset
                    }
                }
            },
    ) {
        // 1. Fullscreen MapLibre Native Canvas
        MapLibreTransitHost(
            isDarkTheme = isDarkTheme,
            isTabActive = isTabActive,
            stops = if (uiState.showStopsLayer) filteredStops else emptyList(),
            favoriteStopIds = uiState.favoriteStopIds,
            selectedStop = uiState.selectedStop?.stop,
            vehicles = uiState.filteredVehicles,
            selectedVehicleId = selectedVehicleId,
            highlightedRouteVehicleId = uiState.highlightedVehicleId,
            highlightedPolyline = uiState.highlightedPolyline,
            highlightedPolylineColorHex = uiState.highlightedPolylineColorHex,
            selectedVehicleStops = uiState.selectedVehicle?.stops ?: uiState.highlightedRouteStops,
            selectedVehicleRouteType = uiState.selectedVehicle?.vehicle?.routeType ?: uiState.highlightedRouteType,
            selectedVehicleRouteShortName = uiState.selectedVehicle?.vehicle?.routeShortName ?: uiState.highlightedRouteShortName,
            cameraTarget = uiState.cameraTarget,
            userLocation = uiState.userLocation,
            showBikeshareLayer = uiState.showBikeshareLayer,
            bikeshareStations = uiState.bikeshareStations,
            followSelectedVehicle = isFollowingSelectedVehicle && selectedVehicleId != null,
            topCameraPaddingPx = topOverlayHeightPx,
            bottomCameraPaddingPx = effectiveBottomCameraPaddingPx,
            attributionBottomPaddingPx = effectiveAttributionBottomPaddingPx,
            onViewportChanged = viewModel::onViewportChanged,
            onStopClick = { stopId ->
                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                viewModel.onStopClicked(stopId)
            },
            onVehicleClick = { vehicleId ->
                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                isFollowingSelectedVehicle = true
                viewModel.onVehicleClicked(vehicleId, focusCamera = true)
            },
            onBikeshareStationClick = { stationId ->
                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                viewModel.onBikeshareStationClicked(stationId)
            },
            onMapCoordinateClick = viewModel::onMapCoordinateClicked,
            onUserMapGesture = { isFollowingSelectedVehicle = false },
            modifier = Modifier.fillMaxSize(),
        )

        // 2. Top Floating Material 3 Filter Strip + Quick Map Search + 1-Tap Schedule Update Banner
        BackHandler(enabled = uiState.isMapSearchOpen) {
            viewModel.onCloseMapSearch()
        }
        BackHandler(enabled = hasBottomSheet && !uiState.isMapSearchOpen) {
            if (isBottomSheetExpanded) {
                isBottomSheetExpanded = false
            } else {
                viewModel.onDismissBottomSheet()
            }
        }

        Column(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .fillMaxWidth()
                .statusBarsPadding()
                .padding(top = 6.dp)
                .onGloballyPositioned { coords -> topOverlayHeightPx = coords.size.height },
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            if (uiState.isMapSearchOpen) {
                MapQuickSearchOverlay(
                    query = uiState.mapSearchQuery,
                    routeMatches = uiState.mapSearchRouteMatches,
                    stopMatches = uiState.mapSearchStopMatches,
                    onQueryChange = viewModel::onMapSearchQueryChanged,
                    onSelectRoute = { shortName ->
                        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        viewModel.onMapSearchSelectRoute(shortName)
                    },
                    onSelectStop = { group ->
                        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        viewModel.onMapSearchSelectStop(group)
                    },
                    onClose = viewModel::onCloseMapSearch,
                    modifier = Modifier.padding(horizontal = 12.dp),
                )
            } else {
                val availableCategories = remember(uiState.allVehicles, uiState.filter.category) {
                    MapVehicleFilter.availableCategories(
                        vehicles = uiState.allVehicles,
                        currentSelection = uiState.filter.category,
                    )
                }
                MapFilterChipStrip(
                    filter = uiState.filter,
                    showStopsLayer = uiState.showStopsLayer,
                    hasBikeshareInRegion = uiState.hasBikeshareInRegion,
                    showBikeshareLayer = uiState.showBikeshareLayer,
                    availableCategories = availableCategories,
                    onOpenSearch = {
                        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        viewModel.onOpenMapSearch()
                    },
                    onSelectCategory = viewModel::onSelectFilterCategory,
                    onClearRouteFilter = viewModel::onClearRouteFilter,
                    onToggleStopsLayer = {
                        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        viewModel.onToggleStopsLayer()
                    },
                    onToggleBikeshareLayer = {
                        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        viewModel.onToggleBikeshareLayer()
                    },
                )
            }

            AnimatedVisibility(
                visible = uiState.hasScheduleUpdateBanner || uiState.scheduleUpdateProgressPct != null,
                enter = fadeIn(),
                exit = fadeOut(),
                modifier = Modifier.padding(horizontal = 12.dp),
            ) {
                MapScheduleUpdateBanner(
                    sizeBytes = uiState.scheduleUpdateSizeBytes,
                    progressPct = uiState.scheduleUpdateProgressPct,
                    onUpdateClick = {
                        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        viewModel.onTriggerScheduleUpdateFromMap()
                    },
                    onDismiss = viewModel::onDismissScheduleUpdateBanner,
                )
            }
        }

        // 2b. Highlighted Vehicle Mini-Pill when the bottom sheet was swiped down
        // Tapping reopens the vehicle's live stop list; tapping [X] clears the route polyline.
        AnimatedVisibility(
            visible = showHighlightedVehiclePill,
            enter = slideInVertically(initialOffsetY = { it / 2 }) + fadeIn(animationSpec = tween(200)),
            exit = slideOutVertically(targetOffsetY = { it / 2 }) + fadeOut(animationSpec = tween(160)),
            modifier = Modifier
                .align(Alignment.BottomStart)
                .padding(
                    start = 14.dp,
                    end = 88.dp,
                    bottom = floatingOverlayBottomPaddingDp,
                ),
        ) {
            val shortName = uiState.highlightedRouteShortName.orEmpty()
            val routeType = highlightedLiveVehicle?.routeType
                ?: uiState.highlightedRouteType
                ?: RouteType.BUS
            val headsign = highlightedLiveVehicle?.headsign
                ?.takeIf { it.isNotBlank() }
                ?: uiState.highlightedRouteHeadsign
            MapHighlightedVehiclePill(
                routeShortName = shortName,
                routeType = routeType,
                routeColorHex = uiState.highlightedPolylineColorHex,
                headsign = headsign,
                delaySeconds = highlightedLiveVehicle?.delaySeconds,
                isRealtime = highlightedLiveVehicle?.source == VehiclePositionSource.LIVE_GPS,
                onReopen = {
                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    viewModel.onReopenHighlightedVehicle()
                },
                onClear = {
                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    viewModel.onClearPolyline()
                },
            )
        }

        // 3. Tucked Floating Action Controls above the Floating Pill Bottom Bar
        // Smoothly slide and fade out while a bottom sheet is open so controls never collide.
        AnimatedVisibility(
            visible = !hasBottomSheet,
            enter = slideInVertically(initialOffsetY = { it / 2 }) + fadeIn(animationSpec = tween(200)),
            exit = slideOutVertically(targetOffsetY = { it / 2 }) + fadeOut(animationSpec = tween(160)),
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(
                    end = 16.dp,
                    bottom = floatingOverlayBottomPaddingDp,
                ),
        ) {
            MapFloatingActionControls(
                showClearPolyline = uiState.highlightedPolyline.isNotEmpty() && uiState.highlightedRouteShortName.isNullOrBlank(),
                showGoHome = onNavigateHomeFromCurrentLocation != null,
                isDarkTheme = isDarkTheme,
                onToggleMapTheme = onToggleMapTheme?.let { toggle ->
                    {
                        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        toggle()
                    }
                },
                onClearPolyline = viewModel::onClearPolyline,
                onGoHome = {
                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    onNavigateHomeFromCurrentLocation?.invoke()
                },
                onSwitchRegion = { showRegionSwitcher = true },
                onMyLocation = {
                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    val granted = hasLocationPermission(context)
                    hasLocationPermission = granted
                    if (!granted) {
                        pendingRecenterAfterGrant = true
                        locationPermissionLauncher.launch(
                            arrayOf(
                                Manifest.permission.ACCESS_FINE_LOCATION,
                                Manifest.permission.ACCESS_COARSE_LOCATION,
                            )
                        )
                        return@MapFloatingActionControls
                    }
                    val loc = onRequestUserLocation?.invoke()
                        ?: readBestLastKnownLocation(context)
                        ?: uiState.userLocation
                    if (loc != null) {
                        hasAutoCenteredOnUser = true
                        viewModel.onRecenterToUserLocation(loc.lat, loc.lon)
                    } else {
                        viewModel.onRecenterToActiveRegion()
                    }
                },
            )
        }

        // 4. Contextual Bottom Sheet (Stop Detail, Vehicle Detail, or Bikeshare Station)
        // Tucked cleanly above the Floating Pill Bottom Navigation bar so action buttons never collide.
        val sheetKey: String? = when {
            uiState.selectedStop != null -> "stop_${uiState.selectedStop!!.stop.stopId}"
            uiState.selectedVehicle != null -> "vehicle_${uiState.selectedVehicle!!.vehicle.vehicleId}"
            uiState.selectedBikeshareStation != null -> "bike_${uiState.selectedBikeshareStation!!.stationId}"
            else -> null
        }
        AnimatedVisibility(
            visible = hasBottomSheet,
            enter = slideInVertically(initialOffsetY = { it }) + fadeIn(),
            exit = slideOutVertically(targetOffsetY = { it }) + fadeOut(),
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .onGloballyPositioned { coords ->
                    if (hasBottomSheet && !isBottomSheetExpanded) {
                        bottomSheetHeightPx = coords.size.height
                    }
                }
                .padding(
                    start = if (isBottomSheetExpanded) 0.dp else 10.dp,
                    end = if (isBottomSheetExpanded) 0.dp else 10.dp,
                    bottom = floatingOverlayBottomPaddingDp,
                )
                .consumeWindowInsets(consumedNavBarPadding),
        ) {
            ExpandableDismissibleSheetContainer(
                sheetKey = sheetKey,
                canExpand = canExpandSheet,
                isExpanded = isBottomSheetExpanded,
                onExpandedChange = { next ->
                    if (next != isBottomSheetExpanded) {
                        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    }
                    isBottomSheetExpanded = next
                },
                onDismiss = {
                    isBottomSheetExpanded = false
                    viewModel.onDismissBottomSheet()
                },
                modifier = if (isBottomSheetExpanded) {
                    Modifier
                } else {
                    Modifier.clip(RoundedCornerShape(24.dp))
                },
            ) {
                AnimatedContent(
                    targetState = Triple(
                        uiState.selectedStop,
                        uiState.selectedVehicle,
                        uiState.selectedBikeshareStation,
                    ),
                    contentKey = { (stop, vehicle, bike) ->
                        when {
                            stop != null -> "stop_${stop.stop.stopId}"
                            vehicle != null -> "vehicle_${vehicle.vehicle.vehicleId}"
                            bike != null -> "bike_${bike.stationId}"
                            else -> "none"
                        }
                    },
                    label = "map_bottom_sheet_content",
                ) { (selectedStop, selectedVehicle, selectedBikeshare) ->
                    when {
                        selectedStop != null -> StopDetailBottomSheet(
                            detail = selectedStop,
                            onToggleFavorite = { stop ->
                                haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                viewModel.onToggleFavoriteStop(stop)
                            },
                            onNavigateFromStop = { stop -> onNavigateFromStop(uiState.activeRegionId, stop) },
                            onNavigateToStop = { stop -> onNavigateToStop(uiState.activeRegionId, stop) },
                            onNavigateHomeFromStop = onNavigateHomeFromStop?.let { cb ->
                                { stop -> cb(uiState.activeRegionId, stop) }
                            },
                            onOpenDepartures = { stop -> onOpenDepartures(uiState.activeRegionId, stop) },
                            onDismiss = {
                                isBottomSheetExpanded = false
                                viewModel.onDismissBottomSheet()
                            },
                            isExpanded = isBottomSheetExpanded,
                            onToggleExpand = {
                                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                isBottomSheetExpanded = !isBottomSheetExpanded
                            },
                        )
                        selectedVehicle != null -> VehicleDetailBottomSheet(
                            detail = selectedVehicle,
                            onFilterThisLine = { line ->
                                viewModel.onSelectRouteFilter(line)
                            },
                            onDismiss = {
                                isBottomSheetExpanded = false
                                viewModel.onDismissBottomSheet()
                            },
                            isExpanded = isBottomSheetExpanded,
                            onToggleExpand = {
                                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                isBottomSheetExpanded = !isBottomSheetExpanded
                            },
                        )
                        selectedBikeshare != null -> BikeshareStationBottomSheet(
                            station = selectedBikeshare,
                            onDismiss = {
                                isBottomSheetExpanded = false
                                viewModel.onDismissBottomSheet()
                            },
                        )
                    }
                }
            }
        }
    }

    // 5. Region Viewport Switcher Sheet
    if (showRegionSwitcher) {
        MapRegionSwitcherSheet(
            availableRegions = uiState.availableRegions,
            activeRegionId = uiState.activeRegionId,
            onSelectRegion = { regionId ->
                showRegionSwitcher = false
                viewModel.onSwitchRegion(regionId)
            },
            onDismiss = { showRegionSwitcher = false },
        )
    }
}
