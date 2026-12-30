package dev.spojka.transit.feature.widget

import dev.spojka.transit.core.model.Departure
import dev.spojka.transit.core.model.RouteType
import dev.spojka.transit.core.model.Stop
import dev.spojka.transit.core.model.VehiclePosition
import dev.spojka.transit.core.model.VehiclePositionSource
import kotlinx.coroutines.delay
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException
import java.time.Clock
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.util.Locale

class WidgetDataLoaderTest {

    private val pragueZone: ZoneId = ZoneId.of("Europe/Prague")

    // Fixed clock: 2026-05-12 14:20:00 Europe/Prague (nowSec = 51_600)
    private val fixedClock: Clock = Clock.fixed(
        LocalDateTime.of(2026, 5, 12, 14, 20, 0).atZone(pragueZone).toInstant(),
        pragueZone,
    )

    private val sampleStop = Stop(
        stopId = "U1122Z1",
        stopName = "Hlavní nádraží",
        stopNameAscii = "hlavni nadrazi",
        lat = 49.1906,
        lon = 16.6129,
        platformCode = "1",
    )

    private val sampleBinding = WidgetStopBinding(
        regionId = "cz_brno_jmk",
        regionLabel = "Brno (IDS JMK)",
        stopId = sampleStop.stopId,
        stopName = sampleStop.stopName,
        platformCode = "1",
    )

    private val skLocale: Locale = Locale.forLanguageTag("sk")
    private val csLocale: Locale = Locale.forLanguageTag("cs")

    @Test
    fun formatCountdown_handlesUnderOneMinuteAndMinutesAndHours_skAndCs() {
        assertEquals("< 1 min", WidgetDataLoader.formatCountdown(-15))
        assertEquals("< 1 min", WidgetDataLoader.formatCountdown(0))
        assertEquals("< 1 min", WidgetDataLoader.formatCountdown(30))
        assertEquals("< 1 min", WidgetDataLoader.formatCountdown(59))
        assertEquals("o 1 min", WidgetDataLoader.formatCountdown(60))
        assertEquals("o 5 min", WidgetDataLoader.formatCountdown(300))
        assertEquals("o 1 h 5 min", WidgetDataLoader.formatCountdown(3900))
        assertEquals("o 2 h", WidgetDataLoader.formatCountdown(7200))

        // Czech locale
        assertEquals("< 1 min", WidgetDataLoader.formatCountdown(30, isCzech = true))
        assertEquals("za 5 min", WidgetDataLoader.formatCountdown(300, isCzech = true))
        assertEquals("za 1 h 5 min", WidgetDataLoader.formatCountdown(3900, isCzech = true))
        assertEquals("za 2 h", WidgetDataLoader.formatCountdown(7200, isCzech = true))
    }

    @Test
    fun formatDelay_formatsLateOnTimeEarlyAndScheduled_skAndCs() {
        assertEquals("+4 min" to WidgetDelayStatus.LATE, WidgetDataLoader.formatDelay(240, isRealtime = true))
        assertEquals("Načas" to WidgetDelayStatus.ON_TIME, WidgetDataLoader.formatDelay(0, isRealtime = true))
        assertEquals("Načas" to WidgetDelayStatus.ON_TIME, WidgetDataLoader.formatDelay(20, isRealtime = true))
        assertEquals("-1 min" to WidgetDelayStatus.EARLY, WidgetDataLoader.formatDelay(-60, isRealtime = true))
        assertEquals("Plán" to WidgetDelayStatus.SCHEDULED, WidgetDataLoader.formatDelay(null, isRealtime = false))
        assertEquals("Plán" to WidgetDelayStatus.SCHEDULED, WidgetDataLoader.formatDelay(180, isRealtime = false))

        // Czech locale
        assertEquals("+4 min" to WidgetDelayStatus.LATE, WidgetDataLoader.formatDelay(240, isRealtime = true, isCzech = true))
        assertEquals("Včas" to WidgetDelayStatus.ON_TIME, WidgetDataLoader.formatDelay(0, isRealtime = true, isCzech = true))
        assertEquals("-1 min" to WidgetDelayStatus.EARLY, WidgetDataLoader.formatDelay(-60, isRealtime = true, isCzech = true))
        assertEquals("JŘ" to WidgetDelayStatus.SCHEDULED, WidgetDataLoader.formatDelay(null, isRealtime = false, isCzech = true))
    }

    @Test
    fun load_usesCzechFormattingWhenLocaleIsCs() = runTest {
        val nowSec = 14 * 3600 + 20 * 60
        val departures = listOf(
            sampleDeparture("T_ON", "1", RouteType.TRAM, "Řečkovice", nowSec + 300),
            sampleDeparture("T_PLAN", "8", RouteType.TRAM, "Líšeň", nowSec + 600),
        )
        val liveVehicles = listOf(
            liveVehicle(tripId = "T_ON", line = "1", headsign = "Řečkovice", delaySec = 0),
        )

        val loader = WidgetDataLoader(
            scheduleSource = FakeScheduleSource(
                installedRegions = setOf("cz_brno_jmk"),
                stopInfo = sampleStopInfo(),
                departures = departures,
            ),
            realtimeSource = FakeRealtimeSource { _, _ -> liveVehicles },
            clock = fixedClock,
            localeProvider = { csLocale },
        )

        val ready = loader.load(sampleBinding) as WidgetUiState.Ready
        assertEquals("za 5 min", ready.departures[0].countdownLabel)
        assertEquals("Včas", ready.departures[0].delayLabel)
        assertEquals("za 10 min", ready.departures[1].countdownLabel)
        assertEquals("JŘ", ready.departures[1].delayLabel)
    }

    @Test
    fun load_queriesAllGroupedPlatformStopIdsAndOmitsSinglePlatformLabel() = runTest {
        val nowSec = 14 * 3600 + 20 * 60
        val fakeSchedule = FakeScheduleSource(
            installedRegions = setOf("cz_brno_jmk"),
            stopInfo = sampleStopInfo(),
            departures = listOf(
                sampleDeparture("T1", "1", RouteType.TRAM, "Bystrc", nowSec + 180),
                sampleDeparture("T2", "12", RouteType.TRAM, "Komárov", nowSec + 300),
            ),
        )
        val multiPlatformBinding = WidgetStopBinding(
            regionId = "cz_brno_jmk",
            regionLabel = "Brno (IDS JMK)",
            stopId = "U1122Z1",
            stopName = "Hlavní nádraží",
            platformCode = null,
            stopIds = listOf("U1122Z1", "U1122Z2", "U1122Z3"),
        )

        val loader = WidgetDataLoader(
            scheduleSource = fakeSchedule,
            clock = fixedClock,
            localeProvider = { skLocale },
        )

        val ready = loader.load(multiPlatformBinding) as WidgetUiState.Ready
        assertEquals(listOf("U1122Z1", "U1122Z2", "U1122Z3"), fakeSchedule.lastQueriedStopIds)
        assertEquals(null, ready.platformLabel)
        assertEquals(2, ready.departures.size)
    }

    @Test
    fun load_limitsToMaxFourUpcomingDeparturesAndFormatsFields() = runTest {
        val nowSec = 14 * 3600 + 20 * 60 // 14:20:00
        val departures = (0 until 8).map { idx ->
            sampleDeparture(
                tripId = "T$idx",
                routeShortName = "${idx + 1}",
                routeType = RouteType.TRAM,
                headsign = "Dest $idx",
                scheduledSec = nowSec + idx * 120 + 30, // 14:20:30, 14:22:30, ...
            )
        }

        val loader = WidgetDataLoader(
            scheduleSource = FakeScheduleSource(
                installedRegions = setOf("cz_brno_jmk"),
                stopInfo = sampleStopInfo(),
                departures = departures,
            ),
            realtimeSource = null,
            clock = fixedClock,
            localeProvider = { skLocale },
        )

        val state = loader.load(sampleBinding)
        assertTrue(state is WidgetUiState.Ready)
        val ready = state as WidgetUiState.Ready

        assertEquals(4, ready.departures.size)
        assertEquals("Hlavní nádraží", ready.stopName)
        assertEquals("14:20", ready.lastRefreshedLabel)
        assertFalse(ready.isLiveData)

        // First departure is 30 seconds away -> "< 1 min"
        assertEquals("1", ready.departures[0].routeShortName)
        assertEquals("< 1 min", ready.departures[0].countdownLabel)
        assertEquals("14:20", ready.departures[0].exactTimeLabel)
        assertEquals("Plán", ready.departures[0].delayLabel)

        // Third departure is 4m30s away -> "o 4 min"
        assertEquals("3", ready.departures[2].routeShortName)
        assertEquals("o 4 min", ready.departures[2].countdownLabel)
        assertEquals("14:24", ready.departures[2].exactTimeLabel)
    }

    @Test
    fun load_overlaysRealtimeDelaysAndReordersByEffectiveDeparture() = runTest {
        val nowSec = 14 * 3600 + 20 * 60 // 14:20:00
        val departures = listOf(
            // Scheduled at 14:22 (+4 min delay -> effective 14:26, "o 6 min")
            sampleDeparture("T_LATE", "1", RouteType.TRAM, "Řečkovice", nowSec + 120),
            // Scheduled at 14:25 (on time -> effective 14:25, "o 5 min")
            sampleDeparture("T_ONTIME", "8", RouteType.TRAM, "Líšeň", nowSec + 300),
            // Scheduled at 14:25 (-1 min early -> effective 14:24, "o 4 min")
            sampleDeparture("T_EARLY", "67", RouteType.BUS, "Jundrov", nowSec + 300),
        )

        val liveVehicles = listOf(
            liveVehicle(tripId = "T_LATE", line = "1", headsign = "Řečkovice", delaySec = 240),
            liveVehicle(tripId = "T_ONTIME", line = "8", headsign = "Líšeň", delaySec = 0),
            liveVehicle(tripId = "T_EARLY", line = "67", headsign = "Jundrov", delaySec = -60),
        )

        val loader = WidgetDataLoader(
            scheduleSource = FakeScheduleSource(
                installedRegions = setOf("cz_brno_jmk"),
                stopInfo = sampleStopInfo(),
                departures = departures,
            ),
            realtimeSource = FakeRealtimeSource { _, _ -> liveVehicles },
            clock = fixedClock,
            localeProvider = { skLocale },
        )

        val state = loader.load(sampleBinding) as WidgetUiState.Ready
        assertTrue(state.isLiveData)
        assertEquals(3, state.departures.size)

        // Sorted by adjusted departure: T_EARLY (14:24), T_ONTIME (14:25), T_LATE (14:26)
        assertEquals("T_EARLY", state.departures[0].tripId)
        assertEquals("o 4 min", state.departures[0].countdownLabel)
        assertEquals("-1 min", state.departures[0].delayLabel)
        assertEquals(WidgetDelayStatus.EARLY, state.departures[0].delayStatus)

        assertEquals("T_ONTIME", state.departures[1].tripId)
        assertEquals("o 5 min", state.departures[1].countdownLabel)
        assertEquals("Načas", state.departures[1].delayLabel)
        assertEquals(WidgetDelayStatus.ON_TIME, state.departures[1].delayStatus)

        assertEquals("T_LATE", state.departures[2].tripId)
        assertEquals("o 6 min", state.departures[2].countdownLabel)
        assertEquals("14:22", state.departures[2].exactTimeLabel)
        assertEquals("+4 min", state.departures[2].delayLabel)
        assertEquals(WidgetDelayStatus.LATE, state.departures[2].delayStatus)
    }

    @Test
    fun load_fallsBackToOfflineScheduleWhenRealtimeThrows() = runTest {
        val nowSec = 14 * 3600 + 20 * 60
        val departures = listOf(
            sampleDeparture("T1", "12", RouteType.TRAM, "Technologický park", nowSec + 300),
            sampleDeparture("T2", "44", RouteType.BUS, "Kounicova", nowSec + 600),
        )

        val loader = WidgetDataLoader(
            scheduleSource = FakeScheduleSource(
                installedRegions = setOf("cz_brno_jmk"),
                stopInfo = sampleStopInfo(),
                departures = departures,
            ),
            realtimeSource = FakeRealtimeSource { _, _ ->
                throw IOException("Network unreachable")
            },
            clock = fixedClock,
            localeProvider = { skLocale },
        )

        val state = loader.load(sampleBinding)
        assertTrue(state is WidgetUiState.Ready)
        val ready = state as WidgetUiState.Ready

        assertEquals(2, ready.departures.size)
        assertFalse(ready.isLiveData)
        assertEquals("o 5 min", ready.departures[0].countdownLabel)
        assertEquals("Plán", ready.departures[0].delayLabel)
        assertEquals(WidgetDelayStatus.SCHEDULED, ready.departures[0].delayStatus)
    }

    @Test
    fun load_fallsBackToOfflineScheduleWhenRealtimeTimesOut() = runTest {
        val nowSec = 14 * 3600 + 20 * 60
        val departures = listOf(
            sampleDeparture("T1", "1", RouteType.TRAM, "Bystrc", nowSec + 300),
        )

        val loader = WidgetDataLoader(
            scheduleSource = FakeScheduleSource(
                installedRegions = setOf("cz_brno_jmk"),
                stopInfo = sampleStopInfo(),
                departures = departures,
            ),
            realtimeSource = FakeRealtimeSource { _, _ ->
                delay(5_000L)
                emptyList()
            },
            clock = fixedClock,
            realtimeTimeoutMs = 100L,
            localeProvider = { skLocale },
        )

        val state = loader.load(sampleBinding) as WidgetUiState.Ready
        assertEquals(1, state.departures.size)
        assertFalse(state.isLiveData)
        assertEquals("Plán", state.departures[0].delayLabel)
    }

    @Test
    fun load_returnsEmptyRegionStateWhenNoRegionInstalled() = runTest {
        val loader = WidgetDataLoader(
            scheduleSource = FakeScheduleSource(
                installedRegions = emptySet(),
                stopInfo = null,
                departures = emptyList(),
            ),
            clock = fixedClock,
        )

        assertEquals(WidgetUiState.NoRegionInstalled, loader.load(sampleBinding))
        assertEquals(WidgetUiState.NoRegionInstalled, loader.load(null))
    }

    @Test
    fun load_returnsNoRegionInstalledWhenBoundRegionWasDeleted() = runTest {
        val loader = WidgetDataLoader(
            scheduleSource = FakeScheduleSource(
                installedRegions = setOf("sk_trencin_tsk"),
                stopInfo = null,
                departures = emptyList(),
            ),
            clock = fixedClock,
        )

        assertEquals(WidgetUiState.NoRegionInstalled, loader.load(sampleBinding))
    }

    @Test
    fun load_returnsNoStopSelectedWhenRegionInstalledButUnconfigured() = runTest {
        val loader = WidgetDataLoader(
            scheduleSource = FakeScheduleSource(
                installedRegions = setOf("cz_brno_jmk"),
                stopInfo = sampleStopInfo(),
                departures = emptyList(),
            ),
            clock = fixedClock,
        )

        assertEquals(WidgetUiState.NoStopSelected, loader.load(null))
    }

    @Test
    fun deepLinkUri_matchesAppDepartureRouteFormat() {
        assertEquals(
            "spojka://departures/cz_brno_jmk/U1122Z1",
            WidgetDeepLinks.buildDepartureUriString("cz_brno_jmk", "U1122Z1"),
        )
        assertEquals(
            "spojka://departures/sk_trencin_tsk/STOP%201",
            WidgetDeepLinks.buildDepartureUriString("sk_trencin_tsk", "STOP 1"),
        )
    }

    private fun sampleStopInfo() = WidgetStopInfo(
        stop = sampleStop,
        allStopIds = listOf(sampleStop.stopId),
        timezoneId = "Europe/Prague",
        regionLabel = "Brno (IDS JMK)",
    )

    private fun sampleDeparture(
        tripId: String,
        routeShortName: String,
        routeType: RouteType,
        headsign: String,
        scheduledSec: Int,
    ) = Departure(
        tripId = tripId,
        routeId = "R_$routeShortName",
        routeShortName = routeShortName,
        routeType = routeType,
        headsign = headsign,
        stopId = sampleStop.stopId,
        platformCode = "1",
        scheduledDepartureSec = scheduledSec,
        serviceDate = 20260512,
        effectiveTimeSec = scheduledSec,
    )

    private fun liveVehicle(
        tripId: String,
        line: String,
        headsign: String,
        delaySec: Int,
    ) = VehiclePosition(
        vehicleId = "V_$tripId",
        regionId = "cz_brno_jmk",
        routeShortName = line,
        tripId = tripId,
        headsign = headsign,
        lat = 49.19,
        lon = 16.61,
        delaySeconds = delaySec,
        source = VehiclePositionSource.LIVE_GPS,
        timestampEpochMs = 1_778_588_400_000L,
    )

    private class FakeScheduleSource(
        private val installedRegions: Set<String>,
        private val stopInfo: WidgetStopInfo?,
        private val departures: List<Departure>,
    ) : WidgetScheduleSource {
        var lastQueriedStopIds: List<String> = emptyList()

        override suspend fun getInstalledRegionIds(): Set<String> = installedRegions

        override suspend fun resolveStop(
            regionId: String,
            stopId: String,
            boundStopIds: List<String>,
            singlePlatformOnly: Boolean,
        ): WidgetStopInfo? =
            stopInfo?.takeIf { it.stop.stopId == stopId }

        override suspend fun loadDepartures(
            regionId: String,
            stopIds: Collection<String>,
            serviceDate: LocalDate,
            nowSec: Int,
            limit: Int,
        ): List<Departure> {
            lastQueriedStopIds = stopIds.toList()
            return departures.take(limit)
        }
    }

    private class FakeRealtimeSource(
        private val provider: suspend (String, Set<String>) -> List<VehiclePosition>,
    ) : WidgetRealtimeSource {
        override suspend fun getLiveVehicles(
            regionId: String,
            routeShortNames: Set<String>,
        ): List<VehiclePosition> = provider(regionId, routeShortNames)
    }
}
