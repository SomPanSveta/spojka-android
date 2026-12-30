package dev.spoj.transit.feature.search

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.CalendarContract
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.DirectionsWalk
import androidx.compose.material.icons.rounded.CalendarMonth
import androidx.compose.material.icons.rounded.Directions
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Navigation
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Sms
import androidx.compose.material.icons.rounded.StopCircle
import androidx.compose.material.icons.rounded.TransferWithinAStation
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.spoj.transit.core.model.GtfsTime
import dev.spoj.transit.core.model.SmsTicketOption
import dev.spoj.transit.core.routing.Itinerary
import dev.spoj.transit.core.routing.ItineraryLeg
import dev.spoj.transit.core.routing.ItineraryTextFormatter
import dev.spoj.transit.core.routing.RealtimeTripStatus
import dev.spoj.transit.core.routing.SummaryLocale
import dev.spoj.transit.core.routing.TransferRisk
import dev.spoj.transit.core.ui.components.DelayBadge
import dev.spoj.transit.core.ui.components.LineBadge
import dev.spoj.transit.core.ui.components.VehicleAttributeRow
import dev.spoj.transit.core.ui.theme.ContrastUtils
import java.time.LocalDate
import java.util.Locale
import kotlin.math.abs

@Composable
fun ConnectionDetailScreen(
    regionId: String,
    serviceDate: LocalDate,
    itinerary: Itinerary,
    onBack: () -> Unit,
    onShowOnFullMap: (Itinerary) -> Unit,
    smsTickets: List<SmsTicketOption> = emptyList(),
    liveVehicleStops: Map<String, LiveVehicleStopInfo> = emptyMap(),
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val companionState by TripCompanionStateHolder.activeTrip.collectAsStateWithLifecycle()
    val isTrackingThis = companionState != null && companionState?.itinerary == itinerary
    val expandedIntermediates = remember { mutableStateMapOf<Int, Boolean>() }
    var showSmsSheet by remember { mutableStateOf(false) }
    var scheduledReminderLeadMin by remember(itinerary, serviceDate) { mutableStateOf<Int?>(null) }
    var reminderFeedbackText by remember(itinerary, serviceDate) { mutableStateOf<String?>(null) }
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
                    modifier = Modifier
                        .weight(1f)
                        .semantics { heading() },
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
            // Top Interactive MapLibre Mini-Map
            item(key = "mini_map_preview") {
                ItineraryMiniMap(
                    itinerary = itinerary,
                    onShowItineraryOnMap = { onShowOnFullMap(itinerary) },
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

            // Departure Reminder ("Pripomenúť" 5 min / 10 min before departure)
            if (itinerary.transitLegs.isNotEmpty()) {
                item(key = "departure_reminder_row") {
                    DepartureReminderCard(
                        selectedLeadMinutes = scheduledReminderLeadMin,
                        feedbackText = reminderFeedbackText,
                        onSelectLeadMinutes = { leadMin ->
                            if (scheduledReminderLeadMin == leadMin) {
                                DepartureReminderScheduler.cancel(context, itinerary, serviceDate, leadMin)
                                scheduledReminderLeadMin = null
                                reminderFeedbackText = context.getString(R.string.detail_reminder_cancelled)
                            } else {
                                scheduledReminderLeadMin?.let { prev ->
                                    DepartureReminderScheduler.cancel(context, itinerary, serviceDate, prev)
                                }
                                when (DepartureReminderScheduler.schedule(context, itinerary, serviceDate, leadMin)) {
                                    is ReminderScheduleOutcome.Scheduled -> {
                                        scheduledReminderLeadMin = leadMin
                                        reminderFeedbackText = context.getString(
                                            R.string.detail_reminder_scheduled,
                                            leadMin,
                                        )
                                    }
                                    ReminderScheduleOutcome.DepartureTooSoon -> {
                                        scheduledReminderLeadMin = null
                                        reminderFeedbackText = context.getString(R.string.detail_reminder_too_soon)
                                    }
                                    ReminderScheduleOutcome.NoTransitLeg,
                                    is ReminderScheduleOutcome.Failed,
                                    -> {
                                        scheduledReminderLeadMin = null
                                        reminderFeedbackText = null
                                    }
                                }
                            }
                        },
                    )
                }
            }

            // Step-by-step legs
            itemsIndexed(itinerary.legs, key = { idx, _ -> "leg_$idx" }) { idx, leg ->
                when (leg) {
                    is ItineraryLeg.WalkLeg -> WalkLegCard(leg)
                    is ItineraryLeg.TransferLeg -> TransferLegCard(
                        leg = leg,
                        onNavigateToStop = { lat, lon, name ->
                            openExternalMapsForStop(context, lat, lon, name)
                        },
                    )
                    is ItineraryLeg.TransitLeg -> TransitLegCard(
                        leg = leg,
                        liveVehicleStop = liveVehicleStops[leg.tripId],
                        expanded = expandedIntermediates[idx] == true,
                        onToggleExpanded = {
                            expandedIntermediates[idx] = !(expandedIntermediates[idx] == true)
                        },
                        onNavigateToStop = { lat, lon, name ->
                            openExternalMapsForStop(context, lat, lon, name)
                        },
                    )
                }
            }

            // Bottom SMS ticket (when configured on region) + Share + Add to Calendar
            if (smsTickets.isNotEmpty()) {
                item(key = "sms_ticket_cta") {
                    FilledTonalButton(
                        onClick = { showSmsSheet = true },
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Icon(Icons.Rounded.Sms, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text(stringResource(R.string.detail_sms_ticket))
                    }
                }
            }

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

    if (showSmsSheet && smsTickets.isNotEmpty()) {
        SmsTicketSheet(
            smsTickets = smsTickets,
            onDismiss = { showSmsSheet = false },
        )
    }
}

@Composable
private fun DepartureReminderCard(
    selectedLeadMinutes: Int?,
    feedbackText: String?,
    onSelectLeadMinutes: (Int) -> Unit,
) {
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Icon(
                    imageVector = Icons.Rounded.NotificationsActive,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(18.dp),
                )
                Text(
                    text = stringResource(R.string.detail_reminder_title),
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.weight(1f),
                )
                listOf(5, 10).forEach { leadMin ->
                    FilterChip(
                        selected = selectedLeadMinutes == leadMin,
                        onClick = { onSelectLeadMinutes(leadMin) },
                        label = {
                            Text(
                                text = stringResource(R.string.detail_reminder_chip_min, leadMin),
                                maxLines = 1,
                            )
                        },
                    )
                }
            }
            if (!feedbackText.isNullOrBlank()) {
                Text(
                    text = feedbackText,
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                )
            }
        }
    }
}

@Composable
private fun WalkLegCard(leg: ItineraryLeg.WalkLeg) {
    val mins = ((leg.durationSec + 30) / 60).coerceAtLeast(1)
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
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
private fun TransferLegCard(
    leg: ItineraryLeg.TransferLeg,
    onNavigateToStop: (lat: Double, lon: Double, stopName: String) -> Unit,
) {
    val waitMin = ((leg.waitDurationSec + 30) / 60).coerceAtLeast(0)
    val surfaceColor = MaterialTheme.colorScheme.surface
    val riskColor = when (leg.transferRisk) {
        TransferRisk.MISSED -> ContrastUtils.errorForeground(surfaceColor)
        TransferRisk.TIGHT -> ContrastUtils.warningForeground(surfaceColor)
        TransferRisk.SAFE -> MaterialTheme.colorScheme.onSurfaceVariant
    }
    val navLat = if (leg.toLat > 1.0 && leg.toLon > 1.0) leg.toLat else leg.fromLat
    val navLon = if (leg.toLat > 1.0 && leg.toLon > 1.0) leg.toLon else leg.fromLon
    val navName = leg.toStopName.ifBlank { leg.fromStopName }
    val hasValidCoords = navLat > 1.0 && navLon > 1.0

    Surface(
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 12.dp, end = 4.dp, top = 8.dp, bottom = 8.dp),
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
                if (navName.isNotBlank()) {
                    Text(
                        text = navName,
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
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
            if (hasValidCoords) {
                IconButton(
                    onClick = { onNavigateToStop(navLat, navLon, navName) },
                    modifier = Modifier.size(48.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Directions,
                        contentDescription = stringResource(R.string.detail_navigate_stop_cd),
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(22.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun TransitLegCard(
    leg: ItineraryLeg.TransitLeg,
    liveVehicleStop: LiveVehicleStopInfo?,
    expanded: Boolean,
    onToggleExpanded: () -> Unit,
    onNavigateToStop: (lat: Double, lon: Double, stopName: String) -> Unit,
) {
    Card(
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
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

            // Live Vehicle Current Stop Banner
            if (liveVehicleStop != null) {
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

            // Boarding stop + 1-tap external maps navigation
            StopEndpointRow(
                timeText = GtfsTime.formatToDisplayTime(leg.startTimeSec),
                stopName = leg.fromStopName,
                platformCode = leg.fromPlatformCode,
                onNavigateClick = if (leg.fromLat > 1.0 && leg.fromLon > 1.0) {
                    { onNavigateToStop(leg.fromLat, leg.fromLon, leg.fromStopName) }
                } else {
                    null
                },
            )

            // Expandable intermediate stops (48dp accessible touch target)
            if (leg.intermediateStops.isNotEmpty()) {
                val expandState = stringResource(
                    if (expanded) dev.spoj.transit.core.ui.R.string.alerts_collapse
                    else dev.spoj.transit.core.ui.R.string.alerts_expand
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .defaultMinSize(minHeight = 48.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .clickable(role = Role.Button, onClick = onToggleExpanded)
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
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    }
                }
            }

            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))

            // Alighting / transfer stop + 1-tap external maps navigation
            StopEndpointRow(
                timeText = GtfsTime.formatToDisplayTime(leg.endTimeSec),
                stopName = leg.toStopName,
                platformCode = leg.toPlatformCode,
                onNavigateClick = if (leg.toLat > 1.0 && leg.toLon > 1.0) {
                    { onNavigateToStop(leg.toLat, leg.toLon, leg.toStopName) }
                } else {
                    null
                },
            )
        }
    }
}

@Composable
private fun LiveVehicleCurrentStopPill(info: LiveVehicleStopInfo) {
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
        if (ContrastUtils.isDarkSurface(surface)) Color(0xFF3E2414) else Color(0xFFFFF3E0)
    } else {
        ContrastUtils.liveGreenContainer(surface)
    }

    Surface(
        modifier = Modifier.semantics(mergeDescendants = true) {
            liveRegion = LiveRegionMode.Polite
        },
        shape = RoundedCornerShape(999.dp),
        color = pillBg,
        border = BorderStroke(1.dp, accent.copy(alpha = 0.55f)),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(8.dp)
                    .clip(CircleShape)
                    .background(accent),
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.SemiBold,
                color = accent,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun StopEndpointRow(
    timeText: String,
    stopName: String,
    platformCode: String?,
    onNavigateClick: (() -> Unit)? = null,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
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
        if (onNavigateClick != null) {
            IconButton(
                onClick = onNavigateClick,
                modifier = Modifier.size(48.dp),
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

private fun openExternalMapsForStop(
    context: Context,
    lat: Double,
    lon: Double,
    stopName: String,
) {
    val geoUriString = ExternalMapsUriBuilder.buildStopGeoUriString(lat, lon, stopName) ?: return
    val intent = Intent(Intent.ACTION_VIEW, Uri.parse(geoUriString))
    runCatching { context.startActivity(intent) }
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
