package dev.spojka.transit.feature.search

import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ChevronLeft
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Map
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.StarBorder
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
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
import dev.spojka.transit.core.model.GtfsTime
import dev.spojka.transit.core.model.RouteType
import dev.spojka.transit.core.model.TrainCategoryHelper
import dev.spojka.transit.core.routing.ItineraryLeg
import dev.spojka.transit.core.routing.RealtimeTripStatus
import dev.spojka.transit.core.ui.components.DelayBadge
import dev.spojka.transit.core.ui.components.LineBadge
import dev.spojka.transit.core.ui.components.RemainingStopsPill
import dev.spojka.transit.core.ui.components.StopProgressFormatter
import dev.spojka.transit.core.ui.components.TotalStopsPill
import dev.spojka.transit.core.ui.components.VehicleAttributeRow
import dev.spojka.transit.core.ui.theme.ContrastUtils
import dev.spojka.transit.core.ui.theme.TransportModeStyles
import kotlin.math.abs

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun TransitLegCardBody(
    leg: ItineraryLeg.TransitLeg,
    cardContainerColor: Color,
    isCurrentCard: Boolean,
    liveVehicleStop: LiveVehicleStopInfo?,
    currentEffectiveNowSec: Int? = null,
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
    isStarred: Boolean = false,
    onToggleStar: (() -> Unit)? = null,
) {
    var compassExpanded by remember(leg.tripId) { mutableStateOf(false) }
    val haptic = LocalHapticFeedback.current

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
    val totalStops = leg.intermediateStops.size + 2
    val currentStopIndex = remember(
        leg.fromStopName,
        leg.toStopName,
        leg.intermediateStops,
        leg.startTimeSec,
        leg.endTimeSec,
        liveVehicleStop?.stopName,
        currentEffectiveNowSec,
    ) {
        val stopNames = buildList(totalStops) {
            add(leg.fromStopName)
            leg.intermediateStops.forEach { add(it.stopName) }
            add(leg.toStopName)
        }
        val stopTimes = buildList(totalStops) {
            add(leg.startTimeSec)
            leg.intermediateStops.forEach { add(it.departureSec) }
            add(leg.endTimeSec)
        }
        val activeNowSec = currentEffectiveNowSec?.takeIf {
            it in leg.startTimeSec..(leg.endTimeSec + 1_800)
        }
        StopProgressFormatter.resolveCurrentStopIndex(
            stopNames = stopNames,
            stopTimesSec = stopTimes,
            liveStopName = liveVehicleStop?.stopName,
            nowSec = activeNowSec,
        )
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
            if (onToggleStar != null) {
                IconButton(
                    onClick = {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        onToggleStar()
                    },
                    modifier = Modifier.size(40.dp),
                ) {
                    Icon(
                        imageVector = if (isStarred) Icons.Rounded.Star else Icons.Rounded.StarBorder,
                        contentDescription = stringResource(
                            if (isStarred) R.string.detail_unstar_trip_cd else R.string.detail_star_trip_cd,
                        ),
                        tint = if (isStarred) {
                            Color(0xFFF59E0B)
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                        modifier = Modifier.size(22.dp),
                    )
                }
            }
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

        // Stop progress pill: "Zostáva X zastávok" when live/in-progress, or total stop count before departure
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
            itemVerticalAlignment = Alignment.CenterVertically,
        ) {
            if (currentStopIndex != null) {
                val remaining = StopProgressFormatter.remainingStopsCount(totalStops, currentStopIndex)
                RemainingStopsPill(
                    remainingStops = remaining,
                    isLive = liveVehicleStop != null || leg.realtimeStatus == RealtimeTripStatus.LIVE,
                )
            } else {
                TotalStopsPill(totalStops = totalStops)
            }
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
                stopNumber = StopProgressFormatter.stopNumber(0),
                isCurrentStop = currentStopIndex == 0,
                isPassedStop = currentStopIndex != null && currentStopIndex > 0,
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
                    leg.intermediateStops.forEachIndexed { idx, mid ->
                        val stopIdx = idx + 1
                        TimelineIntermediateStopRow(
                            stop = mid,
                            stopNumber = StopProgressFormatter.stopNumber(stopIdx),
                            lineColor = lineColor,
                            dotColor = intermediateDotColor,
                            isCurrentStop = currentStopIndex == stopIdx,
                            isPassedStop = currentStopIndex != null && currentStopIndex > stopIdx,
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
                stopNumber = StopProgressFormatter.stopNumber(totalStops - 1),
                isCurrentStop = currentStopIndex == totalStops - 1,
                isPassedStop = false,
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
