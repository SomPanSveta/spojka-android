package dev.spojka.transit.feature.search

import dev.spojka.transit.core.model.Departure
import dev.spojka.transit.core.model.RouteType
import dev.spojka.transit.core.model.Stop
import dev.spojka.transit.core.routing.Itinerary
import dev.spojka.transit.core.routing.ItineraryLeg
import dev.spojka.transit.core.routing.RoutePlace
import dev.spojka.transit.core.routing.RouteQuery
import dev.spojka.transit.core.routing.RoutingPreferences
import dev.spojka.transit.core.routing.RoutingSource
import dev.spojka.transit.core.routing.TransferRisk
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.LocalDate

class TransferRescueAndRadarTest {

    @Test
    fun `transfer rescue resolver finds disrupted transfer stop and builds mid-journey query`() {
        val leg1 = ItineraryLeg.TransitLeg(
            routeId = "R33",
            routeShortName = "33",
            routeType = RouteType.TROLLEYBUS,
            tripId = "T1",
            headsign = "Hlavní nádraží",
            fromStopId = "S_START",
            fromStopName = "Slatina",
            fromLat = 49.18,
            fromLon = 16.68,
            toStopId = "S_HLAVNI",
            toStopName = "Hlavní nádraží",
            toLat = 49.1905,
            toLon = 16.6129,
            startTimeSec = 8 * 3600,
            endTimeSec = 8 * 3600 + 900,
            delaySeconds = 300, // +5 min late
            transferRisk = TransferRisk.SAFE,
        )
        val transferLeg = ItineraryLeg.TransferLeg(
            fromStopId = "S_HLAVNI",
            fromStopName = "Hlavní nádraží",
            toStopId = "S_HLAVNI_2",
            toStopName = "Hlavní nádraží",
            startTimeSec = 8 * 3600 + 900,
            endTimeSec = 8 * 3600 + 1080,
            distanceMeters = 60,
            transferRisk = TransferRisk.MISSED,
        )
        val leg2 = ItineraryLeg.TransitLeg(
            routeId = "R12",
            routeShortName = "12",
            routeType = RouteType.TRAM,
            tripId = "T2",
            headsign = "Technologický park",
            fromStopId = "S_HLAVNI_2",
            fromStopName = "Hlavní nádraží",
            fromLat = 49.1905,
            fromLon = 16.6129,
            toStopId = "S_DEST",
            toStopName = "Česká",
            toLat = 49.197,
            toLon = 16.605,
            startTimeSec = 8 * 3600 + 1080,
            endTimeSec = 8 * 3600 + 1440,
            transferRisk = TransferRisk.MISSED,
        )
        val itinerary = Itinerary(
            legs = listOf(leg1, transferLeg, leg2),
            departureTimeSec = leg1.startTimeSec,
            arrivalTimeSec = leg2.endTimeSec,
            transferCount = 1,
            totalWalkMeters = 60,
            source = RoutingSource.LOCAL_RAPTOR,
            hasAtRiskTransfer = true,
        )

        val target = TransferRescueResolver.findDisruptedTransfer(itinerary)
        assertNotNull(target)
        assertEquals("S_HLAVNI", target!!.stopId)
        assertEquals("Hlavní nádraží", target.stopName)
        assertEquals(8 * 3600 + 1200, target.delayedArrivalSec) // 8:15 + 5 min = 8:20

        val baseQuery = RouteQuery(
            regionId = "cz_brno_jmk",
            origin = RoutePlace.StopPlace("S_START", "Slatina", 49.18, 16.68),
            destination = RoutePlace.StopPlace("S_DEST", "Česká", 49.197, 16.605),
            serviceDate = LocalDate.of(2026, 12, 31),
            departureTimeSec = 8 * 3600,
            preferences = RoutingPreferences(minTransferTimeSec = 120),
        )
        val rescue = TransferRescueResolver.buildRescueQuery(
            baseQuery = baseQuery,
            itinerary = itinerary,
            serviceDate = LocalDate.of(2026, 12, 31),
            nowDate = LocalDate.of(2026, 12, 31),
            nowSec = 8 * 3600 + 600,
        )
        assertNotNull(rescue)
        val rescueOrigin = rescue!!.origin as RoutePlace.StopPlace
        assertEquals("S_HLAVNI", rescueOrigin.stopId)
        assertEquals(8 * 3600 + 1320, rescue.departureTimeSec) // 8:20 + 2 min minTransferTime
    }

    @Test
    fun `transfer rescue resolver returns null for safe itinerary`() {
        val safeLeg = ItineraryLeg.TransitLeg(
            routeId = "R1",
            routeShortName = "1",
            routeType = RouteType.TRAM,
            tripId = "T1",
            headsign = "Řečkovice",
            fromStopId = "S1",
            fromStopName = "A",
            fromLat = 49.19,
            fromLon = 16.60,
            toStopId = "S2",
            toStopName = "B",
            toLat = 49.20,
            toLon = 16.60,
            startTimeSec = 8 * 3600,
            endTimeSec = 8 * 3600 + 600,
            transferRisk = TransferRisk.SAFE,
        )
        val safeItinerary = Itinerary(
            legs = listOf(safeLeg),
            departureTimeSec = safeLeg.startTimeSec,
            arrivalTimeSec = safeLeg.endTimeSec,
            transferCount = 0,
            totalWalkMeters = 0,
            source = RoutingSource.LOCAL_RAPTOR,
        )
        assertNull(TransferRescueResolver.findDisruptedTransfer(safeItinerary))
    }

    @Test
    fun `nearby radar builder sorts by soonest departure and deduplicates same line and headsign`() {
        val stopA = Stop("S1", "Česká", "ceska", 49.197, 16.605)
        val stopB = Stop("S2", "Komenského nám.", "komenskeho nam", 49.198, 16.602)

        fun snippet(line: String, headsign: String, min: Int, delaySec: Int? = null): HomeDepartureSnippet {
            val depTimeSec = 30_000 + min * 60
            return HomeDepartureSnippet(
                departure = Departure(
                    tripId = "T_${line}_$min",
                    routeId = "R_$line",
                    routeShortName = line,
                    routeType = RouteType.TRAM,
                    headsign = headsign,
                    stopId = "S1",
                    scheduledDepartureSec = depTimeSec,
                    effectiveTimeSec = depTimeSec + (delaySec ?: 0),
                    serviceDate = 20261231,
                ),
                liveEffectiveTimeSec = depTimeSec + (delaySec ?: 0),
                delaySeconds = delaySec,
                isRealtime = delaySec != null,
                countdownMinutes = min,
            )
        }

        val cards = listOf(
            NearbyStopCardUiModel(
                stop = stopA,
                distanceMeters = 120,
                bearingDegrees = 45f,
                compassLabel = "SV",
                nextDepartures = listOf(
                    snippet("9", "Juliánov", 6, delaySec = 120),
                    snippet("4", "Babická", 2, delaySec = 0),
                ),
            ),
            NearbyStopCardUiModel(
                stop = stopB,
                distanceMeters = 260,
                bearingDegrees = 90f,
                compassLabel = "V",
                nextDepartures = listOf(
                    snippet("4", "Babická", 5, delaySec = 0), // duplicate of sooner 4 -> Babická
                    snippet("12", "Komárov", 1, delaySec = 180),
                ),
            ),
        )

        val items = NearbyRadarBuilder.build(cards, maxItems = 6)
        assertEquals(3, items.size)
        assertEquals("12", items[0].routeShortName)
        assertEquals(1, items[0].countdownMinutes)
        assertEquals(3, items[0].delayMinutes)
        assertEquals("4", items[1].routeShortName)
        assertEquals(2, items[1].countdownMinutes)
        assertEquals("9", items[2].routeShortName)
        assertEquals(6, items[2].countdownMinutes)
    }
}
