package dev.spojka.transit

import android.Manifest
import android.annotation.SuppressLint
import android.app.Activity
import android.content.Context
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.os.Build
import android.os.CancellationSignal
import android.os.Looper
import android.os.SystemClock
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.DisposableEffect
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AccountTree
import androidx.compose.material.icons.rounded.DirectionsTransit
import androidx.compose.material.icons.rounded.Map
import androidx.compose.material.icons.rounded.MoreHoriz
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.spojka.transit.core.database.meta.AppSettings
import dev.spojka.transit.core.model.RegionDataStatus
import dev.spojka.transit.core.model.ShortcutType
import dev.spojka.transit.core.routing.RoutePlace
import dev.spojka.transit.core.ui.components.QuickRegionChipOption
import dev.spojka.transit.core.ui.components.ServiceAlertBanner
import dev.spojka.transit.core.ui.components.SkeletonList
import dev.spojka.transit.core.ui.locale.AppLanguage
import dev.spojka.transit.core.ui.locale.LocaleHelper
import dev.spojka.transit.core.ui.theme.SpojThemeMode
import dev.spojka.transit.data.gtfs.RegionRegistry
import dev.spojka.transit.feature.departures.DeparturesModeTab
import dev.spojka.transit.feature.departures.DeparturesScreen
import dev.spojka.transit.feature.departures.DeparturesViewModel
import dev.spojka.transit.feature.departures.LineTimetableViewModel
import dev.spojka.transit.feature.departures.TripTimelineViewModel
import dev.spojka.transit.feature.map.GeoPoint
import dev.spojka.transit.feature.map.MapNavArgs
import dev.spojka.transit.feature.map.MapThemePreference
import dev.spojka.transit.feature.map.MapViewModel
import dev.spojka.transit.feature.map.TransitMapScreen
import dev.spojka.transit.feature.regions.OfflineSchemasScreen
import dev.spojka.transit.feature.regions.OnboardingRegionPicker
import dev.spojka.transit.feature.regions.RegionsScreen
import dev.spojka.transit.feature.regions.RegionsViewModel
import dev.spojka.transit.feature.regions.SettingsScreen
import dev.spojka.transit.feature.regions.launchApkInstaller
import dev.spojka.transit.backup.SpojkaBackupCard
import dev.spojka.transit.billing.SpojkaPlusController
import dev.spojka.transit.billing.SpojkaPlusDialog
import dev.spojka.transit.billing.SpojkaPlusEntryCard
import dev.spojka.transit.core.model.EntitlementSnapshot
import dev.spojka.transit.pass.TransitPassCard
import dev.spojka.transit.update.AppAutoUpdateController
import dev.spojka.transit.update.AppUpdateDialog
import dev.spojka.transit.feature.search.ActiveRegionDownloadUi
import dev.spojka.transit.feature.search.ConnectionResultsViewModel
import dev.spojka.transit.feature.search.HomeSearchScreen
import dev.spojka.transit.feature.search.HomeSearchViewModel
import dev.spojka.transit.feature.search.PlaceSearchViewModel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull
import org.koin.androidx.compose.koinViewModel
import org.koin.compose.koinInject

enum class SpojRootTab {
    SEARCH,
    DEPARTURES,
    MAP,
    MORE,
}

enum class MoreSubTab {
    OVERVIEW,
    SCHEMAS,
    REGIONS,
    SETTINGS,
}

sealed interface SpojDeepLink {
    val requestId: Long

    data class Departures(
        val regionId: String,
        val stopId: String,
        override val requestId: Long = System.nanoTime(),
    ) : SpojDeepLink

    data class QuickRoute(
        val shortcutType: ShortcutType,
        override val requestId: Long = System.nanoTime(),
    ) : SpojDeepLink

    data class PinnedRoute(
        val pinnedRouteId: Long,
        override val requestId: Long = System.nanoTime(),
    ) : SpojDeepLink

    data class AppUpdate(
        override val requestId: Long = System.nanoTime(),
    ) : SpojDeepLink
}

/**
 * Complete Material 3 4-tab Bottom Navigation shell integrating Search, Departures,
 * MapLibre Map, and More (Service Alerts + Favorites + Regions Manager + Settings)
 * with seamless cross-tab handoffs, first-run Onboarding, and Glance Widget deep linking.
 */
@Composable
fun SpojAppShell(
    settings: AppSettings,
    deepLinkTarget: SpojDeepLink?,
    onDeepLinkConsumed: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var selectedTab by rememberSaveable { mutableStateOf(SpojRootTab.SEARCH) }
    var hasVisitedMap by rememberSaveable { mutableStateOf(false) }
    var moreSubTab by rememberSaveable { mutableStateOf(MoreSubTab.OVERVIEW) }
    var mapNavArgs by remember { mutableStateOf(MapNavArgs(recenterOnUserNonce = 1L)) }
    var mapOpenNonce by rememberSaveable { mutableLongStateOf(1L) }
    var onboardingDismissed by rememberSaveable { mutableStateOf(false) }
    var onboardingEntered by rememberSaveable { mutableStateOf(false) }
    var isDetectingOnboardingLocation by remember { mutableStateOf(false) }

    val regionRegistry: RegionRegistry = koinInject()
    val autoUpdateController: AppAutoUpdateController = koinInject()
    val spojkaPlusController: SpojkaPlusController = koinInject()
    val homeSearchViewModel: HomeSearchViewModel = koinViewModel()
    val placeSearchViewModel: PlaceSearchViewModel = koinViewModel()
    val connectionResultsViewModel: ConnectionResultsViewModel = koinViewModel()

    val departuresViewModel: DeparturesViewModel = koinViewModel()
    val tripTimelineViewModel: TripTimelineViewModel = koinViewModel()
    val lineTimetableViewModel: LineTimetableViewModel = koinViewModel()

    val mapViewModel: MapViewModel = koinViewModel()
    val regionsViewModel: RegionsViewModel = koinViewModel()
    val moreOverviewViewModel: MoreOverviewViewModel = koinViewModel()

    val regionsState by regionsViewModel.uiState.collectAsStateWithLifecycle()
    val homeState by homeSearchViewModel.uiState.collectAsStateWithLifecycle()
    val autoUpdateState by autoUpdateController.uiState.collectAsStateWithLifecycle()
    val spojkaPlusUiState by spojkaPlusController.uiState.collectAsStateWithLifecycle()
    val entitlementSnapshot by spojkaPlusController.snapshot.collectAsStateWithLifecycle()
    val languageTag = LocaleHelper.effectiveLanguageTag(AppLanguage.fromStored(settings.appLanguage))
    val shellContext = LocalContext.current
    val installedRegionOptions = remember(regionsState.enabledRegions, languageTag) {
        regionsState.enabledRegions
            .filter { it.isInstalled }
            .map { card ->
                QuickRegionChipOption(
                    regionId = card.definition.id,
                    displayName = card.definition.name.forLocale(languageTag),
                )
            }
    }
    val regionDisplayName: (String) -> String = remember(regionRegistry, languageTag) {
        { id -> regionRegistry.getById(id)?.definition?.name?.forLocale(languageTag) ?: id }
    }
    val activeRegionDisplayName = homeState.activeRegion?.regionId?.let(regionDisplayName)
        ?: regionsState.enabledRegions.firstOrNull { it.isActive }?.definition?.name?.forLocale(languageTag)
    val activeRegionDownload = remember(regionsState.progressMap, regionDisplayName) {
        regionsState.progressMap.values
            .firstOrNull {
                it.status == RegionDataStatus.DOWNLOADING || it.status == RegionDataStatus.IMPORTING
            }
            ?.let { p ->
                ActiveRegionDownloadUi(
                    regionName = regionDisplayName(p.regionId),
                    progressPercent = p.progressPercent,
                )
            }
    }

    LaunchedEffect(selectedTab) {
        if (selectedTab == SpojRootTab.MAP) {
            hasVisitedMap = true
        }
    }

    // Automatic silent GitHub Release check on app startup (github flavor only)
    LaunchedEffect(Unit) {
        if (BuildConfig.ENABLE_SELF_UPDATE) {
            autoUpdateController.checkOnStartupIfDue(force = false)
        }
    }

    LaunchedEffect(homeState.currentLocation) {
        val loc = homeState.currentLocation ?: return@LaunchedEffect
        departuresViewModel.onUserLocationAvailable(loc.lat, loc.lon)
        mapViewModel.onUserLocationUpdated(loc.lat, loc.lon, moveCamera = false)
    }

    // Handle incoming Glance Widget & Commute Watch deep links:
    //  - spojka://departures/{regionId}/{stopId}
    //  - spojka://route/home & spojka://route/work
    //  - spojka://route/pinned/{pinnedRouteId}
    LaunchedEffect(deepLinkTarget) {
        when (deepLinkTarget) {
            is SpojDeepLink.Departures -> {
                onboardingDismissed = true
                departuresViewModel.selectTab(DeparturesModeTab.BOARD)
                departuresViewModel.openStop(deepLinkTarget.regionId, deepLinkTarget.stopId)
                selectedTab = SpojRootTab.DEPARTURES
                onDeepLinkConsumed()
            }
            is SpojDeepLink.QuickRoute -> {
                onboardingDismissed = true
                selectedTab = SpojRootTab.SEARCH
                homeSearchViewModel.triggerPinnedShortcut(deepLinkTarget.shortcutType)
                onDeepLinkConsumed()
            }
            is SpojDeepLink.PinnedRoute -> {
                onboardingDismissed = true
                selectedTab = SpojRootTab.SEARCH
                withTimeoutOrNull(2_000L) {
                    homeSearchViewModel.uiState.first { state ->
                        state.pinnedRoutes.any { it.id == deepLinkTarget.pinnedRouteId }
                    }
                }
                homeSearchViewModel.launchPinnedRouteById(deepLinkTarget.pinnedRouteId)
                onDeepLinkConsumed()
            }
            is SpojDeepLink.AppUpdate -> {
                onboardingDismissed = true
                if (BuildConfig.ENABLE_SELF_UPDATE) {
                    autoUpdateController.checkOnStartupIfDue(force = true)
                }
                onDeepLinkConsumed()
            }
            null -> Unit
        }
    }

    LaunchedEffect(regionsState.hasLoadedInstalledRegions, regionsState.enabledRegions) {
        if (regionsState.hasLoadedInstalledRegions &&
            regionsState.enabledRegions.none { it.isInstalled } &&
            !onboardingDismissed
        ) {
            onboardingEntered = true
        }
    }

    val showOnboarding = onboardingEntered && !onboardingDismissed

    // Avoid flashing the Home screen ("no timetable" card) for a few frames on cold start while
    // the installed regions are still loading from Room — show a neutral background until known.
    if (!regionsState.hasLoadedInstalledRegions && !onboardingDismissed) {
        Box(
            modifier = modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.background),
        )
        return
    }

    if (showOnboarding) {
        val lifecycleOwner = LocalLifecycleOwner.current
        val activeCancelSignal = remember { mutableStateOf<CancellationSignal?>(null) }

        @SuppressLint("MissingPermission")
        fun tryReadBestOnboardingLocation() {
            val fine = ContextCompat.checkSelfPermission(
                shellContext,
                Manifest.permission.ACCESS_FINE_LOCATION,
            ) == PackageManager.PERMISSION_GRANTED
            val coarse = ContextCompat.checkSelfPermission(
                shellContext,
                Manifest.permission.ACCESS_COARSE_LOCATION,
            ) == PackageManager.PERMISSION_GRANTED
            if (!fine && !coarse) {
                isDetectingOnboardingLocation = false
                return
            }
            val lm = shellContext.getSystemService(Context.LOCATION_SERVICE) as? LocationManager
            if (lm == null) {
                isDetectingOnboardingLocation = false
                return
            }
            val best = listOfNotNull(
                runCatching { lm.getLastKnownLocation(LocationManager.GPS_PROVIDER) }.getOrNull(),
                runCatching { lm.getLastKnownLocation(LocationManager.NETWORK_PROVIDER) }.getOrNull(),
                runCatching { lm.getLastKnownLocation(LocationManager.PASSIVE_PROVIDER) }.getOrNull(),
            ).minByOrNull { it.accuracy }
            if (best != null) {
                homeSearchViewModel.onUserLocationUpdated(best.latitude, best.longitude)
                isDetectingOnboardingLocation = false
                return
            }
            // Cold GPS fallback: request a fresh single location fix (network first for fast indoor lock)
            val provider = when {
                runCatching { lm.isProviderEnabled(LocationManager.NETWORK_PROVIDER) }.getOrDefault(false) ->
                    LocationManager.NETWORK_PROVIDER
                runCatching { lm.isProviderEnabled(LocationManager.GPS_PROVIDER) }.getOrDefault(false) ->
                    LocationManager.GPS_PROVIDER
                else -> null
            }
            if (provider == null) {
                isDetectingOnboardingLocation = false
                return
            }
            isDetectingOnboardingLocation = true
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                activeCancelSignal.value?.cancel()
                val signal = CancellationSignal()
                activeCancelSignal.value = signal
                runCatching {
                    lm.getCurrentLocation(provider, signal, shellContext.mainExecutor) { loc ->
                        if (loc != null) {
                            homeSearchViewModel.onUserLocationUpdated(loc.latitude, loc.longitude)
                        }
                        isDetectingOnboardingLocation = false
                    }
                }.onFailure {
                    isDetectingOnboardingLocation = false
                }
            } else {
                @Suppress("DEPRECATION")
                runCatching {
                    lm.requestSingleUpdate(
                        provider,
                        object : LocationListener {
                            override fun onLocationChanged(loc: Location) {
                                homeSearchViewModel.onUserLocationUpdated(loc.latitude, loc.longitude)
                                isDetectingOnboardingLocation = false
                            }

                            // Abstract on API 26–29 (only default methods since API 30) — must be overridden
                            // or the platform throws AbstractMethodError when the provider state changes.
                            @Deprecated("Deprecated in Java")
                            override fun onStatusChanged(provider: String?, status: Int, extras: android.os.Bundle?) = Unit
                            override fun onProviderEnabled(provider: String) = Unit
                            override fun onProviderDisabled(provider: String) {
                                isDetectingOnboardingLocation = false
                            }
                        },
                        Looper.getMainLooper(),
                    )
                }.onFailure {
                    isDetectingOnboardingLocation = false
                }
            }
        }

        // Automatically detect location on first launch and the moment the user grants permission
        // in MainActivity's startup permission dialog (ON_RESUME).
        LaunchedEffect(Unit) {
            if (homeState.currentLocation == null) {
                tryReadBestOnboardingLocation()
            }
        }
        DisposableEffect(lifecycleOwner) {
            val observer = LifecycleEventObserver { _, event ->
                if (event == Lifecycle.Event.ON_RESUME && homeState.currentLocation == null) {
                    tryReadBestOnboardingLocation()
                }
            }
            lifecycleOwner.lifecycle.addObserver(observer)
            onDispose {
                lifecycleOwner.lifecycle.removeObserver(observer)
                activeCancelSignal.value?.cancel()
            }
        }

        val locationPermissionLauncher = rememberLauncherForActivityResult(
            contract = ActivityResultContracts.RequestMultiplePermissions(),
        ) { grants ->
            val granted = grants[Manifest.permission.ACCESS_FINE_LOCATION] == true ||
                grants[Manifest.permission.ACCESS_COARSE_LOCATION] == true
            if (granted) {
                tryReadBestOnboardingLocation()
            } else {
                isDetectingOnboardingLocation = false
            }
        }

        val detectedRegionId = homeState.currentLocation?.let { loc ->
            regionRegistry.findByCoordinates(loc.lat, loc.lon, onlyEnabled = true).firstOrNull()?.id
        }
        Scaffold(modifier = modifier.fillMaxSize()) { innerPadding ->
            OnboardingRegionPicker(
                enabledRegions = regionsState.enabledRegions,
                detectedRegionId = detectedRegionId,
                progressMap = regionsState.progressMap,
                onDownloadRegion = { regionId ->
                    regionsViewModel.requestDownloadOrUpdate(regionId, force = false, languageTag = languageTag)
                },
                onSkip = { onboardingDismissed = true },
                languageTag = languageTag,
                onDetectLocation = {
                    isDetectingOnboardingLocation = true
                    val hasPerm = ContextCompat.checkSelfPermission(
                        shellContext,
                        Manifest.permission.ACCESS_FINE_LOCATION,
                    ) == PackageManager.PERMISSION_GRANTED ||
                        ContextCompat.checkSelfPermission(
                            shellContext,
                            Manifest.permission.ACCESS_COARSE_LOCATION,
                        ) == PackageManager.PERMISSION_GRANTED
                    if (hasPerm) {
                        tryReadBestOnboardingLocation()
                    } else {
                        locationPermissionLauncher.launch(
                            arrayOf(
                                Manifest.permission.ACCESS_FINE_LOCATION,
                                Manifest.permission.ACCESS_COARSE_LOCATION,
                            )
                        )
                    }
                },
                isDetectingLocation = isDetectingOnboardingLocation,
                showLanguageSwitch = !LocaleHelper.isSystemLocaleSkOrCs(shellContext),
                onLanguageSelected = { newLang ->
                    // Persist to Room first; MainActivity's LaunchedEffect applies LocaleManager
                    // once Room emits the saved language, avoiding any write-vs-recreate race.
                    regionsViewModel.updateAppLanguage(newLang)
                },
                modifier = Modifier.padding(innerPadding),
            )
            regionsState.pendingCellularDownload?.let { pending ->
                androidx.compose.material3.AlertDialog(
                    onDismissRequest = regionsViewModel::dismissCellularDownload,
                    title = { Text(stringResource(dev.spojka.transit.core.ui.R.string.dialog_cellular_title)) },
                    text = {
                        Text(
                            stringResource(
                                dev.spojka.transit.core.ui.R.string.dialog_cellular_body,
                                pending.regionName,
                                dev.spojka.transit.feature.regions.RegionFormatters.formatBytes(pending.estimatedBytes),
                            )
                        )
                    },
                    confirmButton = {
                        androidx.compose.material3.Button(onClick = regionsViewModel::confirmCellularDownload) {
                            Text(stringResource(dev.spojka.transit.core.ui.R.string.dialog_cellular_confirm))
                        }
                    },
                    dismissButton = {
                        androidx.compose.material3.TextButton(onClick = regionsViewModel::dismissCellularDownload) {
                            Text(stringResource(dev.spojka.transit.core.ui.R.string.dialog_cancel))
                        }
                    },
                )
            }
        }
        return
    }

    val context = LocalContext.current
    val view = LocalView.current
    val haptics = LocalHapticFeedback.current
    val mainLifecycleOwner = LocalLifecycleOwner.current
    var lastPausedElapsedMs by rememberSaveable { mutableLongStateOf(0L) }

    // Refresh Departures (when in NOW mode) and Map live vehicles when returning from background >= 30s.
    DisposableEffect(mainLifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_PAUSE -> {
                    lastPausedElapsedMs = SystemClock.elapsedRealtime()
                }
                Lifecycle.Event.ON_RESUME -> {
                    val pausedAt = lastPausedElapsedMs
                    if (pausedAt > 0L) {
                        val backgroundMs = SystemClock.elapsedRealtime() - pausedAt
                        lastPausedElapsedMs = 0L
                        if (backgroundMs >= FOREGROUND_RESUME_REFRESH_THRESHOLD_MS) {
                            if (!departuresViewModel.uiState.value.isCustomTime) {
                                departuresViewModel.resetToNow()
                            }
                            if (hasVisitedMap) {
                                mapViewModel.refreshVehiclesOnce(forceFresh = true)
                            }
                        }
                    }
                }
                else -> Unit
            }
        }
        mainLifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            mainLifecycleOwner.lifecycle.removeObserver(observer)
        }
    }
    val systemDark = isSystemInDarkTheme()
    val isDarkAppTheme = when (SpojThemeMode.fromStored(settings.themeMode)) {
        SpojThemeMode.LIGHT -> false
        SpojThemeMode.DARK, SpojThemeMode.AMOLED -> true
        SpojThemeMode.SYSTEM -> systemDark
    }
    var mapThemeOverride by remember(shellContext) {
        mutableStateOf(MapThemePreference.read(shellContext))
    }
    val isMapDarkTheme = MapThemePreference.resolveIsDark(mapThemeOverride, isDarkAppTheme)
    // Match status bar icon contrast to actual map brightness on Map tab, and to app theme elsewhere.
    val useLightStatusBarIcons = if (selectedTab == SpojRootTab.MAP) {
        !isMapDarkTheme
    } else {
        !isDarkAppTheme
    }
    SideEffect {
        val window = (view.context as? Activity)?.window ?: return@SideEffect
        WindowCompat.getInsetsController(window, view).isAppearanceLightStatusBars = useLightStatusBarIcons
    }

    BackHandler(enabled = selectedTab != SpojRootTab.SEARCH) {
        selectedTab = SpojRootTab.SEARCH
    }

    Scaffold(
        modifier = modifier.fillMaxSize(),
        bottomBar = {
            SpojFloatingPillBottomBar(
                selectedTab = selectedTab,
                onSelectSearch = {
                    if (selectedTab != SpojRootTab.SEARCH) {
                        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    }
                    selectedTab = SpojRootTab.SEARCH
                },
                onSelectDepartures = {
                    if (selectedTab != SpojRootTab.DEPARTURES) {
                        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    }
                    selectedTab = SpojRootTab.DEPARTURES
                },
                onSelectMap = {
                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    mapOpenNonce++
                    mapNavArgs = MapNavArgs(recenterOnUserNonce = mapOpenNonce)
                    selectedTab = SpojRootTab.MAP
                },
                onSelectMore = {
                    if (selectedTab != SpojRootTab.MORE) {
                        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    }
                    selectedTab = SpojRootTab.MORE
                },
            )
        },
    ) { innerPadding ->
        val layoutDirection = LocalLayoutDirection.current
        val topAndHorizontalSafePadding = PaddingValues(
            start = innerPadding.calculateStartPadding(layoutDirection),
            top = innerPadding.calculateTopPadding(),
            end = innerPadding.calculateEndPadding(layoutDirection),
        )
        val contentModifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .padding(topAndHorizontalSafePadding)
            .consumeWindowInsets(topAndHorizontalSafePadding)

        Box(modifier = Modifier.fillMaxSize()) {
            // Keep MapLibre MapView warm & paused in memory after first visit so switching
            // back to the Map tab renders on frame 1 (0 ms) with zero tile/style reload.
            if (hasVisitedMap) {
                TransitMapScreen(
                    viewModel = mapViewModel,
                    navArgs = mapNavArgs,
                    isDarkTheme = isMapDarkTheme,
                    onToggleMapTheme = {
                        val next = MapThemePreference.toggle(mapThemeOverride, isDarkAppTheme)
                        mapThemeOverride = next
                        MapThemePreference.save(shellContext, next)
                    },
                    isTabActive = selectedTab == SpojRootTab.MAP,
                    onRequestUserLocation = {
                        homeState.currentLocation?.let { GeoPoint(it.lat, it.lon) }
                    },
                    onNavigateFromStop = { _, stop ->
                        homeSearchViewModel.prefillOrigin(
                            RoutePlace.StopPlace(stop.stopId, stop.stopName, stop.lat, stop.lon)
                        )
                        selectedTab = SpojRootTab.SEARCH
                    },
                    onNavigateToStop = { _, stop ->
                        homeSearchViewModel.prefillDestination(
                            RoutePlace.StopPlace(stop.stopId, stop.stopName, stop.lat, stop.lon)
                        )
                        selectedTab = SpojRootTab.SEARCH
                    },
                    onNavigateHomeFromStop = if (homeState.homeShortcut != null) {
                        { _, stop ->
                            homeSearchViewModel.launchSearchToHomeFrom(
                                RoutePlace.StopPlace(stop.stopId, stop.stopName, stop.lat, stop.lon)
                            )
                            selectedTab = SpojRootTab.SEARCH
                        }
                    } else {
                        null
                    },
                    onNavigateHomeFromCurrentLocation = if (homeState.homeShortcut != null) {
                        {
                            homeSearchViewModel.triggerPinnedShortcut(
                                dev.spojka.transit.core.model.ShortcutType.HOME
                            )
                            selectedTab = SpojRootTab.SEARCH
                        }
                    } else {
                        null
                    },
                    onOpenDepartures = { regionId, stop ->
                        departuresViewModel.selectTab(DeparturesModeTab.BOARD)
                        departuresViewModel.openStop(regionId, stop.stopId)
                        selectedTab = SpojRootTab.DEPARTURES
                    },
                    // Let the vector map draw full-bleed edge-to-edge behind both the status bar and the floating pill bottom bar
                    modifier = Modifier.fillMaxSize(),
                )
            }

            if (selectedTab != SpojRootTab.MAP) {
                AnimatedContent(
                    targetState = selectedTab,
                    transitionSpec = {
                        fadeIn(animationSpec = tween(durationMillis = 170)) togetherWith
                            fadeOut(animationSpec = tween(durationMillis = 120))
                    },
                    label = "spoj_root_tab_transition",
                ) { tab ->
                    when (tab) {
                        SpojRootTab.SEARCH -> HomeSearchScreen(
                            homeViewModel = homeSearchViewModel,
                            placeSearchViewModel = placeSearchViewModel,
                            resultsViewModel = connectionResultsViewModel,
                            searchBarAtBottom = regionsState.settings.searchBarAtBottom,
                            activeRegionDisplayName = activeRegionDisplayName,
                            installedRegionOptions = installedRegionOptions,
                            onSwitchRegion = regionsViewModel::setActiveRegion,
                            activeDownload = activeRegionDownload,
                            onOpenRegions = {
                                moreSubTab = MoreSubTab.REGIONS
                                selectedTab = SpojRootTab.MORE
                            },
                            onOpenStopDepartures = { regionId, stopId ->
                                departuresViewModel.selectTab(DeparturesModeTab.BOARD)
                                departuresViewModel.openStop(regionId, stopId)
                                selectedTab = SpojRootTab.DEPARTURES
                            },
                            onOpenRoute = { regionId, route ->
                                if (lineTimetableViewModel.uiState.value.activeRegionId != regionId) {
                                    lineTimetableViewModel.loadRoutesForRegion(regionId)
                                }
                                lineTimetableViewModel.selectRoute(route)
                                departuresViewModel.selectTab(DeparturesModeTab.LINES)
                                selectedTab = SpojRootTab.DEPARTURES
                            },
                            onShowItineraryOnMap = { regionId, itinerary ->
                                val polyline = itinerary.polylineCoordinates
                                    .filter { it.lat > 1.0 && it.lon > 1.0 }
                                    .map { GeoPoint(it.lat, it.lon) }
                                mapNavArgs = MapNavArgs(
                                    regionId = regionId,
                                    highlightRoutePolyline = polyline,
                                )
                                selectedTab = SpojRootTab.MAP
                            },
                            onTrackVehicleOnMap = { regionId, tripId ->
                                mapOpenNonce++
                                mapNavArgs = MapNavArgs(
                                    regionId = regionId,
                                    trackTripId = tripId,
                                    recenterOnUserNonce = mapOpenNonce,
                                )
                                selectedTab = SpojRootTab.MAP
                            },
                            smsTicketsForRegion = { regionId ->
                                regionRegistry.getById(regionId)?.definition?.smsTickets.orEmpty()
                            },
                            modifier = contentModifier,
                        )

                        SpojRootTab.DEPARTURES -> DeparturesScreen(
                            departuresViewModel = departuresViewModel,
                            tripTimelineViewModel = tripTimelineViewModel,
                            lineTimetableViewModel = lineTimetableViewModel,
                            activeRegionDisplayName = activeRegionDisplayName,
                            installedRegionOptions = installedRegionOptions,
                            onSwitchRegion = regionsViewModel::setActiveRegion,
                            onOpenRegions = {
                                moreSubTab = MoreSubTab.REGIONS
                                selectedTab = SpojRootTab.MORE
                            },
                            largeDepartureTimes = regionsState.settings.largeDepartureTimes,
                            onTrackVehicleOnMap = { regionId, tripId, _ ->
                                mapNavArgs = MapNavArgs(
                                    regionId = regionId,
                                    trackTripId = tripId,
                                )
                                selectedTab = SpojRootTab.MAP
                            },
                            onShowStopOnMap = { regionId, stop ->
                                mapNavArgs = MapNavArgs(
                                    regionId = regionId,
                                    focusStopId = stop.stopId,
                                )
                                selectedTab = SpojRootTab.MAP
                            },
                            onNavigateFromStop = { _, stop ->
                                homeSearchViewModel.prefillOrigin(
                                    RoutePlace.StopPlace(stop.stopId, stop.stopName, stop.lat, stop.lon)
                                )
                                selectedTab = SpojRootTab.SEARCH
                            },
                            onNavigateToStop = { _, stop ->
                                homeSearchViewModel.prefillDestination(
                                    RoutePlace.StopPlace(stop.stopId, stop.stopName, stop.lat, stop.lon)
                                )
                                selectedTab = SpojRootTab.SEARCH
                            },
                            modifier = contentModifier,
                        )

                        SpojRootTab.MORE -> MoreHubScreen(
                            selectedSubTab = moreSubTab,
                            onSelectSubTab = { moreSubTab = it },
                            moreOverviewViewModel = moreOverviewViewModel,
                            regionsViewModel = regionsViewModel,
                            onOpenFavoriteDepartures = { regionId, stopId ->
                                departuresViewModel.selectTab(DeparturesModeTab.BOARD)
                                departuresViewModel.openStop(regionId, stopId)
                                selectedTab = SpojRootTab.DEPARTURES
                            },
                            entitlementSnapshot = entitlementSnapshot,
                            showSpojkaPlusUi = spojkaPlusUiState.isUiEnabled,
                            onOpenSpojkaPlus = spojkaPlusController::openSheet,
                            regionDisplayName = regionDisplayName,
                            modifier = contentModifier,
                        )

                        SpojRootTab.MAP -> Unit
                    }
                }
            }
        }
    }

    if (spojkaPlusUiState.isUiEnabled) {
        SpojkaPlusDialog(
            uiState = spojkaPlusUiState,
            snapshot = entitlementSnapshot,
            onSelectProduct = spojkaPlusController::purchase,
            onRestorePurchases = spojkaPlusController::restorePurchases,
            onDismiss = spojkaPlusController::closeSheet,
        )
    }

    if (BuildConfig.ENABLE_SELF_UPDATE && autoUpdateState.availableRelease != null) {
        AppUpdateDialog(
            state = autoUpdateState,
            onStartDownload = {
                autoUpdateController.startDownload { apkFile ->
                    val launched = launchApkInstaller(shellContext, apkFile)
                    autoUpdateController.markAwaitingInstallPermission(!launched)
                }
            },
            onLaunchInstall = { apkFile ->
                val launched = launchApkInstaller(shellContext, apkFile)
                autoUpdateController.markAwaitingInstallPermission(!launched)
            },
            onDismissLater = autoUpdateController::dismissLater,
            onSkipVersion = autoUpdateController::skipCurrentVersion,
        )
    }
}

@Composable
private fun MoreHubScreen(
    selectedSubTab: MoreSubTab,
    onSelectSubTab: (MoreSubTab) -> Unit,
    moreOverviewViewModel: MoreOverviewViewModel,
    regionsViewModel: RegionsViewModel,
    onOpenFavoriteDepartures: (regionId: String, stopId: String) -> Unit,
    entitlementSnapshot: EntitlementSnapshot,
    showSpojkaPlusUi: Boolean,
    onOpenSpojkaPlus: () -> Unit,
    regionDisplayName: (String) -> String = { it },
    modifier: Modifier = Modifier,
) {
    val overviewState by moreOverviewViewModel.uiState.collectAsStateWithLifecycle()
    val regionsState by regionsViewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val language = AppLanguage.fromStored(regionsState.settings.appLanguage)
    val languageTag = LocaleHelper.effectiveLanguageTag(language)

    Column(modifier = modifier.fillMaxSize()) {
        PrimaryTabRow(
            selectedTabIndex = selectedSubTab.ordinal,
            containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
        ) {
            MoreHubTab(
                selected = selectedSubTab == MoreSubTab.OVERVIEW,
                icon = Icons.Rounded.WarningAmber,
                label = stringResource(R.string.more_subtab_overview),
                onClick = { onSelectSubTab(MoreSubTab.OVERVIEW) },
            )
            MoreHubTab(
                selected = selectedSubTab == MoreSubTab.SCHEMAS,
                icon = Icons.Rounded.AccountTree,
                label = stringResource(R.string.more_subtab_schemas),
                onClick = { onSelectSubTab(MoreSubTab.SCHEMAS) },
            )
            MoreHubTab(
                selected = selectedSubTab == MoreSubTab.REGIONS,
                icon = Icons.Rounded.Public,
                label = stringResource(R.string.more_subtab_regions),
                onClick = { onSelectSubTab(MoreSubTab.REGIONS) },
            )
            MoreHubTab(
                selected = selectedSubTab == MoreSubTab.SETTINGS,
                icon = Icons.Rounded.Settings,
                label = stringResource(R.string.more_subtab_settings),
                onClick = { onSelectSubTab(MoreSubTab.SETTINGS) },
            )
        }

        val floatingPillBottomClearance =
            108.dp + WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()

        when (selectedSubTab) {
            MoreSubTab.OVERVIEW -> LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(
                    start = 16.dp,
                    top = 16.dp,
                    end = 16.dp,
                    bottom = floatingPillBottomClearance,
                ),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                item(key = "overview_status_card") {
                    val installedCount = regionsState.enabledRegions.count { it.isInstalled }
                    val activeId = overviewState.activeRegionId ?: regionsState.settings.activeRegionId
                    val activeLabel = activeId?.let(regionDisplayName)
                        ?: stringResource(R.string.more_overview_no_region)
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(18.dp),
                        colors = CardDefaults.cardColors(
                            containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                        ),
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Public,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(22.dp),
                                )
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = stringResource(R.string.more_overview_active_region_label),
                                        style = MaterialTheme.typography.labelMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                    Text(
                                        text = activeLabel,
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.SemiBold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    Text(
                                        text = stringResource(R.string.more_overview_installed_count, installedCount),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                FilledTonalButton(
                                    onClick = { onSelectSubTab(MoreSubTab.REGIONS) },
                                    modifier = Modifier.weight(1f),
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Public,
                                        contentDescription = null,
                                        modifier = Modifier.size(16.dp),
                                    )
                                    Spacer(Modifier.width(6.dp))
                                    Text(
                                        text = stringResource(R.string.more_subtab_regions),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                                FilledTonalButton(
                                    onClick = { onSelectSubTab(MoreSubTab.SCHEMAS) },
                                    modifier = Modifier.weight(1f),
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.AccountTree,
                                        contentDescription = null,
                                        modifier = Modifier.size(16.dp),
                                    )
                                    Spacer(Modifier.width(6.dp))
                                    Text(
                                        text = stringResource(R.string.more_subtab_schemas),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                            }
                        }
                    }
                }

                item(key = "transit_pass_card") {
                    TransitPassCard()
                }

                item(key = "alerts_header") {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text(
                            text = stringResource(R.string.more_alerts_title),
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.primary,
                        )
                        IconButton(onClick = { moreOverviewViewModel.refreshAlerts() }) {
                            Icon(
                                Icons.Rounded.Refresh,
                                contentDescription = stringResource(R.string.more_refresh_cd),
                            )
                        }
                    }
                }

                if (overviewState.isLoadingAlerts) {
                    item(key = "alerts_skeleton") { SkeletonList(itemCount = 2) }
                } else if (overviewState.alerts.isEmpty()) {
                    item(key = "alerts_empty") {
                        Text(
                            text = stringResource(R.string.more_alerts_empty),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                } else {
                    item(key = "alerts_banner") {
                        ServiceAlertBanner(alerts = overviewState.alerts, initiallyExpanded = false)
                    }
                }

                item(key = "favorites_header") {
                    Text(
                        text = stringResource(R.string.more_favorites_title),
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.primary,
                    )
                }

                if (overviewState.favorites.isEmpty()) {
                    item(key = "favorites_empty") {
                        Text(
                            text = stringResource(R.string.more_favorites_empty),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                } else {
                    items(overviewState.favorites, key = { "${it.regionId}_${it.stopId}" }) { fav ->
                        Card(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { onOpenFavoriteDepartures(fav.regionId, fav.stopId) },
                            shape = RoundedCornerShape(16.dp),
                            colors = CardDefaults.cardColors(
                                containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                            ),
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 14.dp, vertical = 12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                Icon(
                                    Icons.Rounded.Star,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(20.dp),
                                )
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(text = fav.stopName, style = MaterialTheme.typography.titleSmall)
                                    Text(
                                        text = regionDisplayName(fav.regionId),
                                        style = MaterialTheme.typography.labelMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                                Icon(
                                    Icons.Rounded.DirectionsTransit,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(18.dp),
                                )
                            }
                        }
                    }
                }

                if (showSpojkaPlusUi) {
                    item(key = "spojka_plus_card") {
                        SpojkaPlusEntryCard(
                            snapshot = entitlementSnapshot,
                            onClick = onOpenSpojkaPlus,
                        )
                    }
                }
            }

            MoreSubTab.SCHEMAS -> OfflineSchemasScreen(
                activeRegionId = overviewState.activeRegionId ?: regionsState.settings.activeRegionId,
                languageTag = languageTag,
                showBackButton = false,
                onBack = { onSelectSubTab(MoreSubTab.OVERVIEW) },
            )

            MoreSubTab.REGIONS -> RegionsScreen(
                state = regionsState,
                languageTag = languageTag,
                onCheckUpdates = regionsViewModel::checkForUpdatesNow,
                onDownloadOrUpdate = { regionId, force ->
                    regionsViewModel.requestDownloadOrUpdate(regionId, force, languageTag)
                },
                onUpdateAll = { regionsViewModel.requestUpdateAll(languageTag) },
                onActivateRegion = regionsViewModel::setActiveRegion,
                onDeleteRegion = { regionId -> regionsViewModel.requestDeleteRegion(regionId, languageTag) },
                onConfirmCellular = regionsViewModel::confirmCellularDownload,
                onDismissCellular = regionsViewModel::dismissCellularDownload,
                onConfirmDelete = regionsViewModel::confirmDeleteRegion,
                onDismissDelete = regionsViewModel::dismissDeleteRegion,
            )

            MoreSubTab.SETTINGS -> SettingsScreen(
                settings = regionsState.settings,
                onThemeModeChange = regionsViewModel::updateThemeMode,
                onDynamicColorChange = regionsViewModel::updateDynamicColor,
                onSearchBarAtBottomChange = regionsViewModel::updateSearchBarAtBottom,
                onLargeDepartureTimesChange = regionsViewModel::updateLargeDepartureTimes,
                onLanguageChange = { newLang ->
                    regionsViewModel.updateAppLanguage(newLang)
                    LocaleHelper.applyLanguage(context, newLang)
                },
                onAutoUpdateChange = regionsViewModel::updateAutoUpdateEnabled,
                onWifiOnlyChange = regionsViewModel::updateWifiOnlyUpdates,
                onIncludeWalkingTimeChange = regionsViewModel::updateIncludeWalkingTime,
                onWheelchairOnlyChange = regionsViewModel::updateWheelchairOnly,
                onMaxTransfersChange = regionsViewModel::updateMaxTransfers,
                onMinTransferTimeChange = regionsViewModel::updateMinTransferTimeSec,
                onWalkingSpeedChange = regionsViewModel::updateWalkingSpeedMps,
                currentVersionName = regionsState.currentVersionName,
                appUpdateState = regionsState.appUpdateState,
                onCheckAppUpdate = regionsViewModel::checkForAppUpdate,
                apkDownloadState = regionsState.apkDownloadState,
                onDownloadApk = regionsViewModel::downloadAppUpdate,
                onResetApkDownload = regionsViewModel::resetApkDownload,
                showAppUpdateSection = BuildConfig.ENABLE_SELF_UPDATE,
                backupContent = { SpojkaBackupCard() },
                modifier = Modifier.fillMaxSize(),
            )
        }
    }
}

@Composable
private fun SpojFloatingPillBottomBar(
    selectedTab: SpojRootTab,
    onSelectSearch: () -> Unit,
    onSelectDepartures: () -> Unit,
    onSelectMap: () -> Unit,
    onSelectMore: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val bgFadeColor = MaterialTheme.colorScheme.background
    Box(
        modifier = modifier
            .fillMaxWidth()
            .background(
                Brush.verticalGradient(
                    0.0f to Color.Transparent,
                    0.35f to bgFadeColor.copy(alpha = 0.85f),
                    1.0f to bgFadeColor,
                ),
            )
            .navigationBarsPadding()
            .padding(start = 20.dp, end = 20.dp, top = 16.dp, bottom = 10.dp),
        contentAlignment = Alignment.Center,
    ) {
        Surface(
            modifier = Modifier
                .widthIn(max = 440.dp)
                .fillMaxWidth(),
            shape = RoundedCornerShape(28.dp),
            color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.99f),
            border = BorderStroke(
                width = 1.dp,
                color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f),
            ),
            tonalElevation = 6.dp,
            shadowElevation = 12.dp,
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .selectableGroup()
                    .padding(horizontal = 6.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                SpojFloatingPillNavItem(
                    selected = selectedTab == SpojRootTab.SEARCH,
                    icon = Icons.Rounded.Search,
                    label = stringResource(R.string.tab_search),
                    onClick = onSelectSearch,
                    modifier = Modifier.weight(1f),
                )
                SpojFloatingPillNavItem(
                    selected = selectedTab == SpojRootTab.DEPARTURES,
                    icon = Icons.Rounded.Schedule,
                    label = stringResource(R.string.tab_departures),
                    onClick = onSelectDepartures,
                    modifier = Modifier.weight(1f),
                )
                SpojFloatingPillNavItem(
                    selected = selectedTab == SpojRootTab.MAP,
                    icon = Icons.Rounded.Map,
                    label = stringResource(R.string.tab_map),
                    onClick = onSelectMap,
                    modifier = Modifier.weight(1f),
                )
                SpojFloatingPillNavItem(
                    selected = selectedTab == SpojRootTab.MORE,
                    icon = Icons.Rounded.MoreHoriz,
                    label = stringResource(R.string.tab_more),
                    onClick = onSelectMore,
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }
}

@Composable
private fun SpojFloatingPillNavItem(
    selected: Boolean,
    icon: ImageVector,
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val capsuleColor by animateColorAsState(
        targetValue = if (selected) {
            MaterialTheme.colorScheme.primaryContainer
        } else {
            Color.Transparent
        },
        animationSpec = tween(durationMillis = 200),
        label = "spoj_nav_pill_bg",
    )
    val contentColor by animateColorAsState(
        targetValue = if (selected) {
            MaterialTheme.colorScheme.onPrimaryContainer
        } else {
            MaterialTheme.colorScheme.onSurfaceVariant
        },
        animationSpec = tween(durationMillis = 180),
        label = "spoj_nav_pill_fg",
    )
    val iconScale by animateFloatAsState(
        targetValue = if (selected) 1.06f else 1.0f,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioMediumBouncy,
            stiffness = Spring.StiffnessMediumLow,
        ),
        label = "spoj_nav_pill_icon_scale",
    )

    Box(
        modifier = modifier
            .defaultMinSize(minWidth = 48.dp, minHeight = 54.dp)
            .clip(RoundedCornerShape(22.dp))
            .background(capsuleColor)
            .selectable(
                selected = selected,
                onClick = onClick,
                role = Role.Tab,
            )
            .padding(horizontal = 6.dp, vertical = 5.dp),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = contentColor,
                modifier = Modifier
                    .size(22.dp)
                    .graphicsLayer {
                        scaleX = iconScale
                        scaleY = iconScale
                    },
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium.copy(
                    fontSize = 11.sp,
                    lineHeight = 14.sp,
                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                ),
                color = contentColor,
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

private const val FOREGROUND_RESUME_REFRESH_THRESHOLD_MS = 30_000L

@Composable
private fun MoreHubTab(
    selected: Boolean,
    icon: ImageVector,
    label: String,
    onClick: () -> Unit,
) {
    Tab(
        selected = selected,
        onClick = onClick,
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(3.dp),
            modifier = Modifier.padding(horizontal = 4.dp, vertical = 10.dp),
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                modifier = Modifier.size(22.dp),
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}
