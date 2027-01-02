package dev.spojka.transit.feature.departures

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Map
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.spojka.transit.core.model.Departure
import dev.spojka.transit.core.model.OccupancyStatus
import dev.spojka.transit.core.model.VehiclePositionSource
import dev.spojka.transit.core.ui.components.DelayBadge
import dev.spojka.transit.core.ui.components.LineBadge
import dev.spojka.transit.core.ui.components.PulsingLiveDot
import dev.spojka.transit.core.ui.components.RemainingStopsPill
import dev.spojka.transit.core.ui.components.SkeletonList
import dev.spojka.transit.core.ui.components.StopIndexBadge
import dev.spojka.transit.core.ui.components.StopProgressFormatter
import dev.spojka.transit.core.ui.components.VehicleSourceBadge
import dev.spojka.transit.core.ui.theme.TransportModeStyles

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun TripTimelineBottomSheet(
    regionId: String,
    departure: Departure,
    viewModel: TripTimelineViewModel,
    onDismiss: () -> Unit,
    onTrackVehicleOnMap: (regionId: String, tripId: String, vehicleId: String?) -> Unit,
) {
    LaunchedEffect(regionId, departure.tripId) {
        viewModel.loadTrip(regionId, departure)
    }

    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val modeStyle = TransportModeStyles.resolve(
        routeType = departure.routeType,
        routeShortName = departure.routeShortName,
        routeColorHex = departure.routeColor,
        routeTextColorHex = departure.routeTextColor,
    )

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                LineBadge(
                    routeShortName = departure.routeShortName,
                    routeType = departure.routeType,
                    routeColorHex = departure.routeColor,
                    routeTextColorHex = departure.routeTextColor,
                    showModeIcon = true,
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = departure.headsign,
                        style = MaterialTheme.typography.titleMedium,
                    )
                    Text(
                        text = stringResource(R.string.trip_timeline_title),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                VehicleSourceBadge(source = state.vehicleSource)
            }

            val currentOrNextIndex = remember(state.rows) {
                state.rows.indexOfFirst { it.status == TripStopStatus.CURRENT }.takeIf { it >= 0 }
                    ?: state.rows.indexOfFirst { it.status != TripStopStatus.PASSED }.takeIf { it >= 0 }
            }
            val remainingStops = remember(state.rows.size, currentOrNextIndex) {
                if (state.rows.isNotEmpty() && currentOrNextIndex != null) {
                    StopProgressFormatter.remainingStopsCount(state.rows.size, currentOrNextIndex)
                } else {
                    null
                }
            }
            if (remainingStops != null || state.occupancyStatus != OccupancyStatus.UNKNOWN) {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                    itemVerticalAlignment = Alignment.CenterVertically,
                ) {
                    if (remainingStops != null) {
                        RemainingStopsPill(
                            remainingStops = remainingStops,
                            isLive = state.vehicleSource == VehiclePositionSource.LIVE_GPS,
                        )
                    }
                    if (state.occupancyStatus != OccupancyStatus.UNKNOWN) {
                        DepartureOccupancyBadge(status = state.occupancyStatus)
                    }
                }
            }

            Button(
                onClick = {
                    onDismiss()
                    onTrackVehicleOnMap(regionId, departure.tripId, state.matchedVehicle?.vehicleId)
                },
                modifier = Modifier.fillMaxWidth(),
            ) {
                Icon(Icons.Rounded.Map, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text(stringResource(R.string.trip_track_on_map))
            }

            HorizontalDivider()

            if (state.isLoading) {
                SkeletonList(itemCount = 5, modifier = Modifier.padding(bottom = 24.dp))
            } else {
                val listState = rememberLazyListState()
                val targetScrollIndex = DeparturesLogic.initialTimelineScrollIndex(state.rows)
                LaunchedEffect(departure.tripId, state.rows.size, targetScrollIndex) {
                    if (state.rows.isNotEmpty()) {
                        listState.scrollToItem(targetScrollIndex)
                    }
                }

                LazyColumn(
                    state = listState,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(360.dp),
                    contentPadding = PaddingValues(vertical = 8.dp),
                ) {
                    itemsIndexed(state.rows, key = { _, r -> "${r.stop.stopSequence}_${r.stop.stopId}" }) { idx, row ->
                        val isLast = idx == state.rows.lastIndex
                        val isPassed = row.status == TripStopStatus.PASSED
                        val isCurrent = row.status == TripStopStatus.CURRENT
                        val isLiveVehicle = state.vehicleSource == VehiclePositionSource.LIVE_GPS

                        Surface(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = if (isCurrent) 3.dp else 0.dp),
                            shape = RoundedCornerShape(12.dp),
                            color = if (isCurrent) {
                                MaterialTheme.colorScheme.surfaceContainerHigh
                            } else {
                                androidx.compose.ui.graphics.Color.Transparent
                            },
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .alpha(if (isPassed) 0.45f else 1f)
                                    .padding(horizontal = if (isCurrent) 8.dp else 4.dp, vertical = if (isCurrent) 8.dp else 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                // Vertical rail indicator
                                Column(
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    modifier = Modifier.width(28.dp),
                                ) {
                                    if (isCurrent && isLiveVehicle) {
                                        PulsingLiveDot(
                                            color = modeStyle.badgeColor,
                                            size = 16.dp,
                                        )
                                    } else {
                                        Box(
                                            modifier = Modifier
                                                .size(if (isCurrent) 14.dp else 10.dp)
                                                .clip(CircleShape)
                                                .background(
                                                    when {
                                                        isCurrent -> modeStyle.badgeColor
                                                        isPassed -> MaterialTheme.colorScheme.outline
                                                        else -> modeStyle.badgeColor.copy(alpha = 0.7f)
                                                    }
                                                )
                                        )
                                    }
                                    if (!isLast) {
                                        Box(
                                            modifier = Modifier
                                                .width(3.dp)
                                                .height(26.dp)
                                                .background(
                                                    if (isPassed) {
                                                        MaterialTheme.colorScheme.outline.copy(alpha = 0.4f)
                                                    } else {
                                                        modeStyle.badgeColor.copy(alpha = 0.55f)
                                                    }
                                                )
                                        )
                                    }
                                }

                                Spacer(Modifier.width(6.dp))

                                StopIndexBadge(
                                    stopNumber = StopProgressFormatter.stopNumber(idx),
                                    accentColor = modeStyle.badgeColor,
                                    isHighlighted = isCurrent,
                                    isPassed = isPassed,
                                )

                                Spacer(Modifier.width(8.dp))

                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = row.stop.stopName,
                                        style = if (isCurrent) {
                                            MaterialTheme.typography.titleMedium
                                        } else {
                                            MaterialTheme.typography.bodyMedium
                                        },
                                        fontWeight = if (isCurrent) FontWeight.Bold else FontWeight.Normal,
                                    )
                                    if (isCurrent) {
                                        Text(
                                            text = stringResource(R.string.trip_status_current),
                                            style = MaterialTheme.typography.labelMedium,
                                            fontWeight = FontWeight.SemiBold,
                                            color = modeStyle.badgeColor,
                                        )
                                    } else if (!row.stop.platformCode.isNullOrBlank()) {
                                        Text(
                                            text = stringResource(R.string.dep_platform_label, row.stop.platformCode.orEmpty()),
                                            style = MaterialTheme.typography.labelMedium,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    }
                                }

                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                ) {
                                    if (!isPassed && row.isRealtime && row.delaySeconds != null) {
                                        DelayBadge(delaySeconds = row.delaySeconds, isRealtime = true)
                                    }
                                    Text(
                                        text = row.formattedTime,
                                        style = MaterialTheme.typography.titleSmall.copy(fontFeatureSettings = "tnum"),
                                        fontWeight = if (isCurrent) FontWeight.Bold else FontWeight.Medium,
                                    )
                                }
                            }
                        }
                    }
                }
            }
            Spacer(Modifier.height(16.dp))
        }
    }
}
