package dev.spojka.transit.feature.search

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.spojka.transit.core.model.RouteType
import dev.spojka.transit.core.ui.components.LineBadge
import dev.spojka.transit.core.ui.components.PulsingLiveDot
import dev.spojka.transit.core.ui.theme.ContrastUtils
import kotlin.math.roundToInt

/**
 * Single imminent departure around the user's GPS position displayed in the 0-click Home Radar.
 */
@Immutable
data class NearbyRadarItem(
    val stopId: String,
    val stopName: String,
    val distanceMeters: Int,
    val routeShortName: String,
    val routeType: RouteType,
    val routeColor: String?,
    val headsign: String,
    val countdownMinutes: Int,
    val delayMinutes: Int,
    val isRealtime: Boolean,
)

/**
 * Pure builder that aggregates imminent departures across the closest GPS stops, deduplicates
 * duplicate `(line, headsign)` entries by soonest departure, and returns the top [maxItems].
 */
object NearbyRadarBuilder {

    fun build(
        nearbyStops: List<NearbyStopCardUiModel>,
        maxItems: Int = 6,
    ): List<NearbyRadarItem> {
        if (nearbyStops.isEmpty() || maxItems <= 0) return emptyList()

        val flattened = nearbyStops.flatMap { stopCard ->
            stopCard.nextDepartures.map { snippet ->
                NearbyRadarItem(
                    stopId = stopCard.stop.stopId,
                    stopName = stopCard.stop.stopName,
                    distanceMeters = stopCard.distanceMeters,
                    routeShortName = snippet.departure.routeShortName,
                    routeType = snippet.departure.routeType,
                    routeColor = snippet.departure.routeColor,
                    headsign = snippet.departure.headsign?.takeIf { it.isNotBlank() }
                        ?: stopCard.stop.stopName,
                    countdownMinutes = snippet.countdownMinutes.coerceAtLeast(0),
                    delayMinutes = snippet.delaySeconds?.let { (it / 60.0).roundToInt() } ?: 0,
                    isRealtime = snippet.isRealtime,
                )
            }
        }

        val sorted = flattened.sortedWith(
            compareBy<NearbyRadarItem> { it.countdownMinutes }
                .thenBy { it.distanceMeters }
                .thenBy { it.routeShortName }
        )

        val seenKeys = HashSet<String>(maxItems * 2)
        val result = ArrayList<NearbyRadarItem>(maxItems)
        for (item in sorted) {
            val key = "${item.routeShortName.lowercase()}|${item.headsign.lowercase()}"
            if (seenKeys.add(key)) {
                result.add(item)
                if (result.size >= maxItems) break
            }
        }
        return result
    }
}

/**
 * Compact 0-click horizontal "Radar najbližších liniek" (Transit-style) displayed directly on
 * the Home screen when GPS nearby departures are available.
 */
@Composable
fun NearbyDeparturesRadarStrip(
    items: List<NearbyRadarItem>,
    onOpenStop: (stopId: String) -> Unit,
    showHeader: Boolean = true,
    modifier: Modifier = Modifier,
) {
    if (items.isEmpty()) return

    val cardBg = spojCardSurfaceColor()
    val liveGreen = ContrastUtils.liveGreenForeground(cardBg)
    val delayRed = ContrastUtils.errorForeground(cardBg)

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        if (showHeader) {
            Text(
                text = stringResource(R.string.home_radar_title),
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.semantics { heading() },
            )
        }

        if (items.size == 1) {
            val item = items.first()
            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(role = Role.Button) { onOpenStop(item.stopId) },
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(containerColor = cardBg),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    LineBadge(
                        routeShortName = item.routeShortName,
                        routeType = item.routeType,
                        routeColorHex = item.routeColor,
                    )
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(2.dp),
                    ) {
                        Text(
                            text = item.headsign,
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        val metaSuffix = if (item.delayMinutes > 0) " • +${item.delayMinutes} min" else ""
                        Text(
                            text = "${item.stopName} · ${item.distanceMeters} m$metaSuffix",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp),
                    ) {
                        if (item.isRealtime) {
                            PulsingLiveDot(
                                color = if (item.delayMinutes >= 3) delayRed else liveGreen,
                                size = 7.dp,
                            )
                        }
                        val countdownText = if (item.countdownMinutes <= 0) {
                            stringResource(R.string.home_radar_now)
                        } else {
                            stringResource(R.string.home_radar_in_min, item.countdownMinutes)
                        }
                        Text(
                            text = countdownText,
                            style = MaterialTheme.typography.labelLarge.copy(fontFeatureSettings = "tnum"),
                            fontWeight = FontWeight.Bold,
                            color = when {
                                item.delayMinutes >= 3 -> delayRed
                                item.isRealtime -> liveGreen
                                else -> MaterialTheme.colorScheme.onSurface
                            },
                            maxLines = 1,
                            softWrap = false,
                        )
                    }
                }
            }
            return
        }

        LazyRow(
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            contentPadding = PaddingValues(end = 4.dp),
        ) {
            items(
                items = items,
                key = { "radar_${it.stopId}_${it.routeShortName}_${it.headsign}" },
            ) { item ->
                Card(
                    modifier = Modifier
                        .width(164.dp)
                        .clickable(role = Role.Button) { onOpenStop(item.stopId) },
                    shape = RoundedCornerShape(16.dp),
                    colors = CardDefaults.cardColors(containerColor = cardBg),
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            LineBadge(
                                routeShortName = item.routeShortName,
                                routeType = item.routeType,
                                routeColorHex = item.routeColor,
                            )
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp),
                            ) {
                                if (item.isRealtime) {
                                    PulsingLiveDot(
                                        color = if (item.delayMinutes >= 3) delayRed else liveGreen,
                                        size = 7.dp,
                                    )
                                }
                                val countdownText = if (item.countdownMinutes <= 0) {
                                    stringResource(R.string.home_radar_now)
                                } else {
                                    stringResource(R.string.home_radar_in_min, item.countdownMinutes)
                                }
                                Text(
                                    text = countdownText,
                                    style = MaterialTheme.typography.labelLarge.copy(
                                        fontFeatureSettings = "tnum",
                                    ),
                                    fontWeight = FontWeight.Bold,
                                    color = when {
                                        item.delayMinutes >= 3 -> delayRed
                                        item.isRealtime -> liveGreen
                                        else -> MaterialTheme.colorScheme.onSurface
                                    },
                                    maxLines = 1,
                                    softWrap = false,
                                )
                            }
                        }

                        Text(
                            text = item.headsign,
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )

                        val metaSuffix = if (item.delayMinutes > 0) {
                            " • +${item.delayMinutes} min"
                        } else {
                            ""
                        }
                        Text(
                            text = "${item.stopName} · ${item.distanceMeters} m$metaSuffix",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        }
    }
}
