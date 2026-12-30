package dev.spojka.transit.feature.departures

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DirectionsTransit
import androidx.compose.material.icons.rounded.FormatListBulleted
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.StarBorder
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import dev.spojka.transit.core.database.region.StopGroup
import dev.spojka.transit.core.ui.components.DelayBadge
import dev.spojka.transit.core.ui.components.EmptyStateCard
import dev.spojka.transit.core.ui.components.LineBadge
import dev.spojka.transit.core.ui.components.ServiceAlertBanner
import dev.spojka.transit.core.ui.components.SkeletonList
import dev.spojka.transit.core.ui.components.VehicleAttributeRow
import kotlinx.coroutines.delay

private const val DEPARTURES_AUTO_REFRESH_INTERVAL_MS = 15_000L

/**
 * Top-level Departures feature screen hosting:
 *  - Tab 1: Pubtran-style Departure Board + inline Stop Switcher + Trip Timeline Bottom Sheet
 *  - Tab 2: Classic Line Browser & Physical Stop-Pole Timetable Grid
 */
@Composable
fun DeparturesScreen(
    departuresViewModel: DeparturesViewModel,
    tripTimelineViewModel: TripTimelineViewModel,
    lineTimetableViewModel: LineTimetableViewModel,
    onTrackVehicleOnMap: (regionId: String, tripId: String, vehicleId: String?) -> Unit = { _, _, _ -> },
    initialRegionId: String? = null,
    initialStopId: String? = null,
    modifier: Modifier = Modifier,
) {
    LaunchedEffect(initialRegionId, initialStopId) {
        if (!initialRegionId.isNullOrBlank() && !initialStopId.isNullOrBlank()) {
            departuresViewModel.openStop(initialRegionId, initialStopId)
        }
    }

    val state by departuresViewModel.uiState.collectAsStateWithLifecycle()
    val lifecycleOwner = LocalLifecycleOwner.current

    // Lifecycle-aware 15-second silent auto-refresh for countdowns and live delays
    LaunchedEffect(
        lifecycleOwner,
        state.selectedTab,
        state.activeRegionId,
        state.selectedStopGroup?.primaryStop?.stopId,
    ) {
        if (state.selectedTab != DeparturesModeTab.BOARD ||
            state.activeRegionId == null ||
            state.selectedStopGroup == null
        ) {
            return@LaunchedEffect
        }
        lifecycleOwner.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            while (true) {
                delay(DEPARTURES_AUTO_REFRESH_INTERVAL_MS)
                departuresViewModel.refreshSilently()
            }
        }
    }

    Column(modifier = modifier.fillMaxSize()) {
        PrimaryTabRow(selectedTabIndex = state.selectedTab.ordinal) {
            Tab(
                selected = state.selectedTab == DeparturesModeTab.BOARD,
                onClick = { departuresViewModel.selectTab(DeparturesModeTab.BOARD) },
                text = { Text(stringResource(R.string.dep_tab_board)) },
                icon = { Icon(Icons.Rounded.Schedule, contentDescription = null) },
            )
            Tab(
                selected = state.selectedTab == DeparturesModeTab.LINES,
                onClick = { departuresViewModel.selectTab(DeparturesModeTab.LINES) },
                text = { Text(stringResource(R.string.dep_tab_lines)) },
                icon = { Icon(Icons.Rounded.FormatListBulleted, contentDescription = null) },
            )
        }

        when (state.selectedTab) {
            DeparturesModeTab.BOARD -> DeparturesBoardContent(
                state = state,
                onSearchQueryChange = departuresViewModel::updateStopSearchQuery,
                onSelectStopGroup = departuresViewModel::selectStopGroup,
                onSelectFavoriteStop = { regionId, stopId -> departuresViewModel.openStop(regionId, stopId) },
                onToggleFavorite = departuresViewModel::toggleFavorite,
                onRefresh = departuresViewModel::refreshNow,
                onSelectLineFilter = departuresViewModel::selectLineFilter,
                onSelectHeadsignFilter = departuresViewModel::selectHeadsignFilter,
                onSelectPlatformFilter = departuresViewModel::selectPlatformFilter,
                onResetFilters = departuresViewModel::resetFilters,
                onClickDeparture = departuresViewModel::openTripTimeline,
            )

            DeparturesModeTab.LINES -> LineBrowserAndTimetableHost(
                viewModel = lineTimetableViewModel,
            )
        }
    }

    val selectedDep = state.selectedDepartureForTimeline
    val activeRegion = state.activeRegionId
    if (selectedDep != null && activeRegion != null) {
        TripTimelineBottomSheet(
            regionId = activeRegion,
            departure = selectedDep.departure,
            viewModel = tripTimelineViewModel,
            onDismiss = departuresViewModel::dismissTripTimeline,
            onTrackVehicleOnMap = onTrackVehicleOnMap,
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DeparturesBoardContent(
    state: DeparturesUiState,
    onSearchQueryChange: (String) -> Unit,
    onSelectStopGroup: (StopGroup) -> Unit,
    onSelectFavoriteStop: (regionId: String, stopId: String) -> Unit,
    onToggleFavorite: () -> Unit,
    onRefresh: () -> Unit,
    onSelectLineFilter: (String?) -> Unit,
    onSelectHeadsignFilter: (String?) -> Unit,
    onSelectPlatformFilter: (String?) -> Unit,
    onResetFilters: () -> Unit,
    onClickDeparture: (DepartureRowUiModel) -> Unit,
    modifier: Modifier = Modifier,
) {
    var showStopSwitcher by rememberSaveable { mutableStateOf(false) }

    if (state.activeRegionId == null && !state.isLoadingInitial) {
        Column(
            modifier = modifier
                .fillMaxSize()
                .padding(16.dp),
            verticalArrangement = Arrangement.Center,
        ) {
            EmptyStateCard(
                icon = Icons.Rounded.DirectionsTransit,
                title = stringResource(R.string.dep_empty_no_region_title),
                subtitle = stringResource(R.string.dep_empty_no_region_body),
            )
        }
        return
    }

    Column(modifier = modifier.fillMaxSize()) {
        // Stop switcher header + favorite star + refresh
        Surface(
            color = MaterialTheme.colorScheme.surface,
            tonalElevation = 2.dp,
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .defaultMinSize(minHeight = 48.dp)
                            .clickable(role = Role.Button) { showStopSwitcher = !showStopSwitcher },
                        verticalArrangement = Arrangement.Center,
                    ) {
                        Text(
                            text = state.selectedStopGroup?.primaryStop?.stopName
                                ?: stringResource(R.string.dep_stop_search_placeholder),
                            style = MaterialTheme.typography.headlineSmall,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.semantics { heading() },
                        )
                        val platformSummary = state.selectedStopGroup?.platforms
                            ?.takeIf { it.size > 1 }
                            ?.mapNotNull { it.platformCode?.takeIf(String::isNotBlank) }
                            ?.distinct()
                            ?.joinToString(" • ")
                            .orEmpty()
                        if (platformSummary.isNotEmpty()) {
                            Text(
                                text = platformSummary,
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }

                    IconButton(onClick = { showStopSwitcher = !showStopSwitcher }) {
                        Icon(
                            imageVector = if (showStopSwitcher) Icons.Rounded.Close else Icons.Rounded.Search,
                            contentDescription = stringResource(R.string.dep_stop_search_placeholder),
                        )
                    }
                    IconButton(onClick = onToggleFavorite, enabled = state.selectedStopGroup != null) {
                        Icon(
                            imageVector = if (state.isFavorite) Icons.Rounded.Star else Icons.Rounded.StarBorder,
                            contentDescription = stringResource(
                                if (state.isFavorite) R.string.dep_favorite_remove else R.string.dep_favorite_add
                            ),
                            tint = if (state.isFavorite) {
                                MaterialTheme.colorScheme.primary
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            },
                        )
                    }
                    IconButton(onClick = onRefresh, enabled = state.selectedStopGroup != null) {
                        Icon(
                            Icons.Rounded.Refresh,
                            contentDescription = stringResource(R.string.dep_refresh_cd),
                        )
                    }
                }

                // Inline stop switcher search bar + favorite quick pills
                if (showStopSwitcher) {
                    OutlinedTextField(
                        value = state.searchQuery,
                        onValueChange = onSearchQueryChange,
                        placeholder = { Text(stringResource(R.string.dep_stop_search_placeholder)) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                        leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
                    )
                    if (state.favoriteStops.isNotEmpty() && state.searchQuery.isBlank()) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            state.favoriteStops.forEach { fav ->
                                AssistChip(
                                    onClick = {
                                        showStopSwitcher = false
                                        onSelectFavoriteStop(fav.regionId, fav.stopId)
                                    },
                                    label = { Text(fav.stopName, maxLines = 1) },
                                    leadingIcon = {
                                        Icon(
                                            Icons.Rounded.Star,
                                            contentDescription = null,
                                            modifier = Modifier.size(16.dp),
                                        )
                                    },
                                )
                            }
                        }
                    }
                    if (state.searchResults.isNotEmpty()) {
                        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            state.searchResults.take(6).forEach { group ->
                                Surface(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .defaultMinSize(minHeight = 48.dp)
                                        .clickable(role = Role.Button) {
                                            showStopSwitcher = false
                                            onSelectStopGroup(group)
                                        },
                                    shape = RoundedCornerShape(8.dp),
                                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                                ) {
                                    Text(
                                        text = group.primaryStop.stopName,
                                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 12.dp),
                                        style = MaterialTheme.typography.bodyMedium,
                                    )
                                }
                            }
                        }
                    }
                }

                // Quick filter chips (Line, Direction/Headsign, Platform + Reset)
                if (state.availableLines.isNotEmpty() || state.availablePlatforms.isNotEmpty()) {
                    DepartureFilterChipRow(
                        state = state,
                        onSelectLine = onSelectLineFilter,
                        onSelectHeadsign = onSelectHeadsignFilter,
                        onSelectPlatform = onSelectPlatformFilter,
                        onResetFilters = onResetFilters,
                    )
                }
            }
        }

        if (state.isRefreshingRealtime) {
            LinearProgressIndicator(modifier = Modifier.fillMaxWidth().height(2.dp))
        }

        if (state.isLoadingInitial) {
            SkeletonList(
                itemCount = 7,
                modifier = Modifier.padding(16.dp),
            )
            return
        }

        PullToRefreshBox(
            isRefreshing = state.isRefreshing,
            onRefresh = onRefresh,
            modifier = Modifier.fillMaxSize(),
        ) {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                if (state.relevantAlerts.isNotEmpty()) {
                    item(key = "service_alerts_banner") {
                        ServiceAlertBanner(alerts = state.relevantAlerts)
                        Spacer(Modifier.height(4.dp))
                    }
                }

                if (state.filteredDepartures.isEmpty()) {
                    item(key = "empty_departures") {
                        EmptyStateCard(
                            icon = Icons.Rounded.Schedule,
                            title = stringResource(R.string.dep_empty_no_departures_title),
                            subtitle = stringResource(R.string.dep_empty_no_departures_body),
                            actionLabel = if (state.filter.hasActiveFilter) {
                                stringResource(R.string.dep_filter_reset)
                            } else {
                                null
                            },
                            onAction = if (state.filter.hasActiveFilter) onResetFilters else null,
                        )
                    }
                } else {
                    items(
                        items = state.filteredDepartures,
                        key = { "${it.departure.tripId}_${it.departure.stopId}_${it.departure.scheduledDepartureSec}" },
                    ) { row ->
                        DepartureRowCard(
                            row = row,
                            onClick = { onClickDeparture(row) },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun DepartureFilterChipRow(
    state: DeparturesUiState,
    onSelectLine: (String?) -> Unit,
    onSelectHeadsign: (String?) -> Unit,
    onSelectPlatform: (String?) -> Unit,
    onResetFilters: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (state.filter.hasActiveFilter) {
            AssistChip(
                onClick = onResetFilters,
                label = { Text(stringResource(R.string.dep_filter_reset)) },
                leadingIcon = {
                    Icon(Icons.Rounded.Close, contentDescription = null, modifier = Modifier.size(16.dp))
                },
            )
        }

        state.availableLines.take(12).forEach { line ->
            FilterChip(
                selected = state.filter.selectedLine == line,
                onClick = { onSelectLine(line) },
                label = { Text(line) },
            )
        }

        state.availablePlatforms.forEach { platform ->
            FilterChip(
                selected = state.filter.selectedPlatform == platform,
                onClick = { onSelectPlatform(platform) },
                label = { Text(stringResource(R.string.dep_platform_label, platform)) },
            )
        }

        state.availableHeadsigns.take(6).forEach { headsign ->
            FilterChip(
                selected = state.filter.selectedHeadsign == headsign,
                onClick = { onSelectHeadsign(headsign) },
                label = { Text(headsign, maxLines = 1, overflow = TextOverflow.Ellipsis) },
            )
        }
    }
}

@Composable
private fun DepartureRowCard(
    row: DepartureRowUiModel,
    onClick: () -> Unit,
) {
    val dep = row.departure
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = 56.dp)
            .clickable(role = Role.Button, onClick = onClick)
            .semantics(mergeDescendants = true) {},
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            LineBadge(
                routeShortName = dep.routeShortName,
                routeType = dep.routeType,
                routeColorHex = dep.routeColor,
                routeTextColorHex = dep.routeTextColor,
                showModeIcon = true,
            )

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(3.dp),
            ) {
                Text(
                    text = dep.headsign,
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    if (!dep.platformCode.isNullOrBlank()) {
                        Surface(
                            shape = RoundedCornerShape(6.dp),
                            color = MaterialTheme.colorScheme.surfaceVariant,
                        ) {
                            Text(
                                text = stringResource(R.string.dep_platform_label, dep.platformCode!!),
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                    DelayBadge(
                        delaySeconds = row.delaySeconds,
                        isRealtime = row.isRealtime,
                    )
                    VehicleAttributeRow(
                        wheelchairAccessible = row.isLowFloor,
                        hasAirConditioning = row.hasAirConditioning,
                        bikesAllowed = row.bikesAllowed,
                        hasWifi = row.hasWifi,
                    )
                }
            }

            Column(
                horizontalAlignment = Alignment.End,
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Text(
                    text = formatCountdownText(row.countdownMinutes),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = if (row.countdownMinutes <= 3) {
                        MaterialTheme.colorScheme.primary
                    } else {
                        MaterialTheme.colorScheme.onSurface
                    },
                )
                Text(
                    text = row.formattedClockTime,
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun formatCountdownText(minutes: Int): String = when {
    minutes < 1 -> stringResource(R.string.dep_countdown_now)
    minutes < 60 -> stringResource(R.string.dep_countdown_minutes, minutes)
    else -> stringResource(R.string.dep_countdown_hours_min, minutes / 60, minutes % 60)
}
