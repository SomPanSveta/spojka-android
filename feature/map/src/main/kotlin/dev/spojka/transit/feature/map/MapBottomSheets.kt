package dev.spojka.transit.feature.map

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Directions
import androidx.compose.material.icons.rounded.Elevator
import androidx.compose.material.icons.rounded.FilterAlt
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.LocalParking
import androidx.compose.material.icons.rounded.MyLocation
import androidx.compose.material.icons.rounded.PedalBike
import androidx.compose.material.icons.rounded.People
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.StarOutline
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.spojka.transit.core.model.BikeshareStation
import dev.spojka.transit.core.model.BrnoFleetClassifier
import dev.spojka.transit.core.model.Departure
import dev.spojka.transit.core.model.ElevatorOutage
import dev.spojka.transit.core.model.GtfsTime
import dev.spojka.transit.core.model.OccupancyStatus
import dev.spojka.transit.core.model.Stop
import dev.spojka.transit.core.model.VehiclePosition
import dev.spojka.transit.core.model.VehiclePositionSource
import dev.spojka.transit.core.ui.components.DelayBadge
import dev.spojka.transit.core.ui.components.GpsFreshnessEvaluator
import dev.spojka.transit.core.ui.components.GpsFreshnessStatus
import dev.spojka.transit.core.ui.components.LineBadge
import dev.spojka.transit.core.ui.components.RemainingStopsPill
import dev.spojka.transit.core.ui.components.ServiceAlertBanner
import dev.spojka.transit.core.ui.components.SkeletonList
import dev.spojka.transit.core.ui.components.StopIndexBadge
import dev.spojka.transit.core.ui.components.StopProgressFormatter
import dev.spojka.transit.core.ui.components.VehicleAttributeRow
import dev.spojka.transit.core.ui.components.VehicleSourceBadge
import dev.spojka.transit.core.ui.theme.ContrastUtils
import dev.spojka.transit.core.ui.theme.TransportModeStyles
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.roundToInt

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
    onNavigateHomeFromStop: ((Stop) -> Unit)? = null,
    onOpenDepartures: (Stop) -> Unit,
    onDismiss: () -> Unit,
    isExpanded: Boolean = false,
    onToggleExpand: () -> Unit = {},
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier = if (isExpanded) {
            modifier.fillMaxSize().statusBarsPadding()
        } else {
            modifier.fillMaxWidth()
        },
        shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        tonalElevation = 6.dp,
        shadowElevation = 12.dp,
        color = MaterialTheme.colorScheme.surface,
    ) {
        Column(
            modifier = (if (isExpanded) Modifier.fillMaxSize() else Modifier.fillMaxWidth())
                .navigationBarsPadding()
                .padding(horizontal = 16.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            // Drag handle (tap toggles half <-> full screen)
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(onClick = onToggleExpand)
                    .padding(vertical = 4.dp),
                contentAlignment = Alignment.Center,
            ) {
                Box(
                    modifier = Modifier
                        .width(40.dp)
                        .height(4.dp)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.outlineVariant)
                )
            }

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
                ServiceAlertBanner(
                    alerts = detail.alerts,
                    maxExpandedHeight = if (isExpanded) 260.dp else 160.dp,
                )
            }

            // Contextual metro/station elevator outages warning card
            if (detail.elevatorOutages.isNotEmpty()) {
                MapElevatorOutageCard(outages = detail.elevatorOutages)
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
                        modifier = if (isExpanded) {
                            Modifier.fillMaxWidth().weight(1f)
                        } else {
                            Modifier.fillMaxWidth().heightIn(max = 260.dp)
                        },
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

            // Compact action buttons: "Odtiaľto" / "Sem" / 1-tap "Domov"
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
                if (onNavigateHomeFromStop != null) {
                    FilledTonalButton(
                        onClick = { onNavigateHomeFromStop(detail.stop) },
                        modifier = Modifier.weight(1f),
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 8.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Home,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp),
                        )
                        Spacer(Modifier.width(4.dp))
                        Text(
                            text = stringResource(R.string.map_stop_action_home),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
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
            if (departure.occupancyStatus != OccupancyStatus.UNKNOWN) {
                Spacer(Modifier.height(3.dp))
                MapOccupancyStatusBadge(status = departure.occupancyStatus)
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
 * [LineBadge], headsign, [VehicleSourceBadge], [DelayBadge], [MapOccupancyStatusBadge],
 * next stop, vehicle number & accessibility attributes, and full scrollable stop timeline with live ETAs.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun VehicleDetailBottomSheet(
    detail: SelectedVehicleDetail,
    onFilterThisLine: (String) -> Unit,
    onDismiss: () -> Unit,
    isExpanded: Boolean = false,
    onToggleExpand: () -> Unit = {},
    modifier: Modifier = Modifier,
) {
    val vehicle = detail.vehicle
    val modeStyle = TransportModeStyles.resolve(
        routeType = vehicle.routeType,
        routeShortName = vehicle.routeShortName,
        routeColorHex = detail.routeColorHex,
    )

    Surface(
        modifier = if (isExpanded) {
            modifier.fillMaxSize().statusBarsPadding()
        } else {
            modifier.fillMaxWidth()
        },
        shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        tonalElevation = 6.dp,
        shadowElevation = 12.dp,
        color = MaterialTheme.colorScheme.surface,
    ) {
        Column(
            modifier = (if (isExpanded) Modifier.fillMaxSize() else Modifier.fillMaxWidth())
                .navigationBarsPadding()
                .padding(horizontal = 16.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(onClick = onToggleExpand)
                    .padding(vertical = 4.dp),
                contentAlignment = Alignment.Center,
            ) {
                Box(
                    modifier = Modifier
                        .width(40.dp)
                        .height(4.dp)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.outlineVariant)
                )
            }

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

            val currentOrNextStopIndex = remember(detail.stops) {
                detail.stops.indexOfFirst { it.isNextStop }.takeIf { it >= 0 }
                    ?: detail.stops.indexOfFirst { !it.isPassed }.takeIf { it >= 0 }
            }
            val remainingStops = remember(detail.stops.size, currentOrNextStopIndex) {
                if (detail.stops.isNotEmpty() && currentOrNextStopIndex != null) {
                    StopProgressFormatter.remainingStopsCount(detail.stops.size, currentOrNextStopIndex)
                } else {
                    null
                }
            }

            val vehicleFreshness = remember(vehicle.source, vehicle.timestampEpochMs) {
                if (vehicle.source == VehiclePositionSource.LIVE_GPS) {
                    GpsFreshnessEvaluator.evaluate(vehicle.timestampEpochMs)
                } else {
                    null
                }
            }

            // Status badges + Vehicle number + Attributes row
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
                itemVerticalAlignment = Alignment.CenterVertically,
            ) {
                VehicleSourceBadge(
                    source = vehicle.source,
                    timestampEpochMs = vehicle.timestampEpochMs,
                )
                DelayBadge(
                    delaySeconds = vehicle.delaySeconds,
                    isRealtime = vehicle.source == VehiclePositionSource.LIVE_GPS,
                )
                if (remainingStops != null) {
                    RemainingStopsPill(
                        remainingStops = remainingStops,
                        isLive = vehicle.source == VehiclePositionSource.LIVE_GPS,
                    )
                }
                if (vehicle.occupancyStatus != OccupancyStatus.UNKNOWN) {
                    MapOccupancyStatusBadge(status = vehicle.occupancyStatus)
                }
                val verifiedVehicleLabel = remember(
                    vehicle.source,
                    vehicle.vehicleLabel,
                    vehicle.vehicleId,
                    vehicle.tripId,
                ) {
                    verifiedVehicleDisplayLabel(vehicle)
                }
                val fleetInfo = remember(vehicle) { BrnoFleetClassifier.classify(vehicle) }
                if (verifiedVehicleLabel != null) {
                    Text(
                        text = if (fleetInfo != null) {
                            "${fleetInfo.modelName} · #$verifiedVehicleLabel"
                        } else {
                            stringResource(R.string.map_vehicle_number, verifiedVehicleLabel)
                        },
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                VehicleAttributeRow(
                    wheelchairAccessible = vehicle.isLowFloor == true,
                    hasAirConditioning = detail.hasAirConditioning || fleetInfo?.hasAirConditioning == true,
                    bikesAllowed = detail.bikesAllowed,
                )
            }

            if (vehicleFreshness?.status == GpsFreshnessStatus.VERY_STALE) {
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(10.dp),
                    color = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.7f),
                ) {
                    Text(
                        text = stringResource(dev.spojka.transit.core.ui.R.string.vehicle_source_ghost_warning),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onErrorContainer,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                    )
                }
            }

            if (detail.alerts.isNotEmpty()) {
                ServiceAlertBanner(
                    alerts = detail.alerts,
                    maxExpandedHeight = if (isExpanded) 260.dp else 160.dp,
                )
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
                    val listState = rememberLazyListState()
                    val nextStopIndex = remember(detail.stops) {
                        detail.stops.indexOfFirst { it.isNextStop }.coerceAtLeast(0)
                    }
                    var didInitialScroll by remember(vehicle.vehicleId) { mutableStateOf(false) }

                    LaunchedEffect(vehicle.vehicleId, detail.stops.size, nextStopIndex) {
                        if (detail.stops.isNotEmpty()) {
                            // Keep 1 just-passed stop visible above the current/next stop for orientation
                            val targetIndex = (nextStopIndex - 1).coerceAtLeast(0)
                            if (!didInitialScroll) {
                                listState.scrollToItem(targetIndex)
                                didInitialScroll = true
                            } else {
                                listState.animateScrollToItem(targetIndex)
                            }
                        }
                    }

                    LazyColumn(
                        state = listState,
                        modifier = if (isExpanded) {
                            Modifier.fillMaxWidth().weight(1f)
                        } else {
                            Modifier.fillMaxWidth().heightIn(max = 220.dp)
                        },
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        itemsIndexed(
                            items = detail.stops,
                            key = { _, it -> "${it.stopSequence}_${it.stopId}" },
                        ) { index, stopEta ->
                            VehicleTimelineRow(
                                stopEta = stopEta,
                                stopNumber = StopProgressFormatter.stopNumber(index),
                                lineColor = modeStyle.badgeColor,
                                delaySeconds = if (vehicle.source == VehiclePositionSource.LIVE_GPS) {
                                    vehicle.delaySeconds
                                } else {
                                    null
                                },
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
    stopNumber: Int,
    lineColor: Color,
    delaySeconds: Int?,
) {
    val rowAlpha = if (stopEta.isPassed) 0.48f else 1.0f
    val rowBg = if (stopEta.isNextStop) {
        MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.50f)
    } else {
        MaterialTheme.colorScheme.surface
    }
    val rowModifier = if (stopEta.isNextStop) {
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .background(rowBg)
            .padding(horizontal = 8.dp, vertical = 7.dp)
    } else {
        Modifier
            .fillMaxWidth()
            .alpha(rowAlpha)
            .padding(horizontal = 8.dp, vertical = 5.dp)
    }

    Row(
        modifier = rowModifier,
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

        StopIndexBadge(
            stopNumber = stopNumber,
            accentColor = lineColor,
            isHighlighted = stopEta.isNextStop,
            isPassed = stopEta.isPassed,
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

        val scheduledText = GtfsTime.formatToDisplayTime(stopEta.scheduledDepartureSec)
        val delayMin = delaySeconds?.let { (it / 60.0).roundToInt() } ?: 0
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Text(
                text = scheduledText,
                style = MaterialTheme.typography.labelLarge.copy(fontFeatureSettings = "tnum"),
                fontWeight = if (stopEta.isNextStop) FontWeight.Bold else FontWeight.SemiBold,
                color = if (stopEta.isNextStop) {
                    MaterialTheme.colorScheme.onPrimaryContainer
                } else {
                    MaterialTheme.colorScheme.onSurface
                },
            )
            if (delayMin != 0) {
                val delayLabel = if (delayMin > 0) {
                    stringResource(dev.spojka.transit.core.ui.R.string.delay_late_min, delayMin)
                } else {
                    stringResource(dev.spojka.transit.core.ui.R.string.delay_early_min, abs(delayMin))
                }
                val delayColor = if (delayMin > 0) {
                    ContrastUtils.errorForeground(rowBg)
                } else {
                    MaterialTheme.colorScheme.primary
                }
                Text(
                    text = delayLabel,
                    style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum"),
                    fontWeight = FontWeight.Bold,
                    color = delayColor,
                )
            }
        }
    }
}

/**
 * Material 3 bottom sheet displaying details for a clicked live GBFS bikeshare station:
 * station name, provider badge, available bikes & docks counts, and 1-tap `geo:` navigation.
 */
@Composable
fun BikeshareStationBottomSheet(
    station: BikeshareStation,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val isDark = ContrastUtils.isDarkSurface(MaterialTheme.colorScheme.surface)
    val tealAccent = if (isDark) Color(0xFF80CBC4) else Color(0xFF00695C)
    val tealContainer = if (isDark) Color(0xFF003830) else Color(0xFFE0F2F1)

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
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Box(
                modifier = Modifier
                    .align(Alignment.CenterHorizontally)
                    .width(36.dp)
                    .height(4.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.outlineVariant)
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Surface(
                    shape = CircleShape,
                    color = tealContainer,
                    border = BorderStroke(1.dp, tealAccent.copy(alpha = 0.4f)),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.PedalBike,
                        contentDescription = null,
                        tint = tealAccent,
                        modifier = Modifier
                            .padding(10.dp)
                            .size(22.dp),
                    )
                }

                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Text(
                        text = station.name,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.semantics { heading() },
                    )
                    Surface(
                        shape = RoundedCornerShape(999.dp),
                        color = tealContainer,
                        border = BorderStroke(1.dp, tealAccent.copy(alpha = 0.35f)),
                    ) {
                        Text(
                            text = if (station.isFreeFloating) {
                                "${station.providerName} • ${stringResource(R.string.map_bikeshare_free_floating)}"
                            } else {
                                station.providerName
                            },
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = tealAccent,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                        )
                    }
                }

                IconButton(onClick = onDismiss) {
                    Icon(
                        imageVector = Icons.Rounded.Close,
                        contentDescription = stringResource(R.string.map_close),
                    )
                }
            }

            // Availability counts
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Surface(
                    modifier = Modifier
                        .weight(1f)
                        .semantics(mergeDescendants = true) {},
                    shape = RoundedCornerShape(14.dp),
                    color = tealContainer,
                    border = BorderStroke(1.dp, tealAccent.copy(alpha = 0.35f)),
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.PedalBike,
                            contentDescription = null,
                            tint = tealAccent,
                            modifier = Modifier.size(20.dp),
                        )
                        Column {
                            Text(
                                text = station.bikesAvailable.toString(),
                                style = MaterialTheme.typography.titleLarge,
                                fontWeight = FontWeight.Bold,
                                color = tealAccent,
                            )
                            Text(
                                text = stringResource(R.string.map_bikeshare_bikes_available),
                                style = MaterialTheme.typography.labelMedium,
                                color = tealAccent,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }

                if (station.docksAvailable != null) {
                    Surface(
                        modifier = Modifier
                            .weight(1f)
                            .semantics(mergeDescendants = true) {},
                        shape = RoundedCornerShape(14.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.LocalParking,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(20.dp),
                            )
                            Column {
                                Text(
                                    text = station.docksAvailable.toString(),
                                    style = MaterialTheme.typography.titleLarge,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onSurface,
                                )
                                Text(
                                    text = stringResource(R.string.map_bikeshare_docks_available),
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                    }
                }
            }

            // Action row: 1-tap geo: Navigation + Close
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Button(
                    onClick = {
                        val encodedLabel = Uri.encode(station.name)
                        val geoUri = Uri.parse("geo:${station.lat},${station.lon}?q=${station.lat},${station.lon}($encodedLabel)")
                        val intent = Intent(Intent.ACTION_VIEW, geoUri).apply {
                            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                        }
                        runCatching { context.startActivity(intent) }
                    },
                    modifier = Modifier.weight(1f),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Directions,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(
                        text = stringResource(R.string.map_bikeshare_navigate),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }

                OutlinedButton(
                    onClick = onDismiss,
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp),
                ) {
                    Text(
                        text = stringResource(R.string.map_close),
                        maxLines = 1,
                    )
                }
            }
        }
    }
}

/**
 * WCAG 2.1 AA high-contrast pill showing live vehicle passenger occupancy.
 * Renders nothing for [OccupancyStatus.UNKNOWN].
 */
@Composable
fun MapOccupancyStatusBadge(
    status: OccupancyStatus,
    modifier: Modifier = Modifier,
) {
    val level = status.toBadgeLevel()
    if (level == OccupancyBadgeLevel.NONE) return

    val isDark = ContrastUtils.isDarkSurface(MaterialTheme.colorScheme.surface)
    val (bg, fg, labelRes) = when (level) {
        OccupancyBadgeLevel.MANY_SEATS -> Triple(
            if (isDark) Color(0xFF1B3A22) else Color(0xFFE6F4EA),
            if (isDark) Color(0xFFA5D6A7) else Color(0xFF1B5E20),
            R.string.map_occupancy_many_seats,
        )
        OccupancyBadgeLevel.FEW_SEATS -> Triple(
            if (isDark) Color(0xFF451A03) else Color(0xFFFEF3C7),
            if (isDark) Color(0xFFFDE68A) else Color(0xFF92400E),
            R.string.map_occupancy_few_seats,
        )
        OccupancyBadgeLevel.STANDING -> Triple(
            if (isDark) Color(0xFF431407) else Color(0xFFFFEDD5),
            if (isDark) Color(0xFFFDBA74) else Color(0xFF9A3412),
            R.string.map_occupancy_standing,
        )
        OccupancyBadgeLevel.FULL -> Triple(
            if (isDark) Color(0xFF450A0A) else Color(0xFFFEE2E2),
            if (isDark) Color(0xFFFCA5A5) else Color(0xFF991B1B),
            R.string.map_occupancy_full,
        )
        OccupancyBadgeLevel.NONE -> return
    }

    Surface(
        modifier = modifier.semantics(mergeDescendants = true) {},
        shape = RoundedCornerShape(6.dp),
        color = bg,
        contentColor = fg,
        border = BorderStroke(1.dp, fg.copy(alpha = 0.4f)),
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
 * High-contrast accessible warning card alerting riders about out-of-service station elevators.
 */
@Composable
fun MapElevatorOutageCard(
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
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(
            containerColor = containerColor,
            contentColor = contentColor,
        ),
        border = BorderStroke(1.dp, contentColor.copy(alpha = 0.45f)),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Icon(
                    imageVector = Icons.Rounded.Elevator,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp),
                )
                Icon(
                    imageVector = Icons.Rounded.WarningAmber,
                    contentDescription = null,
                    modifier = Modifier.size(16.dp),
                )
                Text(
                    text = if (outages.size == 1) {
                        stringResource(R.string.map_elevator_outage_title_one)
                    } else {
                        stringResource(R.string.map_elevator_outage_title_many, outages.size)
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
                    style = MaterialTheme.typography.bodySmall,
                    fontWeight = FontWeight.Medium,
                )
                outage.validToIso?.takeIf { it.isNotBlank() }?.let { validTo ->
                    Text(
                        text = stringResource(R.string.map_elevator_outage_valid_until, validTo),
                        style = MaterialTheme.typography.labelSmall,
                    )
                }
            }
        }
    }
}

private val SYNTHETIC_FEED_PREFIX_REGEX = Regex("^f\\d+_.*")
private val UUID_VEHICLE_ID_REGEX = Regex(
    "^[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}$"
)

/**
 * Returns a verified, human-readable vehicle label/number only when the vehicle comes from a live
 * realtime feed ([VehiclePositionSource.LIVE_GPS]) and carries a genuine fleet identifier rather
 * than a synthetic, timetable-interpolated, or internal feed/trip ID (e.g. `est_*`, `f0_*`,
 * `MHD_TN_*`, UUIDs, or values equal to `tripId`).
 *
 * Returns `null` when no verified identifier is available so the UI omits the "Vozidlo #..." text.
 */
internal fun verifiedVehicleDisplayLabel(vehicle: VehiclePosition): String? {
    if (vehicle.source != VehiclePositionSource.LIVE_GPS) return null

    val candidate = vehicle.vehicleLabel?.trim()?.takeIf { it.isNotEmpty() }
        ?: vehicle.vehicleId.trim().takeIf { it.isNotEmpty() }
        ?: return null

    if (isSyntheticVehicleIdentifier(candidate, vehicle.tripId)) return null
    return candidate.take(16)
}

private fun isSyntheticVehicleIdentifier(value: String, tripId: String?): Boolean {
    val trimmed = value.trim()
    if (trimmed.isEmpty()) return true
    if (tripId != null && trimmed.equals(tripId.trim(), ignoreCase = true)) return true

    val lower = trimmed.lowercase()
    if (lower.startsWith("est_") ||
        lower.startsWith("sched_") ||
        lower.startsWith("trip_") ||
        lower.startsWith("entity_") ||
        SYNTHETIC_FEED_PREFIX_REGEX.matches(lower)
    ) {
        return true
    }

    if ('_' in trimmed) return true
    if (UUID_VEHICLE_ID_REGEX.matches(trimmed)) return true
    if (trimmed.length > 20) return true

    return false
}
