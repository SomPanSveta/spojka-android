package dev.spojka.transit.feature.map

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Directions
import androidx.compose.material.icons.rounded.FilterAlt
import androidx.compose.material.icons.rounded.MyLocation
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.StarOutline
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.spojka.transit.core.model.Departure
import dev.spojka.transit.core.model.GtfsTime
import dev.spojka.transit.core.model.Stop
import dev.spojka.transit.core.model.VehiclePositionSource
import dev.spojka.transit.core.ui.components.DelayBadge
import dev.spojka.transit.core.ui.components.LineBadge
import dev.spojka.transit.core.ui.components.ServiceAlertBanner
import dev.spojka.transit.core.ui.components.SkeletonList
import dev.spojka.transit.core.ui.components.VehicleAttributeRow
import dev.spojka.transit.core.ui.components.VehicleSourceBadge
import dev.spojka.transit.core.ui.theme.TransportModeStyles
import kotlin.math.max

/**
 * Material 3 bottom sheet displaying details for a selected transit stop:
 * stop name, platform code, favorite toggle, contextual [ServiceAlertBanner],
 * live next departures with [LineBadge] & [DelayBadge], and navigation CTAs.
 */
@Composable
fun StopDetailBottomSheet(
    detail: SelectedStopDetail,
    onToggleFavorite: (Stop) -> Unit,
    onNavigateFromStop: (Stop) -> Unit,
    onNavigateToStop: (Stop) -> Unit,
    onOpenDepartures: (Stop) -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        tonalElevation = 6.dp,
        shadowElevation = 12.dp,
        color = MaterialTheme.colorScheme.surface,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 16.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            // Drag handle
            Box(
                modifier = Modifier
                    .align(Alignment.CenterHorizontally)
                    .width(36.dp)
                    .height(4.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.outlineVariant)
            )

            // Header row: Stop name + platform code + favorite toggle + close
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = detail.stop.stopName,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.semantics { heading() },
                    )
                    val platform = detail.stop.platformCode?.takeIf { it.isNotBlank() }
                    if (platform != null) {
                        Spacer(Modifier.height(2.dp))
                        Text(
                            text = stringResource(R.string.map_stop_platform, platform),
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.primary,
                        )
                    }
                }
                IconButton(onClick = { onToggleFavorite(detail.stop) }) {
                    Icon(
                        imageVector = if (detail.isFavorite) Icons.Rounded.Star else Icons.Rounded.StarOutline,
                        contentDescription = stringResource(
                            if (detail.isFavorite) R.string.map_stop_favorite_remove else R.string.map_stop_favorite_add
                        ),
                        tint = if (detail.isFavorite) Color(0xFFF59E0B) else MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                IconButton(onClick = onDismiss) {
                    Icon(
                        imageVector = Icons.Rounded.Close,
                        contentDescription = stringResource(R.string.map_close),
                    )
                }
            }

            // Contextual service alerts
            if (detail.alerts.isNotEmpty()) {
                ServiceAlertBanner(alerts = detail.alerts)
            }

            // Optional platform filter chips when the stop has multiple numbered platforms
            val distinctPlatforms = remember(detail.stop.stopId, detail.departures) {
                detail.departures
                    .mapNotNull { it.platformCode?.trim()?.takeIf { p -> p.isNotEmpty() } }
                    .distinct()
                    .sorted()
            }
            var selectedPlatform by remember(detail.stop.stopId) { mutableStateOf<String?>(null) }

            // Live next departures header (prominently placed right below header)
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    text = stringResource(R.string.map_stop_next_departures),
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.semantics { heading() },
                )
                Box(
                    modifier = Modifier
                        .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .clickable(role = Role.Button) { onOpenDepartures(detail.stop) }
                        .padding(horizontal = 8.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = stringResource(R.string.map_stop_action_departures),
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.primary,
                    )
                }
            }

            if (distinctPlatforms.size > 1) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    FilterChip(
                        selected = selectedPlatform == null,
                        onClick = { selectedPlatform = null },
                        label = { Text(stringResource(R.string.map_filter_all)) },
                    )
                    distinctPlatforms.forEach { platform ->
                        FilterChip(
                            selected = selectedPlatform == platform,
                            onClick = {
                                selectedPlatform = if (selectedPlatform == platform) null else platform
                            },
                            label = { Text(stringResource(R.string.map_stop_platform_short, platform)) },
                        )
                    }
                }
            }

            val displayedDepartures = remember(detail.departures, selectedPlatform) {
                if (selectedPlatform == null) {
                    detail.departures
                } else {
                    detail.departures.filter { it.platformCode?.trim() == selectedPlatform }
                }
            }

            when {
                detail.isLoading -> {
                    SkeletonList(itemCount = 3)
                }
                displayedDepartures.isEmpty() -> {
                    Text(
                        text = stringResource(R.string.map_stop_no_departures),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(vertical = 8.dp),
                    )
                }
                else -> {
                    LazyColumn(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 260.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        items(
                            items = displayedDepartures.take(12),
                            key = { "${it.tripId}_${it.stopId}_${it.scheduledDepartureSec}" },
                        ) { dep ->
                            StopDepartureRow(
                                departure = dep,
                                currentTimeSec = detail.currentTimeSec,
                                onClick = { onOpenDepartures(detail.stop) },
                            )
                        }
                    }
                }
            }

            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))

            // Compact action buttons: "Odtiaľto" / "Navigovať sem"
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                FilledTonalButton(
                    onClick = { onNavigateFromStop(detail.stop) },
                    modifier = Modifier.weight(1f),
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 8.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.MyLocation,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp),
                    )
                    Spacer(Modifier.width(4.dp))
                    Text(
                        text = stringResource(R.string.map_stop_action_from),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Button(
                    onClick = { onNavigateToStop(detail.stop) },
                    modifier = Modifier.weight(1f),
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 8.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Directions,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp),
                    )
                    Spacer(Modifier.width(4.dp))
                    Text(
                        text = stringResource(R.string.map_stop_action_to),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}

@Composable
private fun StopDepartureRow(
    departure: Departure,
    currentTimeSec: Int,
    onClick: () -> Unit,
) {
    val liveSec = departure.effectiveTimeSec + (departure.delaySeconds ?: 0)
    val minutesUntil = max(0, (liveSec - currentTimeSec) / 60)

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = 48.dp)
            .clip(RoundedCornerShape(10.dp))
            .clickable(role = Role.Button, onClick = onClick)
            .semantics(mergeDescendants = true) {}
            .padding(horizontal = 4.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        LineBadge(
            routeShortName = departure.routeShortName,
            routeType = departure.routeType,
            routeColorHex = departure.routeColor,
            routeTextColorHex = departure.routeTextColor,
        )
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = departure.headsign,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Row(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                departure.platformCode?.takeIf { it.isNotBlank() }?.let { platform ->
                    Text(
                        text = "[$platform]",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                VehicleAttributeRow(
                    wheelchairAccessible = departure.wheelchairAccessible,
                    bikesAllowed = departure.bikesAllowed,
                )
            }
        }
        Column(horizontalAlignment = Alignment.End) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Text(
                    text = if (minutesUntil <= 0) {
                        stringResource(R.string.map_departure_now)
                    } else if (minutesUntil < 60) {
                        stringResource(R.string.map_departure_in_min, minutesUntil)
                    } else {
                        GtfsTime.formatToDisplayTime(liveSec)
                    },
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                )
                DelayBadge(
                    delaySeconds = departure.delaySeconds,
                    isRealtime = departure.isRealtime,
                )
            }
            Text(
                text = GtfsTime.formatToDisplayTime(departure.scheduledDepartureSec),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

/**
 * Material 3 bottom sheet displaying details for a clicked vehicle:
 * [LineBadge], headsign, [VehicleSourceBadge], [DelayBadge], next stop, vehicle number &
 * accessibility attributes, and full scrollable stop timeline with live ETAs.
 */
@Composable
fun VehicleDetailBottomSheet(
    detail: SelectedVehicleDetail,
    onFilterThisLine: (String) -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val vehicle = detail.vehicle
    val modeStyle = TransportModeStyles.resolve(
        routeType = vehicle.routeType,
        routeShortName = vehicle.routeShortName,
        routeColorHex = detail.routeColorHex,
    )

    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        tonalElevation = 6.dp,
        shadowElevation = 12.dp,
        color = MaterialTheme.colorScheme.surface,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 16.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Box(
                modifier = Modifier
                    .align(Alignment.CenterHorizontally)
                    .width(36.dp)
                    .height(4.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.outlineVariant)
            )

            // Header: LineBadge + Headsign + Filter button + Close
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                LineBadge(
                    routeShortName = vehicle.routeShortName,
                    routeType = vehicle.routeType,
                    routeColorHex = detail.routeColorHex,
                    showModeIcon = true,
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = vehicle.headsign?.takeIf { it.isNotBlank() } ?: vehicle.routeShortName,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    val nextStopText = vehicle.nextStopName?.takeIf { it.isNotBlank() }
                        ?: detail.stops.firstOrNull { it.isNextStop }?.stopName
                    if (nextStopText != null) {
                        Text(
                            text = stringResource(
                                if (vehicle.isAtStop) R.string.map_vehicle_at_stop else R.string.map_vehicle_next_stop,
                                nextStopText,
                            ),
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.primary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
                IconButton(onClick = { onFilterThisLine(vehicle.routeShortName) }) {
                    Icon(
                        imageVector = Icons.Rounded.FilterAlt,
                        contentDescription = stringResource(R.string.map_vehicle_filter_this_line),
                    )
                }
                IconButton(onClick = onDismiss) {
                    Icon(
                        imageVector = Icons.Rounded.Close,
                        contentDescription = stringResource(R.string.map_close),
                    )
                }
            }

            // Status badges + Vehicle number + Attributes row
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                VehicleSourceBadge(source = vehicle.source)
                DelayBadge(
                    delaySeconds = vehicle.delaySeconds,
                    isRealtime = vehicle.source == VehiclePositionSource.LIVE_GPS,
                )
                Spacer(Modifier.weight(1f))
                Text(
                    text = stringResource(R.string.map_vehicle_number, vehicle.vehicleId.removePrefix("est_").take(10)),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                VehicleAttributeRow(
                    wheelchairAccessible = vehicle.isLowFloor == true,
                    hasAirConditioning = detail.hasAirConditioning,
                    bikesAllowed = detail.bikesAllowed,
                )
            }

            if (detail.alerts.isNotEmpty()) {
                ServiceAlertBanner(alerts = detail.alerts)
            }

            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f))

            Text(
                text = stringResource(R.string.map_vehicle_stops_header),
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            when {
                detail.isLoading -> {
                    SkeletonList(itemCount = 3)
                }
                detail.stops.isEmpty() -> {
                    Text(
                        text = stringResource(R.string.map_vehicle_no_stops),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(vertical = 8.dp),
                    )
                }
                else -> {
                    LazyColumn(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 240.dp),
                        verticalArrangement = Arrangement.spacedBy(2.dp),
                    ) {
                        items(
                            items = detail.stops,
                            key = { "${it.stopSequence}_${it.stopId}" },
                        ) { stopEta ->
                            VehicleTimelineRow(
                                stopEta = stopEta,
                                lineColor = modeStyle.badgeColor,
                                hasDelay = vehicle.source == VehiclePositionSource.LIVE_GPS &&
                                    (vehicle.delaySeconds ?: 0) != 0,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun VehicleTimelineRow(
    stopEta: VehicleStopEta,
    lineColor: Color,
    hasDelay: Boolean,
) {
    val rowAlpha = if (stopEta.isPassed) 0.45f else 1.0f

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .alpha(rowAlpha)
            .padding(vertical = 5.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        // Vertical transit line indicator dot
        Box(
            modifier = Modifier
                .size(if (stopEta.isNextStop) 12.dp else 9.dp)
                .clip(CircleShape)
                .background(
                    when {
                        stopEta.isNextStop -> lineColor
                        stopEta.isPassed -> MaterialTheme.colorScheme.outlineVariant
                        else -> lineColor.copy(alpha = 0.55f)
                    }
                )
        )

        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = stopEta.stopName,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = if (stopEta.isNextStop) FontWeight.Bold else FontWeight.Normal,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            stopEta.platformCode?.takeIf { it.isNotBlank() }?.let { platform ->
                Text(
                    text = stringResource(R.string.map_stop_platform, platform),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }

        Column(horizontalAlignment = Alignment.End) {
            Text(
                text = GtfsTime.formatToDisplayTime(stopEta.estimatedDepartureSec),
                style = MaterialTheme.typography.labelLarge,
                fontWeight = if (stopEta.isNextStop) FontWeight.Bold else FontWeight.SemiBold,
                color = if (stopEta.isNextStop) lineColor else MaterialTheme.colorScheme.onSurface,
            )
            if (hasDelay && stopEta.estimatedDepartureSec != stopEta.scheduledDepartureSec) {
                Text(
                    text = GtfsTime.formatToDisplayTime(stopEta.scheduledDepartureSec),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}
