package dev.spoj.transit.feature.search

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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.MyLocation
import androidx.compose.material.icons.rounded.Navigation
import androidx.compose.material.icons.rounded.Place
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.SwapVert
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material.icons.rounded.Work
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.spoj.transit.core.model.GtfsTime
import dev.spoj.transit.core.model.RegionDataStatus
import dev.spoj.transit.core.model.Route
import dev.spoj.transit.core.model.RouteType
import dev.spoj.transit.core.model.ShortcutType
import dev.spoj.transit.core.model.SmsTicketOption
import dev.spoj.transit.core.routing.Itinerary
import dev.spoj.transit.core.routing.RoutingPreferences
import dev.spoj.transit.core.ui.components.DelayBadge
import dev.spoj.transit.core.ui.components.EmptyStateCard
import dev.spoj.transit.core.ui.components.LineBadge
import dev.spoj.transit.core.ui.theme.TransportModeStyles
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
    smsTicketsForRegion: (regionId: String) -> List<SmsTicketOption> = { emptyList() },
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

    when {
        activeQuery != null && resultsState.selectedItinerary != null -> {
            ConnectionDetailScreen(
                regionId = activeQuery.regionId,
                serviceDate = activeQuery.serviceDate,
                itinerary = resultsState.selectedItinerary!!,
                onBack = resultsViewModel::clearSelectedItinerary,
                onShowOnFullMap = { onShowItineraryOnMap(activeQuery.regionId, it) },
                smsTickets = smsTicketsForRegion(activeQuery.regionId),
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
                modifier = modifier,
            )
        }

        else -> {
            HomeQuickStartContent(
                state = homeState,
                onOpenPicker = homeViewModel::openPlacePicker,
                onSwap = homeViewModel::swapOriginAndDestination,
                onToggleMyLocation = homeViewModel::toggleMyLocationAsOrigin,
                onSelectTimeMode = homeViewModel::setTimeMode,
                onQuickPlusMin = homeViewModel::applyQuickTimePlusMinutes,
                onTomorrowMorning = homeViewModel::applyTomorrowMorning,
                onOpenParameters = { homeViewModel.setShowParametersSheet(true) },
                onSearchClick = { homeViewModel.launchSearch() },
                onTriggerShortcut = { homeViewModel.triggerPinnedShortcut(it) },
                onEditShortcut = { type ->
                    homeViewModel.openPlacePicker(
                        if (type == ShortcutType.WORK) PlacePickerTarget.SHORTCUT_WORK else PlacePickerTarget.SHORTCUT_HOME
                    )
                },
                onOpenRegions = onOpenRegions,
                onOpenStopDepartures = onOpenStopDepartures,
                onRepeatHistory = homeViewModel::repeatHistoryEntry,
                modifier = modifier,
            )
        }
    }

    // Unified Fuzzy Place Picker Modal
    homeState.activePickerTarget?.let { target ->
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

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun HomeQuickStartContent(
    state: HomeSearchUiState,
    onOpenPicker: (PlacePickerTarget) -> Unit,
    onSwap: () -> Unit,
    onToggleMyLocation: () -> Unit,
    onSelectTimeMode: (SearchTimeMode) -> Unit,
    onQuickPlusMin: (Int) -> Unit,
    onTomorrowMorning: () -> Unit,
    onOpenParameters: () -> Unit,
    onSearchClick: () -> Unit,
    onTriggerShortcut: (ShortcutType) -> Unit,
    onEditShortcut: (ShortcutType) -> Unit,
    onOpenRegions: () -> Unit,
    onOpenStopDepartures: (regionId: String, stopId: String) -> Unit,
    onRepeatHistory: (dev.spoj.transit.core.model.SearchHistoryEntry) -> Unit,
    modifier: Modifier = Modifier,
) {
    val activeRegionId = state.activeRegion?.regionId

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
                            PlaceFieldButton(
                                label = state.origin?.displayLabel(stringResource(R.string.search_my_location))
                                    ?: stringResource(R.string.search_origin_placeholder),
                                isPlaceholder = state.origin == null,
                                leadingIcon = if (state.useMyLocationAsOrigin) Icons.Rounded.MyLocation else Icons.Rounded.Place,
                                onClick = { onOpenPicker(PlacePickerTarget.ORIGIN) },
                            )
                            PlaceFieldButton(
                                label = state.destination?.displayLabel(stringResource(R.string.search_my_location))
                                    ?: stringResource(R.string.search_destination_placeholder),
                                isPlaceholder = state.destination == null,
                                leadingIcon = Icons.Rounded.Search,
                                onClick = { onOpenPicker(PlacePickerTarget.DESTINATION) },
                            )
                        }

                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            IconButton(onClick = onToggleMyLocation) {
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
                            IconButton(onClick = onSwap) {
                                Icon(
                                    imageVector = Icons.Rounded.SwapVert,
                                    contentDescription = stringResource(R.string.search_swap_cd),
                                )
                            }
                        }
                    }

                    // Time picker row + quick presets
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
                            onClick = { onSelectTimeMode(SearchTimeMode.DEPART_AT) },
                            label = {
                                val timeStr = GtfsTime.formatToDisplayTime(state.timeSelection.timeSec)
                                Text("${stringResource(R.string.search_time_depart)} $timeStr")
                            },
                        )
                        FilterChip(
                            selected = state.timeSelection.mode == SearchTimeMode.ARRIVE_BY,
                            onClick = { onSelectTimeMode(SearchTimeMode.ARRIVE_BY) },
                            label = {
                                val timeStr = GtfsTime.formatToDisplayTime(state.timeSelection.timeSec)
                                Text("${stringResource(R.string.search_time_arrive)} $timeStr")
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
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        OutlinedButton(onClick = onOpenParameters) {
                            Icon(Icons.Rounded.Tune, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(stringResource(R.string.search_parameters_title))
                        }
                        Button(
                            onClick = onSearchClick,
                            enabled = state.canSearch,
                            modifier = Modifier.weight(1f),
                        ) {
                            Icon(Icons.Rounded.Search, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(stringResource(R.string.search_find_button))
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

        // 4. Live Favorite Stops Cards
        if (state.favoriteCards.isNotEmpty()) {
            item(key = "favorites_header") {
                Text(
                    text = stringResource(R.string.home_favorites_title),
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.primary,
                )
            }
            items(state.favoriteCards, key = { "fav_${it.favorite.stopId}" }) { card ->
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { onOpenStopDepartures(card.favorite.regionId, card.favorite.stopId) },
                    shape = RoundedCornerShape(14.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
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
                        .clickable { onOpenStopDepartures(activeRegionId, nearby.stop.stopId) },
                    shape = RoundedCornerShape(14.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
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
                )
            }
            items(state.searchHistory.take(6), key = { "hist_${it.id}" }) { entry ->
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { onRepeatHistory(entry) },
                    shape = RoundedCornerShape(10.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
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
}

@Composable
private fun PlaceFieldButton(
    label: String,
    isPlaceholder: Boolean,
    leadingIcon: androidx.compose.ui.graphics.vector.ImageVector,
    onClick: () -> Unit,
) {
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Icon(
                imageVector = leadingIcon,
                contentDescription = null,
                modifier = Modifier.size(18.dp),
                tint = if (isPlaceholder) {
                    MaterialTheme.colorScheme.onSurfaceVariant
                } else {
                    MaterialTheme.colorScheme.primary
                },
            )
            Text(
                text = label,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = if (isPlaceholder) FontWeight.Normal else FontWeight.SemiBold,
                color = if (isPlaceholder) {
                    MaterialTheme.colorScheme.onSurfaceVariant
                } else {
                    MaterialTheme.colorScheme.onSurface
                },
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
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
        modifier = modifier.combinedClickable(
            onClick = onClick,
            onLongClick = onEdit,
        ),
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.45f)),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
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
            IconButton(onClick = onEdit, modifier = Modifier.size(28.dp)) {
                Icon(
                    Icons.Rounded.Edit,
                    contentDescription = stringResource(R.string.shortcut_edit_cd),
                    modifier = Modifier.size(16.dp),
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
