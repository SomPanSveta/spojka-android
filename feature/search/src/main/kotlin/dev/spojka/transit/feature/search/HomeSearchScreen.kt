package dev.spojka.transit.feature.search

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
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Accessible
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.MyLocation
import androidx.compose.material.icons.rounded.Place
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.SwapVert
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material.icons.rounded.Work
import androidx.compose.material3.AssistChip
import androidx.compose.material3.AssistChipDefaults
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.spojka.transit.core.model.CarrierAppLink
import dev.spojka.transit.core.model.GeoCoordinates
import dev.spojka.transit.core.model.GtfsTime
import dev.spojka.transit.core.model.PinnedRoute
import dev.spojka.transit.core.model.RegionDataStatus
import dev.spojka.transit.core.model.Route
import dev.spojka.transit.core.model.ShortcutType
import dev.spojka.transit.core.model.SmsTicketOption
import dev.spojka.transit.core.routing.Itinerary
import dev.spojka.transit.core.routing.RoutePlace
import dev.spojka.transit.core.ui.components.EmptyStateCard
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
    searchBarAtBottom: Boolean = false,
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
    when {
        activeQuery != null && selectedItinerary != null -> {
            ConnectionDetailScreen(
                regionId = activeQuery.regionId,
                serviceDate = activeQuery.serviceDate,
                itinerary = selectedItinerary,
                onBack = resultsViewModel::clearSelectedItinerary,
                onShowOnFullMap = { onShowItineraryOnMap(activeQuery.regionId, it) },
                onTrackVehicleOnMap = { tripId ->
                    val resolvedRegionId = resultsState.query?.regionId
                        ?: homeState.activeRegion?.regionId
                    if (!resolvedRegionId.isNullOrBlank() && tripId.isNotBlank()) {
                        onTrackVehicleOnMap(resolvedRegionId, tripId)
                    }
                },
                onRefreshRealtime = resultsViewModel::refreshRealtimeSilently,
                smsTickets = smsTicketsForRegion(activeQuery.regionId),
                carrierApps = carrierAppsForRegion(activeQuery.regionId),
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
                modifier = modifier,
            )
        }

        else -> {
            HomeQuickStartContent(
                state = homeState,
                placeSearchViewModel = placeSearchViewModel,
                searchBarAtBottom = searchBarAtBottom,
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
                onDismissAutoSwitchedBanner = homeViewModel::dismissAutoSwitchedRegionBanner,
                onDismissSuggestedRegion = homeViewModel::dismissSuggestedUninstalledRegion,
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
    searchBarAtBottom: Boolean = false,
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
    onDismissAutoSwitchedBanner: () -> Unit = {},
    onDismissSuggestedRegion: () -> Unit = {},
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
            searchState.query.trim().length >= 2
        )

    @Composable
    fun InlineSuggestionsBlock(boundedScroll: Boolean) {
        if (!showQuickIdleSuggestions && !hasInlineSuggestions) return
        val regionIdNonNull = activeRegionId ?: return
        val containerModifier = if (boundedScroll) {
            Modifier
                .fillMaxWidth()
                .heightIn(max = 220.dp)
                .verticalScroll(rememberScrollState())
        } else {
            Modifier.fillMaxWidth()
        }
        Column(modifier = containerModifier) {
            if (showQuickIdleSuggestions) {
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(16.dp),
                    color = spojNestedSurfaceColor(),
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
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            quickPlaces.forEach { item ->
                                val chipIcon = when (item.kind) {
                                    QuickSuggestionKind.SHORTCUT_HOME -> Icons.Rounded.Home
                                    QuickSuggestionKind.SHORTCUT_WORK -> Icons.Rounded.Work
                                    QuickSuggestionKind.FREQUENT_HISTORY -> Icons.Rounded.History
                                    QuickSuggestionKind.FAVORITE -> Icons.Rounded.Star
                                    QuickSuggestionKind.NEARBY -> Icons.Rounded.Place
                                }
                                AssistChip(
                                    onClick = { handleInlinePlacePicked(item.place) },
                                    shape = RoundedCornerShape(50),
                                    border = null,
                                    colors = AssistChipDefaults.assistChipColors(
                                        containerColor = spojCardSurfaceColor(),
                                        labelColor = MaterialTheme.colorScheme.onSurface,
                                        leadingIconContentColor = MaterialTheme.colorScheme.primary,
                                    ),
                                    leadingIcon = {
                                        Icon(
                                            imageVector = chipIcon,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.primary,
                                            modifier = Modifier.size(16.dp),
                                        )
                                    },
                                    label = {
                                        Text(
                                            text = item.label,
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
                    currentLocation = state.currentLocation,
                    onSelectPlace = ::handleInlinePlacePicked,
                    onToggleStopGroup = placeSearchViewModel::toggleStopGroupExpanded,
                    onSelectRoute = { route ->
                        placeSearchViewModel.reset()
                        activeInlineField = null
                        focusManager.clearFocus()
                        onOpenRoute(regionIdNonNull, route)
                    },
                    onDismiss = {
                        activeInlineField = null
                        placeSearchViewModel.reset()
                        focusManager.clearFocus()
                    },
                )
            }
        }
    }

    @Composable
    fun SearchPanelCardContent(suggestionsAbove: Boolean) {
        val regionIdNonNull = activeRegionId ?: return
        val haptics = LocalHapticFeedback.current
        val isLightTheme = MaterialTheme.colorScheme.background.luminance() > 0.5f
        val primaryColor = MaterialTheme.colorScheme.primary
        val destinationMarkerColor = MaterialTheme.colorScheme.tertiary
        val spineTrackColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.42f)
        val nestedBg = spojNestedSurfaceColor()

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = if (suggestionsAbove) 10.dp else 12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            if (suggestionsAbove) {
                InlineSuggestionsBlock(boundedScroll = true)
            }

            // Unified Dribbble A->B Input Well + Left Dotted Connector Spine + Floating Swap Button
            Box(modifier = Modifier.fillMaxWidth()) {
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(16.dp),
                    color = nestedBg,
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(IntrinsicSize.Min),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        // Left visual route spine: Origin 10.dp hollow ring -> dotted vertical line -> Destination 10.dp filled dot
                        Canvas(
                            modifier = Modifier
                                .width(38.dp)
                                .fillMaxHeight(),
                        ) {
                            val centerX = size.width * 0.54f
                            val yOrigin = size.height * 0.25f
                            val yDest = size.height * 0.75f
                            val lineStart = yOrigin + 7.5.dp.toPx()
                            val lineEnd = yDest - 7.5.dp.toPx()

                            // Origin hollow/tonal ring (10.dp) with primary stroke
                            drawCircle(
                                color = primaryColor.copy(alpha = if (state.useMyLocationAsOrigin) 0.22f else 0.10f),
                                radius = 5.dp.toPx(),
                                center = Offset(centerX, yOrigin),
                            )
                            drawCircle(
                                color = primaryColor,
                                radius = 4.dp.toPx(),
                                center = Offset(centerX, yOrigin),
                                style = Stroke(width = 2.2.dp.toPx()),
                            )

                            // Vertical dotted connector spine
                            if (lineEnd > lineStart) {
                                drawLine(
                                    color = spineTrackColor,
                                    start = Offset(centerX, lineStart),
                                    end = Offset(centerX, lineEnd),
                                    strokeWidth = 2.dp.toPx(),
                                    cap = StrokeCap.Round,
                                    pathEffect = PathEffect.dashPathEffect(
                                        floatArrayOf(2.dp.toPx(), 4.5.dp.toPx()),
                                        0f,
                                    ),
                                )
                            }

                            // Destination filled accent dot (10.dp)
                            drawCircle(
                                color = destinationMarkerColor.copy(alpha = 0.18f),
                                radius = 6.8.dp.toPx(),
                                center = Offset(centerX, yDest),
                            )
                            drawCircle(
                                color = destinationMarkerColor,
                                radius = 5.dp.toPx(),
                                center = Offset(centerX, yDest),
                            )
                        }

                        // Stacked borderless input rows separated by a crisp hairline divider
                        Column(modifier = Modifier.weight(1f)) {
                            // Origin ("Odkiaľ") row
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .defaultMinSize(minHeight = 48.dp)
                                    .padding(end = 50.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                BasicTextField(
                                    value = originText,
                                    onValueChange = { value ->
                                        originText = value
                                        activeInlineField = PlacePickerTarget.ORIGIN
                                        if (value.isBlank()) onClearOrigin()
                                        placeSearchViewModel.onQueryChanged(regionIdNonNull, value)
                                    },
                                    singleLine = true,
                                    textStyle = MaterialTheme.typography.bodyMedium.copy(
                                        fontSize = 15.sp,
                                        lineHeight = 20.sp,
                                        fontWeight = if (originText.isNotEmpty()) FontWeight.Medium else FontWeight.Normal,
                                        color = if (state.useMyLocationAsOrigin && activeInlineField != PlacePickerTarget.ORIGIN) {
                                            MaterialTheme.colorScheme.primary
                                        } else {
                                            MaterialTheme.colorScheme.onSurface
                                        },
                                    ),
                                    cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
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
                                        .weight(1f)
                                        .focusRequester(originFocusRequester)
                                        .onFocusChanged { focusState ->
                                            if (focusState.isFocused) {
                                                activeInlineField = PlacePickerTarget.ORIGIN
                                                if (state.useMyLocationAsOrigin) {
                                                    originText = ""
                                                    placeSearchViewModel.onQueryChanged(regionIdNonNull, "")
                                                } else if (originText.isNotBlank() && state.origin == null) {
                                                    placeSearchViewModel.onQueryChanged(regionIdNonNull, originText)
                                                }
                                            }
                                        },
                                    decorationBox = { innerTextField ->
                                        Box(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .defaultMinSize(minHeight = 48.dp),
                                            contentAlignment = Alignment.CenterStart,
                                        ) {
                                            if (originText.isEmpty()) {
                                                Text(
                                                    text = stringResource(R.string.search_origin_placeholder),
                                                    style = MaterialTheme.typography.bodyMedium.copy(fontSize = 15.sp),
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis,
                                                )
                                            }
                                            innerTextField()
                                        }
                                    },
                                )

                                if (originText.isNotEmpty()) {
                                    IconButton(
                                        onClick = {
                                            originText = ""
                                            onClearOrigin()
                                            activeInlineField = PlacePickerTarget.ORIGIN
                                            placeSearchViewModel.onQueryChanged(regionIdNonNull, "")
                                            originFocusRequester.requestFocus()
                                        },
                                        modifier = Modifier.size(width = 36.dp, height = 48.dp),
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.Close,
                                            contentDescription = stringResource(R.string.action_clear),
                                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                            modifier = Modifier.size(18.dp),
                                        )
                                    }
                                }

                                IconButton(
                                    onClick = {
                                        activeInlineField = null
                                        placeSearchViewModel.reset()
                                        focusManager.clearFocus()
                                        onToggleMyLocation()
                                    },
                                    modifier = Modifier.size(width = 40.dp, height = 48.dp),
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.MyLocation,
                                        contentDescription = stringResource(R.string.search_my_location),
                                        tint = if (state.useMyLocationAsOrigin) {
                                            MaterialTheme.colorScheme.primary
                                        } else {
                                            MaterialTheme.colorScheme.onSurfaceVariant
                                        },
                                        modifier = Modifier.size(19.dp),
                                    )
                                }
                            }

                            HorizontalDivider(
                                modifier = Modifier.padding(end = 50.dp),
                                thickness = 1.dp,
                                color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f),
                            )

                            // Destination ("Kam") row
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .defaultMinSize(minHeight = 48.dp)
                                    .padding(end = 50.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                BasicTextField(
                                    value = destinationText,
                                    onValueChange = { value ->
                                        destinationText = value
                                        activeInlineField = PlacePickerTarget.DESTINATION
                                        if (value.isBlank()) onClearDestination()
                                        placeSearchViewModel.onQueryChanged(regionIdNonNull, value)
                                    },
                                    singleLine = true,
                                    textStyle = MaterialTheme.typography.bodyMedium.copy(
                                        fontSize = 15.sp,
                                        lineHeight = 20.sp,
                                        fontWeight = if (destinationText.isNotEmpty()) FontWeight.Medium else FontWeight.Normal,
                                        color = MaterialTheme.colorScheme.onSurface,
                                    ),
                                    cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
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
                                        .weight(1f)
                                        .focusRequester(destinationFocusRequester)
                                        .onFocusChanged { focusState ->
                                            if (focusState.isFocused) {
                                                activeInlineField = PlacePickerTarget.DESTINATION
                                                if (destinationText.isNotBlank() && state.destination == null) {
                                                    placeSearchViewModel.onQueryChanged(regionIdNonNull, destinationText)
                                                }
                                            }
                                        },
                                    decorationBox = { innerTextField ->
                                        Box(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .defaultMinSize(minHeight = 48.dp),
                                            contentAlignment = Alignment.CenterStart,
                                        ) {
                                            if (destinationText.isEmpty()) {
                                                Text(
                                                    text = stringResource(R.string.search_destination_placeholder),
                                                    style = MaterialTheme.typography.bodyMedium.copy(fontSize = 15.sp),
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis,
                                                )
                                            }
                                            innerTextField()
                                        }
                                    },
                                )

                                if (destinationText.isNotEmpty()) {
                                    IconButton(
                                        onClick = {
                                            destinationText = ""
                                            onClearDestination()
                                            activeInlineField = PlacePickerTarget.DESTINATION
                                            placeSearchViewModel.onQueryChanged(regionIdNonNull, "")
                                            destinationFocusRequester.requestFocus()
                                        },
                                        modifier = Modifier.size(width = 36.dp, height = 48.dp),
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.Close,
                                            contentDescription = stringResource(R.string.action_clear),
                                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                            modifier = Modifier.size(18.dp),
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                // Floating overlapping circular Swap (⇅) button straddling the divider (40.dp inside 48.dp hit target)
                Box(
                    modifier = Modifier
                        .align(Alignment.CenterEnd)
                        .padding(end = 4.dp)
                        .size(48.dp)
                        .clip(CircleShape)
                        .clickable(role = Role.Button) {
                            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            activeInlineField = null
                            placeSearchViewModel.reset()
                            focusManager.clearFocus()
                            onSwap()
                        },
                    contentAlignment = Alignment.Center,
                ) {
                    Surface(
                        modifier = Modifier.size(40.dp),
                        shape = CircleShape,
                        color = if (isLightTheme) {
                            MaterialTheme.colorScheme.surfaceContainerLowest
                        } else {
                            MaterialTheme.colorScheme.surfaceContainerHigh
                        },
                        shadowElevation = 3.dp,
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.Rounded.SwapVert,
                                contentDescription = stringResource(R.string.search_swap_cd),
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(20.dp),
                            )
                        }
                    }
                }
            }

            if (!suggestionsAbove) {
                InlineSuggestionsBlock(boundedScroll = false)
            }

            // Borderless tonal pill time selector & quick presets
            val dateSuffix = if (state.timeSelection.serviceDate != today) {
                " (${state.timeSelection.serviceDate.format(shortDateFormatter)})"
            } else {
                ""
            }
            val filterChipColors = FilterChipDefaults.filterChipColors(
                containerColor = nestedBg,
                labelColor = MaterialTheme.colorScheme.onSurfaceVariant,
                iconColor = MaterialTheme.colorScheme.primary,
                selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                selectedLabelColor = MaterialTheme.colorScheme.onPrimaryContainer,
                selectedLeadingIconColor = MaterialTheme.colorScheme.onPrimaryContainer,
            )
            val assistChipColors = AssistChipDefaults.assistChipColors(
                containerColor = nestedBg,
                labelColor = MaterialTheme.colorScheme.onSurfaceVariant,
                leadingIconContentColor = MaterialTheme.colorScheme.primary,
            )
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
                    shape = RoundedCornerShape(50),
                    border = null,
                    colors = filterChipColors,
                    label = { Text(stringResource(R.string.search_time_now), maxLines = 1, softWrap = false) },
                )
                FilterChip(
                    selected = state.timeSelection.mode == SearchTimeMode.DEPART_AT,
                    onClick = {
                        onSelectTimeMode(SearchTimeMode.DEPART_AT)
                        timePickerDialogMode = SearchTimeMode.DEPART_AT
                    },
                    shape = RoundedCornerShape(50),
                    border = null,
                    colors = filterChipColors,
                    label = {
                        val label = if (state.timeSelection.mode == SearchTimeMode.DEPART_AT) {
                            val timeStr = GtfsTime.formatToDisplayTime(state.timeSelection.timeSec)
                            "${stringResource(R.string.search_time_depart_short)} $timeStr$dateSuffix"
                        } else {
                            stringResource(R.string.search_time_depart_short)
                        }
                        Text(label, maxLines = 1, softWrap = false)
                    },
                )
                FilterChip(
                    selected = state.timeSelection.mode == SearchTimeMode.ARRIVE_BY,
                    onClick = {
                        onSelectTimeMode(SearchTimeMode.ARRIVE_BY)
                        timePickerDialogMode = SearchTimeMode.ARRIVE_BY
                    },
                    shape = RoundedCornerShape(50),
                    border = null,
                    colors = filterChipColors,
                    label = {
                        val label = if (state.timeSelection.mode == SearchTimeMode.ARRIVE_BY) {
                            val timeStr = GtfsTime.formatToDisplayTime(state.timeSelection.timeSec)
                            "${stringResource(R.string.search_time_arrive_short)} $timeStr$dateSuffix"
                        } else {
                            stringResource(R.string.search_time_arrive_short)
                        }
                        Text(label, maxLines = 1, softWrap = false)
                    },
                )
                AssistChip(
                    onClick = { onQuickPlusMin(15) },
                    shape = RoundedCornerShape(50),
                    border = null,
                    colors = assistChipColors,
                    label = { Text(stringResource(R.string.search_chip_plus_15)) },
                )
                AssistChip(
                    onClick = { onQuickPlusMin(30) },
                    shape = RoundedCornerShape(50),
                    border = null,
                    colors = assistChipColors,
                    label = { Text(stringResource(R.string.search_chip_plus_30)) },
                )
                AssistChip(
                    onClick = onTomorrowMorning,
                    shape = RoundedCornerShape(50),
                    border = null,
                    colors = assistChipColors,
                    label = { Text(stringResource(R.string.search_chip_tomorrow_morning)) },
                )
                FilterChip(
                    selected = state.preferences.wheelchairOnly,
                    onClick = onToggleWheelchair,
                    shape = RoundedCornerShape(50),
                    border = null,
                    colors = filterChipColors,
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

            // Compact bottom action bar: circular Tune button + stadium pill Primary Search CTA
            val hasActiveCustomFilters = state.preferences.maxTransfers < 3 ||
                state.preferences.wheelchairOnly ||
                state.preferences.allowedRouteTypes.isNotEmpty()
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                FilledTonalIconButton(
                    onClick = onOpenParameters,
                    colors = IconButtonDefaults.filledTonalIconButtonColors(
                        containerColor = if (hasActiveCustomFilters) {
                            MaterialTheme.colorScheme.secondaryContainer
                        } else {
                            nestedBg
                        },
                        contentColor = if (hasActiveCustomFilters) {
                            MaterialTheme.colorScheme.onSecondaryContainer
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                    ),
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
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.primary,
                        contentColor = MaterialTheme.colorScheme.onPrimary,
                        disabledContainerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.72f),
                        disabledContentColor = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.80f),
                    ),
                    contentPadding = PaddingValues(horizontal = 18.dp, vertical = 0.dp),
                    shape = RoundedCornerShape(50),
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
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }

    val useBottomDock = searchBarAtBottom && activeRegionId != null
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
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.85f),
                        contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(start = 14.dp, end = 4.dp, top = 6.dp, bottom = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.MyLocation,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(18.dp),
                            )
                            Text(
                                text = stringResource(R.string.home_region_auto_switched_banner, regionName),
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.Medium,
                                modifier = Modifier.weight(1f),
                            )
                            IconButton(
                                onClick = onDismissAutoSwitchedBanner,
                                modifier = Modifier.size(36.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Close,
                                    contentDescription = stringResource(R.string.action_close),
                                    modifier = Modifier.size(18.dp),
                                )
                            }
                        }
                    }
                }
            }

            // 0b. Uninstalled Region Detected by GPS Suggestion Banner (1-tap open Regions)
            state.suggestedUninstalledRegionName?.takeIf { it.isNotBlank() }?.let { suggestedName ->
                item(key = "gps_suggested_uninstalled_region_banner") {
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.78f),
                        contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(start = 14.dp, end = 4.dp, top = 6.dp, bottom = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Public,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp),
                            )
                            Text(
                                text = stringResource(R.string.home_region_suggest_install_banner, suggestedName),
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.Medium,
                                modifier = Modifier.weight(1f),
                            )
                            TextButton(onClick = onOpenRegions) {
                                Text(
                                    text = stringResource(R.string.home_region_suggest_install_action),
                                    fontWeight = FontWeight.Bold,
                                )
                            }
                            IconButton(
                                onClick = onDismissSuggestedRegion,
                                modifier = Modifier.size(36.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Close,
                                    contentDescription = stringResource(R.string.action_close),
                                    modifier = Modifier.size(18.dp),
                                )
                            }
                        }
                    }
                }
            }

            // 0c. Prompt to download a timetable pack if user skipped onboarding with 0 regions
            if (activeRegionId == null) {
                item(key = "no_installed_region_card") {
                    Surface(
                        shape = RoundedCornerShape(20.dp),
                        color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f),
                        contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(18.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Public,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(24.dp),
                                )
                                Text(
                                    text = stringResource(R.string.home_empty_region_title),
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.SemiBold,
                                )
                            }
                            Text(
                                text = stringResource(R.string.home_empty_region_subtitle),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            Spacer(Modifier.height(2.dp))
                            Button(
                                onClick = onOpenRegions,
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Text(
                                    text = stringResource(R.string.home_empty_region_cta),
                                    fontWeight = FontWeight.SemiBold,
                                )
                            }
                        }
                    }
                }
            }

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
                        shape = RoundedCornerShape(16.dp),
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

            // 2. Unified Top Hero Search Card
            if (!useBottomDock) {
                item(key = "search_panel") {
                    Card(
                        shape = RoundedCornerShape(22.dp),
                        colors = CardDefaults.cardColors(containerColor = spojCardSurfaceColor()),
                    ) {
                        SearchPanelCardContent(suggestionsAbove = false)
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

            // 3a. 0-click Nearby Departures Radar ("Radar najbližších liniek")
            val radarItems = NearbyRadarBuilder.build(state.nearbyStops, maxItems = 6)
            if (radarItems.isNotEmpty()) {
                item(key = "nearby_departures_radar") {
                    NearbyDeparturesRadarStrip(
                        items = radarItems,
                        onOpenStop = { stopId -> onOpenStopDepartures(activeRegionId, stopId) },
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
                        shape = RoundedCornerShape(16.dp),
                        color = spojCardSurfaceColor(),
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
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
                SearchPanelCardContent(suggestionsAbove = true)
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

@SuppressLint("MissingPermission")
@Composable
private fun HomeLiveLocationObserver(
    onLocationUpdated: (lat: Double, lon: Double) -> Unit,
    onResumeRefresh: () -> Unit,
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val latestOnLocationUpdated by rememberUpdatedState(onLocationUpdated)
    val latestOnResumeRefresh by rememberUpdatedState(onResumeRefresh)

    DisposableEffect(context, lifecycleOwner) {
        val manager = context.getSystemService(Context.LOCATION_SERVICE) as? LocationManager
        var registered = false

        val listener = object : LocationListener {
            override fun onLocationChanged(location: Location) {
                if (GeoCoordinates.isValid(location.latitude, location.longitude)) {
                    latestOnLocationUpdated(location.latitude, location.longitude)
                }
            }

            @Deprecated("Deprecated in Java")
            override fun onStatusChanged(provider: String?, status: Int, extras: Bundle?) = Unit
            override fun onProviderEnabled(provider: String) = Unit
            override fun onProviderDisabled(provider: String) = Unit
        }

        fun hasGrantedLocationPermission(): Boolean {
            val fine = ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.ACCESS_FINE_LOCATION,
            ) == PackageManager.PERMISSION_GRANTED
            val coarse = ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.ACCESS_COARSE_LOCATION,
            ) == PackageManager.PERMISSION_GRANTED
            return fine || coarse
        }

        fun startListening() {
            if (registered || manager == null || !hasGrantedLocationPermission()) return
            val providers = listOf(LocationManager.GPS_PROVIDER, LocationManager.NETWORK_PROVIDER)
            providers.forEach { provider ->
                runCatching {
                    if (manager.isProviderEnabled(provider)) {
                        manager.requestLocationUpdates(
                            provider,
                            8_000L,
                            50f,
                            listener,
                            Looper.getMainLooper(),
                        )
                        registered = true
                    }
                }
            }
        }

        fun stopListening() {
            if (!registered || manager == null) return
            runCatching { manager.removeUpdates(listener) }
            registered = false
        }

        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_RESUME -> {
                    startListening()
                    if (hasGrantedLocationPermission()) {
                        latestOnResumeRefresh()
                    }
                }
                Lifecycle.Event.ON_PAUSE -> stopListening()
                else -> Unit
            }
        }

        lifecycleOwner.lifecycle.addObserver(observer)
        if (lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) {
            startListening()
        }

        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            stopListening()
        }
    }
}
