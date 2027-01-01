package dev.spojka.transit.feature.departures

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DirectionsTransit
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.spojka.transit.core.database.region.ServiceDayKind
import dev.spojka.transit.core.model.Route
import dev.spojka.transit.core.model.Stop
import dev.spojka.transit.core.ui.components.EmptyStateCard
import dev.spojka.transit.core.ui.components.LineBadge
import dev.spojka.transit.core.ui.components.SkeletonList
import dev.spojka.transit.core.ui.theme.TransportModeStyles
import dev.spojka.transit.core.ui.theme.TransportVisualCategory

@Composable
fun LineBrowserAndTimetableHost(
    viewModel: LineTimetableViewModel,
    onOpenRegions: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()

    val selectedRoute = state.selectedRoute
    val selectedStop = state.selectedStop

    BackHandler(enabled = selectedStop != null) {
        viewModel.navigateBackFromTimetable()
    }
    BackHandler(enabled = selectedRoute != null && selectedStop == null) {
        viewModel.navigateBackFromRoute()
    }

    when {
        selectedRoute != null && selectedStop != null -> StopPoleTimetableScreen(
            route = selectedRoute,
            stop = selectedStop,
            headsign = state.timetableHeadsign,
            selectedDayKind = state.selectedDayKind,
            rows = state.timetableRows,
            isLoading = state.isLoadingTimetable,
            onSelectDayKind = viewModel::selectDayKind,
            onBack = viewModel::navigateBackFromTimetable,
            modifier = modifier,
        )

        state.selectedRoute != null -> RouteStopsScreen(
            state = state,
            onSelectDirection = viewModel::selectDirection,
            onSelectStop = viewModel::selectStopForTimetable,
            onBack = viewModel::navigateBackFromRoute,
            modifier = modifier,
        )

        else -> LineBrowserScreen(
            state = state,
            onSelectCategory = viewModel::selectCategory,
            onSearchQueryChange = viewModel::updateSearchQuery,
            onOpenRegions = onOpenRegions,
            onSelectRoute = viewModel::selectRoute,
            modifier = modifier,
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun LineBrowserScreen(
    state: LineTimetableUiState,
    onSelectCategory: (TransportVisualCategory?) -> Unit,
    onSelectRoute: (Route) -> Unit,
    onSearchQueryChange: (String) -> Unit = {},
    onOpenRegions: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    if (state.isLoadingRoutes) {
        SkeletonList(itemCount = 6, modifier = modifier.padding(16.dp))
        return
    }

    if (state.allRoutes.isEmpty()) {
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
                actionLabel = onOpenRegions?.let { stringResource(R.string.dep_open_regions) },
                onAction = onOpenRegions,
            )
        }
        return
    }

    Column(modifier = modifier.fillMaxSize()) {
        OutlinedTextField(
            value = state.searchQuery,
            onValueChange = onSearchQueryChange,
            placeholder = { Text(stringResource(R.string.lines_search_placeholder)) },
            leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
            trailingIcon = if (state.searchQuery.isNotEmpty()) {
                {
                    IconButton(onClick = { onSearchQueryChange("") }) {
                        Icon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = stringResource(R.string.lines_search_clear),
                        )
                    }
                }
            } else {
                null
            },
            singleLine = true,
            shape = RoundedCornerShape(14.dp),
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 16.dp, end = 16.dp, top = 10.dp),
        )

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            FilterChip(
                selected = state.selectedCategory == null,
                onClick = { onSelectCategory(null) },
                label = { Text(stringResource(R.string.lines_filter_all)) },
            )
            state.availableCategories.forEach { cat ->
                val style = TransportModeStyles.baseStyleFor(cat)
                FilterChip(
                    selected = state.selectedCategory == cat,
                    onClick = { onSelectCategory(cat) },
                    label = { Text(stringResource(style.labelRes)) },
                )
            }
        }

        val floatingPillBottomClearance =
            108.dp + WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()

        if (state.filteredRoutes.isEmpty()) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    text = stringResource(R.string.lines_search_empty),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                TextButton(
                    onClick = {
                        onSearchQueryChange("")
                        if (state.selectedCategory != null) {
                            onSelectCategory(null)
                        }
                    },
                ) {
                    Text(stringResource(R.string.dep_filter_reset))
                }
            }
            return
        }

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(
                start = 16.dp,
                top = 8.dp,
                end = 16.dp,
                bottom = floatingPillBottomClearance,
            ),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            val grouped = state.filteredRoutes.groupBy {
                TransportModeStyles.classify(it.routeType, it.shortName)
            }
            grouped.forEach { (category, routes) ->
                val style = TransportModeStyles.baseStyleFor(category)
                item(key = "cat_${category.name}") {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            text = stringResource(style.labelRes),
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.primary,
                        )
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            routes.forEach { route ->
                                LineBadge(
                                    routeShortName = route.shortName,
                                    routeType = route.routeType,
                                    routeColorHex = route.color,
                                    routeTextColorHex = route.textColor,
                                    modifier = Modifier.clickable { onSelectRoute(route) },
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun RouteStopsScreen(
    state: LineTimetableUiState,
    onSelectDirection: (Int) -> Unit,
    onSelectStop: (Stop) -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val route = state.selectedRoute ?: return
    Column(modifier = modifier.fillMaxSize()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(onClick = onBack) {
                Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = stringResource(R.string.action_back))
            }
            LineBadge(
                routeShortName = route.shortName,
                routeType = route.routeType,
                routeColorHex = route.color,
                routeTextColorHex = route.textColor,
                showModeIcon = true,
            )
            Spacer(Modifier.width(10.dp))
            Text(
                text = route.longName ?: route.shortName,
                style = MaterialTheme.typography.titleMedium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
        }

        if (state.directions.size > 1) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                state.directions.forEach { dir ->
                    FilterChip(
                        selected = state.selectedDirectionId == dir.directionId,
                        onClick = { onSelectDirection(dir.directionId) },
                        label = {
                            Text(
                                text = dir.headsign.ifBlank {
                                    stringResource(R.string.lines_direction_numbered, dir.directionId + 1)
                                },
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        },
                    )
                }
            }
        }

        Text(
            text = stringResource(R.string.lines_stops_header),
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp),
        )

        val floatingPillBottomClearance =
            108.dp + WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(
                start = 16.dp,
                top = 4.dp,
                end = 16.dp,
                bottom = floatingPillBottomClearance,
            ),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            itemsIndexed(state.routeStops, key = { idx, stop -> "${idx}_${stop.stopId}" }) { _, stop ->
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { onSelectStop(stop) },
                    shape = RoundedCornerShape(10.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text(
                            text = stop.stopName,
                            style = MaterialTheme.typography.bodyMedium,
                            modifier = Modifier.weight(1f),
                        )
                        if (!stop.platformCode.isNullOrBlank()) {
                            Text(
                                text = stringResource(R.string.dep_platform_label, stop.platformCode.orEmpty()),
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }
        }
    }
}

/**
 * Classic CZ/SK physical stop-pole timetable grid:
 * Day-type tabs (`Pracovné dni` / `Sobota` / `Nedeľa a sviatky`), hours as rows,
 * minutes as crisp tabular columns with the next upcoming departure highlighted.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun StopPoleTimetableScreen(
    route: Route,
    stop: Stop,
    headsign: String?,
    selectedDayKind: ServiceDayKind,
    rows: List<TimetableHourRow>,
    isLoading: Boolean,
    onSelectDayKind: (ServiceDayKind) -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(modifier = modifier.fillMaxSize()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(onClick = onBack) {
                Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = stringResource(R.string.action_back))
            }
            LineBadge(
                routeShortName = route.shortName,
                routeType = route.routeType,
                routeColorHex = route.color,
                routeTextColorHex = route.textColor,
            )
            Spacer(Modifier.width(10.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = stop.stopName,
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (!headsign.isNullOrBlank()) {
                    Text(
                        text = stringResource(R.string.lines_direction_prefix, headsign),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            val dayOptions = listOf(
                ServiceDayKind.WORKDAYS to R.string.timetable_workdays,
                ServiceDayKind.SATURDAYS to R.string.timetable_saturdays,
                ServiceDayKind.SUNDAYS_HOLIDAYS to R.string.timetable_sundays,
            )
            dayOptions.forEach { (kind, resId) ->
                FilterChip(
                    selected = selectedDayKind == kind,
                    onClick = { onSelectDayKind(kind) },
                    label = { Text(stringResource(resId)) },
                )
            }
        }

        HorizontalDivider()

        if (isLoading) {
            SkeletonList(itemCount = 6, modifier = Modifier.padding(16.dp))
            return
        }

        if (rows.isEmpty()) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(16.dp),
                verticalArrangement = Arrangement.Center,
            ) {
                EmptyStateCard(
                    icon = Icons.Rounded.DirectionsTransit,
                    title = stringResource(R.string.timetable_title),
                    subtitle = stringResource(R.string.timetable_empty),
                )
            }
            return
        }

        // Grid header
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f))
                .padding(horizontal = 16.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = stringResource(R.string.timetable_hour_header),
                style = MaterialTheme.typography.labelLarge,
                modifier = Modifier.width(44.dp),
            )
            Text(
                text = stringResource(R.string.timetable_minutes_header),
                style = MaterialTheme.typography.labelLarge,
            )
        }

        val floatingPillBottomClearance =
            108.dp + WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
        val listState = rememberLazyListState()

        LaunchedEffect(route.routeId, stop.stopId, selectedDayKind, rows) {
            val nextIdx = rows.indexOfFirst { r -> r.minutes.any { it.isNextDeparture } }
            if (nextIdx >= 0) {
                listState.scrollToItem((nextIdx - 1).coerceAtLeast(0))
            }
        }

        LazyColumn(
            state = listState,
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(bottom = floatingPillBottomClearance),
        ) {
            items(rows, key = { it.hour }) { row ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = "%02d".format(row.hour),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.width(44.dp),
                    )
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier.weight(1f),
                    ) {
                        row.minutes.forEach { cell ->
                            if (cell.isNextDeparture) {
                                Surface(
                                    shape = RoundedCornerShape(6.dp),
                                    color = MaterialTheme.colorScheme.primary,
                                    contentColor = MaterialTheme.colorScheme.onPrimary,
                                ) {
                                    Text(
                                        text = "%02d".format(cell.minute),
                                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                                        style = MaterialTheme.typography.labelLarge,
                                        fontWeight = FontWeight.Bold,
                                    )
                                }
                            } else {
                                Text(
                                    text = "%02d".format(cell.minute),
                                    modifier = Modifier.padding(horizontal = 4.dp, vertical = 2.dp),
                                    style = MaterialTheme.typography.bodyMedium,
                                )
                            }
                        }
                    }
                }
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
            }
        }
    }
}
