package dev.spojka.transit.feature.search

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Accessible
import androidx.compose.material.icons.rounded.Bookmark
import androidx.compose.material.icons.rounded.CalendarMonth
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DirectionsTransit
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.LocationOn
import androidx.compose.material.icons.rounded.MyLocation
import androidx.compose.material.icons.rounded.Navigation
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.NotificationsNone
import androidx.compose.material.icons.rounded.Place
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.SwapVert
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material.icons.rounded.Work
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TimePicker
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.verticalScroll
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.spojka.transit.core.database.meta.CommuteWatchEntity
import dev.spojka.transit.core.model.CarrierAppLink
import dev.spojka.transit.core.model.GtfsTime
import dev.spojka.transit.core.model.PinnedRoute
import dev.spojka.transit.core.model.RegionDataStatus
import dev.spojka.transit.core.model.Route
import dev.spojka.transit.core.model.RouteType
import dev.spojka.transit.core.model.ShortcutType
import dev.spojka.transit.core.model.SmsTicketOption
import dev.spojka.transit.core.routing.Itinerary
import dev.spojka.transit.core.routing.RoutePlace
import dev.spojka.transit.core.routing.RoutingPreferences
import dev.spojka.transit.core.ui.components.DelayBadge
import dev.spojka.transit.core.ui.components.EmptyStateCard
import dev.spojka.transit.core.ui.components.LineBadge
import dev.spojka.transit.core.ui.theme.TransportModeStyles
import kotlinx.coroutines.delay
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import kotlin.math.abs
import kotlin.math.roundToInt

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
    smsTicketsForRegion: (regionId: String) -> List<SmsTicketOption> = { homeViewModel.getSmsTickets(it) },
    carrierAppsForRegion: (regionId: String) -> List<CarrierAppLink> = { homeViewModel.getCarrierApps(it) },
    modifier: Modifier = Modifier,
) {
    val homeState by homeViewModel.uiState.collectAsStateWithLifecycle()
    val resultsState by resultsViewModel.uiState.collectAsStateWithLifecycle()
    val activeQuery = homeState.activeRouteQuery

    LaunchedEffect(activeQuery) {
        if (activeQuery != null) {
            resultsViewModel.search(activeQuery)
        }
    }

    LaunchedEffect(activeQuery, resultsState.selectedItinerary) {
        if (activeQuery != null && resultsState.selectedItinerary != null) {
            while (true) {
                delay(20_000L)
                resultsViewModel.refreshLiveVehicleStops()
            }
        }
    }

    BackHandler(enabled = activeQuery != null) {
        if (resultsState.selectedItinerary != null) {
            resultsViewModel.clearSelectedItinerary()
        } else {
            homeViewModel.clearActiveRouteQuery()
        }
    }

    when {
        activeQuery != null && resultsState.selectedItinerary != null -> {
            ConnectionDetailScreen(
                regionId = activeQuery.regionId,
                serviceDate = activeQuery.serviceDate,
                itinerary = resultsState.selectedItinerary!!,
                onBack = resultsViewModel::clearSelectedItinerary,
                onShowOnFullMap = { onShowItineraryOnMap(activeQuery.regionId, it) },
                smsTickets = smsTicketsForRegion(activeQuery.regionId),
                carrierApps = carrierAppsForRegion(activeQuery.regionId),
                elevatorOutages = resultsState.relevantElevatorOutages,
                liveVehicleStops = resultsState.liveVehicleStopsByTripId,
                shiftingLegIndex = resultsState.shiftingLegIndex,
                legShiftNotice = resultsState.legShiftNotice,
                onShiftTransitLeg = resultsViewModel::shiftTransitLeg,
                onFindAlternative = resultsViewModel::findAlternativeFor,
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
                modifier = modifier,
            )
        }

        else -> {
            HomeQuickStartContent(
                state = homeState,
                placeSearchViewModel = placeSearchViewModel,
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
                onToggleWheelchair = homeViewModel::toggleWheelchairOnly,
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
                onOpenRegions = onOpenRegions,
                onOpenStopDepartures = onOpenStopDepartures,
                onOpenRoute = onOpenRoute,
                onRepeatHistory = homeViewModel::repeatHistoryEntry,
                modifier = modifier,
            )
        }
    }

    // Fuzzy Place Picker Modal — used only for assigning pinned Domov / Práca shortcuts
    homeState.activePickerTarget?.let { target ->
        if (target == PlacePickerTarget.SHORTCUT_HOME || target == PlacePickerTarget.SHORTCUT_WORK) {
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
    onToggleWheelchair: () -> Unit,
    onOpenParameters: () -> Unit,
    onSearchClick: () -> Unit,
    onTriggerShortcut: (ShortcutType) -> Unit,
    onEditShortcut: (ShortcutType) -> Unit,
    onLaunchPinnedRoute: (PinnedRoute) -> Unit,
    onUnpinRoute: (PinnedRoute) -> Unit,
    onSaveCommuteWatch: (PinnedRoute, Boolean, Int, Int, Int) -> Unit,
    onOpenRegions: () -> Unit,
    onOpenStopDepartures: (regionId: String, stopId: String) -> Unit,
    onOpenRoute: (regionId: String, route: Route) -> Unit,
    onRepeatHistory: (dev.spojka.transit.core.model.SearchHistoryEntry) -> Unit,
    modifier: Modifier = Modifier,
) {
    val activeRegionId = state.activeRegion?.regionId
    val myLocationLabel = stringResource(R.string.search_my_location)
    val searchState by placeSearchViewModel.uiState.collectAsStateWithLifecycle()
    val focusManager = LocalFocusManager.current
    val originFocusRequester = remember { FocusRequester() }
    val destinationFocusRequester = remember { FocusRequester() }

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

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        // 1. Expiry warning banner (3-day or expired)
        val expiry = state.expiryAssessment
        if (expiry != null && expiry.needsWarning) {
            item(key = "region_expiry_banner") {
                val isExpired = expiry.status == RegionDataStatus.EXPIRED
                Card(
                    colors = CardDefaults.cardColors(
                        containerColor = if (isExpired) {
                            MaterialTheme.colorScheme.errorContainer
                        } else {
                            MaterialTheme.colorScheme.tertiaryContainer
                        },
                    ),
                    shape = RoundedCornerShape(14.dp),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Icon(Icons.Rounded.WarningAmber, contentDescription = null)
                        Text(
                            text = if (isExpired) {
                                stringResource(R.string.home_expiry_banner_expired)
                            } else {
                                stringResource(R.string.home_expiry_banner_soon, (expiry.daysRemaining ?: 0L).toInt().coerceAtLeast(1))
                            },
                            style = MaterialTheme.typography.bodyMedium,
                            modifier = Modifier.weight(1f),
                        )
                        OutlinedButton(onClick = onOpenRegions) {
                            Text(stringResource(R.string.home_open_regions))
                        }
                    }
                }
            }
        }

        // Empty region prompt
        if (activeRegionId == null) {
            item(key = "no_region_prompt") {
                EmptyStateCard(
                    icon = Icons.Rounded.Public,
                    title = stringResource(R.string.home_no_region_title),
                    subtitle = stringResource(R.string.home_no_region_body),
                    actionLabel = stringResource(R.string.home_open_regions),
                    onAction = onOpenRegions,
                )
            }
            return@LazyColumn
        }

        // 2. Compact Pubtran-style Odkiaľ -> Kam Panel
        item(key = "search_panel") {
            Card(
                shape = RoundedCornerShape(18.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            OutlinedTextField(
                                value = originText,
                                onValueChange = { value ->
                                    originText = value
                                    activeInlineField = PlacePickerTarget.ORIGIN
                                    if (value.isBlank()) onClearOrigin()
                                    placeSearchViewModel.onQueryChanged(activeRegionId, value)
                                },
                                singleLine = true,
                                placeholder = {
                                    Text(
                                        text = stringResource(R.string.search_origin_placeholder),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                },
                                leadingIcon = {
                                    Icon(
                                        imageVector = if (state.useMyLocationAsOrigin) Icons.Rounded.MyLocation else Icons.Rounded.Place,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(20.dp),
                                    )
                                },
                                trailingIcon = {
                                    if (originText.isNotEmpty()) {
                                        IconButton(
                                            onClick = {
                                                originText = ""
                                                onClearOrigin()
                                                activeInlineField = PlacePickerTarget.ORIGIN
                                                placeSearchViewModel.onQueryChanged(activeRegionId, "")
                                                originFocusRequester.requestFocus()
                                            },
                                        ) {
                                            Icon(
                                                Icons.Rounded.Close,
                                                contentDescription = stringResource(R.string.action_clear),
                                                modifier = Modifier.size(18.dp),
                                            )
                                        }
                                    }
                                },
                                shape = RoundedCornerShape(12.dp),
                                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next),
                                keyboardActions = KeyboardActions(
                                    onNext = {
                                        val firstStop = searchState.stopGroups.firstOrNull()
                                        if (activeInlineField == PlacePickerTarget.ORIGIN && firstStop != null && state.origin == null) {
                                            handleInlinePlacePicked(
                                                RoutePlace.StationGroupPlace(
                                                    stationName = firstStop.primaryStop.stopName,
                                                    stopIds = firstStop.allStopIds,
                                                    parentStationId = firstStop.primaryStop.stopId,
                                                    lat = firstStop.primaryStop.lat,
                                                    lon = firstStop.primaryStop.lon,
                                                )
                                            )
                                        } else {
                                            destinationFocusRequester.requestFocus()
                                        }
                                    },
                                ),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .focusRequester(originFocusRequester)
                                    .onFocusChanged { focusState ->
                                        if (focusState.isFocused) {
                                            activeInlineField = PlacePickerTarget.ORIGIN
                                            if (state.useMyLocationAsOrigin) {
                                                originText = ""
                                                placeSearchViewModel.onQueryChanged(activeRegionId, "")
                                            } else if (originText.isNotBlank() && state.origin == null) {
                                                placeSearchViewModel.onQueryChanged(activeRegionId, originText)
                                            }
                                        }
                                    },
                            )

                            OutlinedTextField(
                                value = destinationText,
                                onValueChange = { value ->
                                    destinationText = value
                                    activeInlineField = PlacePickerTarget.DESTINATION
                                    if (value.isBlank()) onClearDestination()
                                    placeSearchViewModel.onQueryChanged(activeRegionId, value)
                                },
                                singleLine = true,
                                placeholder = {
                                    Text(
                                        text = stringResource(R.string.search_destination_placeholder),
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
                                    if (destinationText.isNotEmpty()) {
                                        IconButton(
                                            onClick = {
                                                destinationText = ""
                                                onClearDestination()
                                                activeInlineField = PlacePickerTarget.DESTINATION
                                                placeSearchViewModel.onQueryChanged(activeRegionId, "")
                                                destinationFocusRequester.requestFocus()
                                            },
                                        ) {
                                            Icon(
                                                Icons.Rounded.Close,
                                                contentDescription = stringResource(R.string.action_clear),
                                                modifier = Modifier.size(18.dp),
                                            )
                                        }
                                    }
                                },
                                shape = RoundedCornerShape(12.dp),
                                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                                keyboardActions = KeyboardActions(
                                    onSearch = {
                                        val firstStop = searchState.stopGroups.firstOrNull()
                                        if (activeInlineField == PlacePickerTarget.DESTINATION && firstStop != null && state.destination == null) {
                                            handleInlinePlacePicked(
                                                RoutePlace.StationGroupPlace(
                                                    stationName = firstStop.primaryStop.stopName,
                                                    stopIds = firstStop.allStopIds,
                                                    parentStationId = firstStop.primaryStop.stopId,
                                                    lat = firstStop.primaryStop.lat,
                                                    lon = firstStop.primaryStop.lon,
                                                )
                                            )
                                        } else if (state.canSearch) {
                                            activeInlineField = null
                                            focusManager.clearFocus()
                                            onSearchClick()
                                        }
                                    },
                                ),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .focusRequester(destinationFocusRequester)
                                    .onFocusChanged { focusState ->
                                        if (focusState.isFocused) {
                                            activeInlineField = PlacePickerTarget.DESTINATION
                                            if (destinationText.isNotBlank() && state.destination == null) {
                                                placeSearchViewModel.onQueryChanged(activeRegionId, destinationText)
                                            }
                                        }
                                    },
                            )
                        }

                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            IconButton(
                                onClick = {
                                    activeInlineField = null
                                    placeSearchViewModel.reset()
                                    focusManager.clearFocus()
                                    onToggleMyLocation()
                                },
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.MyLocation,
                                    contentDescription = stringResource(R.string.search_my_location),
                                    tint = if (state.useMyLocationAsOrigin) {
                                        MaterialTheme.colorScheme.primary
                                    } else {
                                        MaterialTheme.colorScheme.onSurfaceVariant
                                    },
                                )
                            }
                            IconButton(
                                onClick = {
                                    activeInlineField = null
                                    placeSearchViewModel.reset()
                                    focusManager.clearFocus()
                                    onSwap()
                                },
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.SwapVert,
                                    contentDescription = stringResource(R.string.search_swap_cd),
                                )
                            }
                        }
                    }

                    // Inline live suggestions right below Odkiaľ / Kam (zero modal bottom sheet!)
                    val quickPlaces = remember(state.favoriteCards, state.nearbyStops) {
                        QuickSuggestionsBuilder.build(
                            favoriteCards = state.favoriteCards,
                            nearbyStops = state.nearbyStops,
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
                            searchState.query.trim().length >= 2
                        )

                    if (showQuickIdleSuggestions) {
                        Surface(
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(14.dp),
                            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 10.dp, vertical = 8.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                Text(
                                    text = stringResource(R.string.quick_suggestions_title),
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.padding(horizontal = 4.dp),
                                )
                                FlowRow(
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    verticalArrangement = Arrangement.spacedBy(6.dp),
                                ) {
                                    quickPlaces.forEach { (label, place) ->
                                        AssistChip(
                                            onClick = { handleInlinePlacePicked(place) },
                                            label = {
                                                Text(
                                                    text = label,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis,
                                                )
                                            },
                                        )
                                    }
                                }
                            }
                        }
                    } else if (hasInlineSuggestions) {
                        InlinePlaceSuggestionsPanel(
                            searchState = searchState,
                            onSelectPlace = ::handleInlinePlacePicked,
                            onToggleStopGroup = placeSearchViewModel::toggleStopGroupExpanded,
                            onSelectRoute = { route ->
                                placeSearchViewModel.reset()
                                activeInlineField = null
                                focusManager.clearFocus()
                                onOpenRoute(activeRegionId, route)
                            },
                            onDismiss = {
                                activeInlineField = null
                                placeSearchViewModel.reset()
                                focusManager.clearFocus()
                            },
                        )
                    }

                    // Time picker row + quick presets
                    val dateSuffix = if (state.timeSelection.serviceDate != today) {
                        " (${state.timeSelection.serviceDate.format(shortDateFormatter)})"
                    } else {
                        ""
                    }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        FilterChip(
                            selected = state.timeSelection.mode == SearchTimeMode.NOW,
                            onClick = { onSelectTimeMode(SearchTimeMode.NOW) },
                            label = { Text(stringResource(R.string.search_time_now)) },
                        )
                        FilterChip(
                            selected = state.timeSelection.mode == SearchTimeMode.DEPART_AT,
                            onClick = {
                                onSelectTimeMode(SearchTimeMode.DEPART_AT)
                                timePickerDialogMode = SearchTimeMode.DEPART_AT
                            },
                            label = {
                                val timeStr = GtfsTime.formatToDisplayTime(state.timeSelection.timeSec)
                                Text("${stringResource(R.string.search_time_depart)} $timeStr$dateSuffix")
                            },
                        )
                        FilterChip(
                            selected = state.timeSelection.mode == SearchTimeMode.ARRIVE_BY,
                            onClick = {
                                onSelectTimeMode(SearchTimeMode.ARRIVE_BY)
                                timePickerDialogMode = SearchTimeMode.ARRIVE_BY
                            },
                            label = {
                                val timeStr = GtfsTime.formatToDisplayTime(state.timeSelection.timeSec)
                                Text("${stringResource(R.string.search_time_arrive)} $timeStr$dateSuffix")
                            },
                        )
                        AssistChip(
                            onClick = { onQuickPlusMin(15) },
                            label = { Text(stringResource(R.string.search_chip_plus_15)) },
                        )
                        AssistChip(
                            onClick = { onQuickPlusMin(30) },
                            label = { Text(stringResource(R.string.search_chip_plus_30)) },
                        )
                        AssistChip(
                            onClick = onTomorrowMorning,
                            label = { Text(stringResource(R.string.search_chip_tomorrow_morning)) },
                        )
                        FilterChip(
                            selected = state.preferences.wheelchairOnly,
                            onClick = onToggleWheelchair,
                            leadingIcon = {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Rounded.Accessible,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp),
                                )
                            },
                            label = { Text(stringResource(R.string.search_chip_wheelchair)) },
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        FilledTonalIconButton(
                            onClick = onOpenParameters,
                            modifier = Modifier.size(48.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Tune,
                                contentDescription = stringResource(R.string.search_parameters_title),
                                modifier = Modifier.size(20.dp),
                            )
                        }
                        Button(
                            onClick = onSearchClick,
                            enabled = state.canSearch,
                            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 0.dp),
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Search,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp),
                            )
                            Spacer(Modifier.width(8.dp))
                            Text(
                                text = stringResource(R.string.search_find_button),
                                maxLines = 1,
                                softWrap = false,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
            }
        }

        // 3. Pinned Shortcuts (Domov, Práca)
        item(key = "pinned_shortcuts") {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                ShortcutCard(
                    title = stringResource(R.string.shortcut_home),
                    subtitle = state.homeShortcut?.stopName ?: stringResource(R.string.shortcut_set_hint),
                    icon = Icons.Rounded.Home,
                    onClick = { onTriggerShortcut(ShortcutType.HOME) },
                    onEdit = { onEditShortcut(ShortcutType.HOME) },
                    modifier = Modifier.weight(1f),
                )
                ShortcutCard(
                    title = stringResource(R.string.shortcut_work),
                    subtitle = state.workShortcut?.stopName ?: stringResource(R.string.shortcut_set_hint),
                    icon = Icons.Rounded.Work,
                    onClick = { onTriggerShortcut(ShortcutType.WORK) },
                    onEdit = { onEditShortcut(ShortcutType.WORK) },
                    modifier = Modifier.weight(1f),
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
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .defaultMinSize(minHeight = 48.dp)
                        .clickable(role = Role.Button) {
                            onOpenStopDepartures(card.favorite.regionId, card.favorite.stopId)
                        }
                        .semantics(mergeDescendants = true) {},
                    shape = RoundedCornerShape(14.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Icon(
                                Icons.Rounded.Star,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(18.dp),
                            )
                            Text(
                                text = card.favorite.stopName,
                                style = MaterialTheme.typography.titleMedium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        card.nextDepartures.forEach { snippet ->
                            SnippetRow(snippet)
                        }
                    }
                }
            }
        }

        // 5. Nearby Stops (Distance + Compass Direction + Next Departures)
        item(key = "nearby_header") {
            Text(
                text = stringResource(R.string.home_nearby_title),
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.semantics { heading() },
            )
        }
        if (state.nearbyStops.isEmpty()) {
            item(key = "nearby_empty") {
                Text(
                    text = stringResource(R.string.home_nearby_no_gps),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        } else {
            items(state.nearbyStops, key = { "nearby_${it.stop.stopId}" }) { nearby ->
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .defaultMinSize(minHeight = 48.dp)
                        .clickable(role = Role.Button) {
                            onOpenStopDepartures(activeRegionId, nearby.stop.stopId)
                        }
                        .semantics(mergeDescendants = true) {},
                    shape = RoundedCornerShape(14.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Text(
                                text = nearby.stop.stopName,
                                style = MaterialTheme.typography.titleSmall,
                                modifier = Modifier.weight(1f),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Navigation,
                                    contentDescription = nearby.compassLabel,
                                    modifier = Modifier
                                        .size(16.dp)
                                        .rotate(nearby.bearingDegrees),
                                    tint = MaterialTheme.colorScheme.primary,
                                )
                                Text(
                                    text = "${nearby.distanceMeters} m ${nearby.compassLabel}",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                        nearby.nextDepartures.forEach { snippet ->
                            SnippetRow(snippet)
                        }
                    }
                }
            }
        }

        // 6. Recent Search History
        if (state.searchHistory.isNotEmpty()) {
            item(key = "history_header") {
                Text(
                    text = stringResource(R.string.home_history_title),
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.semantics { heading() },
                )
            }
            items(state.searchHistory.take(6), key = { "hist_${it.id}" }) { entry ->
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .defaultMinSize(minHeight = 48.dp)
                        .clickable(role = Role.Button) { onRepeatHistory(entry) }
                        .semantics(mergeDescendants = true) {},
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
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
                    }
                }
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

@Composable
private fun PinnedRouteCard(
    route: PinnedRoute,
    watch: CommuteWatchEntity? = null,
    onClick: () -> Unit,
    onConfigureWatch: () -> Unit = {},
    onRemove: () -> Unit,
) {
    val isWatchEnabled = watch?.enabled == true
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = 52.dp)
            .clickable(role = Role.Button, onClick = onClick),
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 14.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Icon(
                imageVector = Icons.Rounded.Bookmark,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(18.dp),
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "${route.originLabel} → ${route.destLabel}",
                    style = MaterialTheme.typography.titleSmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (watch != null && watch.enabled) {
                    val daysLabel = if (watch.daysOfWeekMask == CommuteWatchEvaluator.EVERY_DAY_MASK) {
                        stringResource(R.string.commute_watch_days_daily)
                    } else {
                        stringResource(R.string.commute_watch_days_weekdays)
                    }
                    Text(
                        text = stringResource(
                            R.string.commute_watch_badge_active,
                            CommuteWatchEvaluator.formatMinutesOfDay(watch.departureMinutesOfDay),
                            daysLabel,
                        ),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            if (route.id > 0L) {
                IconButton(
                    onClick = onConfigureWatch,
                    modifier = Modifier.size(48.dp),
                ) {
                    Icon(
                        imageVector = if (isWatchEnabled) {
                            Icons.Rounded.NotificationsActive
                        } else {
                            Icons.Rounded.NotificationsNone
                        },
                        contentDescription = stringResource(R.string.commute_watch_cd),
                        tint = if (isWatchEnabled) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                        modifier = Modifier.size(20.dp),
                    )
                }
            }
            IconButton(
                onClick = onRemove,
                modifier = Modifier.size(48.dp),
            ) {
                Icon(
                    imageVector = Icons.Rounded.Close,
                    contentDescription = stringResource(R.string.pinned_route_remove_cd),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(18.dp),
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
private fun CommuteWatchDialog(
    route: PinnedRoute,
    existingWatch: CommuteWatchEntity?,
    onSave: (enabled: Boolean, departureMinutesOfDay: Int, daysOfWeekMask: Int, delayThresholdMinutes: Int) -> Unit,
    onDismiss: () -> Unit,
) {
    var enabled by remember(existingWatch) { mutableStateOf(existingWatch?.enabled ?: true) }
    val defaultDepMin = existingWatch?.departureMinutesOfDay ?: (7 * 60 + 30)
    val timePickerState = rememberTimePickerState(
        initialHour = (defaultDepMin / 60).coerceIn(0, 23),
        initialMinute = (defaultDepMin % 60).coerceIn(0, 59),
        is24Hour = true,
    )
    var daysMask by remember(existingWatch) {
        mutableStateOf(existingWatch?.daysOfWeekMask ?: CommuteWatchEvaluator.WEEKDAYS_MASK)
    }
    var delayThreshold by remember(existingWatch) {
        mutableStateOf(existingWatch?.delayThresholdMinutes ?: 4)
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(stringResource(R.string.commute_watch_dialog_title))
                Text(
                    text = "${route.originLabel} → ${route.destLabel}",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(
                        text = stringResource(R.string.commute_watch_enable_label),
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.weight(1f),
                    )
                    Switch(
                        checked = enabled,
                        onCheckedChange = { enabled = it },
                    )
                }

                Text(
                    text = stringResource(R.string.commute_watch_departure_label),
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.primary,
                )
                TimePicker(state = timePickerState)

                Text(
                    text = stringResource(R.string.commute_watch_days_label),
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.primary,
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    FilterChip(
                        selected = daysMask == CommuteWatchEvaluator.WEEKDAYS_MASK,
                        onClick = { daysMask = CommuteWatchEvaluator.WEEKDAYS_MASK },
                        label = { Text(stringResource(R.string.commute_watch_days_weekdays)) },
                    )
                    FilterChip(
                        selected = daysMask == CommuteWatchEvaluator.EVERY_DAY_MASK,
                        onClick = { daysMask = CommuteWatchEvaluator.EVERY_DAY_MASK },
                        label = { Text(stringResource(R.string.commute_watch_days_daily)) },
                    )
                }

                Text(
                    text = stringResource(R.string.commute_watch_threshold_label),
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.primary,
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    listOf(4, 8).forEach { threshold ->
                        FilterChip(
                            selected = delayThreshold == threshold,
                            onClick = { delayThreshold = threshold },
                            label = { Text(stringResource(R.string.commute_watch_threshold_min, threshold)) },
                        )
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val minutesOfDay = timePickerState.hour * 60 + timePickerState.minute
                    onSave(enabled, minutesOfDay, daysMask, delayThreshold)
                },
            ) {
                Text(stringResource(R.string.commute_watch_save))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.datetime_picker_cancel))
            }
        },
    )
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
private fun DateTimePickerDialog(
    mode: SearchTimeMode,
    initialDate: LocalDate,
    initialTimeSec: Int,
    today: LocalDate,
    onConfirm: (SearchTimeMode, LocalDate, Int) -> Unit,
    onDismiss: () -> Unit,
) {
    val tomorrow = remember(today) { today.plusDays(1) }
    val dateFormatter = remember { DateTimeFormatter.ofPattern("d.M.yyyy") }
    var selectedDate by remember(initialDate) { mutableStateOf(initialDate) }
    var showDatePicker by remember { mutableStateOf(false) }

    val initialHour = ((initialTimeSec / 3600) % 24).coerceIn(0, 23)
    val initialMinute = ((initialTimeSec % 3600) / 60).coerceIn(0, 59)
    val timePickerState = rememberTimePickerState(
        initialHour = initialHour,
        initialMinute = initialMinute,
        is24Hour = true,
    )

    val titleRes = if (mode == SearchTimeMode.ARRIVE_BY) {
        R.string.search_time_arrive
    } else {
        R.string.search_time_depart
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(titleRes)) },
        text = {
            Column(
                modifier = Modifier.fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    FilterChip(
                        selected = selectedDate == today,
                        onClick = { selectedDate = today },
                        label = { Text(stringResource(R.string.datetime_picker_today)) },
                    )
                    FilterChip(
                        selected = selectedDate == tomorrow,
                        onClick = { selectedDate = tomorrow },
                        label = { Text(stringResource(R.string.datetime_picker_tomorrow)) },
                    )
                    val isCustomDate = selectedDate != today && selectedDate != tomorrow
                    FilterChip(
                        selected = isCustomDate,
                        onClick = { showDatePicker = true },
                        leadingIcon = {
                            Icon(
                                imageVector = Icons.Rounded.CalendarMonth,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp),
                            )
                        },
                        label = {
                            Text(
                                text = if (isCustomDate) {
                                    selectedDate.format(dateFormatter)
                                } else {
                                    stringResource(R.string.datetime_picker_pick_date)
                                },
                                maxLines = 1,
                            )
                        },
                    )
                }

                TimePicker(state = timePickerState)
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val chosenSec = timePickerState.hour * 3600 + timePickerState.minute * 60
                    onConfirm(mode, selectedDate, chosenSec)
                },
            ) {
                Text(stringResource(R.string.datetime_picker_confirm))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.datetime_picker_cancel))
            }
        },
    )

    if (showDatePicker) {
        val initialMillis = selectedDate.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()
        val datePickerState = rememberDatePickerState(initialSelectedDateMillis = initialMillis)
        DatePickerDialog(
            onDismissRequest = { showDatePicker = false },
            confirmButton = {
                TextButton(
                    onClick = {
                        datePickerState.selectedDateMillis?.let { millis ->
                            selectedDate = Instant.ofEpochMilli(millis).atZone(ZoneOffset.UTC).toLocalDate()
                        }
                        showDatePicker = false
                    },
                ) {
                    Text(stringResource(R.string.datetime_picker_confirm))
                }
            },
            dismissButton = {
                TextButton(onClick = { showDatePicker = false }) {
                    Text(stringResource(R.string.datetime_picker_cancel))
                }
            },
        ) {
            DatePicker(state = datePickerState)
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun InlinePlaceSuggestionsPanel(
    searchState: PlaceSearchUiState,
    onSelectPlace: (RoutePlace) -> Unit,
    onToggleStopGroup: (String) -> Unit,
    onSelectRoute: (Route) -> Unit,
    onDismiss: () -> Unit,
) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        tonalElevation = 1.dp,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 10.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            if (searchState.isSearching) {
                LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
            }

            if (searchState.stopGroups.isNotEmpty()) {
                Text(
                    text = stringResource(R.string.picker_section_stops),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.padding(horizontal = 4.dp),
                )
                searchState.stopGroups.take(6).forEach { group ->
                    val isExpanded = group.primaryStop.stopId in searchState.expandedStopGroupKeys
                    Column(modifier = Modifier.fillMaxWidth()) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .defaultMinSize(minHeight = 48.dp)
                                .clickable(role = Role.Button) {
                                    val place = if (group.platforms.size > 1) {
                                        RoutePlace.StationGroupPlace(
                                            stationName = group.primaryStop.stopName,
                                            stopIds = group.allStopIds,
                                            parentStationId = group.primaryStop.stopId,
                                            lat = group.primaryStop.lat,
                                            lon = group.primaryStop.lon,
                                        )
                                    } else {
                                        RoutePlace.StopPlace(
                                            stopId = group.primaryStop.stopId,
                                            stopName = group.primaryStop.stopName,
                                            lat = group.primaryStop.lat,
                                            lon = group.primaryStop.lon,
                                        )
                                    }
                                    onSelectPlace(place)
                                }
                                .padding(horizontal = 6.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Icon(
                                Icons.Rounded.DirectionsTransit,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(18.dp),
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = group.primaryStop.stopName,
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = FontWeight.Medium,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                if (group.platforms.size > 1) {
                                    Text(
                                        text = stringResource(R.string.picker_platforms_expand, group.platforms.size),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            }
                            if (group.platforms.size > 1) {
                                IconButton(
                                    onClick = { onToggleStopGroup(group.primaryStop.stopId) },
                                    modifier = Modifier.size(48.dp),
                                ) {
                                    Icon(
                                        imageVector = if (isExpanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                                        contentDescription = stringResource(
                                            if (isExpanded) dev.spojka.transit.core.ui.R.string.alerts_collapse
                                            else dev.spojka.transit.core.ui.R.string.alerts_expand
                                        ),
                                        modifier = Modifier.size(20.dp),
                                    )
                                }
                            }
                        }

                        if (isExpanded && group.platforms.size > 1) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(start = 28.dp, bottom = 4.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp),
                            ) {
                                group.platforms.forEach { platform ->
                                    val platLabel = platform.platformCode?.takeIf { it.isNotBlank() } ?: platform.stopId
                                    Surface(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clickable {
                                                onSelectPlace(
                                                    RoutePlace.StopPlace(
                                                        stopId = platform.stopId,
                                                        stopName = "${platform.stopName} ($platLabel)",
                                                        lat = platform.lat,
                                                        lon = platform.lon,
                                                    )
                                                )
                                            },
                                        shape = RoundedCornerShape(8.dp),
                                        color = MaterialTheme.colorScheme.surface,
                                    ) {
                                        Text(
                                            text = stringResource(R.string.picker_platform_item, platLabel),
                                            style = MaterialTheme.typography.labelMedium,
                                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            if (searchState.addresses.isNotEmpty()) {
                if (searchState.stopGroups.isNotEmpty()) HorizontalDivider()
                Text(
                    text = stringResource(R.string.picker_section_addresses),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.padding(horizontal = 4.dp),
                )
                searchState.addresses.take(4).forEach { address ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .defaultMinSize(minHeight = 48.dp)
                            .clickable(role = Role.Button) {
                                onSelectPlace(
                                    RoutePlace.CoordinatePlace(
                                        lat = address.lat,
                                        lon = address.lon,
                                        label = address.label,
                                    )
                                )
                            }
                            .padding(horizontal = 6.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Icon(
                            Icons.Rounded.LocationOn,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.secondary,
                            modifier = Modifier.size(18.dp),
                        )
                        Text(
                            text = address.label,
                            style = MaterialTheme.typography.bodyMedium,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
            }

            if (searchState.matchingRoutes.isNotEmpty()) {
                if (searchState.stopGroups.isNotEmpty() || searchState.addresses.isNotEmpty()) HorizontalDivider()
                Text(
                    text = stringResource(R.string.picker_section_lines),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.padding(horizontal = 4.dp),
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.padding(horizontal = 4.dp, vertical = 2.dp),
                ) {
                    searchState.matchingRoutes.take(8).forEach { route ->
                        Surface(
                            modifier = Modifier.clickable { onSelectRoute(route) },
                            shape = RoundedCornerShape(8.dp),
                            color = MaterialTheme.colorScheme.surface,
                        ) {
                            LineBadge(
                                routeShortName = route.shortName,
                                routeType = route.routeType,
                                routeColorHex = route.color,
                                routeTextColorHex = route.textColor,
                                modifier = Modifier.padding(4.dp),
                            )
                        }
                    }
                }
            }

            if (!searchState.isSearching &&
                searchState.stopGroups.isEmpty() &&
                searchState.addresses.isEmpty() &&
                searchState.matchingRoutes.isEmpty() &&
                searchState.query.trim().length >= 2
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 6.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(
                        text = stringResource(R.string.picker_empty),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    IconButton(onClick = onDismiss, modifier = Modifier.size(48.dp)) {
                        Icon(
                            Icons.Rounded.Close,
                            contentDescription = stringResource(R.string.action_close),
                            modifier = Modifier.size(18.dp),
                        )
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun ShortcutCard(
    title: String,
    subtitle: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    onClick: () -> Unit,
    onEdit: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Card(
        modifier = modifier
            .defaultMinSize(minHeight = 56.dp)
            .combinedClickable(
                role = Role.Button,
                onClick = onClick,
                onLongClick = onEdit,
            ),
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.55f)),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 12.dp, end = 2.dp, top = 4.dp, bottom = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(20.dp))
            Spacer(Modifier.width(8.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(text = title, style = MaterialTheme.typography.titleSmall, maxLines = 1)
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            IconButton(onClick = onEdit, modifier = Modifier.size(48.dp)) {
                Icon(
                    Icons.Rounded.Edit,
                    contentDescription = stringResource(R.string.shortcut_edit_cd),
                    modifier = Modifier.size(18.dp),
                )
            }
        }
    }
}

@Composable
private fun SnippetRow(snippet: HomeDepartureSnippet) {
    val dep = snippet.departure
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        LineBadge(
            routeShortName = dep.routeShortName,
            routeType = dep.routeType,
            routeColorHex = dep.routeColor,
            routeTextColorHex = dep.routeTextColor,
        )
        Text(
            text = dep.headsign,
            style = MaterialTheme.typography.bodyMedium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        DelayBadge(delaySeconds = snippet.delaySeconds, isRealtime = snippet.isRealtime)
        Text(
            text = if (snippet.countdownMinutes < 1) "< 1 min" else "${snippet.countdownMinutes} min",
            style = MaterialTheme.typography.labelLarge,
            fontWeight = FontWeight.Bold,
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
private fun SearchParametersBottomSheet(
    preferences: RoutingPreferences,
    onDirectOnlyChange: (Boolean) -> Unit,
    onWheelchairChange: (Boolean) -> Unit,
    onMaxTransfersChange: (Int) -> Unit,
    onMinTransferSecChange: (Int) -> Unit,
    onToggleRouteType: (RouteType) -> Unit,
    onWalkSpeedChange: (Double) -> Unit,
    onDismiss: () -> Unit,
) {
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text(
                text = stringResource(R.string.search_parameters_title),
                style = MaterialTheme.typography.headlineSmall,
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(stringResource(R.string.search_param_direct_only))
                Switch(checked = preferences.maxTransfers == 0, onCheckedChange = onDirectOnlyChange)
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(stringResource(R.string.search_param_wheelchair))
                Switch(checked = preferences.wheelchairOnly, onCheckedChange = onWheelchairChange)
            }

            Text(stringResource(R.string.search_param_max_transfers, preferences.maxTransfers))
            Slider(
                value = preferences.maxTransfers.toFloat(),
                onValueChange = { onMaxTransfersChange(it.roundToInt()) },
                valueRange = 0f..4f,
                steps = 3,
            )

            val transferMin = (preferences.minTransferTimeSec / 60).coerceIn(1, 15)
            Text(stringResource(R.string.search_param_min_transfer, transferMin))
            Slider(
                value = transferMin.toFloat(),
                onValueChange = { onMinTransferSecChange(it.roundToInt() * 60) },
                valueRange = 1f..15f,
                steps = 13,
            )

            Text(stringResource(R.string.search_param_modes), style = MaterialTheme.typography.titleSmall)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                val modes = listOf(RouteType.TRAM, RouteType.TROLLEYBUS, RouteType.BUS, RouteType.RAIL)
                modes.forEach { mode ->
                    val style = TransportModeStyles.resolve(mode)
                    val selected = preferences.allowedRouteTypes.isEmpty() || mode in preferences.allowedRouteTypes
                    FilterChip(
                        selected = selected,
                        onClick = { onToggleRouteType(mode) },
                        label = { Text(stringResource(style.labelRes)) },
                    )
                }
            }

            Text(stringResource(R.string.search_param_walk_speed), style = MaterialTheme.typography.titleSmall)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(
                    1.0 to R.string.search_walk_slow,
                    1.35 to R.string.search_walk_normal,
                    1.65 to R.string.search_walk_fast,
                ).forEach { (speed, labelRes) ->
                    FilterChip(
                        selected = abs(preferences.walkSpeedMps - speed) < 0.15,
                        onClick = { onWalkSpeedChange(speed) },
                        label = { Text(stringResource(labelRes)) },
                    )
                }
            }

            FilledTonalButton(onClick = onDismiss, modifier = Modifier.fillMaxWidth()) {
                Text(stringResource(R.string.action_close))
            }
            Spacer(Modifier.height(16.dp))
        }
    }
}
