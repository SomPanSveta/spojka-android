package dev.spojka.transit.core.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Accessible
import androidx.compose.material.icons.automirrored.rounded.DirectionsBike
import androidx.compose.material.icons.rounded.AcUnit
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material.icons.rounded.Wifi
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import dev.spojka.transit.core.model.AlertSeverity
import dev.spojka.transit.core.model.RouteType
import dev.spojka.transit.core.model.ServiceAlert
import dev.spojka.transit.core.model.VehiclePositionSource
import dev.spojka.transit.core.ui.R
import dev.spojka.transit.core.ui.theme.ContrastUtils
import dev.spojka.transit.core.ui.theme.TransportModeStyles
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Subtle breathing live indicator dot for imminent live departures (`< 1 min`) and live vehicle status.
 */
@Composable
fun PulsingLiveDot(
    color: Color,
    size: Dp = 8.dp,
    modifier: Modifier = Modifier,
) {
    val transition = rememberInfiniteTransition(label = "live_pulse")
    val pulseScale by transition.animateFloat(
        initialValue = 0.85f,
        targetValue = 1.25f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1_050),
            repeatMode = RepeatMode.Reverse,
        ),
        label = "live_pulse_scale",
    )
    val pulseAlpha by transition.animateFloat(
        initialValue = 0.55f,
        targetValue = 1.0f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1_050),
            repeatMode = RepeatMode.Reverse,
        ),
        label = "live_pulse_alpha",
    )
    Box(
        modifier = modifier.size(size),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            modifier = Modifier
                .size(size)
                .graphicsLayer {
                    scaleX = pulseScale
                    scaleY = pulseScale
                    alpha = pulseAlpha * 0.35f
                }
                .clip(CircleShape)
                .background(color),
        )
        Box(
            modifier = Modifier
                .size(size * 0.72f)
                .clip(CircleShape)
                .background(color),
        )
    }
}

/**
 * High-contrast transit line badge (Pubtran-inspired pill with transport color + crisp line number).
 */
@Composable
fun LineBadge(
    routeShortName: String,
    routeType: RouteType,
    modifier: Modifier = Modifier,
    routeColorHex: String? = null,
    routeTextColorHex: String? = null,
    showModeIcon: Boolean = false,
) {
    val style = TransportModeStyles.resolve(
        routeType = routeType,
        routeShortName = routeShortName,
        routeColorHex = routeColorHex,
        routeTextColorHex = routeTextColorHex,
    )
    val modeLabel = stringResource(style.labelRes)
    val needsBorder = ContrastUtils.contrastRatio(style.badgeColor, MaterialTheme.colorScheme.surface) < 2.2
    Surface(
        modifier = modifier
            .defaultMinSize(minWidth = 44.dp, minHeight = 30.dp)
            .semantics(mergeDescendants = true) {
                contentDescription = "$modeLabel $routeShortName"
            },
        shape = RoundedCornerShape(8.dp),
        color = style.badgeColor,
        contentColor = style.onBadgeColor,
        border = if (needsBorder) BorderStroke(1.dp, MaterialTheme.colorScheme.outline) else null,
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center,
        ) {
            if (showModeIcon) {
                Icon(
                    imageVector = style.icon,
                    contentDescription = null,
                    modifier = Modifier.size(14.dp),
                )
                Spacer(Modifier.width(4.dp))
            }
            Text(
                text = routeShortName,
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

/**
 * High-contrast WCAG 2.1 AA delay indicator pill:
 *  - Deep green "Načas" / "Včas" when live and within +-60s (>= 7.9:1)
 *  - Deep crimson "+X min" when late (>= 5.6:1)
 *  - Deep blue "-X min" when early (>= 8.6:1)
 *  - Tonal "Plán" / "JŘ" pill when scheduled-only
 */
@Composable
fun DelayBadge(
    delaySeconds: Int?,
    isRealtime: Boolean,
    modifier: Modifier = Modifier,
    isCanceled: Boolean = false,
) {
    val isScheduledOnly = !isRealtime || delaySeconds == null
    val (bg, fg, label) = when {
        isCanceled -> Triple(
            Color(0xFFC62828),
            Color.White,
            stringResource(R.string.delay_canceled),
        )
        isScheduledOnly -> Triple(
            MaterialTheme.colorScheme.surfaceContainerHigh,
            MaterialTheme.colorScheme.onSurfaceVariant,
            stringResource(R.string.delay_scheduled),
        )
        else -> {
            val delayMin = ((delaySeconds ?: 0) / 60.0).roundToInt()
            when {
                delayMin > 0 -> Triple(
                    Color(0xFFC62828),
                    Color.White,
                    stringResource(R.string.delay_late_min, delayMin),
                )
                delayMin < 0 -> Triple(
                    Color(0xFF0D47A1),
                    Color.White,
                    stringResource(R.string.delay_early_min, abs(delayMin)),
                )
                else -> Triple(
                    Color(0xFF1B5E20),
                    Color.White,
                    stringResource(R.string.delay_on_time),
                )
            }
        }
    }

    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(6.dp),
        color = bg,
        contentColor = fg,
    ) {
        Text(
            text = label,
            modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp),
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.Bold,
            maxLines = 1,
        )
    }
}

/**
 * Compact vehicle accessibility & amenity icon row (low-floor/wheelchair, AC, bikes, Wi-Fi).
 */
@Composable
fun VehicleAttributeRow(
    wheelchairAccessible: Boolean = false,
    hasAirConditioning: Boolean = false,
    bikesAllowed: Boolean = false,
    hasWifi: Boolean = false,
    modifier: Modifier = Modifier,
    tint: Color = MaterialTheme.colorScheme.onSurfaceVariant,
) {
    if (!wheelchairAccessible && !hasAirConditioning && !bikesAllowed && !hasWifi) return
    Row(
        modifier = modifier,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (wheelchairAccessible) {
            Icon(
                imageVector = Icons.AutoMirrored.Rounded.Accessible,
                contentDescription = stringResource(R.string.attr_wheelchair),
                tint = tint,
                modifier = Modifier.size(16.dp),
            )
        }
        if (hasAirConditioning) {
            Icon(
                imageVector = Icons.Rounded.AcUnit,
                contentDescription = stringResource(R.string.attr_ac),
                tint = tint,
                modifier = Modifier.size(16.dp),
            )
        }
        if (bikesAllowed) {
            Icon(
                imageVector = Icons.AutoMirrored.Rounded.DirectionsBike,
                contentDescription = stringResource(R.string.attr_bikes),
                tint = tint,
                modifier = Modifier.size(16.dp),
            )
        }
        if (hasWifi) {
            Icon(
                imageVector = Icons.Rounded.Wifi,
                contentDescription = stringResource(R.string.attr_wifi),
                tint = tint,
                modifier = Modifier.size(16.dp),
            )
        }
    }
}

/**
 * Honest indicator distinguishing fresh LIVE_GPS telemetry (green pulsing dot),
 * stale / ghost-bus GPS warnings (amber/red), and SCHEDULE_ESTIMATED interpolation.
 */
@Composable
fun VehicleSourceBadge(
    source: VehiclePositionSource,
    modifier: Modifier = Modifier,
    timestampEpochMs: Long? = null,
    nowEpochMs: Long = System.currentTimeMillis(),
) {
    val isLive = source == VehiclePositionSource.LIVE_GPS
    val freshness = if (isLive) {
        GpsFreshnessEvaluator.evaluate(timestampEpochMs = timestampEpochMs, nowEpochMs = nowEpochMs)
    } else {
        null
    }
    val isFreshLive = isLive && (freshness == null || freshness.status == GpsFreshnessStatus.FRESH)
    val isStale = freshness?.status == GpsFreshnessStatus.STALE
    val isVeryStale = freshness?.status == GpsFreshnessStatus.VERY_STALE

    val infiniteTransition = rememberInfiniteTransition(label = "live_gps_pulse")
    val pulseAlpha by infiniteTransition.animateFloat(
        initialValue = 0.35f,
        targetValue = 1.0f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 900),
            repeatMode = RepeatMode.Reverse,
        ),
        label = "pulse_alpha",
    )

    val surface = MaterialTheme.colorScheme.surface
    val liveFg = ContrastUtils.liveGreenForeground(surface)
    val liveBg = ContrastUtils.liveGreenContainer(surface)
    val bgColor = when {
        isVeryStale -> MaterialTheme.colorScheme.errorContainer
        isStale -> MaterialTheme.colorScheme.tertiaryContainer
        isFreshLive -> liveBg
        else -> MaterialTheme.colorScheme.surfaceContainerHigh
    }
    val fgColor = when {
        isVeryStale -> MaterialTheme.colorScheme.onErrorContainer
        isStale -> MaterialTheme.colorScheme.onTertiaryContainer
        isFreshLive -> liveFg
        else -> MaterialTheme.colorScheme.onSurfaceVariant
    }
    val labelText = when {
        !isLive -> stringResource(R.string.vehicle_source_estimated)
        isVeryStale -> stringResource(R.string.vehicle_source_very_stale_gps, freshness!!.ageMinutes)
        isStale -> stringResource(R.string.vehicle_source_stale_gps, freshness!!.ageMinutes)
        freshness != null && freshness.ageSeconds >= 60L ->
            stringResource(R.string.vehicle_source_live_gps_age_min, freshness.ageMinutes)
        freshness != null && freshness.ageSeconds >= GpsFreshnessEvaluator.SHOW_AGE_THRESHOLD_SEC ->
            stringResource(R.string.vehicle_source_live_gps_age_sec, freshness.ageSeconds)
        else -> stringResource(R.string.vehicle_source_live_gps)
    }

    Surface(
        modifier = modifier.semantics(mergeDescendants = true) {},
        shape = RoundedCornerShape(999.dp),
        color = bgColor,
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(8.dp)
                    .alpha(if (isFreshLive) pulseAlpha else 0.9f)
                    .clip(CircleShape)
                    .background(fgColor)
            )
            Text(
                text = labelText,
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.SemiBold,
                color = fgColor,
            )
        }
    }
}

/**
 * Expandable disruption / service alert banner for active Brno/regional výluky.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ServiceAlertBanner(
    alerts: List<ServiceAlert>,
    modifier: Modifier = Modifier,
    initiallyExpanded: Boolean = false,
    maxExpandedHeight: Dp = Dp.Unspecified,
) {
    if (alerts.isEmpty()) return
    var expanded by rememberSaveable { mutableStateOf(initiallyExpanded) }
    val hasSevere = alerts.any { it.severity == AlertSeverity.SEVERE }

    val containerColor = if (hasSevere) {
        MaterialTheme.colorScheme.errorContainer
    } else {
        MaterialTheme.colorScheme.tertiaryContainer
    }
    val contentColor = if (hasSevere) {
        MaterialTheme.colorScheme.onErrorContainer
    } else {
        MaterialTheme.colorScheme.onTertiaryContainer
    }
    val expandStateDesc = stringResource(
        if (expanded) R.string.alerts_collapse else R.string.alerts_expand
    )

    Card(
        modifier = modifier
            .fillMaxWidth()
            .semantics { liveRegion = LiveRegionMode.Polite },
        colors = CardDefaults.cardColors(
            containerColor = containerColor,
            contentColor = contentColor,
        ),
        shape = RoundedCornerShape(16.dp),
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .defaultMinSize(minHeight = 48.dp)
                    .clickable(role = Role.Button) { expanded = !expanded }
                    .semantics(mergeDescendants = true) {
                        stateDescription = expandStateDesc
                    }
                    .padding(horizontal = 14.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(
                    imageVector = Icons.Rounded.WarningAmber,
                    contentDescription = null,
                    modifier = Modifier.size(20.dp),
                )
                Spacer(Modifier.width(10.dp))
                Text(
                    text = if (alerts.size == 1) {
                        stringResource(R.string.alerts_banner_title_one)
                    } else {
                        stringResource(R.string.alerts_banner_title_many, alerts.size)
                    },
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.weight(1f),
                )
                Icon(
                    imageVector = if (expanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                    contentDescription = null,
                )
            }

            AnimatedVisibility(visible = expanded) {
                val contentModifier = if (maxExpandedHeight != Dp.Unspecified) {
                    Modifier
                        .fillMaxWidth()
                        .heightIn(max = maxExpandedHeight)
                        .verticalScroll(rememberScrollState())
                        .padding(start = 14.dp, end = 14.dp, bottom = 12.dp)
                } else {
                    Modifier
                        .fillMaxWidth()
                        .padding(start = 14.dp, end = 14.dp, bottom = 12.dp)
                }
                Column(
                    modifier = contentModifier,
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    alerts.forEachIndexed { idx, alert ->
                        if (idx > 0) {
                            HorizontalDivider(color = contentColor.copy(alpha = 0.2f))
                        }
                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(
                                text = alert.title,
                                style = MaterialTheme.typography.titleSmall,
                            )
                            if (alert.affectedRouteShortNames.isNotEmpty()) {
                                FlowRow(
                                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                                    verticalArrangement = Arrangement.spacedBy(4.dp),
                                ) {
                                    alert.affectedRouteShortNames.take(8).forEach { line ->
                                        LineBadge(
                                            routeShortName = line,
                                            routeType = RouteType.BUS,
                                        )
                                    }
                                }
                            }
                            if (alert.description.isNotBlank()) {
                                Text(
                                    text = alert.description,
                                    style = MaterialTheme.typography.bodyMedium,
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

/**
 * Lightweight shimmer placeholder list while loading departures, routes, or regions.
 */
@Composable
fun SkeletonList(
    itemCount: Int = 5,
    modifier: Modifier = Modifier,
) {
    val transition = rememberInfiniteTransition(label = "skeleton_shimmer")
    val alpha by transition.animateFloat(
        initialValue = 0.35f,
        targetValue = 0.8f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 850),
            repeatMode = RepeatMode.Reverse,
        ),
        label = "skeleton_alpha",
    )

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        repeat(itemCount) {
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(68.dp)
                    .alpha(alpha),
                shape = RoundedCornerShape(16.dp),
                color = MaterialTheme.colorScheme.surfaceContainerHigh,
            ) {}
        }
    }
}

/**
 * Friendly empty-state card with optional action CTA.
 */
@Composable
fun EmptyStateCard(
    icon: ImageVector,
    title: String,
    subtitle: String,
    modifier: Modifier = Modifier,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null,
) {
    Card(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
        ),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                modifier = Modifier.size(40.dp),
                tint = MaterialTheme.colorScheme.primary,
            )
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (actionLabel != null && onAction != null) {
                Spacer(Modifier.height(4.dp))
                Button(onClick = onAction) {
                    Text(actionLabel)
                }
            }
        }
    }
}
