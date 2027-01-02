package dev.spojka.transit.feature.search

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Accessible
import androidx.compose.material.icons.automirrored.rounded.AltRoute
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.DirectionsWalk
import androidx.compose.material.icons.rounded.Directions
import androidx.compose.material.icons.rounded.Explore
import androidx.compose.material.icons.rounded.Navigation
import androidx.compose.material.icons.rounded.NightsStay
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.Schedule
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
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import dev.spojka.transit.core.model.CarrierAppLink
import dev.spojka.transit.core.model.ElevatorOutage
import dev.spojka.transit.core.model.GtfsTime
import dev.spojka.transit.core.model.FareEstimateEngine
import dev.spojka.transit.core.model.RouteType
import dev.spojka.transit.core.model.SmsTicketOption
import dev.spojka.transit.core.routing.BrnoNightHubHelper
import dev.spojka.transit.core.routing.Itinerary
import dev.spojka.transit.core.routing.ItineraryLeg
import dev.spojka.transit.core.routing.ItineraryTextFormatter
import dev.spojka.transit.core.routing.ShareEtaFormatter
import dev.spojka.transit.core.routing.SummaryLocale
import dev.spojka.transit.core.routing.TransferRisk
import dev.spojka.transit.core.routing.TrencinStationTransferHelper
import dev.spojka.transit.core.ui.theme.ContrastUtils
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZonedDateTime
import java.time.temporal.ChronoUnit
import java.util.Locale
import kotlin.math.abs

private const val DETAIL_REALTIME_REFRESH_INTERVAL_MS = 25_000L

@Composable
fun ConnectionDetailScreen(
    regionId: String,
    serviceDate: LocalDate,
    itinerary: Itinerary,
    onBack: () -> Unit,
    onShowOnFullMap: (Itinerary) -> Unit,
    onTrackVehicleOnMap: (tripId: String) -> Unit = {},
    onRefreshRealtime: () -> Unit = {},
    smsTickets: List<SmsTicketOption> = emptyList(),
    carrierApps: List<CarrierAppLink> = emptyList(),
    ticketPaymentHint: dev.spojka.transit.core.model.LocalizedName? = null,
    elevatorOutages: List<ElevatorOutage> = emptyList(),
    liveVehicleStops: Map<String, LiveVehicleStopInfo> = emptyMap(),
    legCarouselOptions: Map<Int, List<ItineraryLeg.TransitLeg>> = emptyMap(),
    shiftingLegIndex: Int? = null,
    legShiftNotice: LegShiftNotice? = null,
    onSelectCarouselLeg: (legIndex: Int, leg: ItineraryLeg.TransitLeg) -> Unit = { _, _ -> },
    onShiftTransitLeg: (legIndex: Int, direction: Int) -> Unit = { _, _ -> },
    onFindAlternative: ((Itinerary) -> Unit)? = null,
    onFindAlternativeFromTransfer: ((Itinerary) -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val latestOnRefreshRealtime by rememberUpdatedState(onRefreshRealtime)
    val starredStore = remember(context) { StarredTripsStore.getInstance(context) }
    val starredTrips by starredStore.trips.collectAsStateWithLifecycle()
    val starredTripIds = remember(starredTrips) { starredTrips.mapTo(HashSet()) { it.id } }
    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
    ) {
        TripCompanionService.start(context, itinerary)
    }
    var selectedReminderLeadMin by remember(itinerary, serviceDate) { mutableStateOf<Int?>(null) }
    var reminderFeedbackText by remember(itinerary, serviceDate) { mutableStateOf<String?>(null) }
    var pendingReminderLeadMin by remember { mutableStateOf<Int?>(null) }
    var showReminderPicker by remember(itinerary, serviceDate) { mutableStateOf(false) }

    fun applyReminderSelection(leadMin: Int) {
        if (selectedReminderLeadMin == leadMin) {
            DepartureReminderScheduler.cancel(context, itinerary, serviceDate, leadMin)
            selectedReminderLeadMin = null
            reminderFeedbackText = context.getString(R.string.detail_reminder_cancelled)
            return
        }
        selectedReminderLeadMin?.let { prev ->
            DepartureReminderScheduler.cancel(context, itinerary, serviceDate, prev)
        }
        when (DepartureReminderScheduler.schedule(context, itinerary, serviceDate, leadMin)) {
            is ReminderScheduleOutcome.Scheduled -> {
                selectedReminderLeadMin = leadMin
                reminderFeedbackText = context.getString(R.string.detail_reminder_scheduled, leadMin)
            }
            ReminderScheduleOutcome.DepartureTooSoon -> {
                reminderFeedbackText = context.getString(R.string.detail_reminder_too_soon)
            }
            ReminderScheduleOutcome.NoTransitLeg,
            is ReminderScheduleOutcome.Failed -> {
                reminderFeedbackText = null
            }
        }
    }

    val reminderPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
    ) {
        val pending = pendingReminderLeadMin
        pendingReminderLeadMin = null
        if (pending != null) {
            applyReminderSelection(pending)
        }
    }
    val companionState by TripCompanionStateHolder.activeTrip.collectAsStateWithLifecycle()
    val isTrackingThis = companionState != null && companionState?.itinerary == itinerary
    val expandedIntermediates = remember { mutableStateMapOf<Int, Boolean>() }
    var showSmsSheet by remember { mutableStateOf(false) }
    val summaryLocale = if (Locale.getDefault().language.startsWith("cs", ignoreCase = true)) {
        SummaryLocale.CS
    } else {
        SummaryLocale.SK
    }
    val worstRisk = remember(itinerary) {
        itinerary.legs.maxOfOrNull { it.transferRisk } ?: TransferRisk.SAFE
    }

    // Silent lifecycle-safe periodic live delay & vehicle stop auto-refresh every 25s
    LaunchedEffect(lifecycleOwner, regionId, serviceDate) {
        lifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
            while (isActive) {
                delay(DETAIL_REALTIME_REFRESH_INTERVAL_MS)
                latestOnRefreshRealtime()
            }
        }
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
    val hasLeadingWalk = remember(itinerary) {
        itinerary.legs.firstOrNull() is ItineraryLeg.WalkLeg
    }
    val leaveNowStatus = remember(itinerary, currentEffectiveNowSec, isTrackingThis, hasLeadingWalk) {
        val nearWindow = currentEffectiveNowSec in (itinerary.departureTimeSec - 6 * 3600)..(itinerary.arrivalTimeSec + 3600)
        if (nearWindow) {
            LeaveNowCalculator.evaluate(
                itinerary = itinerary,
                nowSec = currentEffectiveNowSec,
                safetyBufferSec = if (hasLeadingWalk) {
                    LeaveNowCalculator.DEFAULT_SAFETY_BUFFER_SEC
                } else {
                    0
                },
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
            }
        }

        val navBarBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(top = 14.dp, bottom = 108.dp + navBarBottom),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            // Smart "Kedy vyraziť" (Leave-Now) Banner (auto-refreshing every 15s)
            if (leaveNowStatus != null) {
                item(key = "leave_now_banner") {
                    Box(modifier = Modifier.padding(start = 16.dp, end = 16.dp, bottom = 4.dp)) {
                        LeaveNowBanner(
                            status = leaveNowStatus,
                            hasLeadingWalk = hasLeadingWalk,
                        )
                    }
                }
            }

            // At-risk / canceled warning banner with 1-tap "Nájsť alternatívu"
            if (itinerary.hasCanceledLeg || worstRisk != TransferRisk.SAFE) {
                item(key = "detail_disruption_banner") {
                    val isCritical = itinerary.hasCanceledLeg || worstRisk == TransferRisk.MISSED
                    val bannerBg = if (isCritical) Color(0xFFC62828) else ContrastUtils.warningBannerBackground()
                    Surface(
                        modifier = Modifier.padding(start = 16.dp, end = 16.dp, bottom = 4.dp),
                        shape = RoundedCornerShape(16.dp),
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
                            val disruptedTransfer = remember(itinerary) {
                                TransferRescueResolver.findDisruptedTransfer(itinerary)
                            }
                            if (disruptedTransfer != null && onFindAlternativeFromTransfer != null) {
                                Button(
                                    onClick = { onFindAlternativeFromTransfer(itinerary) },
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
                                        text = stringResource(
                                            R.string.action_find_alternative_from_transfer,
                                            disruptedTransfer.stopName,
                                        ),
                                        style = MaterialTheme.typography.labelLarge,
                                        fontWeight = FontWeight.Bold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                            } else if (onFindAlternative != null) {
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
                    Box(modifier = Modifier.padding(start = 16.dp, end = 16.dp, bottom = 4.dp)) {
                        ElevatorOutagesBanner(outages = elevatorOutages)
                    }
                }
            }

            // Step-by-step legs first so actual buses, transfers, and times are visible immediately
            val hasTransfers = itinerary.transitLegs.size > 1
            val firstTransitIdx = itinerary.legs.indexOfFirst { it is ItineraryLeg.TransitLeg }
            itemsIndexed(itinerary.legs, key = { idx, _ -> "leg_$idx" }) { idx, leg ->
                when (leg) {
                    is ItineraryLeg.WalkLeg -> Box(modifier = Modifier.padding(horizontal = 16.dp)) {
                        WalkLegCard(leg)
                    }
                    is ItineraryLeg.TransferLeg -> Box(modifier = Modifier.padding(horizontal = 16.dp)) {
                        val prevTransit = (idx - 1 downTo 0)
                            .firstNotNullOfOrNull { itinerary.legs[it] as? ItineraryLeg.TransitLeg }
                        val nextTransit = ((idx + 1) until itinerary.legs.size)
                            .firstNotNullOfOrNull { itinerary.legs[it] as? ItineraryLeg.TransitLeg }
                        val isBrnoNightSync = prevTransit != null &&
                            nextTransit != null &&
                            BrnoNightHubHelper.isSynchronizedBrnoNightTransfer(
                                prevLeg = prevTransit,
                                nextLeg = nextTransit,
                                regionId = regionId,
                            )
                        val isTrencinStationCorridor = TrencinStationTransferHelper.isTrencinStationCorridorTransfer(
                            fromStopName = leg.fromStopName.ifBlank { prevTransit?.toStopName.orEmpty() },
                            toStopName = leg.toStopName.ifBlank { nextTransit?.fromStopName.orEmpty() },
                            regionId = regionId,
                        )
                        TransferLegCard(
                            leg = leg,
                            isSynchronizedNightHub = isBrnoNightSync,
                            isTrencinStationCorridor = isTrencinStationCorridor,
                            onNavigateToStop = { lat, lon, name ->
                                openExternalMapsForStop(context, lat, lon, name)
                            },
                        )
                    }
                    is ItineraryLeg.TransitLeg -> {
                        val prevDirectTransit = if (idx > 0) {
                            itinerary.legs[idx - 1] as? ItineraryLeg.TransitLeg
                        } else {
                            null
                        }
                        val isDirectSameStopTransfer = prevDirectTransit != null
                        val isDirectBrnoNightSync = prevDirectTransit != null &&
                            BrnoNightHubHelper.isSynchronizedBrnoNightTransfer(
                                prevLeg = prevDirectTransit,
                                nextLeg = leg,
                                regionId = regionId,
                            )
                        val showBoardingCompass = (idx == firstTransitIdx || idx > firstTransitIdx) &&
                            leg.fromLat > 1.0 && leg.fromLon > 1.0
                        val noticeForThisLeg = legShiftNotice?.takeIf { it.legIndex == idx }
                        val carouselItems = legCarouselOptions[idx].orEmpty().ifEmpty { listOf(leg) }
                        TransitLegCarousel(
                            activeLeg = leg,
                            carouselLegs = carouselItems,
                            liveVehicleStops = liveVehicleStops,
                            currentEffectiveNowSec = currentEffectiveNowSec,
                            expanded = expandedIntermediates[idx] == true,
                            isShifting = shiftingLegIndex == idx,
                            showSwipeHint = hasTransfers,
                            showSameStopTransferBanner = isDirectSameStopTransfer && leg.transferMarginSec != null,
                            isSynchronizedNightHub = isDirectBrnoNightSync,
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
                            onTrackVehicleClick = { tripId ->
                                if (tripId.isNotBlank()) {
                                    onTrackVehicleOnMap(tripId)
                                }
                            },
                            isLegStarred = { transitLeg ->
                                StarredTrip.buildId(
                                    regionId = regionId,
                                    routeShortName = transitLeg.routeShortName,
                                    boardStopId = transitLeg.fromStopId,
                                    scheduledDepartureSec = transitLeg.scheduledStartTimeSec,
                                ) in starredTripIds
                            },
                            onToggleStarLeg = { transitLeg ->
                                starredStore.toggle(StarredTrip.fromTransitLeg(regionId, transitLeg))
                            },
                        )
                    }
                }
            }

            // Interactive MapLibre Mini-Map below the itinerary legs
            item(key = "mini_map_preview") {
                Box(modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 6.dp)) {
                    ItineraryMiniMap(
                        itinerary = itinerary,
                        onShowItineraryOnMap = { onShowOnFullMap(itinerary) },
                    )
                }
            }

            // Primary CTA: "Idem týmto spojom" Trip Companion
            item(key = "trip_companion_cta") {
                Box(modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 4.dp)) {
                    if (isTrackingThis) {
                        Card(
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer),
                            shape = RoundedCornerShape(16.dp),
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
                            onClick = {
                                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                                    ContextCompat.checkSelfPermission(
                                        context,
                                        Manifest.permission.POST_NOTIFICATIONS,
                                    ) != PackageManager.PERMISSION_GRANTED
                                ) {
                                    notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                                } else {
                                    TripCompanionService.start(context, itinerary)
                                }
                            },
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Icon(Icons.Rounded.Navigation, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(8.dp))
                            Text(stringResource(R.string.detail_companion_start))
                        }
                    }
                }
            }

            // Compact 3-action secondary row: Remind · Share ETA · Ticket
            val fareEstimate = FareEstimateEngine.estimate(
                regionId = regionId,
                durationSec = itinerary.totalDurationSec,
                zoneIds = itinerary.zoneIds,
                smsTickets = smsTickets,
                isRailOnly = itinerary.transitLegs.isNotEmpty() &&
                    itinerary.transitLegs.all { it.routeType == RouteType.RAIL },
            )
            val hasTickets = smsTickets.isNotEmpty() || carrierApps.isNotEmpty() || fareEstimate != null
            item(key = "compact_secondary_actions") {
                val arrivalTimeLabel = GtfsTime.formatToDisplayTime(itinerary.arrivalTimeSec)
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        if (itinerary.transitLegs.isNotEmpty()) {
                            val remindLabel = selectedReminderLeadMin?.let {
                                stringResource(R.string.detail_action_remind_active, it)
                            } ?: stringResource(R.string.detail_action_remind)
                            FilledTonalButton(
                                onClick = { showReminderPicker = !showReminderPicker },
                                modifier = Modifier
                                    .weight(1f)
                                    .defaultMinSize(minHeight = 46.dp),
                                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 8.dp),
                            ) {
                                Icon(
                                    Icons.Rounded.NotificationsActive,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp),
                                )
                                Spacer(Modifier.width(4.dp))
                                Text(
                                    text = remindLabel,
                                    maxLines = 1,
                                    softWrap = false,
                                    overflow = TextOverflow.Ellipsis,
                                    style = MaterialTheme.typography.labelMedium,
                                )
                            }
                        }
                        OutlinedButton(
                            onClick = { shareEta(context, itinerary, summaryLocale) },
                            modifier = Modifier
                                .weight(1f)
                                .defaultMinSize(minHeight = 46.dp),
                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 8.dp),
                        ) {
                            Icon(
                                Icons.Rounded.Share,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp),
                            )
                            Spacer(Modifier.width(4.dp))
                            Text(
                                text = stringResource(R.string.detail_action_eta_short, arrivalTimeLabel),
                                maxLines = 1,
                                softWrap = false,
                                overflow = TextOverflow.Ellipsis,
                                style = MaterialTheme.typography.labelMedium,
                            )
                        }
                        if (hasTickets) {
                            val ticketShortLabel = fareEstimate?.priceLabel
                                ?: stringResource(R.string.detail_action_ticket_short)
                            FilledTonalButton(
                                onClick = { showSmsSheet = true },
                                modifier = Modifier
                                    .weight(1f)
                                    .defaultMinSize(minHeight = 46.dp),
                                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 8.dp),
                            ) {
                                Icon(
                                    Icons.Rounded.Sms,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp),
                                )
                                Spacer(Modifier.width(4.dp))
                                Text(
                                    text = ticketShortLabel,
                                    maxLines = 1,
                                    softWrap = false,
                                    overflow = TextOverflow.Ellipsis,
                                    style = MaterialTheme.typography.labelMedium,
                                )
                            }
                        }
                    }

                    if (showReminderPicker && itinerary.transitLegs.isNotEmpty()) {
                        DepartureReminderCard(
                            selectedLeadMinutes = selectedReminderLeadMin,
                            feedbackText = reminderFeedbackText,
                            onSelectLeadMinutes = { leadMin ->
                                val isToggleOff = selectedReminderLeadMin == leadMin
                                if (!isToggleOff &&
                                    Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                                    ContextCompat.checkSelfPermission(
                                        context,
                                        Manifest.permission.POST_NOTIFICATIONS,
                                    ) != PackageManager.PERMISSION_GRANTED
                                ) {
                                    pendingReminderLeadMin = leadMin
                                    reminderPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                                } else {
                                    applyReminderSelection(leadMin)
                                }
                            },
                        )
                    }
                }
            }
        }
    }

    if (showSmsSheet && (smsTickets.isNotEmpty() || carrierApps.isNotEmpty())) {
        val sheetFareEstimate = remember(regionId, itinerary, smsTickets) {
            FareEstimateEngine.estimate(
                regionId = regionId,
                durationSec = itinerary.totalDurationSec,
                zoneIds = itinerary.zoneIds,
                smsTickets = smsTickets,
                isRailOnly = itinerary.transitLegs.isNotEmpty() &&
                    itinerary.transitLegs.all { it.routeType == RouteType.RAIL },
            )
        }
        SmsTicketSheet(
            smsTickets = smsTickets,
            itineraryDurationSec = itinerary.totalDurationSec,
            carrierApps = carrierApps,
            ticketPaymentHint = ticketPaymentHint,
            fareEstimate = sheetFareEstimate,
            onDismiss = { showSmsSheet = false },
        )
    }
}

@Composable
private fun LeaveNowBanner(
    status: LeaveNowStatus,
    hasLeadingWalk: Boolean,
) {
    val surface = MaterialTheme.colorScheme.surface
    val (bgColor, fgColor, icon, text) = when (status) {
        is LeaveNowStatus.LeaveIn -> {
            val base = when {
                !hasLeadingWalk -> stringResource(R.string.results_depart_in, status.minutes)
                status.walkMinutes > 0 -> stringResource(R.string.leave_now_in_with_walk, status.minutes, status.walkMinutes)
                else -> stringResource(R.string.leave_now_in_no_walk, status.minutes)
            }
            val full = when {
                status.delayMinutes > 0 ->
                    "$base ${stringResource(R.string.leave_now_in_delayed_suffix, status.delayMinutes).trimStart()}"
                status.delayMinutes < 0 ->
                    "$base • ${stringResource(dev.spojka.transit.core.ui.R.string.delay_early_min, abs(status.delayMinutes))}"
                else -> base
            }
            LeaveNowBannerSpec(
                bg = MaterialTheme.colorScheme.primaryContainer,
                fg = MaterialTheme.colorScheme.onPrimaryContainer,
                icon = Icons.Rounded.Schedule,
                text = full,
            )
        }
        is LeaveNowStatus.LeaveNow -> {
            val base = when {
                !hasLeadingWalk -> stringResource(R.string.results_depart_now)
                status.walkMinutes > 0 -> stringResource(R.string.leave_now_immediately_with_walk, status.walkMinutes)
                else -> stringResource(R.string.leave_now_immediately)
            }
            val full = when {
                status.delayMinutes > 0 ->
                    "$base ${stringResource(R.string.leave_now_in_delayed_suffix, status.delayMinutes).trimStart()}"
                status.delayMinutes < 0 ->
                    "$base • ${stringResource(dev.spojka.transit.core.ui.R.string.delay_early_min, abs(status.delayMinutes))}"
                else -> base
            }
            LeaveNowBannerSpec(
                bg = ContrastUtils.warningBannerBackground(),
                fg = Color.White,
                icon = if (hasLeadingWalk) {
                    Icons.AutoMirrored.Rounded.DirectionsWalk
                } else {
                    Icons.Rounded.Schedule
                },
                text = full,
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
        shape = RoundedCornerShape(16.dp),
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
        shape = RoundedCornerShape(16.dp),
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
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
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
    val fromDisplay = when (leg.fromName) {
        "Start", "Štart" -> stringResource(R.string.search_my_location)
        "Cieľ", "Cíl" -> stringResource(R.string.walk_placeholder_destination)
        else -> leg.fromName
    }
    val toDisplay = when (leg.toName) {
        "Start", "Štart" -> stringResource(R.string.search_my_location)
        "Cieľ", "Cíl" -> stringResource(R.string.walk_placeholder_destination)
        else -> leg.toName
    }

    TimelineConnectorNodeRow(
        leftLabel = GtfsTime.formatToDisplayTime(leg.startTimeSec),
        leftLabelColor = MaterialTheme.colorScheme.onSurfaceVariant,
        badgeContainerColor = MaterialTheme.colorScheme.surfaceContainerHighest,
        badgeContentColor = MaterialTheme.colorScheme.onSurfaceVariant,
        badgeIcon = Icons.AutoMirrored.Rounded.DirectionsWalk,
        dashedLineColor = MaterialTheme.colorScheme.outlineVariant,
    ) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    text = stringResource(R.string.detail_walk_step, leg.distanceMeters, mins),
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.weight(1f),
                )
                Text(
                    text = "${GtfsTime.formatToDisplayTime(leg.startTimeSec)}–${GtfsTime.formatToDisplayTime(leg.endTimeSec)}",
                    style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    softWrap = false,
                )
            }
            Text(
                text = "$fromDisplay → $toDisplay",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun TransferLegCard(
    leg: ItineraryLeg.TransferLeg,
    isSynchronizedNightHub: Boolean = false,
    isTrencinStationCorridor: Boolean = false,
    onNavigateToStop: (lat: Double, lon: Double, stopName: String) -> Unit,
) {
    val waitMin = ((leg.waitDurationSec + 30) / 60).coerceAtLeast(0)
    val nodeStyle = resolveTransferNodeVisualStyle(leg.transferRisk)
    val navLat = if (leg.toLat > 1.0 && leg.toLon > 1.0) leg.toLat else leg.fromLat
    val navLon = if (leg.toLat > 1.0 && leg.toLon > 1.0) leg.toLon else leg.fromLon
    val navName = leg.toStopName.ifBlank { leg.fromStopName }
    val hasValidCoords = navLat > 1.0 && navLon > 1.0
    var compassExpanded by remember(navName, navLat, navLon) { mutableStateOf(false) }

    TimelineConnectorNodeRow(
        leftLabel = stringResource(R.string.results_transfer_wait_min, waitMin),
        leftLabelColor = nodeStyle.accentTextColor,
        badgeContainerColor = nodeStyle.badgeContainerColor,
        badgeContentColor = nodeStyle.badgeContentColor,
        badgeIcon = if (leg.transferRisk == TransferRisk.MISSED) {
            Icons.Rounded.WarningAmber
        } else {
            Icons.Rounded.TransferWithinAStation
        },
        dashedLineColor = nodeStyle.dashedLineColor,
        expandedFooterContent = if (hasValidCoords && compassExpanded) {
            {
                PlatformCompassCard(
                    stopName = navName,
                    platformCode = null,
                    targetLat = navLat,
                    targetLon = navLon,
                )
            }
        } else {
            null
        },
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Text(
                    text = stringResource(R.string.detail_transfer_step, waitMin),
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = if (leg.transferRisk != TransferRisk.SAFE) FontWeight.Bold else FontWeight.SemiBold,
                    color = if (leg.transferRisk != TransferRisk.SAFE) {
                        nodeStyle.accentTextColor
                    } else {
                        MaterialTheme.colorScheme.onSurface
                    },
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
                if (leg.distanceMeters > 0 ||
                    leg.transferRisk != TransferRisk.SAFE ||
                    isSynchronizedNightHub ||
                    isTrencinStationCorridor
                ) {
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        if (isSynchronizedNightHub && leg.transferRisk != TransferRisk.MISSED) {
                            BrnoNightHubPill()
                        }
                        if (isTrencinStationCorridor && leg.transferRisk != TransferRisk.MISSED) {
                            TrencinStationCorridorPill()
                        }
                        if (leg.transferRisk != TransferRisk.SAFE) {
                            TransferRiskMicroPill(
                                risk = leg.transferRisk,
                                containerColor = nodeStyle.pillContainerColor,
                                contentColor = nodeStyle.pillContentColor,
                            )
                        }
                        if (leg.distanceMeters > 0) {
                            Surface(
                                shape = RoundedCornerShape(999.dp),
                                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                                contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                            ) {
                                Text(
                                    text = stringResource(
                                        R.string.results_transfer_walk_short,
                                        leg.distanceMeters,
                                    ),
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.Medium,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                                )
                            }
                        }
                    }
                }
            }
            if (hasValidCoords) {
                IconButton(
                    onClick = { compassExpanded = !compassExpanded },
                    modifier = Modifier.size(36.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Explore,
                        contentDescription = stringResource(R.string.compass_toggle_label),
                        tint = if (compassExpanded) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                        modifier = Modifier.size(20.dp),
                    )
                }
                IconButton(
                    onClick = { onNavigateToStop(navLat, navLon, navName) },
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

private fun shareEta(context: Context, itinerary: Itinerary, locale: SummaryLocale) {
    val text = ShareEtaFormatter.format(itinerary, locale)
    val intent = Intent(Intent.ACTION_SEND).apply {
        type = "text/plain"
        putExtra(Intent.EXTRA_TEXT, text)
    }
    context.startActivity(Intent.createChooser(intent, null))
}

@Composable
internal fun BrnoNightHubPill(modifier: Modifier = Modifier) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(999.dp),
        color = Color(0xFF1E3A8A),
        contentColor = Color(0xFFE0E7FF),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Icon(
                imageVector = Icons.Rounded.NightsStay,
                contentDescription = null,
                modifier = Modifier.size(13.dp),
            )
            Text(
                text = stringResource(R.string.detail_brno_night_hub_pill),
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.SemiBold,
            )
        }
    }
}

@Composable
private fun TrencinStationCorridorPill(modifier: Modifier = Modifier) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(999.dp),
        color = Color(0xFF0F766E),
        contentColor = Color(0xFFCCFBF1),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Icon(
                imageVector = Icons.AutoMirrored.Rounded.DirectionsWalk,
                contentDescription = null,
                modifier = Modifier.size(13.dp),
            )
            Text(
                text = stringResource(R.string.detail_trencin_station_corridor_pill),
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.SemiBold,
            )
        }
    }
}
