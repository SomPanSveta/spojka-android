package dev.spojka.transit.feature.map

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.os.Bundle
import android.os.Looper
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DirectionsBus
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.ElectricCar
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.LayersClear
import androidx.compose.material.icons.rounded.MyLocation
import androidx.compose.material.icons.rounded.PedalBike
import androidx.compose.material.icons.rounded.Place
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.Train
import androidx.compose.material.icons.rounded.Tram
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.FloatingActionButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.InputChip
import androidx.compose.material3.InputChipDefaults
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SmallFloatingActionButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import kotlin.math.roundToInt
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.spojka.transit.core.database.region.StopGroup
import dev.spojka.transit.core.model.RouteType
import dev.spojka.transit.core.model.Stop
import dev.spojka.transit.core.model.VehiclePositionSource
import dev.spojka.transit.core.ui.components.DelayBadge
import dev.spojka.transit.core.ui.components.LineBadge
import dev.spojka.transit.core.ui.theme.ContrastUtils
import org.koin.androidx.compose.koinViewModel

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
@OptIn(ExperimentalMaterial3Api::class)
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
            val manager = context.getSystemService(Context.LOCATION_SERVICE) as? LocationManager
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
                MapFilterChipStrip(
                    filter = uiState.filter,
                    showStopsLayer = uiState.showStopsLayer,
                    hasBikeshareInRegion = uiState.hasBikeshareInRegion,
                    showBikeshareLayer = uiState.showBikeshareLayer,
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
            Column(
                horizontalAlignment = Alignment.End,
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                AnimatedVisibility(
                    visible = uiState.highlightedPolyline.isNotEmpty() && uiState.highlightedRouteShortName.isNullOrBlank(),
                    enter = fadeIn(),
                    exit = fadeOut(),
                ) {
                    SmallFloatingActionButton(
                        onClick = viewModel::onClearPolyline,
                        shape = CircleShape,
                        containerColor = MaterialTheme.colorScheme.errorContainer,
                        contentColor = MaterialTheme.colorScheme.onErrorContainer,
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.LayersClear,
                            contentDescription = stringResource(R.string.map_fab_clear_route),
                        )
                    }
                }

                if (onNavigateHomeFromCurrentLocation != null) {
                    SmallFloatingActionButton(
                        onClick = {
                            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            onNavigateHomeFromCurrentLocation()
                        },
                        shape = CircleShape,
                        containerColor = MaterialTheme.colorScheme.secondaryContainer,
                        contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                        elevation = FloatingActionButtonDefaults.elevation(defaultElevation = 4.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Home,
                            contentDescription = stringResource(R.string.map_fab_go_home),
                        )
                    }
                }

                SmallFloatingActionButton(
                    onClick = { showRegionSwitcher = true },
                    shape = CircleShape,
                    containerColor = MaterialTheme.colorScheme.surface,
                    contentColor = MaterialTheme.colorScheme.onSurface,
                    elevation = FloatingActionButtonDefaults.elevation(defaultElevation = 4.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Public,
                        contentDescription = stringResource(R.string.map_fab_switch_region),
                    )
                }

                FloatingActionButton(
                    onClick = {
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
                            return@FloatingActionButton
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
                    shape = RoundedCornerShape(18.dp),
                    containerColor = MaterialTheme.colorScheme.primaryContainer,
                    contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                    elevation = FloatingActionButtonDefaults.elevation(defaultElevation = 6.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.MyLocation,
                        contentDescription = stringResource(R.string.map_fab_my_location),
                    )
                }
            }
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
        ModalBottomSheet(
            onDismissRequest = { showRegionSwitcher = false },
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .padding(bottom = 24.dp),
            ) {
                Text(
                    text = stringResource(R.string.map_switch_region_title),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp),
                )
                uiState.availableRegions.forEach { option ->
                    val isSelected = option.regionId == uiState.activeRegionId
                    ListItem(
                        headlineContent = {
                            Text(
                                text = option.displayName,
                                fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal,
                            )
                        },
                        supportingContent = if (option.isInstalled) {
                            { Text(stringResource(R.string.map_region_installed_tag)) }
                        } else {
                            null
                        },
                        trailingContent = if (isSelected) {
                            {
                                Icon(
                                    imageVector = Icons.Rounded.Check,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                )
                            }
                        } else {
                            null
                        },
                        modifier = Modifier.clickable {
                            showRegionSwitcher = false
                            viewModel.onSwitchRegion(option.regionId)
                        },
                    )
                }
            }
        }
    }
}

@Composable
private fun MapFilterChipStrip(
    filter: MapFilterState,
    showStopsLayer: Boolean,
    hasBikeshareInRegion: Boolean,
    showBikeshareLayer: Boolean,
    onOpenSearch: () -> Unit,
    onSelectCategory: (MapFilterCategory) -> Unit,
    onClearRouteFilter: () -> Unit,
    onToggleStopsLayer: () -> Unit,
    onToggleBikeshareLayer: () -> Unit,
) {
    LazyRow(
        modifier = Modifier.fillMaxWidth(),
        contentPadding = PaddingValues(horizontal = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        item(key = "map_quick_search_btn") {
            Surface(
                modifier = Modifier
                    .size(34.dp)
                    .clickable(role = Role.Button, onClick = onOpenSearch),
                shape = CircleShape,
                color = MaterialTheme.colorScheme.surface.copy(alpha = 0.95f),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.65f)),
                shadowElevation = 3.dp,
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = Icons.Rounded.Search,
                        contentDescription = stringResource(R.string.map_search_button_cd),
                        tint = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.size(18.dp),
                    )
                }
            }
        }

        if (!filter.routeShortName.isNullOrBlank()) {
            item(key = "active_route_filter") {
                InputChip(
                    selected = true,
                    onClick = onClearRouteFilter,
                    label = {
                        Text(
                            text = stringResource(R.string.map_filter_line_chip, filter.routeShortName),
                            fontWeight = FontWeight.Bold,
                        )
                    },
                    trailingIcon = {
                        Icon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = stringResource(R.string.map_close),
                            modifier = Modifier.size(16.dp),
                        )
                    },
                    colors = InputChipDefaults.inputChipColors(
                        selectedContainerColor = MaterialTheme.colorScheme.primary,
                        selectedLabelColor = MaterialTheme.colorScheme.onPrimary,
                        selectedTrailingIconColor = MaterialTheme.colorScheme.onPrimary,
                    ),
                    border = InputChipDefaults.inputChipBorder(
                        enabled = true,
                        selected = true,
                        selectedBorderColor = MaterialTheme.colorScheme.primary,
                        selectedBorderWidth = 1.dp,
                    ),
                )
            }
        }

        val chips: List<Triple<MapFilterCategory, Int, ImageVector?>> = listOf(
            Triple(MapFilterCategory.ALL, R.string.map_filter_all, null),
            Triple(MapFilterCategory.TRAM, R.string.map_filter_tram, Icons.Rounded.Tram),
            Triple(MapFilterCategory.BUS, R.string.map_filter_bus, Icons.Rounded.DirectionsBus),
            Triple(MapFilterCategory.TROLLEYBUS, R.string.map_filter_trolleybus, Icons.Rounded.ElectricCar),
            Triple(MapFilterCategory.RAIL, R.string.map_filter_rail, Icons.Rounded.Train),
            Triple(MapFilterCategory.FAVORITES, R.string.map_filter_favorites, Icons.Rounded.Star),
        )

        chips.forEach { (category, labelRes, icon) ->
            item(key = category.name) {
                val selected = filter.category == category
                val leadingIconVector = icon ?: if (selected) Icons.Rounded.Check else null
                FilterChip(
                    selected = selected,
                    onClick = { onSelectCategory(category) },
                    label = {
                        Text(
                            text = stringResource(labelRes),
                            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                            maxLines = 1,
                            softWrap = false,
                        )
                    },
                    leadingIcon = leadingIconVector?.let { vec ->
                        {
                            Icon(
                                imageVector = vec,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp),
                            )
                        }
                    },
                    colors = FilterChipDefaults.filterChipColors(
                        containerColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.94f),
                        labelColor = MaterialTheme.colorScheme.onSurface,
                        iconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                        selectedContainerColor = MaterialTheme.colorScheme.primary,
                        selectedLabelColor = MaterialTheme.colorScheme.onPrimary,
                        selectedLeadingIconColor = MaterialTheme.colorScheme.onPrimary,
                    ),
                    border = FilterChipDefaults.filterChipBorder(
                        enabled = true,
                        selected = selected,
                        borderColor = MaterialTheme.colorScheme.outline.copy(alpha = 0.65f),
                        borderWidth = 1.dp,
                        selectedBorderColor = MaterialTheme.colorScheme.primary,
                        selectedBorderWidth = 1.dp,
                    ),
                    elevation = FilterChipDefaults.filterChipElevation(
                        elevation = 3.dp,
                        pressedElevation = 4.dp,
                    ),
                )
            }
        }

        item(key = "stops_layer_toggle") {
            FilterChip(
                selected = showStopsLayer,
                onClick = onToggleStopsLayer,
                label = {
                    Text(
                        text = stringResource(R.string.map_filter_stops),
                        fontWeight = if (showStopsLayer) FontWeight.Bold else FontWeight.Medium,
                        maxLines = 1,
                        softWrap = false,
                    )
                },
                leadingIcon = {
                    Icon(
                        imageVector = Icons.Rounded.Place,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp),
                    )
                },
                colors = FilterChipDefaults.filterChipColors(
                    containerColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.94f),
                    labelColor = MaterialTheme.colorScheme.onSurface,
                    iconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                    selectedContainerColor = MaterialTheme.colorScheme.primary,
                    selectedLabelColor = MaterialTheme.colorScheme.onPrimary,
                    selectedLeadingIconColor = MaterialTheme.colorScheme.onPrimary,
                ),
                border = FilterChipDefaults.filterChipBorder(
                    enabled = true,
                    selected = showStopsLayer,
                    borderColor = MaterialTheme.colorScheme.outline.copy(alpha = 0.65f),
                    borderWidth = 1.dp,
                    selectedBorderColor = MaterialTheme.colorScheme.primary,
                    selectedBorderWidth = 1.dp,
                ),
                elevation = FilterChipDefaults.filterChipElevation(
                    elevation = 3.dp,
                    pressedElevation = 4.dp,
                ),
            )
        }

        if (hasBikeshareInRegion) {
            item(key = "bikeshare_layer_toggle") {
                val bikeshareTeal = Color(0xFF00695C)
                FilterChip(
                    selected = showBikeshareLayer,
                    onClick = onToggleBikeshareLayer,
                    label = {
                        Text(
                            text = stringResource(R.string.map_filter_bikeshare),
                            fontWeight = if (showBikeshareLayer) FontWeight.Bold else FontWeight.Medium,
                            maxLines = 1,
                            softWrap = false,
                        )
                    },
                    leadingIcon = {
                        Icon(
                            imageVector = Icons.Rounded.PedalBike,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp),
                        )
                    },
                    colors = FilterChipDefaults.filterChipColors(
                        containerColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.94f),
                        labelColor = MaterialTheme.colorScheme.onSurface,
                        iconColor = bikeshareTeal,
                        selectedContainerColor = bikeshareTeal,
                        selectedLabelColor = Color.White,
                        selectedLeadingIconColor = Color.White,
                    ),
                    border = FilterChipDefaults.filterChipBorder(
                        enabled = true,
                        selected = showBikeshareLayer,
                        borderColor = MaterialTheme.colorScheme.outline.copy(alpha = 0.65f),
                        borderWidth = 1.dp,
                        selectedBorderColor = bikeshareTeal,
                        selectedBorderWidth = 1.dp,
                    ),
                    elevation = FilterChipDefaults.filterChipElevation(
                        elevation = 3.dp,
                        pressedElevation = 4.dp,
                    ),
                )
            }
        }
    }
}

@Composable
private fun MapHighlightedVehiclePill(
    routeShortName: String,
    routeType: RouteType,
    routeColorHex: String?,
    headsign: String?,
    delaySeconds: Int?,
    isRealtime: Boolean,
    onReopen: () -> Unit,
    onClear: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier = modifier
            .defaultMinSize(minHeight = 48.dp)
            .clickable(
                role = Role.Button,
                onClickLabel = stringResource(R.string.map_reopen_vehicle_cd),
                onClick = onReopen,
            ),
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.97f),
        shadowElevation = 6.dp,
        tonalElevation = 3.dp,
    ) {
        Row(
            modifier = Modifier.padding(start = 10.dp, end = 4.dp, top = 6.dp, bottom = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            LineBadge(
                routeShortName = routeShortName,
                routeType = routeType,
                routeColorHex = routeColorHex,
                showModeIcon = true,
            )
            Column(modifier = Modifier.weight(1f, fill = false)) {
                Text(
                    text = headsign?.takeIf { it.isNotBlank() }
                        ?: stringResource(R.string.map_filter_line_chip, routeShortName),
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (isRealtime && delaySeconds != null) {
                DelayBadge(
                    delaySeconds = delaySeconds,
                    isRealtime = true,
                )
            }
            IconButton(
                onClick = onClear,
                modifier = Modifier.size(38.dp),
            ) {
                Icon(
                    imageVector = Icons.Rounded.Close,
                    contentDescription = stringResource(R.string.map_fab_clear_route),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(18.dp),
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun MapQuickSearchOverlay(
    query: String,
    routeMatches: List<MapRouteSearchMatch>,
    stopMatches: List<StopGroup>,
    onQueryChange: (String) -> Unit,
    onSelectRoute: (String) -> Unit,
    onSelectStop: (StopGroup) -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val focusRequester = remember { FocusRequester() }
    val focusManager = LocalFocusManager.current

    LaunchedEffect(Unit) {
        runCatching { focusRequester.requestFocus() }
    }

    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.98f),
        shadowElevation = 8.dp,
        tonalElevation = 3.dp,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            OutlinedTextField(
                value = query,
                onValueChange = onQueryChange,
                singleLine = true,
                placeholder = {
                    Text(
                        text = stringResource(R.string.map_search_placeholder),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                },
                leadingIcon = {
                    Icon(
                        imageVector = Icons.Rounded.Search,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(20.dp),
                    )
                },
                trailingIcon = {
                    IconButton(
                        onClick = {
                            if (query.isNotEmpty()) {
                                onQueryChange("")
                            } else {
                                focusManager.clearFocus()
                                onClose()
                            }
                        },
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = stringResource(R.string.map_close),
                            modifier = Modifier.size(18.dp),
                        )
                    }
                },
                shape = RoundedCornerShape(12.dp),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(
                    onSearch = {
                        when {
                            routeMatches.isNotEmpty() && query.trim().length <= 4 -> {
                                focusManager.clearFocus()
                                onSelectRoute(routeMatches.first().routeShortName)
                            }
                            stopMatches.isNotEmpty() -> {
                                focusManager.clearFocus()
                                onSelectStop(stopMatches.first())
                            }
                            routeMatches.isNotEmpty() -> {
                                focusManager.clearFocus()
                                onSelectRoute(routeMatches.first().routeShortName)
                            }
                        }
                    },
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .focusRequester(focusRequester),
            )

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 260.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                if (routeMatches.isNotEmpty()) {
                    Text(
                        text = stringResource(R.string.map_search_active_lines),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.padding(horizontal = 4.dp),
                    )
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        routeMatches.forEach { match ->
                            Surface(
                                modifier = Modifier.clickable(role = Role.Button) {
                                    focusManager.clearFocus()
                                    onSelectRoute(match.routeShortName)
                                },
                                shape = RoundedCornerShape(10.dp),
                                color = MaterialTheme.colorScheme.surfaceContainerLow,
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                ) {
                                    LineBadge(
                                        routeShortName = match.routeShortName,
                                        routeType = match.routeType,
                                    )
                                    Text(
                                        text = stringResource(R.string.map_search_vehicle_count, match.activeVehicleCount),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            }
                        }
                    }
                }

                if (stopMatches.isNotEmpty()) {
                    if (routeMatches.isNotEmpty()) {
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                    }
                    Text(
                        text = stringResource(R.string.map_search_stops),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.padding(horizontal = 4.dp),
                    )
                    stopMatches.forEach { group ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .defaultMinSize(minHeight = 44.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .clickable(role = Role.Button) {
                                    focusManager.clearFocus()
                                    onSelectStop(group)
                                }
                                .padding(horizontal = 8.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Place,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(18.dp),
                            )
                            Text(
                                text = group.primaryStop.stopName,
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.Medium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f),
                            )
                        }
                    }
                }

                if (query.trim().length >= 2 && routeMatches.isEmpty() && stopMatches.isEmpty()) {
                    Text(
                        text = stringResource(R.string.map_search_no_results),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 4.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun MapScheduleUpdateBanner(
    sizeBytes: Long?,
    progressPct: Int?,
    onUpdateClick: () -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val sizeMb = sizeBytes?.takeIf { it > 0L }?.let { ((it + 524_288L) / 1_048_576L).toInt().coerceAtLeast(1) }
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.97f),
        shadowElevation = 4.dp,
        tonalElevation = 2.dp,
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 12.dp, end = 6.dp, top = 6.dp, bottom = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            if (progressPct != null) {
                CircularProgressIndicator(
                    modifier = Modifier.size(18.dp),
                    strokeWidth = 2.2.dp,
                )
                Text(
                    text = stringResource(R.string.map_update_banner_progress, progressPct.coerceIn(0, 100)),
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.Medium,
                    modifier = Modifier.weight(1f),
                )
            } else {
                Icon(
                    imageVector = Icons.Rounded.Download,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(18.dp),
                )
                Text(
                    text = if (sizeMb != null) {
                        stringResource(R.string.map_update_banner_title_size, sizeMb)
                    } else {
                        stringResource(R.string.map_update_banner_title)
                    },
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                FilledTonalButton(
                    onClick = onUpdateClick,
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 0.dp),
                    shape = RoundedCornerShape(10.dp),
                ) {
                    Text(
                        text = stringResource(R.string.map_update_banner_action),
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Bold,
                    )
                }
                IconButton(
                    onClick = onDismiss,
                    modifier = Modifier.size(32.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Close,
                        contentDescription = stringResource(R.string.map_close),
                        modifier = Modifier.size(16.dp),
                    )
                }
            }
        }
    }
}

private fun hasLocationPermission(context: Context): Boolean {
    val hasFine = ContextCompat.checkSelfPermission(
        context,
        Manifest.permission.ACCESS_FINE_LOCATION,
    ) == PackageManager.PERMISSION_GRANTED
    val hasCoarse = ContextCompat.checkSelfPermission(
        context,
        Manifest.permission.ACCESS_COARSE_LOCATION,
    ) == PackageManager.PERMISSION_GRANTED
    return hasFine || hasCoarse
}

@SuppressLint("MissingPermission")
private fun registerLiveLocationUpdates(
    manager: LocationManager,
    listener: LocationListener,
) {
    val providers = listOf(LocationManager.GPS_PROVIDER, LocationManager.NETWORK_PROVIDER)
    providers.forEach { provider ->
        runCatching {
            if (manager.isProviderEnabled(provider)) {
                manager.requestLocationUpdates(
                    provider,
                    5_000L,
                    5f,
                    listener,
                    Looper.getMainLooper(),
                )
            }
        }
    }
}

@SuppressLint("MissingPermission")
private fun readBestLastKnownLocation(context: Context): GeoPoint? {
    if (!hasLocationPermission(context)) return null

    val manager = context.getSystemService(Context.LOCATION_SERVICE) as? LocationManager ?: return null
    val providers = runCatching { manager.getProviders(true) }.getOrDefault(emptyList())
    val best = providers
        .mapNotNull { provider -> runCatching { manager.getLastKnownLocation(provider) }.getOrNull() }
        .minByOrNull { it.accuracy }
        ?: return null

    return if (MapGeoJsonBuilder.isValidCoordinate(best.latitude, best.longitude)) {
        GeoPoint(best.latitude, best.longitude)
    } else {
        null
    }
}

/**
 * Non-modal 3-state bottom sheet wrapper (`Half` <-> `Full Screen`, and `Half` -> `Dismissed`):
 * - Drag UP from half-screen (or tap the handle) to expand to full screen.
 * - Drag DOWN from full screen to collapse back to half-screen (or drag far down to dismiss).
 * - Drag DOWN from half-screen to smoothly dismiss.
 * Keeps the interactive map above fully touchable in half-screen mode and cooperates seamlessly
 * with inner `LazyColumn` scrolling via [NestedScrollConnection].
 */
@Composable
private fun ExpandableDismissibleSheetContainer(
    sheetKey: String?,
    canExpand: Boolean,
    isExpanded: Boolean,
    onExpandedChange: (Boolean) -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    val density = LocalDensity.current
    val expandDistancePx = with(density) { 56.dp.toPx() }
    val collapseDistancePx = with(density) { 72.dp.toPx() }
    val dismissDistancePx = with(density) { 88.dp.toPx() }
    val expandVelocityPx = with(density) { 700.dp.toPx() }
    val dismissVelocityPx = with(density) { 850.dp.toPx() }
    val coroutineScope = rememberCoroutineScope()
    val offsetY = remember { Animatable(0f) }
    var sheetHeightPx by remember { mutableIntStateOf(0) }
    var dismissed by remember { mutableStateOf(false) }

    // Only reset drag offset when a NEW non-null sheet opens; when dismissing (sheetKey -> null),
    // keep offsetY at its off-screen target so AnimatedVisibility never flickers the sheet back up.
    LaunchedEffect(sheetKey) {
        if (sheetKey != null) {
            dismissed = false
            if (offsetY.value != 0f) {
                offsetY.snapTo(0f)
            }
        }
    }

    fun settleOrTransition(velocityY: Float) {
        if (dismissed) return
        if (!isExpanded) {
            // Dragged UP from half-screen -> expand to full screen
            if (canExpand && (offsetY.value < -expandDistancePx || velocityY < -expandVelocityPx)) {
                coroutineScope.launch {
                    onExpandedChange(true)
                    offsetY.snapTo(0f)
                }
                return
            }
            // Dragged DOWN from half-screen -> dismiss
            val dynamicThreshold = if (sheetHeightPx > 0) {
                minOf(dismissDistancePx, sheetHeightPx * 0.28f)
            } else {
                dismissDistancePx
            }
            val shouldDismiss = offsetY.value > dynamicThreshold || velocityY > dismissVelocityPx
            coroutineScope.launch {
                if (shouldDismiss) {
                    dismissed = true
                    val targetY = (sheetHeightPx.takeIf { it > 0 } ?: 1000).toFloat()
                    offsetY.animateTo(
                        targetValue = targetY,
                        animationSpec = tween(durationMillis = 150),
                    )
                    onDismiss()
                } else {
                    offsetY.animateTo(
                        targetValue = 0f,
                        animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
                    )
                }
            }
        } else {
            // Dragged DOWN from full-screen -> dismiss directly if pulled very far, else collapse to half
            val directDismissThreshold = if (sheetHeightPx > 0) sheetHeightPx * 0.48f else dismissDistancePx * 3f
            val shouldDirectDismiss = offsetY.value > directDismissThreshold
            val shouldCollapse = offsetY.value > collapseDistancePx || velocityY > expandVelocityPx
            coroutineScope.launch {
                when {
                    shouldDirectDismiss -> {
                        dismissed = true
                        val targetY = (sheetHeightPx.takeIf { it > 0 } ?: 1200).toFloat()
                        offsetY.animateTo(
                            targetValue = targetY,
                            animationSpec = tween(durationMillis = 150),
                        )
                        onDismiss()
                    }
                    shouldCollapse -> {
                        onExpandedChange(false)
                        offsetY.snapTo(0f)
                    }
                    else -> {
                        offsetY.animateTo(
                            targetValue = 0f,
                            animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
                        )
                    }
                }
            }
        }
    }

    val nestedScrollConnection = remember(isExpanded, canExpand, expandDistancePx, dismissDistancePx) {
        object : NestedScrollConnection {
            override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
                if (available.y < 0f && offsetY.value > 0f) {
                    val newOffset = (offsetY.value + available.y).coerceAtLeast(0f)
                    val consumedY = newOffset - offsetY.value
                    coroutineScope.launch { offsetY.snapTo(newOffset) }
                    return Offset(0f, consumedY)
                }
                return Offset.Zero
            }

            override fun onPostScroll(
                consumed: Offset,
                available: Offset,
                source: NestedScrollSource,
            ): Offset {
                if (source != NestedScrollSource.UserInput) return Offset.Zero
                if (available.y > 0f) {
                    val newOffset = (offsetY.value + available.y).coerceAtLeast(0f)
                    coroutineScope.launch { offsetY.snapTo(newOffset) }
                    return Offset(0f, available.y)
                }
                return Offset.Zero
            }

            override suspend fun onPreFling(available: Velocity): Velocity {
                if (offsetY.value != 0f) {
                    settleOrTransition(available.y)
                    return available
                }
                return Velocity.Zero
            }

            override suspend fun onPostFling(consumed: Velocity, available: Velocity): Velocity {
                if (offsetY.value != 0f) {
                    settleOrTransition(available.y)
                    return available
                }
                return Velocity.Zero
            }
        }
    }

    val minOffset = if (!isExpanded && canExpand) -expandDistancePx * 2.2f else 0f
    val draggableState = rememberDraggableState { delta ->
        if (dismissed) return@rememberDraggableState
        val next = (offsetY.value + delta).coerceAtLeast(minOffset)
        coroutineScope.launch { offsetY.snapTo(next) }
    }

    Box(
        modifier = modifier
            .onGloballyPositioned { coords -> sheetHeightPx = coords.size.height }
            .offset { IntOffset(0, offsetY.value.roundToInt()) }
            .nestedScroll(nestedScrollConnection)
            .draggable(
                state = draggableState,
                orientation = Orientation.Vertical,
                onDragStopped = { velocity -> settleOrTransition(velocity) },
            ),
    ) {
        content()
    }
}
