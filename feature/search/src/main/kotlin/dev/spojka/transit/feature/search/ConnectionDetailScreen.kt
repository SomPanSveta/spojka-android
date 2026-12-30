package dev.spojka.transit.feature.search

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.CalendarContract
import androidx.compose.animation.core.animateDpAsState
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
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Accessible
import androidx.compose.material.icons.automirrored.rounded.AltRoute
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.DirectionsWalk
import androidx.compose.material.icons.rounded.CalendarMonth
import androidx.compose.material.icons.rounded.ChevronLeft
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Directions
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Navigation
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Sms
import androidx.compose.material.icons.rounded.StopCircle
import androidx.compose.material.icons.rounded.SwapHoriz
import androidx.compose.material.icons.rounded.TransferWithinAStation
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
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
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.lerp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.spojka.transit.core.model.CarrierAppLink
import dev.spojka.transit.core.model.ElevatorOutage
import dev.spojka.transit.core.model.GtfsTime
import dev.spojka.transit.core.model.SmsTicketOption
import dev.spojka.transit.core.routing.Itinerary
import dev.spojka.transit.core.routing.ItineraryLeg
import dev.spojka.transit.core.routing.ItineraryTextFormatter
import dev.spojka.transit.core.routing.RealtimeTripStatus
import dev.spojka.transit.core.routing.SummaryLocale
import dev.spojka.transit.core.routing.TransferRisk
import dev.spojka.transit.core.ui.components.DelayBadge
import dev.spojka.transit.core.ui.components.LineBadge
import dev.spojka.transit.core.ui.components.VehicleAttributeRow
import dev.spojka.transit.core.ui.theme.ContrastUtils
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZonedDateTime
import java.time.temporal.ChronoUnit
import java.util.Locale
import kotlin.math.abs
import kotlin.math.absoluteValue

@Composable
fun ConnectionDetailScreen(
    regionId: String,
    serviceDate: LocalDate,
    itinerary: Itinerary,
    onBack: () -> Unit,
    onShowOnFullMap: (Itinerary) -> Unit,
    smsTickets: List<SmsTicketOption> = emptyList(),
    carrierApps: List<CarrierAppLink> = emptyList(),
    elevatorOutages: List<ElevatorOutage> = emptyList(),
    liveVehicleStops: Map<String, LiveVehicleStopInfo> = emptyMap(),
    legCarouselOptions: Map<Int, List<ItineraryLeg.TransitLeg>> = emptyMap(),
    shiftingLegIndex: Int? = null,
    legShiftNotice: LegShiftNotice? = null,
    onSelectCarouselLeg: (legIndex: Int, leg: ItineraryLeg.TransitLeg) -> Unit = { _, _ -> },
    onShiftTransitLeg: (legIndex: Int, direction: Int) -> Unit = { _, _ -> },
    onFindAlternative: ((Itinerary) -> Unit)? = null,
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
    val worstRisk = remember(itinerary) {
        itinerary.legs.maxOfOrNull { it.transferRisk } ?: TransferRisk.SAFE
    }

    // Auto-refreshing current time in itinerary timezone (every 15s) for Smart Leave-Now Banner
    var currentEffectiveNowSec by remember(itinerary, serviceDate) {
        mutableIntStateOf(computeEffectiveNowSec(serviceDate, itinerary.timezone))
    }
    LaunchedEffect(itinerary, serviceDate) {
        while (true) {
            currentEffectiveNowSec = computeEffectiveNowSec(serviceDate, itinerary.timezone)
            delay(15_000L)
        }
    }
    val leaveNowStatus = remember(itinerary, currentEffectiveNowSec, isTrackingThis) {
        val nearWindow = currentEffectiveNowSec in (itinerary.departureTimeSec - 6 * 3600)..(itinerary.arrivalTimeSec + 3600)
        if (nearWindow) {
            LeaveNowCalculator.evaluate(
                itinerary = itinerary,
                nowSec = currentEffectiveNowSec,
                isBoarded = isTrackingThis,
            )
        } else {
            null
        }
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
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = stringResource(R.string.detail_title),
                        style = MaterialTheme.typography.titleMedium,
                        modifier = Modifier.semantics { heading() },
                    )
                    val totalMin = ((itinerary.totalDurationSec + 30) / 60).coerceAtLeast(1)
                    Text(
                        text = "${GtfsTime.formatToDisplayTime(itinerary.departureTimeSec)} → " +
                            "${GtfsTime.formatToDisplayTime(itinerary.arrivalTimeSec)} • " +
                            stringResource(R.string.results_duration_min, totalMin),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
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
            contentPadding = PaddingValues(vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            // Smart "Kedy vyraziť" (Leave-Now) Banner (auto-refreshing every 15s)
            if (leaveNowStatus != null) {
                item(key = "leave_now_banner") {
                    Box(modifier = Modifier.padding(horizontal = 16.dp)) {
                        LeaveNowBanner(status = leaveNowStatus)
                    }
                }
            }

            // At-risk / canceled warning banner with 1-tap "Nájsť alternatívu"
            if (itinerary.hasCanceledLeg || worstRisk != TransferRisk.SAFE) {
                item(key = "detail_disruption_banner") {
                    val isCritical = itinerary.hasCanceledLeg || worstRisk == TransferRisk.MISSED
                    val bannerBg = if (isCritical) Color(0xFFC62828) else ContrastUtils.warningBannerBackground()
                    Surface(
                        modifier = Modifier.padding(horizontal = 16.dp),
                        shape = RoundedCornerShape(14.dp),
                        color = bannerBg,
                        contentColor = Color.White,
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp, vertical = 12.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.WarningAmber,
                                    contentDescription = null,
                                    modifier = Modifier.size(20.dp),
                                )
                                Text(
                                    text = when {
                                        itinerary.hasCanceledLeg -> stringResource(R.string.results_canceled)
                                        worstRisk == TransferRisk.MISSED -> stringResource(R.string.results_risk_missed)
                                        else -> stringResource(R.string.results_risk_tight)
                                    },
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier.weight(1f),
                                )
                            }
                            if (onFindAlternative != null) {
                                Button(
                                    onClick = { onFindAlternative(itinerary) },
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = Color.White,
                                        contentColor = bannerBg,
                                    ),
                                    shape = RoundedCornerShape(10.dp),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .defaultMinSize(minHeight = 48.dp),
                                ) {
                                    Icon(
                                        imageVector = Icons.AutoMirrored.Rounded.AltRoute,
                                        contentDescription = null,
                                        modifier = Modifier.size(18.dp),
                                    )
                                    Spacer(Modifier.width(8.dp))
                                    Text(
                                        text = stringResource(R.string.action_find_alternative),
                                        style = MaterialTheme.typography.labelLarge,
                                        fontWeight = FontWeight.Bold,
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // Elevator Outages Warning Banner (barrier-free accessibility alert)
            if (elevatorOutages.isNotEmpty()) {
                item(key = "detail_elevator_outages") {
                    Box(modifier = Modifier.padding(horizontal = 16.dp)) {
                        ElevatorOutagesBanner(outages = elevatorOutages)
                    }
                }
            }

            // Top Interactive MapLibre Mini-Map
            item(key = "mini_map_preview") {
                Box(modifier = Modifier.padding(horizontal = 16.dp)) {
                    ItineraryMiniMap(
                        itinerary = itinerary,
                        onShowItineraryOnMap = { onShowOnFullMap(itinerary) },
                    )
                }
            }

            // "Idem týmto spojom" Trip Companion CTA
            item(key = "trip_companion_cta") {
                Box(modifier = Modifier.padding(horizontal = 16.dp)) {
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
            }

            // Departure Reminder ("Pripomenúť" 5 min / 10 min before departure)
            if (itinerary.transitLegs.isNotEmpty()) {
                item(key = "departure_reminder_row") {
                    Box(modifier = Modifier.padding(horizontal = 16.dp)) {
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
            }

            // Step-by-step legs
            val hasTransfers = itinerary.transitLegs.size > 1
            val firstTransitIdx = itinerary.legs.indexOfFirst { it is ItineraryLeg.TransitLeg }
            itemsIndexed(itinerary.legs, key = { idx, _ -> "leg_$idx" }) { idx, leg ->
                when (leg) {
                    is ItineraryLeg.WalkLeg -> Box(modifier = Modifier.padding(horizontal = 16.dp)) {
                        WalkLegCard(leg)
                    }
                    is ItineraryLeg.TransferLeg -> Box(modifier = Modifier.padding(horizontal = 16.dp)) {
                        TransferLegCard(
                            leg = leg,
                            onNavigateToStop = { lat, lon, name ->
                                openExternalMapsForStop(context, lat, lon, name)
                            },
                        )
                    }
                    is ItineraryLeg.TransitLeg -> {
                        val isDirectSameStopTransfer = idx > 0 &&
                            itinerary.legs[idx - 1] is ItineraryLeg.TransitLeg
                        val showBoardingCompass = (idx == firstTransitIdx || idx > firstTransitIdx) &&
                            leg.fromLat > 1.0 && leg.fromLon > 1.0
                        val noticeForThisLeg = legShiftNotice?.takeIf { it.legIndex == idx }
                        val carouselItems = legCarouselOptions[idx].orEmpty().ifEmpty { listOf(leg) }
                        TransitLegCarousel(
                            activeLeg = leg,
                            carouselLegs = carouselItems,
                            liveVehicleStops = liveVehicleStops,
                            expanded = expandedIntermediates[idx] == true,
                            isShifting = shiftingLegIndex == idx,
                            showSwipeHint = hasTransfers,
                            showSameStopTransferBanner = isDirectSameStopTransfer && leg.transferMarginSec != null,
                            showBoardingCompass = showBoardingCompass,
                            shiftNotice = noticeForThisLeg,
                            onSelectCarouselLeg = { chosen -> onSelectCarouselLeg(idx, chosen) },
                            onFallbackShiftEarlier = { onShiftTransitLeg(idx, -1) },
                            onFallbackShiftLater = { onShiftTransitLeg(idx, +1) },
                            onToggleExpanded = {
                                expandedIntermediates[idx] = !(expandedIntermediates[idx] == true)
                            },
                            onNavigateToStop = { lat, lon, name ->
                                openExternalMapsForStop(context, lat, lon, name)
                            },
                        )
                    }
                }
            }

            // Bottom SMS ticket & Official Carrier App CTA (whenever either is configured on region)
            if (smsTickets.isNotEmpty() || carrierApps.isNotEmpty()) {
                item(key = "sms_ticket_cta") {
                    FilledTonalButton(
                        onClick = { showSmsSheet = true },
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp)
                            .defaultMinSize(minHeight = 48.dp),
                    ) {
                        Icon(Icons.Rounded.Sms, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = stringResource(
                                if (smsTickets.isNotEmpty() && carrierApps.isEmpty()) {
                                    R.string.detail_sms_ticket
                                } else {
                                    R.string.detail_tickets_and_apps
                                }
                            )
                        )
                    }
                }
            }

            item(key = "share_calendar_row") {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    OutlinedButton(
                        onClick = { shareItinerary(context, itinerary, summaryLocale) },
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 0.dp),
                        modifier = Modifier
                            .weight(1f)
                            .defaultMinSize(minHeight = 48.dp),
                    ) {
                        Icon(Icons.Rounded.Share, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(
                            text = stringResource(R.string.detail_share),
                            maxLines = 1,
                            softWrap = false,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    FilledTonalButton(
                        onClick = { addItineraryToCalendar(context, itinerary, serviceDate, summaryLocale) },
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 0.dp),
                        modifier = Modifier
                            .weight(1f)
                            .defaultMinSize(minHeight = 48.dp),
                    ) {
                        Icon(Icons.Rounded.CalendarMonth, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(
                            text = stringResource(R.string.detail_add_calendar),
                            maxLines = 1,
                            softWrap = false,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        }
    }

    if (showSmsSheet && (smsTickets.isNotEmpty() || carrierApps.isNotEmpty())) {
        SmsTicketSheet(
            smsTickets = smsTickets,
            itineraryDurationSec = itinerary.totalDurationSec,
            carrierApps = carrierApps,
            onDismiss = { showSmsSheet = false },
        )
    }
}

@Composable
private fun LeaveNowBanner(status: LeaveNowStatus) {
    val surface = MaterialTheme.colorScheme.surface
    val (bgColor, fgColor, icon, text) = when (status) {
        is LeaveNowStatus.LeaveIn -> {
            val base = if (status.walkMinutes > 0) {
                stringResource(R.string.leave_now_in_with_walk, status.minutes, status.walkMinutes)
            } else {
                stringResource(R.string.leave_now_in_no_walk, status.minutes)
            }
            val full = if (status.delayMinutes > 0) {
                base + stringResource(R.string.leave_now_in_delayed_suffix, status.delayMinutes)
            } else {
                base
            }
            LeaveNowBannerSpec(
                bg = MaterialTheme.colorScheme.primaryContainer,
                fg = MaterialTheme.colorScheme.onPrimaryContainer,
                icon = Icons.Rounded.Schedule,
                text = full,
            )
        }
        is LeaveNowStatus.LeaveNow -> {
            val msg = if (status.walkMinutes > 0) {
                stringResource(R.string.leave_now_immediately_with_walk, status.walkMinutes)
            } else {
                stringResource(R.string.leave_now_immediately)
            }
            LeaveNowBannerSpec(
                bg = ContrastUtils.warningBannerBackground(),
                fg = Color.White,
                icon = Icons.AutoMirrored.Rounded.DirectionsWalk,
                text = msg,
            )
        }
        LeaveNowStatus.MissedDeparture -> LeaveNowBannerSpec(
            bg = Color(0xFFC62828),
            fg = Color.White,
            icon = Icons.Rounded.WarningAmber,
            text = stringResource(R.string.leave_now_missed),
        )
        LeaveNowStatus.AlreadyBoarded -> LeaveNowBannerSpec(
            bg = ContrastUtils.liveGreenContainer(surface),
            fg = ContrastUtils.liveGreenForeground(surface),
            icon = Icons.Rounded.Navigation,
            text = stringResource(R.string.leave_now_boarded),
        )
    }

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite },
        shape = RoundedCornerShape(14.dp),
        color = bgColor,
        contentColor = fgColor,
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                modifier = Modifier.size(20.dp),
            )
            Text(
                text = text,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold,
            )
        }
    }
}

private data class LeaveNowBannerSpec(
    val bg: Color,
    val fg: Color,
    val icon: androidx.compose.ui.graphics.vector.ImageVector,
    val text: String,
)

@Composable
private fun ElevatorOutagesBanner(outages: List<ElevatorOutage>) {
    val bgColor = ContrastUtils.warningBannerBackground()
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite },
        shape = RoundedCornerShape(14.dp),
        color = bgColor,
        contentColor = Color.White,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.Accessible,
                    contentDescription = null,
                    modifier = Modifier.size(20.dp),
                )
                Text(
                    text = stringResource(R.string.detail_elevator_outage_title),
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                )
            }
            outages.take(4).forEach { outage ->
                Text(
                    text = stringResource(
                        R.string.detail_elevator_outage_item,
                        outage.stationName,
                        outage.description,
                    ),
                    style = MaterialTheme.typography.bodySmall,
                )
            }
        }
    }
}

private fun computeEffectiveNowSec(serviceDate: LocalDate, timezone: String): Int {
    val zone = runCatching { ZoneId.of(timezone) }.getOrElse { ZoneId.of("Europe/Prague") }
    val nowZdt = ZonedDateTime.now(zone)
    val dayDiff = ChronoUnit.DAYS.between(serviceDate, nowZdt.toLocalDate())
    return nowZdt.toLocalTime().toSecondOfDay() + (dayDiff * 86_400L).toInt()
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
                    maxLines = 1,
                    softWrap = false,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                listOf(5, 10).forEach { leadMin ->
                    val a11yLabel = stringResource(R.string.detail_reminder_chip_min, leadMin)
                    FilterChip(
                        selected = selectedLeadMinutes == leadMin,
                        onClick = { onSelectLeadMinutes(leadMin) },
                        label = {
                            Text(
                                text = "$leadMin min",
                                maxLines = 1,
                                softWrap = false,
                            )
                        },
                        modifier = Modifier.semantics {
                            contentDescription = a11yLabel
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
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 12.dp, end = 4.dp, top = 8.dp, bottom = if (hasValidCoords) 2.dp else 8.dp),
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
            if (hasValidCoords) {
                PlatformCompassCard(
                    stopName = navName,
                    platformCode = null,
                    targetLat = navLat,
                    targetLon = navLon,
                    modifier = Modifier.padding(start = 10.dp, end = 10.dp, bottom = 10.dp),
                )
            }
        }
    }
}

@Composable
private fun TransitLegCarousel(
    activeLeg: ItineraryLeg.TransitLeg,
    carouselLegs: List<ItineraryLeg.TransitLeg>,
    liveVehicleStops: Map<String, LiveVehicleStopInfo>,
    expanded: Boolean,
    isShifting: Boolean,
    showSwipeHint: Boolean,
    showSameStopTransferBanner: Boolean,
    showBoardingCompass: Boolean = false,
    shiftNotice: LegShiftNotice?,
    onSelectCarouselLeg: (ItineraryLeg.TransitLeg) -> Unit,
    onFallbackShiftEarlier: () -> Unit,
    onFallbackShiftLater: () -> Unit,
    onToggleExpanded: () -> Unit,
    onNavigateToStop: (lat: Double, lon: Double, stopName: String) -> Unit,
) {
    val haptic = LocalHapticFeedback.current
    val coroutineScope = rememberCoroutineScope()

    val activeKey = ConnectionResultsViewModel.legIdentityKey(activeLeg)
    val options = remember(carouselLegs, activeLeg, activeKey) {
        val hasActive = carouselLegs.any { ConnectionResultsViewModel.legIdentityKey(it) == activeKey }
        if (hasActive) {
            carouselLegs.map { opt ->
                if (ConnectionResultsViewModel.legIdentityKey(opt) == activeKey) activeLeg else opt
            }
        } else {
            (carouselLegs + activeLeg).sortedWith(
                compareBy<ItineraryLeg.TransitLeg> { it.scheduledStartTimeSec }
                    .thenBy { it.scheduledEndTimeSec }
                    .thenBy { it.tripId }
            )
        }
    }
    val selectedIndex = remember(options, activeKey) {
        options.indexOfFirst { ConnectionResultsViewModel.legIdentityKey(it) == activeKey }
            .coerceAtLeast(0)
    }

    val pagerState = rememberPagerState(
        initialPage = selectedIndex,
        pageCount = { options.size },
    )

    val latestOptions by rememberUpdatedState(options)
    val latestActiveKey by rememberUpdatedState(activeKey)
    val latestOnSelectCarouselLeg by rememberUpdatedState(onSelectCarouselLeg)

    // Keep pager aligned seamlessly when earlier/later options are prepended/appended around the active leg
    LaunchedEffect(selectedIndex, options.size, activeKey) {
        if (!pagerState.isScrollInProgress && pagerState.currentPage != selectedIndex) {
            pagerState.scrollToPage(selectedIndex)
        }
    }

    // Commit selection only after an actual user swipe or animated button scroll settles
    LaunchedEffect(pagerState) {
        var didScroll = false
        snapshotFlow { pagerState.currentPage to pagerState.isScrollInProgress }
            .distinctUntilChanged()
            .collect { (page, scrolling) ->
                if (scrolling) {
                    didScroll = true
                    return@collect
                }
                if (!didScroll) return@collect
                didScroll = false
                val target = latestOptions.getOrNull(page) ?: return@collect
                val targetKey = ConnectionResultsViewModel.legIdentityKey(target)
                if (targetKey != latestActiveKey) {
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    latestOnSelectCarouselLeg(target)
                }
            }
    }

    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        // Same-stop transfer banner when two TransitLegs connect directly without a TransferLeg card
        if (showSameStopTransferBanner) {
            val marginSec = activeLeg.transferMarginSec ?: 0
            val marginMin = if (marginSec >= 0) (marginSec + 30) / 60 else (marginSec - 30) / 60
            val surfaceColor = MaterialTheme.colorScheme.surface
            val statusColor = when (activeLeg.transferRisk) {
                TransferRisk.MISSED -> ContrastUtils.errorForeground(surfaceColor)
                TransferRisk.TIGHT -> ContrastUtils.warningForeground(surfaceColor)
                TransferRisk.SAFE -> MaterialTheme.colorScheme.onSurfaceVariant
            }
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp)
                    .semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite },
                shape = RoundedCornerShape(12.dp),
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(
                    width = if (activeLeg.transferRisk != TransferRisk.SAFE) 1.5.dp else 1.dp,
                    color = if (activeLeg.transferRisk != TransferRisk.SAFE) statusColor else MaterialTheme.colorScheme.outlineVariant,
                ),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Icon(
                        imageVector = if (activeLeg.transferRisk == TransferRisk.MISSED) {
                            Icons.Rounded.WarningAmber
                        } else {
                            Icons.Rounded.TransferWithinAStation
                        },
                        contentDescription = null,
                        tint = statusColor,
                        modifier = Modifier.size(18.dp),
                    )
                    Text(
                        text = if (marginSec < 0 || activeLeg.transferRisk == TransferRisk.MISSED) {
                            stringResource(R.string.detail_same_stop_transfer_missed, marginMin)
                        } else {
                            stringResource(R.string.detail_same_stop_transfer, marginMin)
                        },
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = if (activeLeg.transferRisk != TransferRisk.SAFE) FontWeight.Bold else FontWeight.SemiBold,
                        color = statusColor,
                    )
                }
            }
        }

        val hasCarouselNeighbors = options.size > 1
        HorizontalPager(
            state = pagerState,
            contentPadding = PaddingValues(horizontal = if (hasCarouselNeighbors) 22.dp else 16.dp),
            pageSpacing = 10.dp,
            beyondViewportPageCount = 1,
            verticalAlignment = Alignment.Top,
            key = { pageIdx ->
                val item = options[pageIdx]
                ConnectionResultsViewModel.legIdentityKey(item)
            },
            modifier = Modifier.fillMaxWidth(),
        ) { page ->
            val cardLeg = options[page]
            val isCurrentCard = page == pagerState.currentPage
            val pageOffset = (
                (pagerState.currentPage - page) + pagerState.currentPageOffsetFraction
            ).absoluteValue.coerceIn(0f, 1f)
            val cardScale = lerp(1f, 0.93f, pageOffset)
            val cardAlpha = lerp(1f, 0.56f, pageOffset)

            val canGoEarlier = page > 0
            val canGoLater = page < options.lastIndex

            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .graphicsLayer {
                        scaleX = cardScale
                        scaleY = cardScale
                        alpha = cardAlpha
                    }
                    .then(
                        if (!isCurrentCard) {
                            Modifier.clickable {
                                coroutineScope.launch {
                                    pagerState.animateScrollToPage(page)
                                }
                            }
                        } else {
                            Modifier
                        }
                    ),
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(
                    width = if (isCurrentCard && hasCarouselNeighbors) 1.5.dp else 1.dp,
                    color = if (isCurrentCard && hasCarouselNeighbors) {
                        MaterialTheme.colorScheme.primary.copy(alpha = 0.42f)
                    } else {
                        MaterialTheme.colorScheme.outlineVariant
                    },
                ),
                elevation = CardDefaults.cardElevation(
                    defaultElevation = if (isCurrentCard) 2.dp else 0.dp,
                ),
            ) {
                TransitLegCardBody(
                    leg = cardLeg,
                    isCurrentCard = isCurrentCard,
                    liveVehicleStop = if (isCurrentCard) liveVehicleStops[cardLeg.tripId] else null,
                    expanded = expanded && isCurrentCard,
                    isShifting = isShifting && isCurrentCard,
                    showSwipeHint = showSwipeHint && !hasCarouselNeighbors,
                    showBoardingCompass = showBoardingCompass && isCurrentCard,
                    shiftNotice = if (isCurrentCard) shiftNotice else null,
                    currentIndex = page,
                    totalCount = options.size,
                    canGoEarlier = canGoEarlier || !hasCarouselNeighbors,
                    canGoLater = canGoLater || !hasCarouselNeighbors,
                    onPrevClick = {
                        if (canGoEarlier) {
                            coroutineScope.launch { pagerState.animateScrollToPage(page - 1) }
                        } else if (!hasCarouselNeighbors) {
                            onFallbackShiftEarlier()
                        }
                    },
                    onNextClick = {
                        if (canGoLater) {
                            coroutineScope.launch { pagerState.animateScrollToPage(page + 1) }
                        } else if (!hasCarouselNeighbors) {
                            onFallbackShiftLater()
                        }
                    },
                    onToggleExpanded = onToggleExpanded,
                    onNavigateToStop = onNavigateToStop,
                )
            }
        }
    }
}

@Composable
private fun TransitLegCardBody(
    leg: ItineraryLeg.TransitLeg,
    isCurrentCard: Boolean,
    liveVehicleStop: LiveVehicleStopInfo?,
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
        if (isCurrentCard && liveVehicleStop != null) {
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
            onNavigateClick = if (isCurrentCard && leg.fromLat > 1.0 && leg.fromLon > 1.0) {
                { onNavigateToStop(leg.fromLat, leg.fromLon, leg.fromStopName) }
            } else {
                null
            },
        )

        // Micro-orientation platform compass for boarding / transfer stop
        if (isCurrentCard && showBoardingCompass && leg.fromLat > 1.0 && leg.fromLon > 1.0) {
            PlatformCompassCard(
                stopName = leg.fromStopName,
                platformCode = leg.fromPlatformCode,
                targetLat = leg.fromLat,
                targetLon = leg.fromLon,
            )
        }

        // Expandable intermediate stops (48dp accessible touch target)
        if (leg.intermediateStops.isNotEmpty()) {
            val expandState = stringResource(
                if (expanded) dev.spojka.transit.core.ui.R.string.alerts_collapse
                else dev.spojka.transit.core.ui.R.string.alerts_expand
            )
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .defaultMinSize(minHeight = 48.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .clickable(enabled = isCurrentCard, role = Role.Button, onClick = onToggleExpanded)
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
            onNavigateClick = if (isCurrentCard && leg.toLat > 1.0 && leg.toLon > 1.0) {
                { onNavigateToStop(leg.toLat, leg.toLon, leg.toStopName) }
            } else {
                null
            },
        )

        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f))

        // Carousel footer: Previous button | animated pill dots indicator | Next button
        val prevTint = if (canGoEarlier) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.38f)
        val nextTint = if (canGoLater) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.38f)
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
                    showSwipeHint -> {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.SwapHoriz,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(14.dp),
                            )
                            Text(
                                text = stringResource(R.string.detail_leg_swipe_hint),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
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
