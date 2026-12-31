package dev.spojka.transit.feature.search

import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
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
import androidx.compose.material.icons.rounded.SwapHoriz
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.lerp
import dev.spojka.transit.core.model.GtfsTime
import dev.spojka.transit.core.routing.ItineraryLeg
import dev.spojka.transit.core.routing.RealtimeTripStatus
import dev.spojka.transit.core.routing.TransferRisk
import dev.spojka.transit.core.ui.components.DelayBadge
import dev.spojka.transit.core.ui.components.LineBadge
import dev.spojka.transit.core.ui.components.VehicleAttributeRow
import dev.spojka.transit.core.ui.theme.ContrastUtils
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.absoluteValue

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
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        if (showSameStopTransferBanner) {
            val marginSec = activeLeg.transferMarginSec ?: 0
            val marginMin = if (marginSec >= 0) (marginSec + 30) / 60 else (marginSec - 30) / 60
            val surfaceColor = MaterialTheme.colorScheme.surface
            val statusColor = when (activeLeg.transferRisk) {
                TransferRisk.MISSED -> ContrastUtils.errorForeground(surfaceColor)
                TransferRisk.TIGHT -> ContrastUtils.warningForeground(surfaceColor)
                TransferRisk.SAFE -> MaterialTheme.colorScheme.onSurfaceVariant
            }
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp)
                    .semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite },
                shape = RoundedCornerShape(12.dp),
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(
                    width = if (activeLeg.transferRisk != TransferRisk.SAFE) 1.5.dp else 1.dp,
                    color = if (activeLeg.transferRisk != TransferRisk.SAFE) statusColor else MaterialTheme.colorScheme.outlineVariant,
                ),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Icon(
                        imageVector = if (activeLeg.transferRisk == TransferRisk.MISSED) {
                            Icons.Rounded.WarningAmber
                        } else {
                            Icons.Rounded.TransferWithinAStation
                        },
                        contentDescription = null,
                        tint = statusColor,
                        modifier = Modifier.size(18.dp),
                    )
                    Text(
                        text = if (marginSec < 0 || activeLeg.transferRisk == TransferRisk.MISSED) {
                            stringResource(R.string.detail_same_stop_transfer_missed, marginMin)
                        } else {
                            stringResource(R.string.detail_same_stop_transfer, marginMin)
                        },
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = if (activeLeg.transferRisk != TransferRisk.SAFE) FontWeight.Bold else FontWeight.SemiBold,
                        color = statusColor,
                    )
                }
            }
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
                shape = RoundedCornerShape(18.dp),
                colors = CardDefaults.cardColors(
                    containerColor = if (isCurrentCard) {
                        MaterialTheme.colorScheme.surfaceContainerLow
                    } else {
                        MaterialTheme.colorScheme.surfaceContainerLowest
                    },
                ),
                border = if (isCurrentCard && hasCarouselNeighbors) {
                    BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.28f))
                } else {
                    null
                },
            ) {
                TransitLegCardBody(
                    leg = cardLeg,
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
                )
            }
        }
    }
}

@Composable
private fun TransitLegCardBody(
    leg: ItineraryLeg.TransitLeg,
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
) {
    var compassExpanded by remember(leg.tripId) { mutableStateOf(false) }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .animateContentSize()
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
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
            Column(modifier = Modifier.weight(1f)) {
                Text(text = leg.headsign, style = MaterialTheme.typography.titleMedium)
                VehicleAttributeRow(
                    wheelchairAccessible = leg.wheelchairAccessible,
                    bikesAllowed = leg.bikesAllowed,
                )
            }
            DelayBadge(
                delaySeconds = leg.delaySeconds,
                isRealtime = leg.realtimeStatus == RealtimeTripStatus.LIVE,
            )
        }

        if (isCurrentCard && liveVehicleStop != null) {
            LiveVehicleCurrentStopPill(info = liveVehicleStop)
        }

        if (leg.realtimeStatus == RealtimeTripStatus.CANCELED) {
            val canceledColor = ContrastUtils.errorForeground(MaterialTheme.colorScheme.surface)
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Icon(Icons.Rounded.WarningAmber, contentDescription = null, tint = canceledColor, modifier = Modifier.size(16.dp))
                Text(
                    text = stringResource(R.string.results_canceled),
                    color = canceledColor,
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.Bold,
                )
            }
        }

        val hasBoardingCompass = isCurrentCard && showBoardingCompass && leg.fromLat > 1.0 && leg.fromLon > 1.0
        StopEndpointRow(
            timeText = GtfsTime.formatToDisplayTime(leg.startTimeSec),
            stopName = leg.fromStopName,
            platformCode = leg.fromPlatformCode,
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

        if (hasBoardingCompass && compassExpanded) {
            PlatformCompassCard(
                stopName = leg.fromStopName,
                platformCode = leg.fromPlatformCode,
                targetLat = leg.fromLat,
                targetLon = leg.fromLon,
            )
        }

        if (leg.intermediateStops.isNotEmpty()) {
            val expandState = stringResource(
                if (expanded) dev.spojka.transit.core.ui.R.string.alerts_collapse
                else dev.spojka.transit.core.ui.R.string.alerts_expand
            )
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .defaultMinSize(minHeight = 48.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .clickable(enabled = isCurrentCard, role = Role.Button, onClick = onToggleExpanded)
                    .semantics(mergeDescendants = true) { stateDescription = expandState }
                    .padding(horizontal = 4.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Icon(
                    imageVector = if (expanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp),
                    tint = MaterialTheme.colorScheme.primary,
                )
                Text(
                    text = stringResource(R.string.detail_intermediate_stops, leg.intermediateStops.size),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary,
                )
            }
            if (expanded) {
                Column(
                    modifier = Modifier.padding(start = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    leg.intermediateStops.forEach { mid ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Text(
                                text = mid.stopName,
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.weight(1f),
                            )
                            Text(
                                text = GtfsTime.formatToDisplayTime(mid.departureSec),
                                style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum"),
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }
        }

        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))

        StopEndpointRow(
            timeText = GtfsTime.formatToDisplayTime(leg.endTimeSec),
            stopName = leg.toStopName,
            platformCode = leg.toPlatformCode,
            onNavigateClick = if (isCurrentCard && leg.toLat > 1.0 && leg.toLon > 1.0) {
                { onNavigateToStop(leg.toLat, leg.toLon, leg.toStopName) }
            } else {
                null
            },
        )

        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f))

        val prevTint = if (canGoEarlier) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.38f)
        val nextTint = if (canGoLater) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.38f)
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
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(3.dp),
                        ) {
                            CarouselDotsIndicator(
                                currentIndex = currentIndex,
                                totalCount = totalCount,
                            )
                            if (showSwipeHint) {
                                Text(
                                    text = stringResource(
                                        R.string.detail_leg_carousel_position_hint,
                                        currentIndex + 1,
                                        totalCount,
                                    ),
                                    style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                    }
                    showSwipeHint -> {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.SwapHoriz,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(14.dp),
                            )
                            Text(
                                text = stringResource(R.string.detail_leg_swipe_hint),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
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
internal fun LiveVehicleCurrentStopPill(info: LiveVehicleStopInfo) {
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

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 2.dp)
            .semantics(mergeDescendants = true) {
                liveRegion = LiveRegionMode.Polite
            },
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
            fontWeight = FontWeight.Medium,
            color = accent,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
internal fun StopEndpointRow(
    timeText: String,
    stopName: String,
    platformCode: String?,
    compassActive: Boolean = false,
    onCompassClick: (() -> Unit)? = null,
    onNavigateClick: (() -> Unit)? = null,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Text(
            text = timeText,
            style = MaterialTheme.typography.titleSmall.copy(fontFeatureSettings = "tnum"),
            fontWeight = FontWeight.Bold,
        )
        Text(
            text = stopName,
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = FontWeight.SemiBold,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        if (!platformCode.isNullOrBlank()) {
            Text(
                text = stringResource(R.string.detail_platform_short, platformCode),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        if (onCompassClick != null) {
            IconButton(
                onClick = onCompassClick,
                modifier = Modifier.size(40.dp),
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
                modifier = Modifier.size(40.dp),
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
