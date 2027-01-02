package dev.spojka.transit.feature.search

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.AltRoute
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.DirectionsWalk
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Bookmark
import androidx.compose.material.icons.rounded.BookmarkBorder
import androidx.compose.material.icons.rounded.DirectionsTransit
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.SwapHoriz
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import dev.spojka.transit.core.model.FareEstimateEngine
import dev.spojka.transit.core.model.GtfsTime
import dev.spojka.transit.core.model.RouteType
import dev.spojka.transit.core.routing.Itinerary
import dev.spojka.transit.core.routing.ItineraryLeg
import dev.spojka.transit.core.routing.TimelineSegmentType
import dev.spojka.transit.core.routing.TransferRisk
import dev.spojka.transit.core.ui.components.DelayBadge
import dev.spojka.transit.core.ui.components.EmptyStateCard
import dev.spojka.transit.core.ui.components.LineBadge
import dev.spojka.transit.core.ui.components.ServiceAlertBanner
import dev.spojka.transit.core.ui.components.SkeletonList
import dev.spojka.transit.core.ui.theme.ContrastUtils
import dev.spojka.transit.core.ui.theme.TransportModeStyles
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.isActive
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter

private const val RESULTS_REALTIME_REFRESH_INTERVAL_MS = 25_000L

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ConnectionResultsScreen(
    state: ConnectionResultsUiState,
    onBack: () -> Unit,
    onSelectItinerary: (Itinerary) -> Unit,
    onLoadEarlier: () -> Unit = {},
    onLoadLater: () -> Unit = {},
    onTogglePinRoute: () -> Unit = {},
    onFindAlternative: (Itinerary) -> Unit = {},
    onRefreshRealtime: () -> Unit = {},
    onReverseDirection: () -> Unit = {},
    onUpdateDateTime: (isArriveBy: Boolean, serviceDate: LocalDate, timeSec: Int) -> Unit = { _, _, _ -> },
    onShiftTimeMinutes: (Int) -> Unit = {},
    onToggleDirectOnly: () -> Unit = {},
    modifier: Modifier = Modifier,
) {
    val lifecycleOwner = LocalLifecycleOwner.current
    val latestOnRefreshRealtime by rememberUpdatedState(onRefreshRealtime)
    val haptics = LocalHapticFeedback.current
    val shortDateFormatter = remember { DateTimeFormatter.ofPattern("d.M.") }
    var showDateTimePicker by remember { mutableStateOf(false) }

    val queryZone = remember(state.query?.timezone) {
        runCatching { ZoneId.of(state.query?.timezone ?: "Europe/Prague") }
            .getOrElse { ZoneId.of("Europe/Prague") }
    }
    var todayInZone by remember(queryZone) { mutableStateOf(ZonedDateTime.now(queryZone).toLocalDate()) }
    var nowSecInZone by remember(queryZone) { mutableIntStateOf(ZonedDateTime.now(queryZone).toLocalTime().toSecondOfDay()) }
    LaunchedEffect(queryZone) {
        while (true) {
            val zdt = ZonedDateTime.now(queryZone)
            todayInZone = zdt.toLocalDate()
            nowSecInZone = zdt.toLocalTime().toSecondOfDay()
            delay(15_000L)
        }
    }
    val isQueryToday = state.query?.serviceDate == todayInZone

    // Silent lifecycle-safe periodic live delay & transfer-risk auto-refresh every 25s
    LaunchedEffect(lifecycleOwner, state.query) {
        if (state.query == null) return@LaunchedEffect
        lifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
            while (isActive) {
                delay(RESULTS_REALTIME_REFRESH_INTERVAL_MS)
                latestOnRefreshRealtime()
            }
        }
    }

    Column(modifier = modifier.fillMaxSize()) {
        Surface(
            color = spojCardSurfaceColor(),
            shadowElevation = 1.dp,
        ) {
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
                    IconButton(
                        onClick = {
                            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            onReverseDirection()
                        },
                        enabled = !state.isLoading,
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.SwapHoriz,
                            contentDescription = stringResource(R.string.results_reverse_direction_cd),
                        )
                    }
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

        state.query?.let { q ->
            val timeFormatted = GtfsTime.formatToDisplayTime(q.departureTimeSec)
            val timeLabel = if (q.serviceDate == todayInZone) {
                timeFormatted
            } else {
                "${q.serviceDate.format(shortDateFormatter)} $timeFormatted"
            }
            val timeChipText = if (q.isArriveBy) {
                stringResource(R.string.results_time_chip_arrive, timeLabel)
            } else {
                stringResource(R.string.results_time_chip_depart, timeLabel)
            }
            Surface(color = spojCardSurfaceColor()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState())
                        .padding(horizontal = 12.dp, vertical = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    AssistChip(
                        onClick = { showDateTimePicker = true },
                        enabled = !state.isLoading,
                        leadingIcon = {
                            Icon(
                                imageVector = Icons.Rounded.Schedule,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp),
                            )
                        },
                        label = { Text(timeChipText) },
                    )
                    AssistChip(
                        onClick = {
                            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            onShiftTimeMinutes(30)
                        },
                        enabled = !state.isLoading,
                        label = { Text(stringResource(R.string.results_quick_plus_30)) },
                    )
                    FilterChip(
                        selected = q.preferences.maxTransfers == 0,
                        onClick = {
                            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            onToggleDirectOnly()
                        },
                        enabled = !state.isLoading,
                        label = { Text(stringResource(R.string.results_quick_direct_only)) },
                    )
                }
            }
        }

        if (showDateTimePicker) {
            state.query?.let { q ->
                DateTimePickerDialog(
                    mode = if (q.isArriveBy) SearchTimeMode.ARRIVE_BY else SearchTimeMode.DEPART_AT,
                    initialDate = q.serviceDate,
                    initialTimeSec = q.departureTimeSec,
                    today = todayInZone,
                    onConfirm = { mode, date, sec ->
                        showDateTimePicker = false
                        onUpdateDateTime(mode == SearchTimeMode.ARRIVE_BY, date, sec)
                    },
                    onDismiss = { showDateTimePicker = false },
                )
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

        val navBarBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()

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
                contentPadding = PaddingValues(
                    start = 16.dp,
                    end = 16.dp,
                    top = 12.dp,
                    bottom = 108.dp + navBarBottom,
                ),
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
                        val subtitle = when (state.emptyReason) {
                            ResultsEmptyReason.SAME_STOP -> stringResource(R.string.results_empty_same_stop)
                            ResultsEmptyReason.REGION_NOT_INSTALLED -> stringResource(R.string.results_error_region_not_installed)
                            ResultsEmptyReason.GENERIC_ERROR -> state.errorMessage ?: stringResource(R.string.results_error_generic)
                            ResultsEmptyReason.NO_ROUTE, null -> state.errorMessage ?: stringResource(R.string.results_empty_body)
                        }
                        val showWithTransfers = state.query?.preferences?.maxTransfers == 0 &&
                            state.emptyReason == ResultsEmptyReason.NO_ROUTE
                        EmptyStateCard(
                            icon = Icons.Rounded.DirectionsTransit,
                            title = stringResource(R.string.results_empty_title),
                            subtitle = subtitle,
                            actionLabel = if (showWithTransfers) stringResource(R.string.results_show_with_transfers) else null,
                            onAction = if (showWithTransfers) onToggleDirectOnly else null,
                        )
                    }
                } else {
                    items(
                        items = state.itineraries,
                        key = { ConnectionResultsViewModel.itineraryStableKey(it) },
                    ) { itinerary ->
                        ItineraryResultCard(
                            itinerary = itinerary,
                            regionId = state.query?.regionId,
                            leaveNowSec = if (isQueryToday) nowSecInZone else null,
                            includeWalkingTime = state.query?.preferences?.includeWalkingTime == true,
                            onClick = { onSelectItinerary(itinerary) },
                            onFindAlternative = { onFindAlternative(itinerary) },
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
    regionId: String? = null,
    leaveNowSec: Int? = null,
    includeWalkingTime: Boolean = false,
    onClick: () -> Unit,
    onFindAlternative: () -> Unit = {},
) {
    val totalMin = ((itinerary.totalDurationSec + 30) / 60).coerceAtLeast(1)
    val transferText = when (itinerary.transferCount) {
        0 -> stringResource(R.string.results_direct)
        1 -> stringResource(R.string.results_transfers_one)
        else -> stringResource(R.string.results_transfers_many, itinerary.transferCount)
    }
    val worstRisk = itinerary.legs.maxOfOrNull { it.transferRisk } ?: TransferRisk.SAFE
    val transfers = remember(itinerary) { ResultTransferExtractor.extract(itinerary) }
    val boardingStopName = remember(itinerary) {
        itinerary.transitLegs.firstOrNull()?.fromStopName?.takeIf { it.isNotBlank() }
            ?: (itinerary.legs.firstOrNull() as? ItineraryLeg.WalkLeg)?.fromName.orEmpty()
    }
    val destinationStopName = remember(itinerary) {
        itinerary.transitLegs.lastOrNull()?.toStopName?.takeIf { it.isNotBlank() }
            ?: (itinerary.legs.lastOrNull() as? ItineraryLeg.WalkLeg)?.toName.orEmpty()
    }
    val leaveStatus = remember(itinerary, leaveNowSec, includeWalkingTime) {
        if (leaveNowSec == null) null
        else {
            val deltaSec = itinerary.departureTimeSec - leaveNowSec
            if (deltaSec in (-15 * 60)..(60 * 60)) {
                LeaveNowCalculator.evaluate(
                    itinerary = itinerary,
                    nowSec = leaveNowSec,
                    safetyBufferSec = if (includeWalkingTime) LeaveNowCalculator.DEFAULT_SAFETY_BUFFER_SEC else 0,
                )
            } else {
                null
            }
        }
    }

    val cardBgColor = spojCardSurfaceColor()
    val nestedBgColor = spojNestedSurfaceColor()
    val pillBgColor = spojPillSurfaceColor()
    val primaryTrackDotColor = MaterialTheme.colorScheme.primary
    val destTrackDotColor = MaterialTheme.colorScheme.tertiary
    val trackLineColor = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.36f)

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = 48.dp)
            .clickable(role = Role.Button, onClick = onClick)
            .semantics(mergeDescendants = true) {},
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = cardBgColor),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            // Asymmetric Departure — Centered Duration Track & Pill — Arrival Hero Section
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    // Left: Large bold tabular departure time (22.sp, tnum)
                    Text(
                        text = GtfsTime.formatToDisplayTime(itinerary.departureTimeSec),
                        style = MaterialTheme.typography.headlineSmall.copy(
                            fontSize = 22.sp,
                            lineHeight = 26.sp,
                            fontFeatureSettings = "tnum",
                            textDecoration = if (itinerary.hasCanceledLeg) TextDecoration.LineThrough else TextDecoration.None,
                        ),
                        fontWeight = FontWeight.Bold,
                        color = if (itinerary.hasCanceledLeg) {
                            MaterialTheme.colorScheme.error
                        } else {
                            MaterialTheme.colorScheme.onSurface
                        },
                        maxLines = 1,
                        softWrap = false,
                    )

                    // Center connector: horizontal dotted track + small end dots + centered tonal duration pill
                    Box(
                        modifier = Modifier.weight(1f),
                        contentAlignment = Alignment.Center,
                    ) {
                        Canvas(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(14.dp),
                        ) {
                            val cy = size.height / 2f
                            val dotRadius = 2.8.dp.toPx()
                            val startX = dotRadius + 1.dp.toPx()
                            val endX = size.width - dotRadius - 1.dp.toPx()
                            val lineStart = startX + dotRadius + 3.dp.toPx()
                            val lineEnd = endX - dotRadius - 3.dp.toPx()

                            // Left origin hollow dot
                            drawCircle(
                                color = primaryTrackDotColor,
                                radius = dotRadius,
                                center = Offset(startX, cy),
                                style = Stroke(width = 1.8.dp.toPx()),
                            )

                            // Horizontal dotted track
                            if (lineEnd > lineStart) {
                                drawLine(
                                    color = trackLineColor,
                                    start = Offset(lineStart, cy),
                                    end = Offset(lineEnd, cy),
                                    strokeWidth = 1.6.dp.toPx(),
                                    cap = StrokeCap.Round,
                                    pathEffect = PathEffect.dashPathEffect(
                                        floatArrayOf(2.5.dp.toPx(), 4.5.dp.toPx()),
                                        0f,
                                    ),
                                )
                            }

                            // Right destination accent dot
                            drawCircle(
                                color = destTrackDotColor,
                                radius = dotRadius + 0.4.dp.toPx(),
                                center = Offset(endX, cy),
                            )
                        }

                        // Card-background halo mask + floating tonal duration pill
                        Box(
                            modifier = Modifier
                                .background(cardBgColor, RoundedCornerShape(50))
                                .padding(horizontal = 4.dp),
                        ) {
                            Surface(
                                shape = RoundedCornerShape(50),
                                color = pillBgColor,
                            ) {
                                Text(
                                    text = stringResource(R.string.results_duration_min, totalMin),
                                    modifier = Modifier.padding(horizontal = 11.dp, vertical = 4.dp),
                                    style = MaterialTheme.typography.labelMedium.copy(
                                        fontSize = 12.sp,
                                        fontFeatureSettings = "tnum",
                                    ),
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    maxLines = 1,
                                    softWrap = false,
                                )
                            }
                        }
                    }

                    // Right: Large bold tabular arrival time (22.sp, tnum)
                    Text(
                        text = GtfsTime.formatToDisplayTime(itinerary.arrivalTimeSec),
                        style = MaterialTheme.typography.headlineSmall.copy(
                            fontSize = 22.sp,
                            lineHeight = 26.sp,
                            fontFeatureSettings = "tnum",
                            textDecoration = if (itinerary.hasCanceledLeg) TextDecoration.LineThrough else TextDecoration.None,
                        ),
                        fontWeight = FontWeight.Bold,
                        color = if (itinerary.hasCanceledLeg) {
                            MaterialTheme.colorScheme.error
                        } else {
                            MaterialTheme.colorScheme.onSurface
                        },
                        maxLines = 1,
                        softWrap = false,
                    )
                }

                // Boarding stop name (Left) & Destination stop name (Right, Alignment.End) directly underneath
                if (boardingStopName.isNotBlank() || destinationStopName.isNotBlank()) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(16.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = boardingStopName,
                            modifier = Modifier.weight(1f),
                            style = MaterialTheme.typography.labelMedium.copy(
                                fontSize = 12.sp,
                                lineHeight = 16.sp,
                            ),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            text = destinationStopName,
                            modifier = Modifier.weight(1f),
                            style = MaterialTheme.typography.labelMedium.copy(
                                fontSize = 12.sp,
                                lineHeight = 16.sp,
                            ),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.End,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }

            if (!itinerary.hasCanceledLeg && leaveStatus != null && leaveStatus !is LeaveNowStatus.AlreadyBoarded) {
                ResultLeaveCountdownBadge(
                    status = leaveStatus,
                    cardBackgroundColor = cardBgColor,
                    includeWalkingTime = includeWalkingTime,
                )
            }

            // Proportional visual timeline bar (walk / transit / wait)
            if (itinerary.timelineSegments.isNotEmpty()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(8.dp)
                        .clip(RoundedCornerShape(50)),
                    horizontalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    itinerary.timelineSegments.forEach { seg ->
                        val weight = seg.proportion.coerceAtLeast(0.05f)
                        val color = when (seg.type) {
                            TimelineSegmentType.WALK -> MaterialTheme.colorScheme.outline.copy(alpha = 0.45f)
                            TimelineSegmentType.WAIT -> nestedBgColor
                            TimelineSegmentType.TRANSIT -> TransportModeStyles.resolve(
                                routeType = seg.routeType ?: RouteType.BUS,
                                routeShortName = seg.routeShortName.orEmpty(),
                                routeColorHex = seg.routeColor,
                            ).badgeColor
                        }
                        Box(
                            modifier = Modifier
                                .weight(weight)
                                .height(8.dp)
                                .clip(RoundedCornerShape(3.dp))
                                .background(color)
                        )
                    }
                }
            }

            // Line badges sequence with explicit transfer arrows + borderless tonal transfer/direct pill
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                FlowRow(
                    modifier = Modifier.weight(1f),
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                    itemVerticalAlignment = Alignment.CenterVertically,
                ) {
                    itinerary.transitLegs.forEachIndexed { index, leg ->
                        if (index > 0) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp),
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        LineBadge(
                            routeShortName = leg.routeShortName,
                            routeType = leg.routeType,
                            routeColorHex = leg.routeColor,
                            routeTextColorHex = leg.routeTextColor,
                            showModeIcon = true,
                        )
                    }
                    if (itinerary.hasCanceledLeg) {
                        Spacer(Modifier.width(4.dp))
                        DelayBadge(
                            delaySeconds = null,
                            isRealtime = true,
                            isCanceled = true,
                        )
                    }
                }
                Spacer(Modifier.width(8.dp))
                val hasTransfers = itinerary.transferCount > 0 || transfers.isNotEmpty()
                val transferPillBg = when {
                    !hasTransfers -> MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.78f)
                    worstRisk == TransferRisk.MISSED -> Color(0xFFC62828)
                    worstRisk == TransferRisk.TIGHT -> ContrastUtils.warningBannerBackground()
                    else -> nestedBgColor
                }
                val transferPillFg = when {
                    !hasTransfers -> MaterialTheme.colorScheme.onSecondaryContainer
                    worstRisk != TransferRisk.SAFE -> Color.White
                    else -> MaterialTheme.colorScheme.onSurface
                }
                Surface(
                    shape = RoundedCornerShape(50),
                    color = transferPillBg,
                    contentColor = transferPillFg,
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        if (hasTransfers) {
                            Icon(
                                imageVector = Icons.Rounded.SwapHoriz,
                                contentDescription = null,
                                modifier = Modifier.size(14.dp),
                                tint = if (worstRisk != TransferRisk.SAFE) {
                                    Color.White
                                } else {
                                    MaterialTheme.colorScheme.primary
                                },
                            )
                        }
                        Text(
                            text = transferText,
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            softWrap = false,
                        )
                    }
                }
            }

            // Immediate transfer breakdown right on the card (soft tonal fill, border ONLY on TIGHT/MISSED)
            if (transfers.isNotEmpty()) {
                val warningBorder = when (worstRisk) {
                    TransferRisk.MISSED -> BorderStroke(1.dp, Color(0xFFC62828).copy(alpha = 0.55f))
                    TransferRisk.TIGHT -> BorderStroke(1.dp, ContrastUtils.warningBannerBackground().copy(alpha = 0.55f))
                    TransferRisk.SAFE -> null
                }
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(12.dp),
                    color = nestedBgColor,
                    border = warningBorder,
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        transfers.forEachIndexed { idx, transfer ->
                            if (idx > 0) {
                                HorizontalDivider(
                                    color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f),
                                )
                            }
                            TransferSummaryRow(transfer = transfer)
                        }
                    }
                }
            }

            // Fare estimate, zones, and rail track pill (when available)
            val fareEstimate = remember(regionId, itinerary) {
                regionId?.let { rid ->
                    FareEstimateEngine.estimate(
                        regionId = rid,
                        durationSec = itinerary.totalDurationSec,
                        zoneIds = itinerary.zoneIds,
                        isRailOnly = itinerary.transitLegs.isNotEmpty() &&
                            itinerary.transitLegs.all { it.routeType == RouteType.RAIL },
                    )
                }
            }
            val firstRailTrack = remember(itinerary) {
                itinerary.transitLegs.firstOrNull {
                    it.routeType == RouteType.RAIL && !it.fromPlatformCode.isNullOrBlank()
                }?.fromPlatformCode
            }
            if (fareEstimate != null || itinerary.zoneIds.isNotEmpty() || firstRailTrack != null) {
                val languageTag = java.util.Locale.getDefault().language
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.End),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (firstRailTrack != null) {
                        Surface(
                            shape = RoundedCornerShape(50),
                            color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.72f),
                        ) {
                            Text(
                                text = stringResource(R.string.detail_track_short, firstRailTrack),
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 3.dp),
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSecondaryContainer,
                                fontWeight = FontWeight.SemiBold,
                            )
                        }
                    }
                    val fareText = fareEstimate?.compactSummary(languageTag)
                        ?: stringResource(R.string.results_zones, itinerary.zoneIds.joinToString(" + "))
                    Surface(
                        shape = RoundedCornerShape(50),
                        color = nestedBgColor,
                    ) {
                        Text(
                            text = fareText,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 3.dp),
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            fontWeight = FontWeight.SemiBold,
                        )
                    }
                }
            }

            // At-risk / missed transfer or canceled banner (WCAG AA >= 5.0:1) with 1-tap alternative CTA
            if (itinerary.hasCanceledLeg || worstRisk != TransferRisk.SAFE) {
                val isCritical = itinerary.hasCanceledLeg || worstRisk == TransferRisk.MISSED
                val bannerColor = if (isCritical) Color(0xFFC62828) else ContrastUtils.warningBannerBackground()
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = bannerColor,
                    contentColor = Color.White,
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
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
                                modifier = Modifier.weight(1f),
                            )
                        }
                        Button(
                            onClick = onFindAlternative,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = Color.White,
                                contentColor = bannerColor,
                            ),
                            shape = RoundedCornerShape(50),
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .defaultMinSize(minHeight = 40.dp),
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.AltRoute,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp),
                            )
                            Spacer(Modifier.width(6.dp))
                            Text(
                                text = stringResource(R.string.action_find_alternative),
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.Bold,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun TransferSummaryRow(transfer: ResultTransferSummary) {
    val transferTitle = if (transfer.isDifferentStop) {
        stringResource(R.string.results_transfer_between, transfer.fromStopName, transfer.toStopName.orEmpty())
    } else {
        stringResource(R.string.results_transfer_at, transfer.fromStopName)
    }

    val waitBg = when (transfer.risk) {
        TransferRisk.MISSED -> Color(0xFFC62828)
        TransferRisk.TIGHT -> ContrastUtils.warningBannerBackground()
        TransferRisk.SAFE -> spojPillSurfaceColor()
    }
    val waitFg = when (transfer.risk) {
        TransferRisk.MISSED, TransferRisk.TIGHT -> Color.White
        TransferRisk.SAFE -> MaterialTheme.colorScheme.onSurface
    }
    val waitLabel = if (transfer.risk == TransferRisk.MISSED || transfer.waitMinutes < 0) {
        stringResource(R.string.results_transfer_missed_short)
    } else {
        stringResource(R.string.results_transfer_wait_min, transfer.waitMinutes.coerceAtLeast(0))
    }

    val timeRange = "${GtfsTime.formatToDisplayTime(transfer.arrivalTimeSec)} → ${GtfsTime.formatToDisplayTime(transfer.departureTimeSec)}"
    val platformPart = transfer.nextPlatformCode?.let { stringResource(R.string.detail_platform_short, it) }
    val walkPart = if (transfer.walkMeters >= 30) {
        stringResource(R.string.results_transfer_walk_short, transfer.walkMeters)
    } else {
        null
    }
    val metadataLine = listOfNotNull(timeRange, platformPart, walkPart).joinToString(" • ")

    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Icon(
                imageVector = Icons.Rounded.SwapHoriz,
                contentDescription = null,
                modifier = Modifier.size(16.dp),
                tint = when (transfer.risk) {
                    TransferRisk.MISSED -> Color(0xFFC62828)
                    TransferRisk.TIGHT -> ContrastUtils.warningBannerBackground()
                    TransferRisk.SAFE -> MaterialTheme.colorScheme.primary
                },
            )
            Text(
                text = transferTitle,
                modifier = Modifier.weight(1f),
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Surface(
                shape = RoundedCornerShape(50),
                color = waitBg,
                contentColor = waitFg,
            ) {
                Text(
                    text = waitLabel,
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                    style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum"),
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    softWrap = false,
                )
            }
        }
        Text(
            text = metadataLine,
            modifier = Modifier.padding(start = 22.dp),
            style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum"),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun ResultLeaveCountdownBadge(
    status: LeaveNowStatus,
    cardBackgroundColor: Color,
    includeWalkingTime: Boolean = false,
    modifier: Modifier = Modifier,
) {
    val (bg, fg, icon, text) = when (status) {
        is LeaveNowStatus.LeaveIn -> {
            val label = when {
                includeWalkingTime && status.walkMinutes > 0 ->
                    stringResource(R.string.results_leave_in_walk, status.minutes, status.walkMinutes)
                includeWalkingTime ->
                    stringResource(R.string.results_leave_in, status.minutes)
                else ->
                    stringResource(R.string.results_depart_in, status.minutes)
            }
            LeaveBadgeStyle(
                bg = Color(0xFF1B5E20).copy(alpha = 0.14f),
                fg = ContrastUtils.liveGreenForeground(cardBackgroundColor),
                icon = if (includeWalkingTime && status.walkMinutes > 0) Icons.AutoMirrored.Rounded.DirectionsWalk else Icons.Rounded.Schedule,
                text = label,
            )
        }
        is LeaveNowStatus.LeaveNow -> LeaveBadgeStyle(
            bg = ContrastUtils.warningBannerBackground(),
            fg = Color.White,
            icon = if (includeWalkingTime) Icons.AutoMirrored.Rounded.DirectionsWalk else Icons.Rounded.Schedule,
            text = stringResource(if (includeWalkingTime) R.string.results_leave_now else R.string.results_depart_now),
        )
        LeaveNowStatus.MissedDeparture -> LeaveBadgeStyle(
            bg = Color(0xFFC62828),
            fg = Color.White,
            icon = Icons.Rounded.WarningAmber,
            text = stringResource(R.string.results_leave_missed),
        )
        LeaveNowStatus.AlreadyBoarded -> return
    }

    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(50),
        color = bg,
        contentColor = fg,
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp),
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                modifier = Modifier.size(14.dp),
            )
            Text(
                text = text,
                style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum"),
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

private data class LeaveBadgeStyle(
    val bg: Color,
    val fg: Color,
    val icon: androidx.compose.ui.graphics.vector.ImageVector,
    val text: String,
)
