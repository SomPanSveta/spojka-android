package dev.spojka.transit.feature.departures

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CalendarMonth
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DirectionsTransit
import androidx.compose.material.icons.rounded.Elevator
import androidx.compose.material.icons.rounded.FormatListBulleted
import androidx.compose.material.icons.rounded.Map
import androidx.compose.material.icons.rounded.Navigation
import androidx.compose.material.icons.rounded.People
import androidx.compose.material.icons.rounded.Place
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.StarBorder
import androidx.compose.material.icons.rounded.Train
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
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
import androidx.compose.material3.TextButton
import androidx.compose.material3.TimePicker
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import dev.spojka.transit.core.database.region.StopDisambiguationFormatter
import dev.spojka.transit.core.database.region.StopGroup
import dev.spojka.transit.core.model.ElevatorOutage
import dev.spojka.transit.core.model.GtfsTime
import dev.spojka.transit.core.model.OccupancyStatus
import dev.spojka.transit.core.model.Stop
import dev.spojka.transit.core.model.TextNormalizer
import dev.spojka.transit.core.ui.components.ActiveRegionSwitcherBar
import dev.spojka.transit.core.ui.components.DelayBadge
import dev.spojka.transit.core.ui.components.EmptyStateCard
import dev.spojka.transit.core.ui.components.LineBadge
import dev.spojka.transit.core.ui.components.QuickRegionChipOption
import dev.spojka.transit.core.ui.components.ServiceAlertBanner
import dev.spojka.transit.core.ui.components.SkeletonList
import dev.spojka.transit.core.ui.components.VehicleAttributeRow
import dev.spojka.transit.core.ui.theme.ContrastUtils
import kotlinx.coroutines.delay
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter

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
    onShowStopOnMap: ((regionId: String, stop: Stop) -> Unit)? = null,
    onNavigateFromStop: ((regionId: String, stop: Stop) -> Unit)? = null,
    onNavigateToStop: ((regionId: String, stop: Stop) -> Unit)? = null,
    initialRegionId: String? = null,
    initialStopId: String? = null,
    activeRegionDisplayName: String? = null,
    installedRegionOptions: List<QuickRegionChipOption> = emptyList(),
    onSwitchRegion: (String) -> Unit = {},
    onOpenLiveTrains: (regionId: String, stationQuery: String) -> Unit = { _, _ -> },
    onOpenRegions: (() -> Unit)? = null,
    largeDepartureTimes: Boolean = false,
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
        state.isCustomTime,
    ) {
        if (state.selectedTab != DeparturesModeTab.BOARD ||
            state.activeRegionId == null ||
            state.selectedStopGroup == null ||
            state.isCustomTime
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
        PrimaryTabRow(
            selectedTabIndex = state.selectedTab.ordinal,
            containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
        ) {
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
                onSetCustomDateTime = departuresViewModel::setCustomDateTime,
                onShiftTimeMinutes = departuresViewModel::shiftBoardTimeMinutes,
                onResetToNow = departuresViewModel::resetToNow,
                onShowStopOnMap = onShowStopOnMap,
                onNavigateFromStop = onNavigateFromStop,
                onNavigateToStop = onNavigateToStop,
                activeRegionDisplayName = activeRegionDisplayName,
                installedRegionOptions = installedRegionOptions,
                onSwitchRegion = onSwitchRegion,
                onOpenLiveTrains = { railRegionId, stationQuery ->
                    onSwitchRegion(railRegionId)
                    departuresViewModel.openStationByName(railRegionId, stationQuery)
                },
                onOpenRegions = onOpenRegions,
                largeDepartureTimes = largeDepartureTimes,
            )

            DeparturesModeTab.LINES -> LineBrowserAndTimetableHost(
                viewModel = lineTimetableViewModel,
                onOpenRegions = onOpenRegions,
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
    onSetCustomDateTime: (LocalDate, Int) -> Unit = { _, _ -> },
    onShiftTimeMinutes: (Int) -> Unit = {},
    onResetToNow: () -> Unit = {},
    onShowStopOnMap: ((regionId: String, stop: Stop) -> Unit)? = null,
    onNavigateFromStop: ((regionId: String, stop: Stop) -> Unit)? = null,
    onNavigateToStop: ((regionId: String, stop: Stop) -> Unit)? = null,
    activeRegionDisplayName: String? = null,
    installedRegionOptions: List<QuickRegionChipOption> = emptyList(),
    onSwitchRegion: (String) -> Unit = {},
    onOpenLiveTrains: (regionId: String, stationQuery: String) -> Unit = { _, _ -> },
    onOpenRegions: (() -> Unit)? = null,
    largeDepartureTimes: Boolean = false,
    modifier: Modifier = Modifier,
) {
    var showStopSwitcher by rememberSaveable { mutableStateOf(false) }
    var showDateTimeDialog by remember { mutableStateOf(false) }
    val shortDateFormatter = remember { DateTimeFormatter.ofPattern("d.M.") }
    val isStopSwitcherExpanded = showStopSwitcher || (state.selectedStopGroup == null && !state.isLoadingInitial)
    val floatingPillBottomClearance =
        108.dp + WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()

    if (state.activeRegionId == null && !state.isLoadingInitial) {
        Column(
            modifier = modifier
                .fillMaxSize()
                .padding(
                    start = 16.dp,
                    top = 16.dp,
                    end = 16.dp,
                    bottom = floatingPillBottomClearance,
                ),
            verticalArrangement = Arrangement.Center,
        ) {
            EmptyStateCard(
                icon = Icons.Rounded.DirectionsTransit,
                title = stringResource(R.string.dep_empty_no_region_title),
                subtitle = stringResource(R.string.dep_empty_no_region_body),
                actionLabel = onOpenRegions?.let { stringResource(R.string.dep_open_regions) },
                onAction = onOpenRegions,
            )
        }
        return
    }

    Column(modifier = modifier.fillMaxSize()) {
        // Stop switcher header + favorite star + refresh
        Surface(
            color = MaterialTheme.colorScheme.surfaceContainerLow,
            shadowElevation = 1.dp,
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 6.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .defaultMinSize(minHeight = 44.dp)
                            .clickable(role = Role.Button) { showStopSwitcher = !showStopSwitcher },
                        verticalArrangement = Arrangement.Center,
                    ) {
                        Text(
                            text = state.selectedStopGroup?.primaryStop?.stopName
                                ?: stringResource(R.string.dep_stop_search_placeholder),
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold,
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
                        val subtitleLine = listOfNotNull(
                            platformSummary.takeIf { it.isNotEmpty() },
                            activeRegionDisplayName?.takeIf { it.isNotBlank() },
                        ).joinToString(" · ")
                        if (subtitleLine.isNotEmpty()) {
                            Text(
                                text = subtitleLine,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }

                    IconButton(onClick = { showStopSwitcher = !isStopSwitcherExpanded }) {
                        Icon(
                            imageVector = if (isStopSwitcherExpanded) Icons.Rounded.Close else Icons.Rounded.Search,
                            contentDescription = stringResource(R.string.dep_stop_search_placeholder),
                        )
                    }
                    val haptics = LocalHapticFeedback.current
                    IconButton(
                        onClick = {
                            haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                            onToggleFavorite()
                        },
                        enabled = state.selectedStopGroup != null,
                    ) {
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

                // Inline stop switcher search bar + region switcher + favorite quick pills
                if (isStopSwitcherExpanded) {
                    if (!activeRegionDisplayName.isNullOrBlank() && onOpenRegions != null) {
                        ActiveRegionSwitcherBar(
                            activeRegionId = state.activeRegionId,
                            activeRegionName = activeRegionDisplayName,
                            installedRegions = installedRegionOptions,
                            onSelectRegion = onSwitchRegion,
                            onOpenRegionsManager = onOpenRegions,
                        )
                    }
                    OutlinedTextField(
                        value = state.searchQuery,
                        onValueChange = onSearchQueryChange,
                        placeholder = { Text(stringResource(R.string.dep_stop_search_placeholder)) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                        leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
                        trailingIcon = if (state.searchQuery.isNotEmpty()) {
                            {
                                IconButton(onClick = { onSearchQueryChange("") }) {
                                    Icon(
                                        imageVector = Icons.Rounded.Close,
                                        contentDescription = stringResource(R.string.dep_stop_search_clear),
                                    )
                                }
                            }
                        } else {
                            null
                        },
                    )
                    if (state.searchQuery.trim().length >= 2 && state.searchResults.isEmpty()) {
                        Text(
                            text = stringResource(R.string.dep_stop_search_empty),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = 4.dp),
                        )
                    }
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
                        val visibleResults = state.searchResults.take(6)
                        val duplicateNames = remember(visibleResults) {
                            StopDisambiguationFormatter.findDuplicateNormalizedNames(visibleResults)
                        }
                        val platformPrefix = stringResource(R.string.dep_disambig_platform_short)
                        val directionPrefix = stringResource(R.string.dep_disambig_direction_prefix)
                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            visibleResults.forEach { group ->
                                val isDuplicate = StopDisambiguationFormatter.normalizedNameKey(group.primaryStop) in duplicateNames
                                val disambigSubtitle = StopDisambiguationFormatter.formatGroupSubtitle(
                                    group = group,
                                    isDuplicateName = isDuplicate,
                                    platformPrefix = platformPrefix,
                                    directionPrefix = directionPrefix,
                                )
                                Surface(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .defaultMinSize(minHeight = 48.dp)
                                        .clickable(role = Role.Button) {
                                            showStopSwitcher = false
                                            onSelectStopGroup(group)
                                        },
                                    shape = RoundedCornerShape(12.dp),
                                    color = MaterialTheme.colorScheme.surfaceContainer,
                                ) {
                                    Column(
                                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                        verticalArrangement = Arrangement.spacedBy(2.dp),
                                    ) {
                                        Text(
                                            text = group.primaryStop.stopName,
                                            style = MaterialTheme.typography.bodyMedium,
                                            fontWeight = FontWeight.Medium,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                        if (disambigSubtitle != null) {
                                            Text(
                                                text = disambigSubtitle,
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                // Quick time & stop actions strip (Now / custom time, +1 h, Map, From/To)
                val activeRegionIdForActions = state.activeRegionId
                val activePrimaryStop = state.selectedStopGroup?.primaryStop
                if (activeRegionIdForActions != null && activePrimaryStop != null) {
                    val today = remember { LocalDate.now() }
                    val timeChipLabel = if (state.isCustomTime) {
                        val cDate = state.customDate ?: today
                        val cTime = GtfsTime.formatToDisplayTime(state.customTimeSec ?: 0)
                        if (cDate == today) cTime else "${cDate.format(shortDateFormatter)} $cTime"
                    } else {
                        stringResource(R.string.dep_time_now)
                    }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        if (state.isCustomTime) {
                            FilterChip(
                                selected = true,
                                onClick = { showDateTimeDialog = true },
                                leadingIcon = {
                                    Icon(
                                        imageVector = Icons.Rounded.Schedule,
                                        contentDescription = null,
                                        modifier = Modifier.size(16.dp),
                                    )
                                },
                                label = { Text(timeChipLabel) },
                            )
                        } else {
                            AssistChip(
                                onClick = { showDateTimeDialog = true },
                                leadingIcon = {
                                    Icon(
                                        imageVector = Icons.Rounded.Schedule,
                                        contentDescription = null,
                                        modifier = Modifier.size(16.dp),
                                    )
                                },
                                label = { Text(timeChipLabel) },
                            )
                        }
                        AssistChip(
                            onClick = { onShiftTimeMinutes(60) },
                            label = { Text(stringResource(R.string.dep_time_plus_1h)) },
                        )
                        if (state.isCustomTime) {
                            AssistChip(
                                onClick = onResetToNow,
                                leadingIcon = {
                                    Icon(
                                        imageVector = Icons.Rounded.Close,
                                        contentDescription = null,
                                        modifier = Modifier.size(16.dp),
                                    )
                                },
                                label = { Text(stringResource(R.string.dep_time_reset_now)) },
                            )
                        }
                        if (activeRegionIdForActions == "sk_trencin_tsk" &&
                            isTrencinStationStop(activePrimaryStop.stopName)
                        ) {
                            val hasSkRail = installedRegionOptions.any { it.regionId == "sk_national_rail" }
                            AssistChip(
                                onClick = {
                                    if (hasSkRail) {
                                        onOpenLiveTrains("sk_national_rail", "Trenčín")
                                    } else {
                                        onOpenRegions?.invoke()
                                    }
                                },
                                leadingIcon = {
                                    Icon(
                                        imageVector = Icons.Rounded.Train,
                                        contentDescription = null,
                                        modifier = Modifier.size(16.dp),
                                    )
                                },
                                label = { Text(stringResource(R.string.dep_action_live_trains_zssk)) },
                            )
                        }
                        if (onShowStopOnMap != null) {
                            AssistChip(
                                onClick = { onShowStopOnMap(activeRegionIdForActions, activePrimaryStop) },
                                leadingIcon = {
                                    Icon(
                                        imageVector = Icons.Rounded.Map,
                                        contentDescription = null,
                                        modifier = Modifier.size(16.dp),
                                    )
                                },
                                label = { Text(stringResource(R.string.dep_action_show_on_map)) },
                            )
                        }
                        if (onNavigateFromStop != null) {
                            AssistChip(
                                onClick = { onNavigateFromStop(activeRegionIdForActions, activePrimaryStop) },
                                leadingIcon = {
                                    Icon(
                                        imageVector = Icons.Rounded.Navigation,
                                        contentDescription = null,
                                        modifier = Modifier.size(16.dp),
                                    )
                                },
                                label = { Text(stringResource(R.string.dep_action_from_here)) },
                            )
                        }
                        if (onNavigateToStop != null) {
                            AssistChip(
                                onClick = { onNavigateToStop(activeRegionIdForActions, activePrimaryStop) },
                                leadingIcon = {
                                    Icon(
                                        imageVector = Icons.Rounded.Place,
                                        contentDescription = null,
                                        modifier = Modifier.size(16.dp),
                                    )
                                },
                                label = { Text(stringResource(R.string.dep_action_to_here)) },
                            )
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
                contentPadding = PaddingValues(
                    start = 16.dp,
                    top = 16.dp,
                    end = 16.dp,
                    bottom = floatingPillBottomClearance,
                ),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                if (state.relevantAlerts.isNotEmpty()) {
                    item(key = "service_alerts_banner") {
                        ServiceAlertBanner(alerts = state.relevantAlerts)
                        Spacer(Modifier.height(4.dp))
                    }
                }

                if (state.elevatorOutages.isNotEmpty()) {
                    item(key = "elevator_outages_banner") {
                        ElevatorOutageBanner(outages = state.elevatorOutages)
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
                            isCustomTime = state.isCustomTime,
                            largeDepartureTimes = largeDepartureTimes,
                            onClick = { onClickDeparture(row) },
                        )
                    }
                }
            }
        }
    }
    if (showDateTimeDialog) {
        val today = remember { LocalDate.now() }
        val nowSec = remember { LocalTime.now().toSecondOfDay() }
        DeparturesDateTimeDialog(
            initialDate = state.customDate ?: today,
            initialTimeSec = state.customTimeSec ?: nowSec,
            today = today,
            onConfirm = { date, timeSec ->
                showDateTimeDialog = false
                onSetCustomDateTime(date, timeSec)
            },
            onDismiss = { showDateTimeDialog = false },
        )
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

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun DepartureRowCard(
    row: DepartureRowUiModel,
    isCustomTime: Boolean = false,
    largeDepartureTimes: Boolean = false,
    onClick: () -> Unit,
) {
    val dep = row.departure
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = 56.dp)
            .clickable(role = Role.Button, onClick = onClick)
            .semantics(mergeDescendants = true) {},
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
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
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                    itemVerticalAlignment = Alignment.CenterVertically,
                ) {
                    if (!dep.platformCode.isNullOrBlank()) {
                        Surface(
                            shape = RoundedCornerShape(6.dp),
                            color = MaterialTheme.colorScheme.surfaceContainerHigh,
                        ) {
                            Text(
                                text = stringResource(R.string.dep_platform_label, dep.platformCode.orEmpty()),
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                    DelayBadge(
                        delaySeconds = row.delaySeconds,
                        isRealtime = row.isRealtime,
                        isCanceled = row.isCanceled,
                    )
                    if (row.occupancyStatus != OccupancyStatus.UNKNOWN) {
                        DepartureOccupancyBadge(status = row.occupancyStatus)
                    }
                    VehicleAttributeRow(
                        wheelchairAccessible = row.isLowFloor,
                        hasAirConditioning = row.hasAirConditioning,
                        bikesAllowed = row.bikesAllowed,
                        hasWifi = row.hasWifi,
                    )
                }
            }

            val primaryTimeStyle = if (largeDepartureTimes) {
                MaterialTheme.typography.headlineSmall.copy(fontFeatureSettings = "tnum")
            } else {
                MaterialTheme.typography.titleMedium.copy(fontFeatureSettings = "tnum")
            }
            val secondaryTimeStyle = if (largeDepartureTimes) {
                MaterialTheme.typography.titleSmall.copy(fontFeatureSettings = "tnum")
            } else {
                MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum")
            }

            Column(
                horizontalAlignment = Alignment.End,
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                if (row.isCanceled) {
                    Text(
                        text = row.formattedClockTime,
                        style = primaryTimeStyle.copy(
                            textDecoration = TextDecoration.LineThrough,
                        ),
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.error,
                    )
                } else if (isCustomTime) {
                    Text(
                        text = row.formattedClockTime,
                        style = primaryTimeStyle,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                } else {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp),
                    ) {
                        if (row.isRealtime && row.countdownMinutes <= 1) {
                            dev.spojka.transit.core.ui.components.PulsingLiveDot(
                                color = MaterialTheme.colorScheme.primary,
                                size = if (largeDepartureTimes) 10.dp else 8.dp,
                            )
                        }
                        AnimatedContent(
                            targetState = row.countdownMinutes,
                            transitionSpec = {
                                (slideInVertically(tween(200)) { -it / 2 } + fadeIn(tween(180))) togetherWith
                                    (slideOutVertically(tween(160)) { it / 2 } + fadeOut(tween(140)))
                            },
                            label = "departure_countdown_tick",
                        ) { minutes ->
                            Text(
                                text = formatCountdownText(minutes),
                                style = primaryTimeStyle,
                                fontWeight = FontWeight.Bold,
                                color = if (minutes <= 3) {
                                    MaterialTheme.colorScheme.primary
                                } else {
                                    MaterialTheme.colorScheme.onSurface
                                },
                            )
                        }
                    }
                    Text(
                        text = row.formattedClockTime,
                        style = secondaryTimeStyle,
                        fontWeight = if (largeDepartureTimes) FontWeight.SemiBold else FontWeight.Normal,
                        color = if (largeDepartureTimes) {
                            MaterialTheme.colorScheme.onSurface.copy(alpha = 0.85f)
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                    )
                }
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

/**
 * WCAG 2.1 AA high-contrast occupancy badge rendered when live vehicle telemetry provides
 * a known passenger load level (hidden for [OccupancyStatus.UNKNOWN]).
 */
@Composable
internal fun DepartureOccupancyBadge(
    status: OccupancyStatus,
    modifier: Modifier = Modifier,
) {
    val level = DeparturesLogic.classifyOccupancy(status)
    if (level == DepartureOccupancyLevel.NONE) return

    val isDark = ContrastUtils.isDarkSurface(MaterialTheme.colorScheme.surface)
    val (bg, fg, labelRes) = when (level) {
        DepartureOccupancyLevel.MANY_SEATS -> Triple(
            if (isDark) Color(0xFF1B3A22) else Color(0xFFE6F4EA),
            if (isDark) Color(0xFFA5D6A7) else Color(0xFF1B5E20),
            R.string.dep_occupancy_many_seats,
        )
        DepartureOccupancyLevel.FEW_SEATS -> Triple(
            if (isDark) Color(0xFF451A03) else Color(0xFFFEF3C7),
            if (isDark) Color(0xFFFDE68A) else Color(0xFF92400E),
            R.string.dep_occupancy_few_seats,
        )
        DepartureOccupancyLevel.STANDING -> Triple(
            if (isDark) Color(0xFF431407) else Color(0xFFFFEDD5),
            if (isDark) Color(0xFFFDBA74) else Color(0xFF9A3412),
            R.string.dep_occupancy_standing,
        )
        DepartureOccupancyLevel.FULL -> Triple(
            if (isDark) Color(0xFF450A0A) else Color(0xFFFEE2E2),
            if (isDark) Color(0xFFFCA5A5) else Color(0xFF991B1B),
            R.string.dep_occupancy_full,
        )
        DepartureOccupancyLevel.NONE -> return
    }

    Surface(
        modifier = modifier.semantics(mergeDescendants = true) {},
        shape = RoundedCornerShape(6.dp),
        color = bg,
        contentColor = fg,
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Icon(
                imageVector = Icons.Rounded.People,
                contentDescription = null,
                modifier = Modifier.size(13.dp),
            )
            Text(
                text = stringResource(labelRes),
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

/**
 * Contextual accessible warning banner alerting riders to elevator/lift outages at the
 * currently displayed station (e.g., Prague PID Metro barrier-free status).
 */
@Composable
internal fun ElevatorOutageBanner(
    outages: List<ElevatorOutage>,
    modifier: Modifier = Modifier,
) {
    if (outages.isEmpty()) return
    val isDark = ContrastUtils.isDarkSurface(MaterialTheme.colorScheme.surface)
    val containerColor = if (isDark) Color(0xFF3E2723) else Color(0xFFFFF3E0)
    val contentColor = if (isDark) Color(0xFFFFCC80) else Color(0xFF8D2E00)

    Card(
        modifier = modifier
            .fillMaxWidth()
            .semantics { liveRegion = LiveRegionMode.Polite },
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(
            containerColor = containerColor,
            contentColor = contentColor,
        ),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Icon(
                    imageVector = Icons.Rounded.Elevator,
                    contentDescription = null,
                    modifier = Modifier.size(20.dp),
                )
                Icon(
                    imageVector = Icons.Rounded.WarningAmber,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp),
                )
                Text(
                    text = if (outages.size == 1) {
                        stringResource(R.string.dep_elevator_outage_title_one)
                    } else {
                        stringResource(R.string.dep_elevator_outage_title_many, outages.size)
                    },
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.weight(1f),
                )
            }
            outages.forEachIndexed { index, outage ->
                if (index > 0) {
                    HorizontalDivider(color = contentColor.copy(alpha = 0.2f))
                }
                Text(
                    text = outage.description,
                    style = MaterialTheme.typography.bodyMedium,
                )
                outage.validToIso?.takeIf { it.isNotBlank() }?.let { validTo ->
                    Text(
                        text = stringResource(R.string.dep_elevator_outage_valid_until, validTo),
                        style = MaterialTheme.typography.labelMedium,
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
private fun DeparturesDateTimeDialog(
    initialDate: LocalDate,
    initialTimeSec: Int,
    today: LocalDate,
    onConfirm: (LocalDate, Int) -> Unit,
    onDismiss: () -> Unit,
) {
    val tomorrow = remember(today) { today.plusDays(1) }
    val dateFormatter = remember { DateTimeFormatter.ofPattern("d.M.yyyy") }
    var selectedDate by remember(initialDate) { mutableStateOf(initialDate) }
    var showDatePicker by remember { mutableStateOf(false) }
    val timePickerState = rememberTimePickerState(
        initialHour = ((initialTimeSec / 3600) % 24).coerceIn(0, 23),
        initialMinute = ((initialTimeSec % 3600) / 60).coerceIn(0, 59),
        is24Hour = true,
    )

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.dep_time_picker_title)) },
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
                        label = { Text(stringResource(R.string.dep_time_today)) },
                    )
                    FilterChip(
                        selected = selectedDate == tomorrow,
                        onClick = { selectedDate = tomorrow },
                        label = { Text(stringResource(R.string.dep_time_tomorrow)) },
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
                                    stringResource(R.string.dep_time_pick_date)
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
                    onConfirm(selectedDate, chosenSec)
                },
            ) {
                Text(stringResource(R.string.dep_time_confirm))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.dep_time_cancel))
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
                    Text(stringResource(R.string.dep_time_confirm))
                }
            },
            dismissButton = {
                TextButton(onClick = { showDatePicker = false }) {
                    Text(stringResource(R.string.dep_time_cancel))
                }
            },
        ) {
            DatePicker(state = datePickerState)
        }
    }
}

private fun isTrencinStationStop(stopName: String): Boolean {
    val norm = TextNormalizer.toAsciiLowercase(stopName)
    return norm.contains("zeleznicna stanica") ||
        norm.contains("autobusova stanica") ||
        norm == "trencin, as" ||
        norm == "trencin, zs" ||
        (norm.contains("trencin") && (norm.endsWith(", as") || norm.endsWith(", zs")))
}
