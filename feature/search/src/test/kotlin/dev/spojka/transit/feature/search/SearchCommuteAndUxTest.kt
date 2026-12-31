package dev.spojka.transit.feature.search

import dev.spojka.transit.core.database.meta.CommuteWatchEntity
import dev.spojka.transit.core.model.ElevatorOutage
import dev.spojka.transit.core.model.RouteType
import dev.spojka.transit.core.model.ServiceAlert
import dev.spojka.transit.core.routing.Itinerary
import dev.spojka.transit.core.routing.ItineraryLeg
import dev.spojka.transit.core.routing.RealtimeTripStatus
import dev.spojka.transit.core.routing.RoutingSource
import dev.spojka.transit.core.routing.TransferRisk
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class SearchCommuteAndUxTest {

    private fun transitItinerary(
        walkDurationSec: Int = 360,
        departureSec: Int = 36_600, // 10:10
        arrivalSec: Int = 37_800,   // 10:30
        delaySeconds: Int? = null,
        hasCanceledLeg: Boolean = false,
        hasAtRiskTransfer: Boolean = false,
        transferRisk: TransferRisk = TransferRisk.SAFE,
        fromStopName: String = "Muzeum - A",
        toStopName: String = "Hlavní nádraží",
    ): Itinerary {
        val legs = buildList {
            if (walkDurationSec > 0) {
                add(
                    ItineraryLeg.WalkLeg(
                        fromName = "Domov",
                        fromLat = 50.075,
                        fromLon = 14.430,
                        toName = fromStopName,
                        toLat = 50.079,
                        toLon = 14.431,
                        distanceMeters = 450,
                        startTimeSec = departureSec - walkDurationSec,
                        endTimeSec = departureSec,
                    )
                )
            }
            add(
                ItineraryLeg.TransitLeg(
                    tripId = "T1",
                    routeId = "RA",
                    routeShortName = "A",
                    routeType = RouteType.SUBWAY,
                    headsign = "Nemocnice Motol",
                    fromStopId = "S1",
                    fromStopName = fromStopName,
                    toStopId = "S2",
                    toStopName = toStopName,
                    startTimeSec = departureSec,
                    endTimeSec = arrivalSec,
                    delaySeconds = delaySeconds,
                    realtimeStatus = if (hasCanceledLeg) RealtimeTripStatus.CANCELED else RealtimeTripStatus.LIVE,
                    transferRisk = transferRisk,
                )
            )
        }
        return Itinerary(
            legs = legs,
            departureTimeSec = departureSec - walkDurationSec,
            arrivalTimeSec = arrivalSec,
            totalWalkMeters = if (walkDurationSec > 0) 450 else 0,
            transferCount = 0,
            source = RoutingSource.LOCAL_RAPTOR,
            hasCanceledLeg = hasCanceledLeg,
            hasAtRiskTransfer = hasAtRiskTransfer,
        )
    }

    // --- LeaveNowCalculator ---

    @Test
    fun `LeaveNowCalculator computes LeaveIn with walk duration, safety buffer, and live delay`() {
        // First transit departs at 10:10 (36_600), leading walk = 6 min (360s), safety buffer = 2 min (120s)
        // -> leaveAt = 10:02 (36_120). At 09:58 (35_880), 4 min remain to leave.
        val itinerary = transitItinerary(walkDurationSec = 360, departureSec = 36_600, delaySeconds = 180)
        val status = LeaveNowCalculator.evaluate(itinerary, nowSec = 35_880, safetyBufferSec = 120)

        assertEquals(
            LeaveNowStatus.LeaveIn(minutes = 4, walkMinutes = 6, delayMinutes = 3),
            status,
        )
    }

    @Test
    fun `LeaveNowCalculator transitions to LeaveNow, MissedDeparture, and AlreadyBoarded cleanly`() {
        val itinerary = transitItinerary(walkDurationSec = 360, departureSec = 36_600, arrivalSec = 37_800)

        // At 10:02 (leaveAt = 36_120) -> LeaveNow
        assertEquals(
            LeaveNowStatus.LeaveNow(walkMinutes = 6, delayMinutes = 0),
            LeaveNowCalculator.evaluate(itinerary, nowSec = 36_120),
        )

        // At 10:08 (walking window before 10:10 departure) -> still LeaveNow
        assertEquals(
            LeaveNowStatus.LeaveNow(walkMinutes = 6, delayMinutes = 0),
            LeaveNowCalculator.evaluate(itinerary, nowSec = 36_480),
        )

        // At 10:11 (after departure, not boarded) -> MissedDeparture
        assertEquals(
            LeaveNowStatus.MissedDeparture,
            LeaveNowCalculator.evaluate(itinerary, nowSec = 36_660, isBoarded = false),
        )

        // At 10:15 (mid-trip, user tapped Trip Companion / boarded) -> AlreadyBoarded
        assertEquals(
            LeaveNowStatus.AlreadyBoarded,
            LeaveNowCalculator.evaluate(itinerary, nowSec = 36_900, isBoarded = true),
        )

        // At 10:35 (past arrival even if boarded) -> MissedDeparture
        assertEquals(
            LeaveNowStatus.MissedDeparture,
            LeaveNowCalculator.evaluate(itinerary, nowSec = 38_100, isBoarded = true),
        )

        // Walk-only itinerary returns null
        val walkOnly = Itinerary(
            legs = listOf(
                ItineraryLeg.WalkLeg("A", 49.19, 16.61, "B", 49.20, 16.62, 300, 36_000, 36_240)
            ),
            departureTimeSec = 36_000,
            arrivalTimeSec = 36_240,
            totalWalkMeters = 300,
            transferCount = 0,
            source = RoutingSource.LOCAL_RAPTOR,
        )
        assertNull(LeaveNowCalculator.evaluate(walkOnly, nowSec = 35_900))
    }

    // --- CommuteWatchEvaluator ---

    @Test
    fun `CommuteWatchEvaluator enforces weekday bitmask, lead window, enabled flag, and daily dedupe`() {
        val watch = CommuteWatchEntity(
            pinnedRouteId = 42L,
            regionId = "cz_brno_jmk",
            label = "Domov → Práca",
            departureMinutesOfDay = 7 * 60 + 30, // 07:30 = 450
            daysOfWeekMask = CommuteWatchEvaluator.WEEKDAYS_MASK, // Mon..Fri (31)
            leadMinutes = 20, // window [07:10..07:30] = [430..450]
            delayThresholdMinutes = 4,
            enabled = true,
            lastNotifiedDateIso = null,
        )

        val wednesday = LocalDate.of(2026, 12, 30) // Wednesday
        val saturday = LocalDate.of(2027, 1, 2)    // Saturday
        val sunday = LocalDate.of(2027, 1, 3)      // Sunday

        // Inside window on Wednesday (inclusive boundaries 430 and 450)
        assertTrue(CommuteWatchEvaluator.isWatchDue(watch, wednesday, nowMinutesOfDay = 430))
        assertTrue(CommuteWatchEvaluator.isWatchDue(watch, wednesday, nowMinutesOfDay = 442))
        assertTrue(CommuteWatchEvaluator.isWatchDue(watch, wednesday, nowMinutesOfDay = 450))

        // Outside window
        assertFalse(CommuteWatchEvaluator.isWatchDue(watch, wednesday, nowMinutesOfDay = 429))
        assertFalse(CommuteWatchEvaluator.isWatchDue(watch, wednesday, nowMinutesOfDay = 451))

        // Weekend skipped for Po–Pi mask, enabled for EVERY_DAY_MASK
        assertFalse(CommuteWatchEvaluator.isWatchDue(watch, saturday, nowMinutesOfDay = 440))
        assertFalse(CommuteWatchEvaluator.isWatchDue(watch, sunday, nowMinutesOfDay = 440))
        val dailyWatch = watch.copy(daysOfWeekMask = CommuteWatchEvaluator.EVERY_DAY_MASK)
        assertTrue(CommuteWatchEvaluator.isWatchDue(dailyWatch, sunday, nowMinutesOfDay = 440))

        // Disabled watch never due
        assertFalse(CommuteWatchEvaluator.isWatchDue(watch.copy(enabled = false), wednesday, nowMinutesOfDay = 440))

        // Already notified today -> skipped; notified yesterday -> allowed
        assertFalse(
            CommuteWatchEvaluator.isWatchDue(
                watch.copy(lastNotifiedDateIso = "2026-12-30"),
                wednesday,
                nowMinutesOfDay = 440,
            )
        )
        assertTrue(
            CommuteWatchEvaluator.isWatchDue(
                watch.copy(lastNotifiedDateIso = "2026-12-29"),
                wednesday,
                nowMinutesOfDay = 440,
            )
        )
    }

    @Test
    fun `CommuteWatchEvaluator triggers on canceled leg, at-risk transfer, delay threshold, or matching alert`() {
        val watch = CommuteWatchEntity(
            pinnedRouteId = 1L,
            regionId = "cz_praha_pid",
            label = "Muzeum → Motol",
            departureMinutesOfDay = 450,
            delayThresholdMinutes = 4,
        )

        val unrelatedAlert = ServiceAlert("A9", "cz_praha_pid", "Tram 22", "Detour", affectedRouteShortNames = listOf("22"))
        val matchingAlert = ServiceAlert("A1", "cz_praha_pid", "Metro A", "Porucha", affectedRouteShortNames = listOf("A"))

        // Clean trip (+3 min < 4 min threshold, no relevant alerts) -> silent
        val clean = CommuteWatchEvaluator.evaluateRoute(
            watch = watch,
            itinerary = transitItinerary(delaySeconds = 180),
            alerts = listOf(unrelatedAlert),
        )
        assertFalse(clean.shouldNotify)
        assertEquals(3, clean.maxDelayMinutes)

        // Delay >= threshold (+4 min) -> notify
        val delayed = CommuteWatchEvaluator.evaluateRoute(
            watch = watch,
            itinerary = transitItinerary(delaySeconds = 240),
            alerts = emptyList(),
        )
        assertTrue(delayed.shouldNotify)
        assertEquals(4, delayed.maxDelayMinutes)

        // Canceled leg -> notify
        val canceled = CommuteWatchEvaluator.evaluateRoute(
            watch = watch,
            itinerary = transitItinerary(hasCanceledLeg = true),
            alerts = emptyList(),
        )
        assertTrue(canceled.shouldNotify)
        assertTrue(canceled.hasCanceledLeg)

        // At-risk transfer -> notify
        val risky = CommuteWatchEvaluator.evaluateRoute(
            watch = watch,
            itinerary = transitItinerary(hasAtRiskTransfer = true, transferRisk = TransferRisk.TIGHT),
            alerts = emptyList(),
        )
        assertTrue(risky.shouldNotify)
        assertTrue(risky.hasAtRiskTransfer)

        // Relevant service alert on line A -> notify
        val alerted = CommuteWatchEvaluator.evaluateRoute(
            watch = watch,
            itinerary = transitItinerary(delaySeconds = 0),
            alerts = listOf(unrelatedAlert, matchingAlert),
        )
        assertTrue(alerted.shouldNotify)
        assertEquals(listOf("A1"), alerted.relevantAlerts.map { it.id })
    }

    // --- CompassGuidanceMath ---

    @Test
    fun `CompassGuidanceMath computes relative arrow angles and wraparound-safe smoothing`() {
        // Facing North (0), target East (90) -> arrow right (90)
        assertEquals(90f, CompassGuidanceMath.relativeArrowAngle(0f, 90f), 0.01f)
        // Facing East (90), target East (90) -> arrow straight ahead (0)
        assertEquals(0f, CompassGuidanceMath.relativeArrowAngle(90f, 90f), 0.01f)
        // Facing East (90), target North (0) -> arrow left (270)
        assertEquals(270f, CompassGuidanceMath.relativeArrowAngle(90f, 0f), 0.01f)
        // Wraparound angles (-90 == 270)
        assertEquals(180f, CompassGuidanceMath.relativeArrowAngle(270f, 90f), 0.01f)
        assertEquals(20f, CompassGuidanceMath.relativeArrowAngle(350f, 10f), 0.01f)

        // Shortest-arc smoothing across 0/360 seam (355 -> 5 is +10 deg, alpha 0.2 -> 357)
        assertEquals(357f, CompassGuidanceMath.smoothAngle(355f, 5f, alpha = 0.2f), 0.01f)
        // Reverse seam (5 -> 355 is -10 deg, alpha 0.2 -> 3)
        assertEquals(3f, CompassGuidanceMath.smoothAngle(5f, 355f, alpha = 0.2f), 0.01f)
    }

    // --- ItineraryElevatorOutageMatcher ---

    @Test
    fun `ItineraryElevatorOutageMatcher matches boarding and alighting stops diacritic-insensitively`() {
        val itinerary = transitItinerary(fromStopName = "Muzeum - A", toStopName = "Hlavní nádraží")
        val outages = listOf(
            ElevatorOutage("o1", "Muzeum", "Výtah mimo provoz"),
            ElevatorOutage("o2", "Hlavni nadrazi", "Plošina porucha"),
            ElevatorOutage("o3", "Anděl", "Omezení provozu"),
        )
        val matched = ItineraryElevatorOutageMatcher.matchForItinerary(itinerary, outages)
        assertEquals(listOf("o1", "o2"), matched.map { it.id })
    }

    @Test
    fun `QuickSuggestionsBuilder buildContextual prioritizes Work in morning, Home in afternoon, and top 3 frequent history`() {
        val home = dev.spojka.transit.core.model.PinnedShortcut(
            id = 1L,
            type = dev.spojka.transit.core.model.ShortcutType.HOME,
            label = "Domov",
            regionId = "cz_brno_jmk",
            stopId = "S_HOME",
            stopName = "Šmahova",
            lat = 49.178,
            lon = 16.685,
        )
        val work = dev.spojka.transit.core.model.PinnedShortcut(
            id = 2L,
            type = dev.spojka.transit.core.model.ShortcutType.WORK,
            label = "Práca",
            regionId = "cz_brno_jmk",
            stopId = "S_WORK",
            stopName = "Česká",
            lat = 49.197,
            lon = 16.605,
        )
        val history = listOf(
            dev.spojka.transit.core.model.SearchHistoryEntry(1, "cz_brno_jmk", "A → Hlavní nádraží", "S_HL", "Hlavní nádraží", 100L),
            dev.spojka.transit.core.model.SearchHistoryEntry(2, "cz_brno_jmk", "A → Hlavní nádraží", "S_HL", "Hlavní nádraží", 400L),
            dev.spojka.transit.core.model.SearchHistoryEntry(3, "cz_brno_jmk", "A → Mendlovo náměstí", "S_MENDL", "Mendlovo náměstí", 300L),
            dev.spojka.transit.core.model.SearchHistoryEntry(4, "cz_brno_jmk", "A → Semilasso", "S_SEMI", "Semilasso", 200L),
            dev.spojka.transit.core.model.SearchHistoryEntry(5, "cz_brno_jmk", "A → Česká", "S_WORK", "Česká", 500L), // deduplicated against Work
        )

        val morning = QuickSuggestionsBuilder.buildContextual(
            isDestinationField = true,
            hourOfDay = 8,
            activeRegionId = "cz_brno_jmk",
            homeShortcut = home,
            workShortcut = work,
            homeLabel = "Domov",
            workLabel = "Práca",
            searchHistory = history,
            favoriteCards = emptyList(),
            nearbyStops = emptyList(),
            excludePlace = dev.spojka.transit.core.routing.RoutePlace.StopPlace("S_HOME", "Šmahova", 49.178, 16.685),
            maxItems = 6,
        )
        // Origin (Šmahova / Domov) is excluded, Work comes first in morning, then frequent history ordered by count/recency
        assertEquals(listOf("Práca", "Hlavní nádraží", "Mendlovo náměstí", "Semilasso"), morning.map { it.label })

        val afternoon = QuickSuggestionsBuilder.buildContextual(
            isDestinationField = true,
            hourOfDay = 17,
            activeRegionId = "cz_brno_jmk",
            homeShortcut = home,
            workShortcut = work,
            homeLabel = "Domov",
            workLabel = "Práca",
            searchHistory = history,
            favoriteCards = emptyList(),
            nearbyStops = emptyList(),
            excludePlace = null,
            maxItems = 6,
        )
        assertEquals("Domov", afternoon[0].label)
        assertEquals("Práca", afternoon[1].label)
    }

    @Test
    fun `StopDistanceFormatter formats meters and kilometers cleanly`() {
        val near = StopDistanceFormatter.formatDistance(49.1950, 16.6070, 49.1972, 16.6070)
        assertTrue("Expected meters format, got $near", near != null && near.endsWith(" m"))

        val far = StopDistanceFormatter.formatDistance(49.1950, 16.6070, 49.2200, 16.6070)
        assertTrue("Expected km format, got $far", far != null && far.endsWith(" km"))

        val invalid = StopDistanceFormatter.formatDistance(49.1950, 16.6070, 0.0, 0.0)
        assertEquals(null, invalid)
    }
}
