package dev.spojka.transit.feature.search

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.MyLocation
import androidx.compose.material.icons.rounded.Work
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.spojka.transit.core.model.CarrierAppLink
import dev.spojka.transit.core.model.PinnedRoute
import dev.spojka.transit.core.model.Route
import dev.spojka.transit.core.model.ShortcutType
import dev.spojka.transit.core.model.SmsTicketOption
import dev.spojka.transit.core.routing.Itinerary
import dev.spojka.transit.core.routing.RoutePlace
import dev.spojka.transit.core.ui.components.ActiveRegionSwitcherBar
import dev.spojka.transit.core.ui.components.QuickRegionChipOption
import java.time.LocalDate
import java.time.format.DateTimeFormatter

/**
 * Full Search feature flow hosting:
 *  - Home Quick-Start Screen (`Odkiaľ -> Kam`, Pinned Domov/Práca, Expiry Banner, Live Favorites, Nearby, History)
 *  - Unified Fuzzy Place Search Sheet (Stops + Addresses + Lines)
 *  - Connection Results (RAPTOR + live delay at-risk transfer badges)
 *  - Connection Detail (Mini-map preview, expandable intermediate stops, Trip Companion, Share, Calendar)
 */
@Composable
fun HomeSearchScreen(
    homeViewModel: HomeSearchViewModel,
    placeSearchViewModel: PlaceSearchViewModel,
    resultsViewModel: ConnectionResultsViewModel,
    onOpenRegions: () -> Unit = {},
    onOpenStopDepartures: (regionId: String, stopId: String) -> Unit = { _, _ -> },
    onOpenRoute: (regionId: String, route: Route) -> Unit = { _, _ -> },
    onShowItineraryOnMap: (regionId: String, itinerary: Itinerary) -> Unit = { _, _ -> },
    onTrackVehicleOnMap: (regionId: String, tripId: String) -> Unit = { _, _ -> },
    smsTicketsForRegion: (regionId: String) -> List<SmsTicketOption> = { homeViewModel.getSmsTickets(it) },
    carrierAppsForRegion: (regionId: String) -> List<CarrierAppLink> = { homeViewModel.getCarrierApps(it) },
    ticketPaymentHintForRegion: (regionId: String) -> dev.spojka.transit.core.model.LocalizedName? = { homeViewModel.getTicketPaymentHint(it) },
    searchBarAtBottom: Boolean = false,
    activeRegionDisplayName: String? = null,
    installedRegionOptions: List<QuickRegionChipOption> = emptyList(),
    onSwitchRegion: (String) -> Unit = {},
    activeDownload: ActiveRegionDownloadUi? = null,
    modifier: Modifier = Modifier,
) {
    val homeState by homeViewModel.uiState.collectAsStateWithLifecycle()
    val resultsState by resultsViewModel.uiState.collectAsStateWithLifecycle()
    val activeQuery = homeState.activeRouteQuery

    // Lifecycle-aware GPS observer for automatic cross-region switching & nearby stop refresh
    HomeLiveLocationObserver(
        onLocationUpdated = homeViewModel::onUserLocationUpdated,
        onResumeRefresh = homeViewModel::refreshNearbyAndFavorites,
    )

    LaunchedEffect(activeQuery) {
        if (activeQuery != null) {
            resultsViewModel.search(activeQuery)
        }
    }

    BackHandler(enabled = activeQuery != null) {
        if (resultsState.selectedItinerary != null) {
            resultsViewModel.clearSelectedItinerary()
        } else {
            homeViewModel.clearActiveRouteQuery()
        }
    }

    val selectedItinerary = resultsState.selectedItinerary
    val effectiveQuery = resultsState.query ?: activeQuery
    when {
        activeQuery != null && selectedItinerary != null && effectiveQuery != null -> {
            ConnectionDetailScreen(
                regionId = effectiveQuery.regionId,
                serviceDate = effectiveQuery.serviceDate,
                itinerary = selectedItinerary,
                onBack = resultsViewModel::clearSelectedItinerary,
                onShowOnFullMap = { onShowItineraryOnMap(effectiveQuery.regionId, it) },
                onTrackVehicleOnMap = { tripId ->
                    val resolvedRegionId = resultsState.query?.regionId
                        ?: homeState.activeRegion?.regionId
                    if (!resolvedRegionId.isNullOrBlank() && tripId.isNotBlank()) {
                        onTrackVehicleOnMap(resolvedRegionId, tripId)
                    }
                },
                onRefreshRealtime = resultsViewModel::refreshRealtimeSilently,
                smsTickets = smsTicketsForRegion(effectiveQuery.regionId),
                carrierApps = carrierAppsForRegion(effectiveQuery.regionId),
                ticketPaymentHint = ticketPaymentHintForRegion(effectiveQuery.regionId),
                elevatorOutages = resultsState.relevantElevatorOutages,
                liveVehicleStops = resultsState.liveVehicleStopsByTripId,
                legCarouselOptions = resultsState.legCarouselOptions,
                shiftingLegIndex = resultsState.shiftingLegIndex,
                legShiftNotice = resultsState.legShiftNotice,
                onSelectCarouselLeg = resultsViewModel::selectTransitLegFromCarousel,
                onShiftTransitLeg = resultsViewModel::shiftTransitLeg,
                onFindAlternative = resultsViewModel::findAlternativeFor,
                onFindAlternativeFromTransfer = resultsViewModel::findAlternativeFromDisruptedTransfer,
                modifier = modifier,
            )
        }

        activeQuery != null -> {
            ConnectionResultsScreen(
                state = resultsState,
                onBack = {
                    resultsViewModel.clearSelectedItinerary()
                    homeViewModel.clearActiveRouteQuery()
                },
                onSelectItinerary = resultsViewModel::selectItinerary,
                onLoadEarlier = resultsViewModel::loadEarlier,
                onLoadLater = resultsViewModel::loadLater,
                onTogglePinRoute = resultsViewModel::togglePinCurrentRoute,
                onFindAlternative = resultsViewModel::findAlternativeFor,
                onRefreshRealtime = resultsViewModel::refreshRealtimeSilently,
                onReverseDirection = resultsViewModel::reverseDirection,
                onUpdateDateTime = resultsViewModel::updateQueryDateTime,
                onShiftTimeMinutes = resultsViewModel::shiftQueryTimeByMinutes,
                onToggleDirectOnly = resultsViewModel::toggleDirectOnly,
                modifier = modifier,
            )
        }

        else -> {
            HomeQuickStartContent(
                state = homeState,
                placeSearchViewModel = placeSearchViewModel,
                searchBarAtBottom = searchBarAtBottom,
                activeRegionDisplayName = activeRegionDisplayName,
                installedRegionOptions = installedRegionOptions,
                onSwitchRegion = onSwitchRegion,
                activeDownload = activeDownload,
                onRequestLocationRefresh = homeViewModel::refreshNearbyAndFavorites,
                onSelectInlineOrigin = { homeViewModel.selectOriginAndSearchIfReady(it) },
                onSelectInlineDestination = { homeViewModel.selectDestinationAndSearch(it) },
                onClearOrigin = homeViewModel::clearOrigin,
                onClearDestination = homeViewModel::clearDestination,
                onSwap = homeViewModel::swapOriginAndDestination,
                onToggleMyLocation = homeViewModel::toggleMyLocationAsOrigin,
                onSelectTimeMode = homeViewModel::setTimeMode,
                onSetCustomDateTime = homeViewModel::setCustomDateTime,
                onQuickPlusMin = homeViewModel::applyQuickTimePlusMinutes,
                onTomorrowMorning = homeViewModel::applyTomorrowMorning,
                onLastConnectionToday = homeViewModel::applyLastConnectionToday,
                onToggleWheelchair = homeViewModel::toggleWheelchairOnly,
                onToggleBikes = homeViewModel::toggleBikesOnly,
                onToggleLessWalking = homeViewModel::toggleLessWalking,
                onOpenParameters = { homeViewModel.setShowParametersSheet(true) },
                onSearchClick = { homeViewModel.launchSearch() },
                onTriggerShortcut = { homeViewModel.triggerPinnedShortcut(it) },
                onEditShortcut = { type ->
                    homeViewModel.openPlacePicker(
                        if (type == ShortcutType.WORK) PlacePickerTarget.SHORTCUT_WORK else PlacePickerTarget.SHORTCUT_HOME
                    )
                },
                onLaunchPinnedRoute = { homeViewModel.launchPinnedRoute(it) },
                onUnpinRoute = homeViewModel::unpinRoute,
                onSaveCommuteWatch = { route, enabled, depMin, daysMask, delayThreshold ->
                    homeViewModel.saveCommuteWatch(
                        route = route,
                        enabled = enabled,
                        departureMinutesOfDay = depMin,
                        daysOfWeekMask = daysMask,
                        delayThresholdMinutes = delayThreshold,
                    )
                },
                onDismissAutoSwitchedBanner = homeViewModel::dismissAutoSwitchedRegionBanner,
                onDismissSuggestedRegion = homeViewModel::dismissSuggestedUninstalledRegion,
                onOpenRegions = onOpenRegions,
                onOpenStopDepartures = onOpenStopDepartures,
                onOpenRoute = onOpenRoute,
                onRepeatHistory = homeViewModel::repeatHistoryEntry,
                onDeleteHistoryEntry = homeViewModel::deleteHistoryEntry,
                onClearHistory = homeViewModel::clearSearchHistory,
                onSelectCrossRegionPlace = homeViewModel::selectCrossRegionPlace,
                modifier = modifier,
            )
        }
    }

    // Fuzzy Place Picker Modal — used only for assigning pinned Domov / Práca shortcuts
    homeState.activePickerTarget?.let { target ->
        if (target == PlacePickerTarget.SHORTCUT_HOME || target == PlacePickerTarget.SHORTCUT_WORK) {
            val shortcutType = if (target == PlacePickerTarget.SHORTCUT_WORK) {
                ShortcutType.WORK
            } else {
                ShortcutType.HOME
            }
            val existingShortcut = if (shortcutType == ShortcutType.WORK) {
                homeState.workShortcut
            } else {
                homeState.homeShortcut
            }
            PlaceSearchSheet(
                regionId = homeState.activeRegion?.regionId,
                target = target,
                currentLocation = homeState.currentLocation,
                viewModel = placeSearchViewModel,
                onPlaceSelected = { place ->
                    placeSearchViewModel.reset()
                    homeViewModel.onPlaceSelected(place)
                },
                onRouteSelected = { route ->
                    placeSearchViewModel.reset()
                    homeViewModel.dismissPlacePicker()
                    homeState.activeRegion?.regionId?.let { regionId ->
                        onOpenRoute(regionId, route)
                    }
                },
                onDismiss = {
                    placeSearchViewModel.reset()
                    homeViewModel.dismissPlacePicker()
                },
                canRemoveShortcut = existingShortcut != null,
                onRemoveShortcut = {
                    placeSearchViewModel.reset()
                    homeViewModel.clearPinnedShortcut(shortcutType)
                },
                onCrossRegionPlaceSelected = { selectedRegionId, place ->
                    placeSearchViewModel.reset()
                    homeViewModel.selectCrossRegionPlace(target, selectedRegionId, place)
                },
            )
        }
    }

    // Expandable Search Parameters Sheet
    if (homeState.showParametersSheet) {
        SearchParametersBottomSheet(
            preferences = homeState.preferences,
            onDirectOnlyChange = homeViewModel::toggleDirectOnly,
            onWheelchairChange = { enabled ->
                homeViewModel.updatePreferences { it.copy(wheelchairOnly = enabled) }
            },
            onBikesChange = { enabled ->
                homeViewModel.updatePreferences { it.copy(bikesOnly = enabled) }
            },
            onLessWalkingChange = { enabled ->
                homeViewModel.updatePreferences { it.copy(lessWalking = enabled) }
            },
            onMaxTransfersChange = { maxT ->
                homeViewModel.updatePreferences { it.copy(maxTransfers = maxT) }
            },
            onMinTransferSecChange = { sec ->
                homeViewModel.updatePreferences { it.copy(minTransferTimeSec = sec) }
            },
            onToggleRouteType = homeViewModel::toggleRouteType,
            onWalkSpeedChange = { speed ->
                homeViewModel.updatePreferences { it.copy(walkSpeedMps = speed) }
            },
            onDismiss = { homeViewModel.setShowParametersSheet(false) },
        )
    }
}

@OptIn(ExperimentalFoundationApi::class, ExperimentalLayoutApi::class)
@Composable
private fun HomeQuickStartContent(
    state: HomeSearchUiState,
    placeSearchViewModel: PlaceSearchViewModel,
    searchBarAtBottom: Boolean = false,
    activeRegionDisplayName: String? = null,
    installedRegionOptions: List<QuickRegionChipOption> = emptyList(),
    onSwitchRegion: (String) -> Unit = {},
    activeDownload: ActiveRegionDownloadUi? = null,
    onRequestLocationRefresh: () -> Unit = {},
    onSelectInlineOrigin: (RoutePlace) -> Unit,
    onSelectInlineDestination: (RoutePlace) -> Unit,
    onClearOrigin: () -> Unit,
    onClearDestination: () -> Unit,
    onSwap: () -> Unit,
    onToggleMyLocation: () -> Unit,
    onSelectTimeMode: (SearchTimeMode) -> Unit,
    onSetCustomDateTime: (SearchTimeMode, LocalDate, Int) -> Unit,
    onQuickPlusMin: (Int) -> Unit,
    onTomorrowMorning: () -> Unit,
    onLastConnectionToday: () -> Unit = {},
    onToggleWheelchair: () -> Unit,
    onToggleBikes: () -> Unit = {},
    onToggleLessWalking: () -> Unit = {},
    onOpenParameters: () -> Unit,
    onSearchClick: () -> Unit,
    onTriggerShortcut: (ShortcutType) -> Unit,
    onEditShortcut: (ShortcutType) -> Unit,
    onLaunchPinnedRoute: (PinnedRoute) -> Unit,
    onUnpinRoute: (PinnedRoute) -> Unit,
    onSaveCommuteWatch: (PinnedRoute, Boolean, Int, Int, Int) -> Unit,
    onDismissAutoSwitchedBanner: () -> Unit = {},
    onDismissSuggestedRegion: () -> Unit = {},
    onOpenRegions: () -> Unit,
    onOpenStopDepartures: (regionId: String, stopId: String) -> Unit,
    onOpenRoute: (regionId: String, route: Route) -> Unit,
    onRepeatHistory: (dev.spojka.transit.core.model.SearchHistoryEntry) -> Unit,
    onDeleteHistoryEntry: (dev.spojka.transit.core.model.SearchHistoryEntry) -> Unit = {},
    onClearHistory: () -> Unit = {},
    onSelectCrossRegionPlace: (PlacePickerTarget, String, RoutePlace) -> Unit = { _, _, _ -> },
    modifier: Modifier = Modifier,
) {
    val activeRegionId = state.activeRegion?.regionId
    val context = LocalContext.current
    val starredStore = remember(context) { StarredTripsStore.getInstance(context) }
    val allStarredTrips by starredStore.trips.collectAsStateWithLifecycle()
    val activeStarredTrips = remember(allStarredTrips, activeRegionId) {
        if (activeRegionId == null) emptyList() else allStarredTrips.filter { it.regionId == activeRegionId }
    }
    val myLocationLabel = stringResource(R.string.search_my_location)
    val searchState by placeSearchViewModel.uiState.collectAsStateWithLifecycle()
    val focusManager = LocalFocusManager.current
    val originFocusRequester = remember { FocusRequester() }
    val destinationFocusRequester = remember { FocusRequester() }

    var hasLocationPermission by remember(context) {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED ||
                ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED
        )
    }
    val locationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions(),
    ) { results ->
        val granted = results[Manifest.permission.ACCESS_FINE_LOCATION] == true ||
            results[Manifest.permission.ACCESS_COARSE_LOCATION] == true ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED
        hasLocationPermission = granted
        if (granted) {
            onRequestLocationRefresh()
        }
    }

    var activeInlineField by remember { mutableStateOf<PlacePickerTarget?>(null) }
    var originText by remember { mutableStateOf(state.origin?.displayLabel(myLocationLabel).orEmpty()) }
    var destinationText by remember { mutableStateOf(state.destination?.displayLabel(myLocationLabel).orEmpty()) }
    var timePickerDialogMode by remember { mutableStateOf<SearchTimeMode?>(null) }
    var editingWatchRoute by remember { mutableStateOf<PinnedRoute?>(null) }
    val today = remember { LocalDate.now() }
    val shortDateFormatter = remember { DateTimeFormatter.ofPattern("d.M.") }

    LaunchedEffect(state.origin, myLocationLabel) {
        if (activeInlineField != PlacePickerTarget.ORIGIN) {
            originText = state.origin?.displayLabel(myLocationLabel).orEmpty()
        }
    }
    LaunchedEffect(state.destination, myLocationLabel) {
        if (activeInlineField != PlacePickerTarget.DESTINATION) {
            destinationText = state.destination?.displayLabel(myLocationLabel).orEmpty()
        }
    }

    fun handleInlinePlacePicked(place: RoutePlace) {
        val label = place.displayLabel(myLocationLabel)
        when (activeInlineField) {
            PlacePickerTarget.ORIGIN -> {
                originText = label
                onSelectInlineOrigin(place)
                placeSearchViewModel.reset()
                if (state.destination == null) {
                    activeInlineField = PlacePickerTarget.DESTINATION
                    destinationFocusRequester.requestFocus()
                } else {
                    activeInlineField = null
                    focusManager.clearFocus()
                }
            }
            PlacePickerTarget.DESTINATION -> {
                destinationText = label
                onSelectInlineDestination(place)
                placeSearchViewModel.reset()
                activeInlineField = null
                focusManager.clearFocus()
            }
            else -> Unit
        }
    }

    BackHandler(enabled = activeInlineField != null) {
        activeInlineField = null
        placeSearchViewModel.reset()
        focusManager.clearFocus()
    }

    val homeTitleLabel = stringResource(R.string.shortcut_home)
    val workTitleLabel = stringResource(R.string.shortcut_work)
    val quickPlaces = remember(
        activeInlineField,
        state.currentHourOfDay,
        activeRegionId,
        state.homeShortcut,
        state.workShortcut,
        homeTitleLabel,
        workTitleLabel,
        state.searchHistory,
        state.favoriteCards,
        state.nearbyStops,
        state.origin,
    ) {
        QuickSuggestionsBuilder.buildContextual(
            isDestinationField = activeInlineField == PlacePickerTarget.DESTINATION,
            hourOfDay = state.currentHourOfDay,
            activeRegionId = activeRegionId,
            homeShortcut = state.homeShortcut,
            workShortcut = state.workShortcut,
            homeLabel = homeTitleLabel,
            workLabel = workTitleLabel,
            searchHistory = state.searchHistory,
            favoriteCards = state.favoriteCards,
            nearbyStops = state.nearbyStops,
            excludePlace = if (activeInlineField == PlacePickerTarget.DESTINATION) state.origin else null,
            maxItems = 6,
        )
    }

    val showQuickIdleSuggestions = activeInlineField != null &&
        searchState.query.trim().isEmpty() &&
        quickPlaces.isNotEmpty()

    val hasInlineSuggestions = activeInlineField != null && (
        searchState.isSearching ||
            searchState.stopGroups.isNotEmpty() ||
            searchState.addresses.isNotEmpty() ||
            searchState.matchingRoutes.isNotEmpty() ||
            searchState.crossRegionMatches.isNotEmpty() ||
            searchState.query.trim().length >= 2
        )

    fun handleCrossRegionPlacePicked(selectedRegionId: String, place: RoutePlace) {
        val target = activeInlineField ?: return
        val label = place.displayLabel(myLocationLabel)
        when (target) {
            PlacePickerTarget.ORIGIN -> originText = label
            PlacePickerTarget.DESTINATION -> destinationText = label
            else -> Unit
        }
        onSelectCrossRegionPlace(target, selectedRegionId, place)
        placeSearchViewModel.reset()
        activeInlineField = null
        focusManager.clearFocus()
    }

    val useBottomDock = searchBarAtBottom && activeRegionId != null
    var showNearbyRadarMode by rememberSaveable { mutableStateOf(false) }
    val navBarBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    val imeBottom = WindowInsets.ime.asPaddingValues().calculateBottomPadding()
    val listBottomClearance = if (useBottomDock) 16.dp else (108.dp + navBarBottom)

    Column(
        modifier = modifier
            .fillMaxSize()
            .imePadding(),
    ) {
        LazyColumn(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth(),
            contentPadding = PaddingValues(
                start = 16.dp,
                end = 16.dp,
                top = 12.dp,
                bottom = listBottomClearance,
            ),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            // 0a. Automatic GPS Region Switch Chip (subtle & dismissible)
            state.autoSwitchedRegionBanner?.takeIf { it.isNotBlank() }?.let { regionName ->
                item(key = "gps_auto_switched_region_banner") {
                    AutoSwitchedRegionBanner(
                        regionName = regionName,
                        onDismiss = onDismissAutoSwitchedBanner,
                    )
                }
            }

            // 0b. Uninstalled Region Detected by GPS Suggestion Banner (1-tap open Regions)
            state.suggestedUninstalledRegionName?.takeIf { it.isNotBlank() }?.let { suggestedName ->
                item(key = "gps_suggested_uninstalled_region_banner") {
                    SuggestedUninstalledRegionBanner(
                        suggestedName = suggestedName,
                        onOpenRegions = onOpenRegions,
                        onDismiss = onDismissSuggestedRegion,
                    )
                }
            }

            // 0c. Prompt to download a timetable pack if user skipped onboarding with 0 regions
            if (activeRegionId == null) {
                item(key = "no_installed_region_card") {
                    NoInstalledRegionCard(
                        onOpenRegions = onOpenRegions,
                        activeDownload = activeDownload,
                    )
                }
                return@LazyColumn
            }

            // 1. Expiry warning banner (3-day or expired)
            val expiry = state.expiryAssessment
            if (expiry != null && expiry.needsWarning) {
                item(key = "region_expiry_banner") {
                    RegionExpiryWarningBanner(
                        expiry = expiry,
                        onOpenRegions = onOpenRegions,
                    )
                }
            }

            // 1b. Active region quick-switcher chip (visible when user has downloaded regions)
            if (!activeRegionDisplayName.isNullOrBlank()) {
                item(key = "active_region_switcher") {
                    ActiveRegionSwitcherBar(
                        activeRegionId = activeRegionId,
                        activeRegionName = activeRegionDisplayName,
                        installedRegions = installedRegionOptions,
                        onSelectRegion = onSwitchRegion,
                        onOpenRegionsManager = onOpenRegions,
                    )
                }
            }

            // 2. Unified Top Hero Search Card
            if (!useBottomDock) {
                item(key = "search_panel") {
                    Card(
                        shape = RoundedCornerShape(22.dp),
                        colors = CardDefaults.cardColors(containerColor = spojCardSurfaceColor()),
                    ) {
                        HomeSearchPanelCard(
                            activeRegionId = activeRegionId,
                            state = state,
                            searchState = searchState,
                            activeInlineField = activeInlineField,
                            originText = originText,
                            destinationText = destinationText,
                            originFocusRequester = originFocusRequester,
                            destinationFocusRequester = destinationFocusRequester,
                            quickPlaces = quickPlaces,
                            showQuickIdleSuggestions = showQuickIdleSuggestions,
                            hasInlineSuggestions = hasInlineSuggestions,
                            today = today,
                            shortDateFormatter = shortDateFormatter,
                            suggestionsAbove = false,
                            onOriginTextChange = { originText = it },
                            onDestinationTextChange = { destinationText = it },
                            onActiveInlineFieldChange = { activeInlineField = it },
                            onClearOrigin = onClearOrigin,
                            onClearDestination = onClearDestination,
                            onQueryChanged = placeSearchViewModel::onQueryChanged,
                            onResetPlaceSearch = placeSearchViewModel::reset,
                            onToggleStopGroupExpanded = placeSearchViewModel::toggleStopGroupExpanded,
                            onInlinePlacePicked = ::handleInlinePlacePicked,
                            onOpenRoute = onOpenRoute,
                            onSwap = onSwap,
                            onToggleMyLocation = onToggleMyLocation,
                            onSelectTimeMode = onSelectTimeMode,
                            onOpenTimePicker = { timePickerDialogMode = it },
                            onQuickPlusMin = onQuickPlusMin,
                            onTomorrowMorning = onTomorrowMorning,
                            onLastConnectionToday = onLastConnectionToday,
                            onToggleWheelchair = onToggleWheelchair,
                            onToggleBikes = onToggleBikes,
                            onToggleLessWalking = onToggleLessWalking,
                            onOpenParameters = onOpenParameters,
                            onSearchClick = onSearchClick,
                            onCrossRegionPlacePicked = ::handleCrossRegionPlacePicked,
                        )
                    }
                }
            }

            // 3. Pinned Shortcuts (Domov, Práca) — equal-height IntrinsicSize.Max
            item(key = "pinned_shortcuts") {
                val loc = state.currentLocation
                val isAtHome = remember(loc, state.homeShortcut) {
                    val h = state.homeShortcut
                    loc != null && h != null && h.lat > 1.0 &&
                        dev.spojka.transit.data.realtime.GeoMath.haversineMeters(loc.lat, loc.lon, h.lat, h.lon) < 140.0
                }
                val isAtWork = remember(loc, state.workShortcut) {
                    val w = state.workShortcut
                    loc != null && w != null && w.lat > 1.0 &&
                        dev.spojka.transit.data.realtime.GeoMath.haversineMeters(loc.lat, loc.lon, w.lat, w.lon) < 140.0
                }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(IntrinsicSize.Max),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    ShortcutCard(
                        title = stringResource(R.string.shortcut_home),
                        subtitle = state.homeShortcut?.stopName ?: stringResource(R.string.shortcut_set_hint),
                        icon = Icons.Rounded.Home,
                        preview = state.homeShortcutPreview,
                        isAtLocation = isAtHome,
                        onClick = { onTriggerShortcut(ShortcutType.HOME) },
                        onEdit = { onEditShortcut(ShortcutType.HOME) },
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight(),
                    )
                    ShortcutCard(
                        title = stringResource(R.string.shortcut_work),
                        subtitle = state.workShortcut?.stopName ?: stringResource(R.string.shortcut_set_hint),
                        icon = Icons.Rounded.Work,
                        preview = state.workShortcutPreview,
                        isAtLocation = isAtWork,
                        iconContainerColor = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.88f),
                        iconContentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                        onClick = { onTriggerShortcut(ShortcutType.WORK) },
                        onEdit = { onEditShortcut(ShortcutType.WORK) },
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight(),
                    )
                }
            }

            // 3a2. Starred / Pinned Specific Trips ("Pripnuté spoje")
            if (activeStarredTrips.isNotEmpty()) {
                item(key = "starred_trips_section") {
                    StarredTripsSection(
                        trips = activeStarredTrips,
                        onOpenTrip = { trip -> onOpenStopDepartures(trip.regionId, trip.boardStopId) },
                        onUnstarTrip = { trip -> starredStore.remove(trip.id) },
                    )
                }
            }

            // 3b. Pinned Favorite Routes (A -> B)
            if (state.pinnedRoutes.isNotEmpty()) {
                item(key = "pinned_routes_header") {
                    Text(
                        text = stringResource(R.string.home_pinned_routes_title),
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.semantics { heading() },
                    )
                }
                items(
                    state.pinnedRoutes,
                    key = { "pinned_route_${it.id}_${it.originId}_${it.destId}" },
                ) { route ->
                    val watch = state.commuteWatchesByRouteId[route.id]
                    PinnedRouteCard(
                        route = route,
                        watch = watch,
                        onClick = { onLaunchPinnedRoute(route) },
                        onConfigureWatch = { editingWatchRoute = route },
                        onRemove = { onUnpinRoute(route) },
                    )
                }
            }

            // 4. Live Favorite Stops Cards
            if (state.favoriteCards.isNotEmpty()) {
                item(key = "favorites_header") {
                    Text(
                        text = stringResource(R.string.home_favorites_title),
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.semantics { heading() },
                    )
                }
                items(state.favoriteCards, key = { "fav_${it.favorite.stopId}" }) { card ->
                    FavoriteStopCard(
                        card = card,
                        onClick = {
                            onOpenStopDepartures(card.favorite.regionId, card.favorite.stopId)
                        },
                    )
                }
            }

            // 5. Unified Nearby Stops / Nearby Radar section (1-tap view toggle, no duplicate list)
            val radarItems = NearbyRadarBuilder.build(state.nearbyStops, maxItems = 6)
            item(key = "nearby_header") {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(
                        text = stringResource(
                            if (showNearbyRadarMode && radarItems.isNotEmpty()) {
                                R.string.home_radar_title
                            } else {
                                R.string.home_nearby_title
                            },
                        ),
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.semantics { heading() },
                    )
                    if (radarItems.isNotEmpty()) {
                        FilterChip(
                            selected = showNearbyRadarMode,
                            onClick = { showNearbyRadarMode = !showNearbyRadarMode },
                            label = {
                                Text(
                                    text = stringResource(
                                        if (showNearbyRadarMode) {
                                            R.string.home_nearby_mode_stops
                                        } else {
                                            R.string.home_nearby_mode_radar
                                        },
                                    ),
                                    style = MaterialTheme.typography.labelMedium,
                                )
                            },
                        )
                    }
                }
            }
            if (state.nearbyStops.isEmpty()) {
                item(key = "nearby_empty") {
                    if (!hasLocationPermission) {
                        Surface(
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(16.dp),
                            color = spojCardSurfaceColor(),
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(14.dp),
                                verticalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                Text(
                                    text = stringResource(R.string.home_nearby_no_gps),
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                                FilledTonalButton(
                                    onClick = {
                                        locationPermissionLauncher.launch(
                                            arrayOf(
                                                Manifest.permission.ACCESS_FINE_LOCATION,
                                                Manifest.permission.ACCESS_COARSE_LOCATION,
                                            )
                                        )
                                    },
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.MyLocation,
                                        contentDescription = null,
                                        modifier = Modifier.size(18.dp),
                                    )
                                    Spacer(Modifier.width(8.dp))
                                    Text(stringResource(R.string.home_nearby_grant_gps_cta))
                                }
                            }
                        }
                    } else {
                        Text(
                            text = stringResource(R.string.home_nearby_waiting_gps),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            } else if (showNearbyRadarMode && radarItems.isNotEmpty()) {
                item(key = "nearby_departures_radar") {
                    NearbyDeparturesRadarStrip(
                        items = radarItems,
                        onOpenStop = { stopId -> onOpenStopDepartures(activeRegionId, stopId) },
                        showHeader = false,
                    )
                }
            } else {
                items(state.nearbyStops, key = { "nearby_${it.stop.stopId}" }) { nearby ->
                    NearbyStopCard(
                        nearby = nearby,
                        onClick = {
                            onOpenStopDepartures(activeRegionId, nearby.stop.stopId)
                        },
                    )
                }
            }

            // 6. Recent Search History
            if (state.searchHistory.isNotEmpty()) {
                item(key = "history_header") {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text(
                            text = stringResource(R.string.home_history_title),
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.semantics { heading() },
                        )
                        TextButton(onClick = onClearHistory) {
                            Text(text = stringResource(R.string.home_history_clear))
                        }
                    }
                }
                items(state.searchHistory.take(6), key = { "hist_${it.id}" }) { entry ->
                    Surface(
                        modifier = Modifier
                            .fillMaxWidth()
                            .defaultMinSize(minHeight = 48.dp)
                            .clickable(role = Role.Button) { onRepeatHistory(entry) },
                        shape = RoundedCornerShape(16.dp),
                        color = spojCardSurfaceColor(),
                    ) {
                        Row(
                            modifier = Modifier.padding(start = 14.dp, end = 4.dp, top = 6.dp, bottom = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Icon(
                                Icons.Rounded.History,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp),
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            Text(
                                text = entry.query,
                                style = MaterialTheme.typography.bodyMedium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f),
                            )
                            IconButton(
                                onClick = { onDeleteHistoryEntry(entry) },
                                modifier = Modifier.size(36.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Close,
                                    contentDescription = stringResource(R.string.home_history_delete_cd),
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(18.dp),
                                )
                            }
                        }
                    }
                }
            }
        }

        // Bottom-docked one-handed thumb-zone hero card (configurable in Settings)
        if (useBottomDock) {
            val dockBottomClearance = if (imeBottom > navBarBottom) 8.dp else (88.dp + navBarBottom)
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(
                        start = 12.dp,
                        end = 12.dp,
                        top = 6.dp,
                        bottom = dockBottomClearance,
                    ),
                shape = RoundedCornerShape(22.dp),
                color = spojCardSurfaceColor(),
                shadowElevation = 6.dp,
            ) {
                HomeSearchPanelCard(
                    activeRegionId = activeRegionId,
                    state = state,
                    searchState = searchState,
                    activeInlineField = activeInlineField,
                    originText = originText,
                    destinationText = destinationText,
                    originFocusRequester = originFocusRequester,
                    destinationFocusRequester = destinationFocusRequester,
                    quickPlaces = quickPlaces,
                    showQuickIdleSuggestions = showQuickIdleSuggestions,
                    hasInlineSuggestions = hasInlineSuggestions,
                    today = today,
                    shortDateFormatter = shortDateFormatter,
                    suggestionsAbove = true,
                    onOriginTextChange = { originText = it },
                    onDestinationTextChange = { destinationText = it },
                    onActiveInlineFieldChange = { activeInlineField = it },
                    onClearOrigin = onClearOrigin,
                    onClearDestination = onClearDestination,
                    onQueryChanged = placeSearchViewModel::onQueryChanged,
                    onResetPlaceSearch = placeSearchViewModel::reset,
                    onToggleStopGroupExpanded = placeSearchViewModel::toggleStopGroupExpanded,
                    onInlinePlacePicked = ::handleInlinePlacePicked,
                    onOpenRoute = onOpenRoute,
                    onSwap = onSwap,
                    onToggleMyLocation = onToggleMyLocation,
                    onSelectTimeMode = onSelectTimeMode,
                    onOpenTimePicker = { timePickerDialogMode = it },
                    onQuickPlusMin = onQuickPlusMin,
                    onTomorrowMorning = onTomorrowMorning,
                    onToggleWheelchair = onToggleWheelchair,
                    onToggleBikes = onToggleBikes,
                    onOpenParameters = onOpenParameters,
                    onSearchClick = onSearchClick,
                    onCrossRegionPlacePicked = ::handleCrossRegionPlacePicked,
                )
            }
        }
    }

    timePickerDialogMode?.let { dialogMode ->
        DateTimePickerDialog(
            mode = dialogMode,
            initialDate = state.timeSelection.serviceDate,
            initialTimeSec = state.timeSelection.timeSec,
            today = today,
            onConfirm = { confirmedMode, confirmedDate, confirmedTimeSec ->
                onSetCustomDateTime(confirmedMode, confirmedDate, confirmedTimeSec)
                timePickerDialogMode = null
            },
            onDismiss = { timePickerDialogMode = null },
        )
    }

    editingWatchRoute?.let { route ->
        CommuteWatchDialog(
            route = route,
            existingWatch = state.commuteWatchesByRouteId[route.id],
            onSave = { enabled, departureMinutesOfDay, daysMask, delayThreshold ->
                onSaveCommuteWatch(route, enabled, departureMinutesOfDay, daysMask, delayThreshold)
                editingWatchRoute = null
            },
            onDismiss = { editingWatchRoute = null },
        )
    }
}
