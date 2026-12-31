package dev.spojka.transit.feature.search

import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ChevronLeft
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Directions
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Explore
import androidx.compose.material.icons.rounded.Map
import androidx.compose.material.icons.rounded.TransferWithinAStation
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp as lerpColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.util.lerp
import dev.spojka.transit.core.model.GtfsTime
import dev.spojka.transit.core.model.RouteType
import dev.spojka.transit.core.model.TrainCategoryHelper
import dev.spojka.transit.core.routing.IntermediateStop
import dev.spojka.transit.core.routing.ItineraryLeg
import dev.spojka.transit.core.routing.RealtimeTripStatus
import dev.spojka.transit.core.routing.TransferRisk
import dev.spojka.transit.core.ui.components.DelayBadge
import dev.spojka.transit.core.ui.components.LineBadge
import dev.spojka.transit.core.ui.components.VehicleAttributeRow
import dev.spojka.transit.core.ui.theme.ContrastUtils
import dev.spojka.transit.core.ui.theme.TransportModeStyles
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.absoluteValue

private val TimelineTimeColumnWidth = 48.dp
private val TimelineRailColumnWidth = 24.dp
private val TimelineSpineThickness = 6.dp
private val TimelineStationNodeOuterRadius = 7.dp // 14.dp diameter
private val TimelineStationNodeRingWidth = 3.5.dp
private val TimelineIntermediateDotRadius = 3.dp // 6.dp diameter
private val TimelineIntermediateCollarRadius = 4.25.dp

internal val ConnectorLeftColumnWidth = 58.dp
internal val ConnectorNodeBadgeSize = 32.dp

@Composable
internal fun TransitLegCarousel(
    activeLeg: ItineraryLeg.TransitLeg,
    carouselLegs: List<ItineraryLeg.TransitLeg>,
    liveVehicleStops: Map<String, LiveVehicleStopInfo>,
    expanded: Boolean,
    isShifting: Boolean,
    showSwipeHint: Boolean,
    showSameStopTransferBanner: Boolean,
    showBoardingCompass: Boolean = false,
    shiftNotice: LegShiftNotice?,
    onSelectCarouselLeg: (ItineraryLeg.TransitLeg) -> Unit,
    onFallbackShiftEarlier: () -> Unit,
    onFallbackShiftLater: () -> Unit,
    onToggleExpanded: () -> Unit,
    onNavigateToStop: (lat: Double, lon: Double, stopName: String) -> Unit,
    onTrackVehicleClick: ((tripId: String) -> Unit)? = null,
) {
    val haptic = LocalHapticFeedback.current
    val coroutineScope = rememberCoroutineScope()

    val activeKey = ConnectionResultsViewModel.legIdentityKey(activeLeg)
    val options = remember(carouselLegs, activeLeg, activeKey) {
        val hasActive = carouselLegs.any { ConnectionResultsViewModel.legIdentityKey(it) == activeKey }
        if (hasActive) {
            carouselLegs.map { opt ->
                if (ConnectionResultsViewModel.legIdentityKey(opt) == activeKey) activeLeg else opt
            }
        } else {
            (carouselLegs + activeLeg).sortedWith(
                compareBy<ItineraryLeg.TransitLeg> { it.scheduledStartTimeSec }
                    .thenBy { it.scheduledEndTimeSec }
                    .thenBy { it.tripId }
            )
        }
    }
    val selectedIndex = remember(options, activeKey) {
        options.indexOfFirst { ConnectionResultsViewModel.legIdentityKey(it) == activeKey }
            .coerceAtLeast(0)
    }

    val pagerState = rememberPagerState(
        initialPage = selectedIndex,
        pageCount = { options.size },
    )

    val latestOptions by rememberUpdatedState(options)
    val latestActiveKey by rememberUpdatedState(activeKey)
    val latestOnSelectCarouselLeg by rememberUpdatedState(onSelectCarouselLeg)

    // Keep pager aligned seamlessly when earlier/later options are prepended/appended around the active leg
    LaunchedEffect(selectedIndex, options.size, activeKey) {
        if (!pagerState.isScrollInProgress && pagerState.currentPage != selectedIndex) {
            pagerState.scrollToPage(selectedIndex)
        }
    }

    // Commit selection only after an actual user swipe or animated button scroll settles
    LaunchedEffect(pagerState) {
        var didScroll = false
        snapshotFlow { pagerState.currentPage to pagerState.isScrollInProgress }
            .distinctUntilChanged()
            .collect { (page, scrolling) ->
                if (scrolling) {
                    didScroll = true
                    return@collect
                }
                if (!didScroll) return@collect
                didScroll = false
                val target = latestOptions.getOrNull(page) ?: return@collect
                val targetKey = ConnectionResultsViewModel.legIdentityKey(target)
                if (targetKey != latestActiveKey) {
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    latestOnSelectCarouselLeg(target)
                }
            }
    }

    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        if (showSameStopTransferBanner) {
            SameStopTransferConnectorRow(
                activeLeg = activeLeg,
                modifier = Modifier.padding(horizontal = 16.dp),
            )
        }

        val hasCarouselNeighbors = options.size > 1
        HorizontalPager(
            state = pagerState,
            contentPadding = PaddingValues(horizontal = if (hasCarouselNeighbors) 22.dp else 16.dp),
            pageSpacing = 10.dp,
            beyondViewportPageCount = 1,
            verticalAlignment = Alignment.Top,
            key = { pageIdx ->
                val item = options[pageIdx]
                ConnectionResultsViewModel.legIdentityKey(item)
            },
            modifier = Modifier.fillMaxWidth(),
        ) { page ->
            val cardLeg = options[page]
            val isCurrentCard = page == pagerState.currentPage
            val pageOffset = (
                (pagerState.currentPage - page) + pagerState.currentPageOffsetFraction
            ).absoluteValue.coerceIn(0f, 1f)
            val cardScale = lerp(1f, 0.93f, pageOffset)
            val cardAlpha = lerp(1f, 0.56f, pageOffset)

            val canGoEarlier = page > 0
            val canGoLater = page < options.lastIndex

            val cardContainerColor = if (isCurrentCard) {
                MaterialTheme.colorScheme.surfaceContainerLow
            } else {
                MaterialTheme.colorScheme.surfaceContainerLowest
            }

            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .graphicsLayer {
                        scaleX = cardScale
                        scaleY = cardScale
                        alpha = cardAlpha
                    }
                    .then(
                        if (!isCurrentCard) {
                            Modifier.clickable {
                                coroutineScope.launch {
                                    pagerState.animateScrollToPage(page)
                                }
                            }
                        } else {
                            Modifier
                        }
                    ),
                shape = RoundedCornerShape(20.dp),
                colors = CardDefaults.cardColors(
                    containerColor = cardContainerColor,
                ),
            ) {
                TransitLegCardBody(
                    leg = cardLeg,
                    cardContainerColor = cardContainerColor,
                    isCurrentCard = isCurrentCard,
                    liveVehicleStop = if (isCurrentCard) liveVehicleStops[cardLeg.tripId] else null,
                    expanded = expanded && isCurrentCard,
                    isShifting = isShifting && isCurrentCard,
                    showSwipeHint = showSwipeHint,
                    showBoardingCompass = showBoardingCompass && isCurrentCard,
                    shiftNotice = if (isCurrentCard) shiftNotice else null,
                    currentIndex = page,
                    totalCount = options.size,
                    canGoEarlier = canGoEarlier || !hasCarouselNeighbors,
                    canGoLater = canGoLater || !hasCarouselNeighbors,
                    onPrevClick = {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        if (canGoEarlier) {
                            coroutineScope.launch { pagerState.animateScrollToPage(page - 1) }
                        } else if (!hasCarouselNeighbors) {
                            onFallbackShiftEarlier()
                        }
                    },
                    onNextClick = {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        if (canGoLater) {
                            coroutineScope.launch { pagerState.animateScrollToPage(page + 1) }
                        } else if (!hasCarouselNeighbors) {
                            onFallbackShiftLater()
                        }
                    },
                    onToggleExpanded = onToggleExpanded,
                    onNavigateToStop = onNavigateToStop,
                    onTrackVehicleClick = onTrackVehicleClick,
                )
            }
        }
    }
}

@Composable
private fun SameStopTransferConnectorRow(
    activeLeg: ItineraryLeg.TransitLeg,
    modifier: Modifier = Modifier,
) {
    val marginSec = activeLeg.transferMarginSec ?: 0
    val marginMin = if (marginSec >= 0) (marginSec + 30) / 60 else (marginSec - 30) / 60
    val effectiveRisk = if (marginSec < 0) TransferRisk.MISSED else activeLeg.transferRisk
    val nodeStyle = resolveTransferNodeVisualStyle(effectiveRisk)

    TimelineConnectorNodeRow(
        leftLabel = stringResource(R.string.results_transfer_wait_min, marginMin),
        leftLabelColor = nodeStyle.accentTextColor,
        badgeContainerColor = nodeStyle.badgeContainerColor,
        badgeContentColor = nodeStyle.badgeContentColor,
        badgeIcon = if (effectiveRisk == TransferRisk.MISSED) {
            Icons.Rounded.WarningAmber
        } else {
            Icons.Rounded.TransferWithinAStation
        },
        dashedLineColor = nodeStyle.dashedLineColor,
        modifier = modifier.semantics(mergeDescendants = true) {
            liveRegion = LiveRegionMode.Polite
        },
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(
                text = if (effectiveRisk == TransferRisk.MISSED) {
                    stringResource(R.string.detail_same_stop_transfer_missed, marginMin)
                } else {
                    stringResource(R.string.detail_same_stop_transfer, marginMin)
                },
                style = MaterialTheme.typography.titleSmall,
                fontWeight = if (effectiveRisk != TransferRisk.SAFE) FontWeight.Bold else FontWeight.SemiBold,
                color = if (effectiveRisk != TransferRisk.SAFE) {
                    nodeStyle.accentTextColor
                } else {
                    MaterialTheme.colorScheme.onSurface
                },
            )
            if (effectiveRisk != TransferRisk.SAFE) {
                TransferRiskMicroPill(
                    risk = effectiveRisk,
                    containerColor = nodeStyle.pillContainerColor,
                    contentColor = nodeStyle.pillContentColor,
                )
            }
        }
    }
}

@Composable
private fun TransitLegCardBody(
    leg: ItineraryLeg.TransitLeg,
    cardContainerColor: Color,
    isCurrentCard: Boolean,
    liveVehicleStop: LiveVehicleStopInfo?,
    expanded: Boolean,
    isShifting: Boolean,
    showSwipeHint: Boolean,
    showBoardingCompass: Boolean,
    shiftNotice: LegShiftNotice?,
    currentIndex: Int,
    totalCount: Int,
    canGoEarlier: Boolean,
    canGoLater: Boolean,
    onPrevClick: () -> Unit,
    onNextClick: () -> Unit,
    onToggleExpanded: () -> Unit,
    onNavigateToStop: (lat: Double, lon: Double, stopName: String) -> Unit,
    onTrackVehicleClick: ((tripId: String) -> Unit)? = null,
) {
    var compassExpanded by remember(leg.tripId) { mutableStateOf(false) }

    val resolvedBadgeColor = TransportModeStyles.resolve(
        routeType = leg.routeType,
        routeShortName = leg.routeShortName,
        routeColorHex = leg.routeColor,
    ).badgeColor
    val lineColor = ensureVisibleSpineColor(
        rawLineColor = resolvedBadgeColor,
        cardContainerColor = cardContainerColor,
    )
    val intermediateDotColor = remember(lineColor) {
        ContrastUtils.accessibleOnColor(background = lineColor)
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .animateContentSize()
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        // Leg header: LineBadge + headsign + VehicleAttributeRow + DelayBadge
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            LineBadge(
                routeShortName = leg.routeShortName,
                routeType = leg.routeType,
                routeColorHex = leg.routeColor,
                routeTextColorHex = leg.routeTextColor,
                showModeIcon = true,
            )
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Text(
                    text = leg.headsign,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    val trainCategory = remember(leg.routeType, leg.routeShortName) {
                        TrainCategoryHelper.resolve(leg.routeType, leg.routeShortName)
                    }
                    if (trainCategory != null) {
                        Surface(
                            shape = RoundedCornerShape(6.dp),
                            color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.8f),
                            contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                        ) {
                            Text(
                                text = trainCategory.label(java.util.Locale.getDefault().language),
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                softWrap = false,
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                            )
                        }
                    }
                    VehicleAttributeRow(
                        wheelchairAccessible = leg.wheelchairAccessible,
                        bikesAllowed = leg.bikesAllowed,
                    )
                }
            }
            DelayBadge(
                delaySeconds = leg.delaySeconds,
                isRealtime = leg.realtimeStatus == RealtimeTripStatus.LIVE,
            )
        }

        if (isCurrentCard && liveVehicleStop != null) {
            val targetTripId = liveVehicleStop.tripId.ifBlank { leg.tripId }
            LiveVehicleCurrentStopPill(
                info = liveVehicleStop,
                onClick = if (onTrackVehicleClick != null && targetTripId.isNotBlank()) {
                    { onTrackVehicleClick(targetTripId) }
                } else {
                    null
                },
            )
        } else if (
            isCurrentCard &&
            onTrackVehicleClick != null &&
            leg.realtimeStatus == RealtimeTripStatus.LIVE &&
            leg.tripId.isNotBlank()
        ) {
            TrackLiveVehicleOnMapPill(
                delaySeconds = leg.delaySeconds,
                onClick = { onTrackVehicleClick(leg.tripId) },
            )
        }

        if (leg.realtimeStatus == RealtimeTripStatus.CANCELED) {
            val canceledColor = ContrastUtils.errorForeground(MaterialTheme.colorScheme.surface)
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Icon(
                    imageVector = Icons.Rounded.WarningAmber,
                    contentDescription = null,
                    tint = canceledColor,
                    modifier = Modifier.size(16.dp),
                )
                Text(
                    text = stringResource(R.string.results_canceled),
                    color = canceledColor,
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.Bold,
                )
            }
        }

        // Metrópoli thick line-colored vertical timeline spine (zero vertical gap between rows)
        val hasBoardingCompass = isCurrentCard && showBoardingCompass && leg.fromLat > 1.0 && leg.fromLon > 1.0
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .animateContentSize(),
        ) {
            // 1. Boarding station row (top of spine)
            StopEndpointRow(
                timeText = GtfsTime.formatToDisplayTime(leg.startTimeSec),
                stopName = leg.fromStopName,
                platformCode = leg.fromPlatformCode,
                isRail = leg.routeType == RouteType.RAIL,
                lineColor = lineColor,
                nodeFillColor = cardContainerColor,
                isStart = true,
                isEnd = false,
                compassActive = compassExpanded,
                onCompassClick = if (hasBoardingCompass) {
                    { compassExpanded = !compassExpanded }
                } else {
                    null
                },
                onNavigateClick = if (isCurrentCard && leg.fromLat > 1.0 && leg.fromLon > 1.0) {
                    { onNavigateToStop(leg.fromLat, leg.fromLon, leg.fromStopName) }
                } else {
                    null
                },
            )

            // Optional expandable boarding compass with continuous colored spine alongside it
            if (hasBoardingCompass && compassExpanded) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(IntrinsicSize.Min),
                ) {
                    Spacer(Modifier.width(TimelineTimeColumnWidth))
                    TimelineSpineBar(lineColor = lineColor)
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .padding(start = 8.dp, top = 4.dp, bottom = 4.dp),
                    ) {
                        PlatformCompassCard(
                            stopName = leg.fromStopName,
                            platformCode = leg.fromPlatformCode,
                            targetLat = leg.fromLat,
                            targetLon = leg.fromLon,
                        )
                    }
                }
            }

            // 2. Middle spine & expandable intermediate stops
            if (leg.intermediateStops.isEmpty()) {
                TimelineSpineSpacerRow(
                    lineColor = lineColor,
                    height = 16.dp,
                )
            } else {
                val expandState = stringResource(
                    if (expanded) dev.spojka.transit.core.ui.R.string.alerts_collapse
                    else dev.spojka.transit.core.ui.R.string.alerts_expand
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(IntrinsicSize.Min),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Spacer(Modifier.width(TimelineTimeColumnWidth))
                    TimelineSpineBar(lineColor = lineColor)
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .padding(start = 8.dp)
                            .defaultMinSize(minHeight = 48.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .clickable(
                                enabled = isCurrentCard,
                                role = Role.Button,
                                onClick = onToggleExpanded,
                            )
                            .semantics(mergeDescendants = true) {
                                stateDescription = expandState
                            }
                            .padding(vertical = 7.dp),
                        contentAlignment = Alignment.CenterStart,
                    ) {
                        Surface(
                            shape = RoundedCornerShape(999.dp),
                            color = MaterialTheme.colorScheme.surfaceContainerHigh,
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp),
                            ) {
                                Icon(
                                    imageVector = if (expanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp),
                                    tint = MaterialTheme.colorScheme.primary,
                                )
                                Text(
                                    text = stringResource(
                                        R.string.detail_intermediate_stops,
                                        leg.intermediateStops.size,
                                    ),
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.SemiBold,
                                    color = MaterialTheme.colorScheme.primary,
                                )
                            }
                        }
                    }
                }

                if (expanded) {
                    leg.intermediateStops.forEach { mid ->
                        TimelineIntermediateStopRow(
                            stop = mid,
                            lineColor = lineColor,
                            dotColor = intermediateDotColor,
                        )
                    }
                    TimelineSpineSpacerRow(
                        lineColor = lineColor,
                        height = 6.dp,
                    )
                }
            }

            // 3. Alighting station row (bottom of spine)
            StopEndpointRow(
                timeText = GtfsTime.formatToDisplayTime(leg.endTimeSec),
                stopName = leg.toStopName,
                platformCode = leg.toPlatformCode,
                isRail = leg.routeType == RouteType.RAIL,
                lineColor = lineColor,
                nodeFillColor = cardContainerColor,
                isStart = false,
                isEnd = true,
                onNavigateClick = if (isCurrentCard && leg.toLat > 1.0 && leg.toLon > 1.0) {
                    { onNavigateToStop(leg.toLat, leg.toLon, leg.toStopName) }
                } else {
                    null
                },
            )
        }

        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.30f))

        // Per-leg HorizontalPager controls (< Skorší • CarouselDotsIndicator • Neskorší >)
        val prevTint = if (canGoEarlier) {
            MaterialTheme.colorScheme.primary
        } else {
            MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.38f)
        }
        val nextTint = if (canGoLater) {
            MaterialTheme.colorScheme.primary
        } else {
            MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.38f)
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Row(
                modifier = Modifier
                    .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .clickable(
                        enabled = !isShifting && canGoEarlier,
                        role = Role.Button,
                        onClick = onPrevClick,
                    )
                    .padding(horizontal = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Icon(
                    imageVector = Icons.Rounded.ChevronLeft,
                    contentDescription = stringResource(R.string.detail_leg_prev_cd),
                    tint = prevTint,
                    modifier = Modifier.size(20.dp),
                )
                Text(
                    text = stringResource(R.string.detail_leg_prev),
                    style = MaterialTheme.typography.labelLarge,
                    color = prevTint,
                    maxLines = 1,
                    softWrap = false,
                )
            }

            Box(
                modifier = Modifier.weight(1f),
                contentAlignment = Alignment.Center,
            ) {
                when {
                    isShifting -> {
                        CircularProgressIndicator(
                            modifier = Modifier.size(18.dp),
                            strokeWidth = 2.dp,
                        )
                    }
                    shiftNotice != null -> {
                        Text(
                            text = stringResource(
                                if (shiftNotice.direction == LegShiftDirection.EARLIER) {
                                    R.string.detail_leg_no_earlier
                                } else {
                                    R.string.detail_leg_no_later
                                },
                                shiftNotice.routeShortName,
                            ),
                            style = MaterialTheme.typography.labelMedium,
                            color = ContrastUtils.warningForeground(MaterialTheme.colorScheme.surface),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                        )
                    }
                    totalCount > 1 -> {
                        CarouselDotsIndicator(
                            currentIndex = currentIndex,
                            totalCount = totalCount,
                        )
                    }
                }
            }

            Row(
                modifier = Modifier
                    .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .clickable(
                        enabled = !isShifting && canGoLater,
                        role = Role.Button,
                        onClick = onNextClick,
                    )
                    .padding(horizontal = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Text(
                    text = stringResource(R.string.detail_leg_next),
                    style = MaterialTheme.typography.labelLarge,
                    color = nextTint,
                    maxLines = 1,
                    softWrap = false,
                )
                Icon(
                    imageVector = Icons.Rounded.ChevronRight,
                    contentDescription = stringResource(R.string.detail_leg_next_cd),
                    tint = nextTint,
                    modifier = Modifier.size(20.dp),
                )
            }
        }
    }
}

@Composable
private fun TimelineSpineBar(
    lineColor: Color,
    modifier: Modifier = Modifier,
) {
    Canvas(
        modifier = modifier
            .width(TimelineRailColumnWidth)
            .fillMaxHeight(),
    ) {
        val barWidthPx = TimelineSpineThickness.toPx()
        val left = (size.width - barWidthPx) / 2f
        drawRect(
            color = lineColor,
            topLeft = Offset(left, -1f),
            size = Size(barWidthPx, (size.height + 2f).coerceAtLeast(0f)),
        )
    }
}

@Composable
private fun TimelineSpineSpacerRow(
    lineColor: Color,
    height: Dp,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(height),
    ) {
        Spacer(Modifier.width(TimelineTimeColumnWidth))
        TimelineSpineBar(lineColor = lineColor)
    }
}

@Composable
private fun TimelineIntermediateStopRow(
    stop: IntermediateStop,
    lineColor: Color,
    dotColor: Color,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(IntrinsicSize.Min),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Spacer(Modifier.width(TimelineTimeColumnWidth))
        Canvas(
            modifier = Modifier
                .width(TimelineRailColumnWidth)
                .fillMaxHeight(),
        ) {
            val barWidthPx = TimelineSpineThickness.toPx()
            val centerX = size.width / 2f
            val centerY = size.height / 2f
            drawRect(
                color = lineColor,
                topLeft = Offset(centerX - barWidthPx / 2f, -1f),
                size = Size(barWidthPx, (size.height + 2f).coerceAtLeast(0f)),
            )
            // Subtle lineColor collar so the 6.dp surface/white dot stays visually embedded in the 6.dp spine
            drawCircle(
                color = lineColor,
                radius = TimelineIntermediateCollarRadius.toPx(),
                center = Offset(centerX, centerY),
            )
            drawCircle(
                color = dotColor,
                radius = TimelineIntermediateDotRadius.toPx(),
                center = Offset(centerX, centerY),
            )
        }
        Row(
            modifier = Modifier
                .weight(1f)
                .padding(start = 8.dp, top = 5.dp, bottom = 5.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                text = stop.stopName,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            Text(
                text = GtfsTime.formatToDisplayTime(stop.departureSec),
                style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum"),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                softWrap = false,
            )
        }
    }
}

@Composable
internal fun StopEndpointRow(
    timeText: String,
    stopName: String,
    platformCode: String?,
    isRail: Boolean = false,
    lineColor: Color,
    nodeFillColor: Color,
    isStart: Boolean,
    isEnd: Boolean,
    compassActive: Boolean = false,
    onCompassClick: (() -> Unit)? = null,
    onNavigateClick: (() -> Unit)? = null,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(IntrinsicSize.Min),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = timeText,
            style = MaterialTheme.typography.titleSmall.copy(
                fontSize = 15.sp,
                lineHeight = 20.sp,
                fontFeatureSettings = "tnum",
            ),
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            softWrap = false,
            modifier = Modifier.width(TimelineTimeColumnWidth),
        )

        Canvas(
            modifier = Modifier
                .width(TimelineRailColumnWidth)
                .fillMaxHeight(),
        ) {
            val barWidthPx = TimelineSpineThickness.toPx()
            val outerRadiusPx = TimelineStationNodeOuterRadius.toPx()
            val innerRadiusPx = (TimelineStationNodeOuterRadius - TimelineStationNodeRingWidth).toPx()
            val centerX = size.width / 2f
            val centerY = size.height / 2f

            if (!isStart) {
                drawRect(
                    color = lineColor,
                    topLeft = Offset(centerX - barWidthPx / 2f, -1f),
                    size = Size(barWidthPx, (centerY + 1f).coerceAtLeast(0f)),
                )
            }
            if (!isEnd) {
                drawRect(
                    color = lineColor,
                    topLeft = Offset(centerX - barWidthPx / 2f, centerY),
                    size = Size(barWidthPx, (size.height - centerY + 1f).coerceAtLeast(0f)),
                )
            }

            // 14.dp station node: 3.5.dp lineColor ring with crisp surface-filled center
            drawCircle(
                color = lineColor,
                radius = outerRadiusPx,
                center = Offset(centerX, centerY),
            )
            drawCircle(
                color = nodeFillColor,
                radius = innerRadiusPx,
                center = Offset(centerX, centerY),
            )
        }

        Row(
            modifier = Modifier
                .weight(1f)
                .defaultMinSize(minHeight = 36.dp)
                .padding(start = 8.dp, top = 2.dp, bottom = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Text(
                text = stopName,
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            if (!platformCode.isNullOrBlank()) {
                Surface(
                    shape = RoundedCornerShape(6.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerHighest,
                    contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                ) {
                    Text(
                        text = stringResource(
                            if (isRail) R.string.detail_track_short else R.string.detail_platform_short,
                            platformCode,
                        ),
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        softWrap = false,
                        modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp),
                    )
                }
            }
            if (onCompassClick != null) {
                IconButton(
                    onClick = onCompassClick,
                    modifier = Modifier.size(36.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Explore,
                        contentDescription = stringResource(R.string.compass_toggle_label),
                        tint = if (compassActive) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                        modifier = Modifier.size(20.dp),
                    )
                }
            }
            if (onNavigateClick != null) {
                IconButton(
                    onClick = onNavigateClick,
                    modifier = Modifier.size(36.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Directions,
                        contentDescription = stringResource(R.string.detail_navigate_stop_cd),
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(20.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun CarouselDotsIndicator(
    currentIndex: Int,
    totalCount: Int,
    maxVisibleDots: Int = 7,
) {
    val windowSize = minOf(totalCount, maxVisibleDots)
    val half = windowSize / 2
    val startIdx = (currentIndex - half).coerceIn(0, (totalCount - windowSize).coerceAtLeast(0))
    val endIdx = (startIdx + windowSize - 1).coerceAtMost(totalCount - 1)

    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp),
    ) {
        for (idx in startIdx..endIdx) {
            val isSelected = idx == currentIndex
            val isEdgeOverflow = (idx == startIdx && startIdx > 0) || (idx == endIdx && endIdx < totalCount - 1)
            val width by animateDpAsState(
                targetValue = when {
                    isSelected -> 18.dp
                    isEdgeOverflow -> 4.dp
                    else -> 6.dp
                },
                label = "carousel_dot_width",
            )
            val height = if (isEdgeOverflow && !isSelected) 4.dp else 6.dp
            Box(
                modifier = Modifier
                    .width(width)
                    .height(height)
                    .clip(CircleShape)
                    .background(
                        if (isSelected) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.outlineVariant
                        }
                    ),
            )
        }
    }
}

@Composable
internal fun LiveVehicleCurrentStopPill(
    info: LiveVehicleStopInfo,
    onClick: (() -> Unit)? = null,
) {
    val haptic = LocalHapticFeedback.current
    val delayMin = info.delayMinutes
    val label = when {
        delayMin == null -> stringResource(R.string.detail_vehicle_at_stop, info.stopName)
        delayMin > 0 -> stringResource(R.string.detail_vehicle_at_stop_late, info.stopName, delayMin)
        delayMin < 0 -> stringResource(R.string.detail_vehicle_at_stop_early, info.stopName, abs(delayMin))
        else -> stringResource(R.string.detail_vehicle_at_stop_on_time, info.stopName)
    }
    val surface = MaterialTheme.colorScheme.surface
    val isLate = delayMin != null && delayMin > 0
    val accent = if (isLate) {
        ContrastUtils.warningForeground(surface)
    } else {
        ContrastUtils.liveGreenForeground(surface)
    }
    val pillBg = if (isLate) {
        accent.copy(alpha = 0.12f)
    } else {
        ContrastUtils.liveGreenContainer(surface)
    }

    Surface(
        shape = RoundedCornerShape(999.dp),
        color = pillBg,
        modifier = Modifier
            .defaultMinSize(minHeight = 38.dp)
            .clip(RoundedCornerShape(999.dp))
            .then(
                if (onClick != null) {
                    Modifier.clickable(role = Role.Button) {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        onClick()
                    }
                } else {
                    Modifier
                }
            )
            .semantics(mergeDescendants = true) {
                liveRegion = LiveRegionMode.Polite
            },
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            dev.spojka.transit.core.ui.components.PulsingLiveDot(
                color = accent,
                size = 9.dp,
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.SemiBold,
                color = accent,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f, fill = false),
            )
            if (onClick != null) {
                Icon(
                    imageVector = Icons.Rounded.Map,
                    contentDescription = stringResource(R.string.detail_track_vehicle_on_map),
                    tint = accent,
                    modifier = Modifier.size(16.dp),
                )
                Icon(
                    imageVector = Icons.Rounded.ChevronRight,
                    contentDescription = null,
                    tint = accent,
                    modifier = Modifier.size(16.dp),
                )
            }
        }
    }
}

@Composable
private fun TrackLiveVehicleOnMapPill(
    delaySeconds: Int?,
    onClick: () -> Unit,
) {
    val haptic = LocalHapticFeedback.current
    val surface = MaterialTheme.colorScheme.surface
    val isLate = (delaySeconds ?: 0) >= 60
    val accent = if (isLate) {
        ContrastUtils.warningForeground(surface)
    } else {
        ContrastUtils.liveGreenForeground(surface)
    }
    val pillBg = if (isLate) {
        accent.copy(alpha = 0.12f)
    } else {
        ContrastUtils.liveGreenContainer(surface)
    }

    Surface(
        shape = RoundedCornerShape(999.dp),
        color = pillBg,
        modifier = Modifier
            .defaultMinSize(minHeight = 38.dp)
            .clip(RoundedCornerShape(999.dp))
            .clickable(role = Role.Button) {
                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                onClick()
            }
            .semantics(mergeDescendants = true) {},
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            dev.spojka.transit.core.ui.components.PulsingLiveDot(
                color = accent,
                size = 9.dp,
            )
            Text(
                text = stringResource(R.string.detail_track_vehicle_on_map),
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.SemiBold,
                color = accent,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Icon(
                imageVector = Icons.Rounded.Map,
                contentDescription = null,
                tint = accent,
                modifier = Modifier.size(16.dp),
            )
            Icon(
                imageVector = Icons.Rounded.ChevronRight,
                contentDescription = null,
                tint = accent,
                modifier = Modifier.size(16.dp),
            )
        }
    }
}

internal data class TransferNodeVisualStyle(
    val badgeContainerColor: Color,
    val badgeContentColor: Color,
    val dashedLineColor: Color,
    val accentTextColor: Color,
    val pillContainerColor: Color,
    val pillContentColor: Color,
)

@Composable
internal fun resolveTransferNodeVisualStyle(risk: TransferRisk): TransferNodeVisualStyle {
    val surface = MaterialTheme.colorScheme.surface
    val isDark = ContrastUtils.isDarkSurface(surface)
    return when (risk) {
        TransferRisk.MISSED -> {
            val errorBg = Color(0xFFC62828)
            val errorFg = ContrastUtils.errorForeground(surface)
            TransferNodeVisualStyle(
                badgeContainerColor = errorBg,
                badgeContentColor = Color.White,
                dashedLineColor = errorFg.copy(alpha = 0.72f),
                accentTextColor = errorFg,
                pillContainerColor = errorBg,
                pillContentColor = Color.White,
            )
        }
        TransferRisk.TIGHT -> {
            val warningBg = ContrastUtils.warningBannerBackground()
            val warningFg = ContrastUtils.warningForeground(surface)
            TransferNodeVisualStyle(
                badgeContainerColor = warningBg,
                badgeContentColor = Color.White,
                dashedLineColor = warningFg.copy(alpha = 0.72f),
                accentTextColor = warningFg,
                pillContainerColor = warningBg,
                pillContentColor = Color.White,
            )
        }
        TransferRisk.SAFE -> {
            val warmTonalBg = if (isDark) Color(0xFF3A2B14) else Color(0xFFFEF3C7)
            val warmTonalFg = if (isDark) Color(0xFFFFCA62) else Color(0xFF9A3412)
            TransferNodeVisualStyle(
                badgeContainerColor = warmTonalBg,
                badgeContentColor = warmTonalFg,
                dashedLineColor = warmTonalFg.copy(alpha = 0.48f),
                accentTextColor = MaterialTheme.colorScheme.onSurfaceVariant,
                pillContainerColor = warmTonalBg,
                pillContentColor = warmTonalFg,
            )
        }
    }
}

@Composable
internal fun TransferRiskMicroPill(
    risk: TransferRisk,
    containerColor: Color,
    contentColor: Color,
) {
    if (risk == TransferRisk.SAFE) return
    Surface(
        shape = RoundedCornerShape(999.dp),
        color = containerColor,
        contentColor = contentColor,
    ) {
        Text(
            text = stringResource(
                if (risk == TransferRisk.MISSED) {
                    R.string.results_risk_missed
                } else {
                    R.string.results_risk_tight
                }
            ),
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.Bold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
        )
    }
}

/**
 * Sleek borderless timeline connector row aligned along the journey spine (`x = 74.dp` from card start):
 * renders a vertical dashed connector line (`PathEffect.dashPathEffect`) passing through a `32.dp`
 * circular node badge, flanked by a tabular left caption and clean right-hand metadata/actions.
 */
@Composable
internal fun TimelineConnectorNodeRow(
    leftLabel: String,
    leftLabelColor: Color,
    badgeContainerColor: Color,
    badgeContentColor: Color,
    badgeIcon: ImageVector,
    dashedLineColor: Color,
    modifier: Modifier = Modifier,
    expandedFooterContent: (@Composable () -> Unit)? = null,
    rightContent: @Composable () -> Unit,
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .animateContentSize(),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(IntrinsicSize.Min),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = leftLabel,
                style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum"),
                fontWeight = FontWeight.SemiBold,
                color = leftLabelColor,
                textAlign = TextAlign.End,
                maxLines = 1,
                softWrap = false,
                modifier = Modifier
                    .width(ConnectorLeftColumnWidth)
                    .padding(start = 8.dp, end = 6.dp),
            )

            Box(
                modifier = Modifier
                    .width(ConnectorNodeBadgeSize)
                    .defaultMinSize(minHeight = 58.dp)
                    .fillMaxHeight(),
                contentAlignment = Alignment.Center,
            ) {
                DashedTimelineConnectorCanvas(
                    color = dashedLineColor,
                    modifier = Modifier.fillMaxSize(),
                )
                Surface(
                    modifier = Modifier.size(ConnectorNodeBadgeSize),
                    shape = CircleShape,
                    color = badgeContainerColor,
                    contentColor = badgeContentColor,
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = badgeIcon,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                        )
                    }
                }
            }

            Box(
                modifier = Modifier
                    .weight(1f)
                    .padding(start = 10.dp, top = 6.dp, bottom = 6.dp),
                contentAlignment = Alignment.CenterStart,
            ) {
                rightContent()
            }
        }

        if (expandedFooterContent != null) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(IntrinsicSize.Min),
            ) {
                Spacer(Modifier.width(ConnectorLeftColumnWidth))
                Box(
                    modifier = Modifier
                        .width(ConnectorNodeBadgeSize)
                        .fillMaxHeight(),
                ) {
                    DashedTimelineConnectorCanvas(
                        color = dashedLineColor,
                        modifier = Modifier.fillMaxSize(),
                    )
                }
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .padding(start = 10.dp, top = 2.dp, bottom = 6.dp),
                ) {
                    expandedFooterContent()
                }
            }
        }
    }
}

@Composable
private fun DashedTimelineConnectorCanvas(
    color: Color,
    modifier: Modifier = Modifier,
) {
    Canvas(modifier = modifier) {
        val strokePx = 2.5.dp.toPx()
        val dashOnPx = 4.dp.toPx()
        val dashOffPx = 5.5.dp.toPx()
        val centerX = size.width / 2f
        drawLine(
            color = color,
            start = Offset(centerX, 0f),
            end = Offset(centerX, size.height),
            strokeWidth = strokePx,
            cap = StrokeCap.Round,
            pathEffect = PathEffect.dashPathEffect(floatArrayOf(dashOnPx, dashOffPx), 0f),
        )
    }
}

private fun ensureVisibleSpineColor(
    rawLineColor: Color,
    cardContainerColor: Color,
): Color {
    if (ContrastUtils.contrastRatio(rawLineColor, cardContainerColor) >= 2.2) {
        return rawLineColor
    }
    return if (ContrastUtils.isDarkSurface(cardContainerColor)) {
        lerpColor(rawLineColor, Color.White, 0.38f)
    } else {
        lerpColor(rawLineColor, ContrastUtils.HighContrastDarkText, 0.35f)
    }
}
