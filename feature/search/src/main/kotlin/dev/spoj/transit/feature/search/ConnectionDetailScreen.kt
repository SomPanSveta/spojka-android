package dev.spoj.transit.feature.search

import android.content.Context
import android.content.Intent
import android.provider.CalendarContract
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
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
import androidx.compose.material.icons.automirrored.rounded.DirectionsWalk
import androidx.compose.material.icons.rounded.CalendarMonth
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Map
import androidx.compose.material.icons.rounded.Navigation
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.StopCircle
import androidx.compose.material.icons.rounded.TransferWithinAStation
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.spoj.transit.core.model.GtfsTime
import dev.spoj.transit.core.routing.GeoPoint
import dev.spoj.transit.core.routing.Itinerary
import dev.spoj.transit.core.routing.ItineraryLeg
import dev.spoj.transit.core.routing.ItineraryTextFormatter
import dev.spoj.transit.core.routing.RealtimeTripStatus
import dev.spoj.transit.core.routing.SummaryLocale
import dev.spoj.transit.core.routing.TransferRisk
import dev.spoj.transit.core.ui.components.DelayBadge
import dev.spoj.transit.core.ui.components.LineBadge
import dev.spoj.transit.core.ui.components.VehicleAttributeRow
import java.time.LocalDate
import java.util.Locale

@Composable
fun ConnectionDetailScreen(
    regionId: String,
    serviceDate: LocalDate,
    itinerary: Itinerary,
    onBack: () -> Unit,
    onShowOnFullMap: (Itinerary) -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val companionState by TripCompanionStateHolder.activeTrip.collectAsStateWithLifecycle()
    val isTrackingThis = companionState != null && companionState?.itinerary == itinerary
    val expandedIntermediates = remember { mutableStateMapOf<Int, Boolean>() }
    val summaryLocale = if (Locale.getDefault().language.startsWith("cs", ignoreCase = true)) {
        SummaryLocale.CS
    } else {
        SummaryLocale.SK
    }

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
                Text(
                    text = stringResource(R.string.detail_title),
                    style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier.weight(1f),
                )
                IconButton(onClick = { shareItinerary(context, itinerary, summaryLocale) }) {
                    Icon(Icons.Rounded.Share, contentDescription = stringResource(R.string.detail_share))
                }
                IconButton(onClick = { addItineraryToCalendar(context, itinerary, serviceDate, summaryLocale) }) {
                    Icon(Icons.Rounded.CalendarMonth, contentDescription = stringResource(R.string.detail_add_calendar))
                }
            }
        }

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            // Top Mini-Map Preview Card
            item(key = "mini_map_preview") {
                MiniMapPreviewCard(
                    points = itinerary.polylineCoordinates,
                    onShowOnFullMap = { onShowOnFullMap(itinerary) },
                )
            }

            // "Idem týmto spojom" Trip Companion CTA
            item(key = "trip_companion_cta") {
                if (isTrackingThis) {
                    Card(
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer),
                        shape = RoundedCornerShape(14.dp),
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Text(
                                text = stringResource(R.string.detail_companion_active),
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                            )
                            companionState?.let { snap ->
                                Text(
                                    text = stringResource(
                                        R.string.companion_notif_body,
                                        snap.remainingStopsCount,
                                        snap.targetStopName,
                                        snap.minutesToTarget,
                                    ),
                                    style = MaterialTheme.typography.bodyMedium,
                                )
                            }
                            Button(
                                onClick = { TripCompanionService.stop(context) },
                                colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Icon(Icons.Rounded.StopCircle, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(8.dp))
                                Text(stringResource(R.string.detail_companion_stop))
                            }
                        }
                    }
                } else {
                    Button(
                        onClick = { TripCompanionService.start(context, itinerary) },
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Icon(Icons.Rounded.Navigation, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text(stringResource(R.string.detail_companion_start))
                    }
                }
            }

            // Step-by-step legs
            itemsIndexed(itinerary.legs, key = { idx, _ -> "leg_$idx" }) { idx, leg ->
                when (leg) {
                    is ItineraryLeg.WalkLeg -> WalkLegCard(leg)
                    is ItineraryLeg.TransferLeg -> TransferLegCard(leg)
                    is ItineraryLeg.TransitLeg -> TransitLegCard(
                        leg = leg,
                        expanded = expandedIntermediates[idx] == true,
                        onToggleExpanded = {
                            expandedIntermediates[idx] = !(expandedIntermediates[idx] == true)
                        },
                    )
                }
            }

            // Bottom Share + Add to Calendar row
            item(key = "share_calendar_row") {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    OutlinedButton(
                        onClick = { shareItinerary(context, itinerary, summaryLocale) },
                        modifier = Modifier.weight(1f),
                    ) {
                        Icon(Icons.Rounded.Share, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(stringResource(R.string.detail_share))
                    }
                    FilledTonalButton(
                        onClick = { addItineraryToCalendar(context, itinerary, serviceDate, summaryLocale) },
                        modifier = Modifier.weight(1f),
                    ) {
                        Icon(Icons.Rounded.CalendarMonth, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(stringResource(R.string.detail_add_calendar))
                    }
                }
            }
        }
    }
}

@Composable
private fun MiniMapPreviewCard(
    points: List<GeoPoint>,
    onShowOnFullMap: () -> Unit,
) {
    val lineColor = MaterialTheme.colorScheme.primary
    val nodeColor = MaterialTheme.colorScheme.secondary

    Card(
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f)),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text(
                text = stringResource(R.string.detail_mini_map_title),
                style = MaterialTheme.typography.titleSmall,
            )

            Canvas(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(110.dp),
            ) {
                val valid = points.filter { it.lat > 1.0 && it.lon > 1.0 }
                if (valid.size >= 2) {
                    val minLat = valid.minOf { it.lat }
                    val maxLat = valid.maxOf { it.lat }
                    val minLon = valid.minOf { it.lon }
                    val maxLon = valid.maxOf { it.lon }
                    val latSpan = (maxLat - minLat).coerceAtLeast(1e-4)
                    val lonSpan = (maxLon - minLon).coerceAtLeast(1e-4)
                    val pad = 16.dp.toPx()
                    val w = size.width - pad * 2
                    val h = size.height - pad * 2

                    val offsets = valid.map { pt ->
                        val x = pad + ((pt.lon - minLon) / lonSpan).toFloat() * w
                        val y = pad + (1f - ((pt.lat - minLat) / latSpan).toFloat()) * h
                        Offset(x, y)
                    }
                    val path = Path().apply {
                        moveTo(offsets.first().x, offsets.first().y)
                        offsets.drop(1).forEach { lineTo(it.x, it.y) }
                    }
                    drawPath(path, color = lineColor, style = Stroke(width = 6f, cap = StrokeCap.Round))
                    drawCircle(color = nodeColor, radius = 10f, center = offsets.first())
                    drawCircle(color = lineColor, radius = 10f, center = offsets.last())
                }
            }

            OutlinedButton(onClick = onShowOnFullMap, modifier = Modifier.fillMaxWidth()) {
                Icon(Icons.Rounded.Map, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text(stringResource(R.string.detail_show_full_map))
            }
        }
    }
}

@Composable
private fun WalkLegCard(leg: ItineraryLeg.WalkLeg) {
    val mins = ((leg.durationSec + 30) / 60).coerceAtLeast(1)
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Icon(Icons.AutoMirrored.Rounded.DirectionsWalk, contentDescription = null)
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = stringResource(R.string.detail_walk_step, leg.distanceMeters, mins),
                    style = MaterialTheme.typography.titleSmall,
                )
                Text(
                    text = "${leg.fromName} → ${leg.toName}",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Text(
                text = "${GtfsTime.formatToDisplayTime(leg.startTimeSec)}–${GtfsTime.formatToDisplayTime(leg.endTimeSec)}",
                style = MaterialTheme.typography.labelMedium,
            )
        }
    }
}

@Composable
private fun TransferLegCard(leg: ItineraryLeg.TransferLeg) {
    val waitMin = ((leg.waitDurationSec + 30) / 60).coerceAtLeast(0)
    val riskColor = when (leg.transferRisk) {
        TransferRisk.MISSED -> Color(0xFFD32F2F)
        TransferRisk.TIGHT -> Color(0xFFEF6C00)
        TransferRisk.SAFE -> MaterialTheme.colorScheme.onSurfaceVariant
    }
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Icon(Icons.Rounded.TransferWithinAStation, contentDescription = null, tint = riskColor)
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = stringResource(R.string.detail_transfer_step, waitMin),
                    style = MaterialTheme.typography.titleSmall,
                    color = riskColor,
                )
                if (leg.transferRisk != TransferRisk.SAFE) {
                    Text(
                        text = stringResource(
                            if (leg.transferRisk == TransferRisk.MISSED) R.string.results_risk_missed else R.string.results_risk_tight
                        ),
                        style = MaterialTheme.typography.labelMedium,
                        color = riskColor,
                        fontWeight = FontWeight.Bold,
                    )
                }
            }
        }
    }
}

@Composable
private fun TransitLegCard(
    leg: ItineraryLeg.TransitLeg,
    expanded: Boolean,
    onToggleExpanded: () -> Unit,
) {
    Card(
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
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

            if (leg.realtimeStatus == RealtimeTripStatus.CANCELED) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Icon(Icons.Rounded.WarningAmber, contentDescription = null, tint = Color(0xFFD32F2F), modifier = Modifier.size(16.dp))
                    Text(
                        text = stringResource(R.string.results_canceled),
                        color = Color(0xFFD32F2F),
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Bold,
                    )
                }
            }

            // Boarding stop
            StopEndpointRow(
                timeText = GtfsTime.formatToDisplayTime(leg.startTimeSec),
                stopName = leg.fromStopName,
                platformCode = leg.fromPlatformCode,
            )

            // Expandable intermediate stops
            if (leg.intermediateStops.isNotEmpty()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable(onClick = onToggleExpanded)
                        .padding(vertical = 4.dp),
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
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    }
                }
            }

            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))

            // Alighting stop
            StopEndpointRow(
                timeText = GtfsTime.formatToDisplayTime(leg.endTimeSec),
                stopName = leg.toStopName,
                platformCode = leg.toPlatformCode,
            )
        }
    }
}

@Composable
private fun StopEndpointRow(
    timeText: String,
    stopName: String,
    platformCode: String?,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Text(
            text = timeText,
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.Bold,
        )
        Text(
            text = stopName,
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.weight(1f),
        )
        if (!platformCode.isNullOrBlank()) {
            Text(
                text = stringResource(R.string.detail_platform_short, platformCode),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

private fun shareItinerary(context: Context, itinerary: Itinerary, locale: SummaryLocale) {
    val text = ItineraryTextFormatter.formatSummary(itinerary, locale)
    val intent = Intent(Intent.ACTION_SEND).apply {
        type = "text/plain"
        putExtra(Intent.EXTRA_TEXT, text)
    }
    context.startActivity(Intent.createChooser(intent, null))
}

private fun addItineraryToCalendar(
    context: Context,
    itinerary: Itinerary,
    serviceDate: LocalDate,
    locale: SummaryLocale,
) {
    val spec = ItineraryTextFormatter.toCalendarEventSpec(itinerary, serviceDate, locale)
    val intent = Intent(Intent.ACTION_INSERT).apply {
        data = CalendarContract.Events.CONTENT_URI
        putExtra(CalendarContract.Events.TITLE, spec.title)
        putExtra(CalendarContract.Events.DESCRIPTION, spec.description)
        spec.location?.let { putExtra(CalendarContract.Events.EVENT_LOCATION, it) }
        putExtra(CalendarContract.EXTRA_EVENT_BEGIN_TIME, spec.startEpochMillis)
        putExtra(CalendarContract.EXTRA_EVENT_END_TIME, spec.endEpochMillis)
        putExtra(CalendarContract.Events.EVENT_TIMEZONE, spec.timezone)
    }
    runCatching { context.startActivity(intent) }
}
