package dev.spojka.transit.feature.search

import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Directions
import androidx.compose.material.icons.rounded.Explore
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.lerp as lerpColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.spojka.transit.core.model.GtfsTime
import dev.spojka.transit.core.routing.IntermediateStop
import dev.spojka.transit.core.routing.TransferRisk
import dev.spojka.transit.core.ui.components.StopIndexBadge
import dev.spojka.transit.core.ui.theme.ContrastUtils

internal val TimelineTimeColumnWidth = 48.dp
internal val TimelineRailColumnWidth = 24.dp
internal val TimelineSpineThickness = 6.dp
private val TimelineStationNodeOuterRadius = 7.dp // 14.dp diameter
private val TimelineStationNodeRingWidth = 3.5.dp
private val TimelineIntermediateDotRadius = 3.dp // 6.dp diameter
private val TimelineIntermediateCollarRadius = 4.25.dp

internal val ConnectorLeftColumnWidth = 58.dp
internal val ConnectorNodeBadgeSize = 32.dp

@Composable
internal fun TimelineSpineBar(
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
internal fun TimelineSpineSpacerRow(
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
internal fun TimelineIntermediateStopRow(
    stop: IntermediateStop,
    stopNumber: Int,
    lineColor: Color,
    dotColor: Color,
    isCurrentStop: Boolean = false,
    isPassedStop: Boolean = false,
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
            StopIndexBadge(
                stopNumber = stopNumber,
                accentColor = lineColor,
                isHighlighted = isCurrentStop,
                isPassed = isPassedStop,
            )
            Text(
                text = stop.stopName,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = if (isCurrentStop) FontWeight.SemiBold else FontWeight.Normal,
                color = if (isCurrentStop) {
                    MaterialTheme.colorScheme.onSurface
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant
                },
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
    stopNumber: Int? = null,
    isCurrentStop: Boolean = false,
    isPassedStop: Boolean = false,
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
            if (stopNumber != null) {
                StopIndexBadge(
                    stopNumber = stopNumber,
                    accentColor = lineColor,
                    isHighlighted = isCurrentStop,
                    isPassed = isPassedStop,
                )
            }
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

internal fun ensureVisibleSpineColor(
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
