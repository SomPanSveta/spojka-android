package dev.spoj.transit.feature.search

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
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Bookmark
import androidx.compose.material.icons.rounded.BookmarkBorder
import androidx.compose.material.icons.rounded.DirectionsTransit
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.spoj.transit.core.model.GtfsTime
import dev.spoj.transit.core.model.RouteType
import dev.spoj.transit.core.routing.Itinerary
import dev.spoj.transit.core.routing.TimelineSegmentType
import dev.spoj.transit.core.routing.TransferRisk
import dev.spoj.transit.core.ui.components.EmptyStateCard
import dev.spoj.transit.core.ui.components.LineBadge
import dev.spoj.transit.core.ui.components.ServiceAlertBanner
import dev.spoj.transit.core.ui.components.SkeletonList
import dev.spoj.transit.core.ui.theme.ContrastUtils
import dev.spoj.transit.core.ui.theme.TransportModeStyles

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

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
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
                itemsIndexed(state.itineraries, key = { idx, it -> "${idx}_${it.departureTimeSec}_${it.arrivalTimeSec}" }) { _, itinerary ->
                    ItineraryResultCard(
                        itinerary = itinerary,
                        onClick = { onSelectItinerary(itinerary) },
                    )
                }
            }

            if (state.query != null) {
                item(key = "results_earlier_later") {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        OutlinedButton(
                            onClick = onLoadEarlier,
                            modifier = Modifier.weight(1f),
                        ) {
                            Text(
                                text = stringResource(R.string.results_earlier),
                                maxLines = 1,
                                softWrap = false,
                            )
                        }
                        OutlinedButton(
                            onClick = onLoadLater,
                            modifier = Modifier.weight(1f),
                        ) {
                            Text(
                                text = stringResource(R.string.results_later),
                                maxLines = 1,
                                softWrap = false,
                            )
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
