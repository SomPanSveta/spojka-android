package dev.spojka.transit.feature.search

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Bookmark
import androidx.compose.material.icons.rounded.BookmarkBorder
import androidx.compose.material.icons.rounded.DirectionsTransit
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.spojka.transit.core.model.GtfsTime
import dev.spojka.transit.core.model.RouteType
import dev.spojka.transit.core.routing.Itinerary
import dev.spojka.transit.core.routing.TimelineSegmentType
import dev.spojka.transit.core.routing.TransferRisk
import dev.spojka.transit.core.ui.components.EmptyStateCard
import dev.spojka.transit.core.ui.components.LineBadge
import dev.spojka.transit.core.ui.components.ServiceAlertBanner
import dev.spojka.transit.core.ui.components.SkeletonList
import dev.spojka.transit.core.ui.theme.ContrastUtils
import dev.spojka.transit.core.ui.theme.TransportModeStyles
import kotlinx.coroutines.flow.distinctUntilChanged

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ConnectionResultsScreen(
    state: ConnectionResultsUiState,
    onBack: () -> Unit,
    onSelectItinerary: (Itinerary) -> Unit,
    onLoadEarlier: () -> Unit = {},
    onLoadLater: () -> Unit = {},
    onTogglePinRoute: () -> Unit = {},
    modifier: Modifier = Modifier,
) {
    Column(modifier = modifier.fillMaxSize()) {
        Surface(tonalElevation = 2.dp) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 8.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(onClick = onBack) {
                    Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = stringResource(R.string.action_back))
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = stringResource(R.string.results_title),
                        style = MaterialTheme.typography.titleMedium,
                        modifier = Modifier.semantics { heading() },
                    )
                    state.query?.let { q ->
                        Text(
                            text = "${q.origin.displayLabel()} → ${q.destination.displayLabel()}",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
                if (state.query != null) {
                    IconButton(onClick = onTogglePinRoute) {
                        Icon(
                            imageVector = if (state.isRoutePinned) {
                                Icons.Rounded.Bookmark
                            } else {
                                Icons.Rounded.BookmarkBorder
                            },
                            contentDescription = stringResource(
                                if (state.isRoutePinned) {
                                    R.string.results_unpin_route_cd
                                } else {
                                    R.string.results_pin_route_cd
                                }
                            ),
                            tint = if (state.isRoutePinned) {
                                MaterialTheme.colorScheme.primary
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            },
                        )
                    }
                }
            }
        }

        if (state.isLoading) {
            SkeletonList(itemCount = 5, modifier = Modifier.padding(16.dp))
            return
        }

        val listState = rememberLazyListState()
        val latestOnLoadLater by rememberUpdatedState(onLoadLater)
        val latestState by rememberUpdatedState(state)

        // Infinite scroll trigger at the bottom: automatically loads later connections as user scrolls near end
        LaunchedEffect(listState, state.itineraries.size, state.isLoadingLater, state.hasMoreLater) {
            if (state.itineraries.isEmpty() || !state.hasMoreLater || state.isLoadingLater) {
                return@LaunchedEffect
            }
            snapshotFlow {
                val layoutInfo = listState.layoutInfo
                val total = layoutInfo.totalItemsCount
                val lastVisible = layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: -1
                val hasScrolled = listState.firstVisibleItemIndex > 0 || listState.firstVisibleItemScrollOffset > 0
                total > 0 && lastVisible >= total - 2 && (hasScrolled || listState.isScrollInProgress)
            }
                .distinctUntilChanged()
                .collect { nearBottom ->
                    if (nearBottom) {
                        latestOnLoadLater()
                    }
                }
        }

        // Also catch upward drag overscroll at the bottom (covers short lists that fit on one screen)
        val bottomOverscrollConnection = remember {
            object : NestedScrollConnection {
                override fun onPostScroll(
                    consumed: Offset,
                    available: Offset,
                    source: NestedScrollSource,
                ): Offset {
                    val s = latestState
                    if (source == NestedScrollSource.UserInput &&
                        available.y < -12f &&
                        !s.isLoading &&
                        !s.isLoadingLater &&
                        s.hasMoreLater &&
                        s.itineraries.isNotEmpty()
                    ) {
                        latestOnLoadLater()
                    }
                    return Offset.Zero
                }
            }
        }

        // Pull down at top -> automatically loads earlier connections without any button
        PullToRefreshBox(
            isRefreshing = state.isLoadingEarlier,
            onRefresh = onLoadEarlier,
            modifier = Modifier
                .fillMaxSize()
                .nestedScroll(bottomOverscrollConnection),
        ) {
            LazyColumn(
                state = listState,
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                if (state.itineraries.isNotEmpty()) {
                    item(key = "results_earlier_status") {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 2.dp),
                            horizontalArrangement = Arrangement.Center,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            when {
                                state.isLoadingEarlier -> {
                                    CircularProgressIndicator(
                                        modifier = Modifier.size(16.dp),
                                        strokeWidth = 2.dp,
                                    )
                                    Spacer(Modifier.width(8.dp))
                                    Text(
                                        text = stringResource(R.string.results_loading_earlier),
                                        style = MaterialTheme.typography.labelMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                                    )
                                }
                                state.hasMoreEarlier -> {
                                    Icon(
                                        imageVector = Icons.Rounded.KeyboardArrowDown,
                                        contentDescription = null,
                                        modifier = Modifier.size(16.dp),
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                    Spacer(Modifier.width(4.dp))
                                    Text(
                                        text = stringResource(R.string.results_pull_earlier_hint),
                                        style = MaterialTheme.typography.labelMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                                else -> {
                                    Text(
                                        text = stringResource(R.string.results_no_more_earlier),
                                        style = MaterialTheme.typography.labelMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            }
                        }
                    }
                }

                if (state.relevantAlerts.isNotEmpty()) {
                    item(key = "results_alerts") {
                        ServiceAlertBanner(alerts = state.relevantAlerts)
                    }
                }

                if (state.itineraries.isEmpty()) {
                    item(key = "results_empty") {
                        EmptyStateCard(
                            icon = Icons.Rounded.DirectionsTransit,
                            title = stringResource(R.string.results_empty_title),
                            subtitle = state.errorMessage ?: stringResource(R.string.results_empty_body),
                        )
                    }
                } else {
                    items(
                        items = state.itineraries,
                        key = { ConnectionResultsViewModel.itineraryStableKey(it) },
                    ) { itinerary ->
                        ItineraryResultCard(
                            itinerary = itinerary,
                            onClick = { onSelectItinerary(itinerary) },
                        )
                    }

                    // Bottom infinite-scroll status footer (no button required!)
                    item(key = "results_later_footer") {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 10.dp),
                            horizontalArrangement = Arrangement.Center,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            when {
                                state.isLoadingLater -> {
                                    CircularProgressIndicator(
                                        modifier = Modifier.size(18.dp),
                                        strokeWidth = 2.dp,
                                    )
                                    Spacer(Modifier.width(8.dp))
                                    Text(
                                        text = stringResource(R.string.results_loading_later),
                                        style = MaterialTheme.typography.labelMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                                    )
                                }
                                !state.hasMoreLater -> {
                                    Text(
                                        text = stringResource(R.string.results_no_more_later),
                                        style = MaterialTheme.typography.labelMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                                else -> {
                                    Spacer(Modifier.height(12.dp))
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ItineraryResultCard(
    itinerary: Itinerary,
    onClick: () -> Unit,
) {
    val totalMin = ((itinerary.totalDurationSec + 30) / 60).coerceAtLeast(1)
    val transferText = when (itinerary.transferCount) {
        0 -> stringResource(R.string.results_direct)
        1 -> stringResource(R.string.results_transfers_one)
        else -> stringResource(R.string.results_transfers_many, itinerary.transferCount)
    }
    val worstRisk = itinerary.legs.maxOfOrNull { it.transferRisk } ?: TransferRisk.SAFE

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = 48.dp)
            .clickable(role = Role.Button, onClick = onClick)
            .semantics(mergeDescendants = true) {},
        shape = RoundedCornerShape(16.dp),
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
            // Departure -> Arrival + Duration
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    text = "${GtfsTime.formatToDisplayTime(itinerary.departureTimeSec)} → ${GtfsTime.formatToDisplayTime(itinerary.arrivalTimeSec)}",
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.Bold,
                )
                Text(
                    text = stringResource(R.string.results_duration_min, totalMin),
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.primary,
                    fontWeight = FontWeight.Bold,
                )
            }

            // Proportional visual timeline bar (walk / transit / wait)
            if (itinerary.timelineSegments.isNotEmpty()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(10.dp)
                        .clip(RoundedCornerShape(5.dp)),
                    horizontalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    itinerary.timelineSegments.forEach { seg ->
                        val weight = seg.proportion.coerceAtLeast(0.05f)
                        val color = when (seg.type) {
                            TimelineSegmentType.WALK -> MaterialTheme.colorScheme.outline.copy(alpha = 0.55f)
                            TimelineSegmentType.WAIT -> MaterialTheme.colorScheme.surfaceVariant
                            TimelineSegmentType.TRANSIT -> TransportModeStyles.resolve(
                                routeType = seg.routeType ?: RouteType.BUS,
                                routeShortName = seg.routeShortName.orEmpty(),
                                routeColorHex = seg.routeColor,
                            ).badgeColor
                        }
                        Box(
                            modifier = Modifier
                                .weight(weight)
                                .height(10.dp)
                                .background(color)
                        )
                    }
                }
            }

            // Line badges sequence
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                itinerary.transitLegs.forEach { leg ->
                    LineBadge(
                        routeShortName = leg.routeShortName,
                        routeType = leg.routeType,
                        routeColorHex = leg.routeColor,
                        routeTextColorHex = leg.routeTextColor,
                        showModeIcon = true,
                    )
                }
            }

            // Transfers + fare zones
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = transferText,
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                if (itinerary.zoneIds.isNotEmpty()) {
                    Surface(
                        shape = RoundedCornerShape(6.dp),
                        color = MaterialTheme.colorScheme.secondaryContainer,
                    ) {
                        Text(
                            text = stringResource(R.string.results_zones, itinerary.zoneIds.joinToString(" + ")),
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.SemiBold,
                        )
                    }
                }
            }

            // At-risk / missed transfer or canceled banner (WCAG AA >= 5.0:1)
            if (itinerary.hasCanceledLeg || worstRisk != TransferRisk.SAFE) {
                val isCritical = itinerary.hasCanceledLeg || worstRisk == TransferRisk.MISSED
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = if (isCritical) Color(0xFFC62828) else ContrastUtils.warningBannerBackground(),
                    contentColor = Color.White,
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 10.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Icon(Icons.Rounded.WarningAmber, contentDescription = null, modifier = Modifier.size(16.dp))
                        Text(
                            text = when {
                                itinerary.hasCanceledLeg -> stringResource(R.string.results_canceled)
                                worstRisk == TransferRisk.MISSED -> stringResource(R.string.results_risk_missed)
                                else -> stringResource(R.string.results_risk_tight)
                            },
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.SemiBold,
                        )
                    }
                }
            }
        }
    }
}
