package dev.spojka.transit

import android.app.Activity
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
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
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.Scaffold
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
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.spojka.transit.core.database.meta.AppSettings
import dev.spojka.transit.core.model.ShortcutType
import dev.spojka.transit.core.routing.RoutePlace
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
import dev.spojka.transit.feature.map.MapViewModel
import dev.spojka.transit.feature.map.TransitMapScreen
import dev.spojka.transit.feature.regions.OfflineSchemasScreen
import dev.spojka.transit.feature.regions.OnboardingRegionPicker
import dev.spojka.transit.feature.regions.RegionsScreen
import dev.spojka.transit.feature.regions.RegionsViewModel
import dev.spojka.transit.feature.regions.SettingsScreen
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
    var moreSubTab by rememberSaveable { mutableStateOf(MoreSubTab.OVERVIEW) }
    var mapNavArgs by remember { mutableStateOf(MapNavArgs(recenterOnUserNonce = 1L)) }
    var mapOpenNonce by rememberSaveable { mutableLongStateOf(1L) }
    var onboardingDismissed by rememberSaveable { mutableStateOf(false) }

    val regionRegistry: RegionRegistry = koinInject()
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
    val languageTag = LocaleHelper.effectiveLanguageTag(AppLanguage.fromStored(settings.appLanguage))

    LaunchedEffect(homeState.currentLocation) {
        val loc = homeState.currentLocation ?: return@LaunchedEffect
        departuresViewModel.onUserLocationAvailable(loc.lat, loc.lon)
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
            null -> Unit
        }
    }

    val showOnboarding = regionsState.hasLoadedInstalledRegions &&
        regionsState.enabledRegions.none { it.isInstalled } &&
        !onboardingDismissed

    if (showOnboarding) {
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
    val systemDark = isSystemInDarkTheme()
    val isDarkAppTheme = when (SpojThemeMode.fromStored(settings.themeMode)) {
        SpojThemeMode.LIGHT -> false
        SpojThemeMode.DARK, SpojThemeMode.AMOLED -> true
        SpojThemeMode.SYSTEM -> systemDark
    }
    // Use dark status bar icons over the light vector map so clock & battery stay crisp and legible;
    // restore theme-matching icons on all other tabs.
    val useLightStatusBarIcons = selectedTab == SpojRootTab.MAP || !isDarkAppTheme
    SideEffect {
        val window = (view.context as? Activity)?.window ?: return@SideEffect
        WindowCompat.getInsetsController(window, view).isAppearanceLightStatusBars = useLightStatusBarIcons
    }

    var showExitConfirmDialog by rememberSaveable { mutableStateOf(false) }

    BackHandler(enabled = !showExitConfirmDialog) {
        if (selectedTab != SpojRootTab.SEARCH) {
            selectedTab = SpojRootTab.SEARCH
        } else {
            showExitConfirmDialog = true
        }
    }

    if (showExitConfirmDialog) {
        androidx.compose.material3.AlertDialog(
            onDismissRequest = { showExitConfirmDialog = false },
            title = { Text(stringResource(R.string.exit_dialog_title)) },
            text = { Text(stringResource(R.string.exit_dialog_message)) },
            confirmButton = {
                androidx.compose.material3.Button(
                    onClick = {
                        showExitConfirmDialog = false
                        (context as? Activity)?.finish()
                    },
                ) {
                    Text(stringResource(R.string.exit_dialog_confirm))
                }
            },
            dismissButton = {
                androidx.compose.material3.TextButton(
                    onClick = { showExitConfirmDialog = false },
                ) {
                    Text(stringResource(R.string.exit_dialog_cancel))
                }
            },
        )
    }

    Scaffold(
        modifier = modifier.fillMaxSize(),
        bottomBar = {
            NavigationBar {
                NavigationBarItem(
                    selected = selectedTab == SpojRootTab.SEARCH,
                    onClick = {
                        if (selectedTab != SpojRootTab.SEARCH) haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        selectedTab = SpojRootTab.SEARCH
                    },
                    icon = { Icon(Icons.Rounded.Search, contentDescription = null) },
                    label = { Text(stringResource(R.string.tab_search)) },
                )
                NavigationBarItem(
                    selected = selectedTab == SpojRootTab.DEPARTURES,
                    onClick = {
                        if (selectedTab != SpojRootTab.DEPARTURES) haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        selectedTab = SpojRootTab.DEPARTURES
                    },
                    icon = { Icon(Icons.Rounded.Schedule, contentDescription = null) },
                    label = { Text(stringResource(R.string.tab_departures)) },
                )
                NavigationBarItem(
                    selected = selectedTab == SpojRootTab.MAP,
                    onClick = {
                        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        mapOpenNonce++
                        mapNavArgs = MapNavArgs(recenterOnUserNonce = mapOpenNonce)
                        selectedTab = SpojRootTab.MAP
                    },
                    icon = { Icon(Icons.Rounded.Map, contentDescription = null) },
                    label = { Text(stringResource(R.string.tab_map)) },
                )
                NavigationBarItem(
                    selected = selectedTab == SpojRootTab.MORE,
                    onClick = {
                        if (selectedTab != SpojRootTab.MORE) haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        selectedTab = SpojRootTab.MORE
                    },
                    icon = { Icon(Icons.Rounded.MoreHoriz, contentDescription = null) },
                    label = { Text(stringResource(R.string.tab_more)) },
                )
            }
        },
    ) { innerPadding ->
        val contentModifier = Modifier
            .fillMaxSize()
            .padding(innerPadding)
            .consumeWindowInsets(innerPadding)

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
                smsTicketsForRegion = { regionId ->
                    regionRegistry.getById(regionId)?.definition?.smsTickets.orEmpty()
                },
                modifier = contentModifier,
            )

            SpojRootTab.DEPARTURES -> DeparturesScreen(
                departuresViewModel = departuresViewModel,
                tripTimelineViewModel = tripTimelineViewModel,
                lineTimetableViewModel = lineTimetableViewModel,
                onTrackVehicleOnMap = { regionId, tripId, _ ->
                    mapNavArgs = MapNavArgs(
                        regionId = regionId,
                        trackTripId = tripId,
                    )
                    selectedTab = SpojRootTab.MAP
                },
                modifier = contentModifier,
            )

            SpojRootTab.MAP -> TransitMapScreen(
                viewModel = mapViewModel,
                navArgs = mapNavArgs,
                isDarkTheme = false,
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
                onOpenDepartures = { regionId, stop ->
                    departuresViewModel.selectTab(DeparturesModeTab.BOARD)
                    departuresViewModel.openStop(regionId, stop.stopId)
                    selectedTab = SpojRootTab.DEPARTURES
                },
                // Let the vector map draw edge-to-edge behind the status bar so floating filter chips sit directly on the map
                modifier = Modifier
                    .fillMaxSize()
                    .padding(bottom = innerPadding.calculateBottomPadding()),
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
                modifier = contentModifier,
            )
            }
        }
    }
}

@Composable
private fun MoreHubScreen(
    selectedSubTab: MoreSubTab,
    onSelectSubTab: (MoreSubTab) -> Unit,
    moreOverviewViewModel: MoreOverviewViewModel,
    regionsViewModel: RegionsViewModel,
    onOpenFavoriteDepartures: (regionId: String, stopId: String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val overviewState by moreOverviewViewModel.uiState.collectAsStateWithLifecycle()
    val regionsState by regionsViewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val language = AppLanguage.fromStored(regionsState.settings.appLanguage)
    val languageTag = LocaleHelper.effectiveLanguageTag(language)

    Column(modifier = modifier.fillMaxSize()) {
        PrimaryTabRow(selectedTabIndex = selectedSubTab.ordinal) {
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

        when (selectedSubTab) {
            MoreSubTab.OVERVIEW -> LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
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
                        ServiceAlertBanner(alerts = overviewState.alerts, initiallyExpanded = true)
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
                            shape = RoundedCornerShape(12.dp),
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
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
                                        text = fav.regionId,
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
            }

            MoreSubTab.SCHEMAS -> OfflineSchemasScreen(
                activeRegionId = overviewState.activeRegionId ?: regionsState.settings.activeRegionId,
                languageTag = languageTag,
            )

            MoreSubTab.REGIONS -> RegionsScreen(
                state = regionsState,
                languageTag = languageTag,
                onCheckUpdates = regionsViewModel::checkForUpdatesNow,
                onDownloadOrUpdate = { regionId, force ->
                    regionsViewModel.requestDownloadOrUpdate(regionId, force, languageTag)
                },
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
            )
        }
    }
}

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
