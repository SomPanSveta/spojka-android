package dev.spojka.transit.feature.search

import dev.spojka.transit.core.model.RouteType
import dev.spojka.transit.core.routing.ItineraryLeg
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class StarredTripsStoreTest {

    private class InMemoryPersistence(
        var stored: String? = null,
    ) : StarredTripsPersistence {
        override fun readRaw(): String? = stored
        override fun writeRaw(raw: String) {
            stored = raw
        }
    }

    private fun sampleTrip(
        regionId: String = "sk_rail",
        routeShortName: String = "Ex 602",
        routeType: RouteType = RouteType.RAIL,
        headsign: String = "Košice",
        boardStopId: String = "stop_ba_hl",
        boardStopName: String = "Bratislava hl. st.",
        scheduledDepartureSec: Int = 8 * 3600 + 15 * 60,
    ): StarredTrip = StarredTrip(
        id = StarredTrip.buildId(regionId, routeShortName, boardStopId, scheduledDepartureSec),
        regionId = regionId,
        routeShortName = routeShortName,
        routeType = routeType,
        headsign = headsign,
        boardStopId = boardStopId,
        boardStopName = boardStopName,
        scheduledDepartureSec = scheduledDepartureSec,
    )

    @Test
    fun addAndDedupeKeepsSingleEntryAndUpdatesStateFlow() {
        val persistence = InMemoryPersistence()
        val store = StarredTripsStore(persistence)
        val trip = sampleTrip()

        assertTrue(store.add(trip))
        assertEquals(1, store.trips.value.size)
        assertTrue(store.isStarred(trip.id))

        // Adding the same trip again deduplicates instead of creating a second row
        assertFalse(store.add(trip.copy(headsign = "Košice hl. st.")))
        assertEquals(1, store.trips.value.size)
        assertEquals("Košice hl. st.", store.trips.value.first().headsign)
    }

    @Test
    fun toggleAddsAndRemovesTrip() {
        val store = StarredTripsStore(InMemoryPersistence())
        val trip = sampleTrip(routeShortName = "Os 3012", headsign = "Trnava")

        assertTrue(store.toggle(trip))
        assertTrue(store.isStarred(trip.id))
        assertEquals(1, store.getAll().size)

        assertFalse(store.toggle(trip))
        assertFalse(store.isStarred(trip.id))
        assertTrue(store.getAll().isEmpty())
    }

    @Test
    fun persistenceReloadRestoresSavedTripsAcrossInstances() {
        val persistence = InMemoryPersistence()
        val firstStore = StarredTripsStore(persistence)
        val train = sampleTrip(regionId = "sk_rail", routeShortName = "Ex 602", routeType = RouteType.RAIL)
        val tram = sampleTrip(
            regionId = "sk_ba",
            routeShortName = "4",
            routeType = RouteType.TRAM,
            headsign = "Zlaté piesky",
            boardStopId = "stop_kam_nam",
            boardStopName = "Kamenné nám.",
            scheduledDepartureSec = 7 * 3600 + 42 * 60,
        )

        firstStore.add(train)
        firstStore.add(tram)

        // New instance backed by the same persisted payload
        val reloadedStore = StarredTripsStore(persistence)
        assertEquals(listOf(tram, train), reloadedStore.getAll())
        assertEquals(listOf(train), reloadedStore.getForRegion("sk_rail"))
        assertEquals(listOf(tram), reloadedStore.getForRegion("sk_ba"))
    }

    @Test
    fun serializeAndDeserializeHandlesSpecialCharactersAndMalformedLines() {
        val tricky = StarredTrip(
            id = "sk_ba|n34|stop\\1\tid|86400",
            regionId = "sk_ba",
            routeShortName = "N34",
            routeType = RouteType.BUS,
            headsign = "Patrónka\t/ Hlavná\nstanica\\2",
            boardStopId = "stop\\1\tid",
            boardStopName = "Hodžovo nám.\r(A)",
            scheduledDepartureSec = 86_400,
        )
        val serialized = StarredTripsStore.serialize(listOf(tricky))
        val parsed = StarredTripsStore.deserialize(serialized)
        assertEquals(listOf(tricky), parsed)

        // Malformed lines and duplicate IDs are safely ignored
        val corrupted = serialized + "corrupted\tline\n" + serialized.substringAfter('\n')
        val recovered = StarredTripsStore.deserialize(corrupted)
        assertEquals(listOf(tricky), recovered)
        assertTrue(StarredTripsStore.deserialize(null).isEmpty())
        assertTrue(StarredTripsStore.deserialize("unknown_header\nfoo\tbar").isEmpty())
    }

    @Test
    fun fromTransitLegBuildsStableIdAndFallbackHeadsign() {
        val leg = ItineraryLeg.TransitLeg(
            tripId = "trip_123",
            routeId = "r_ex602",
            routeShortName = "Ex 602",
            routeType = RouteType.RAIL,
            headsign = "",
            fromStopId = "stop_ba",
            fromStopName = "Bratislava hl. st.",
            toStopId = "stop_ke",
            toStopName = "Košice",
            startTimeSec = 8 * 3600 + 20 * 60,
            endTimeSec = 13 * 3600 + 30 * 60,
            scheduledStartTimeSec = 8 * 3600 + 15 * 60,
        )
        val starred = StarredTrip.fromTransitLeg("sk_rail", leg)
        assertEquals("sk_rail|ex 602|stop_ba|29700", starred.id)
        assertEquals("Košice", starred.headsign)
        assertEquals(29_700, starred.scheduledDepartureSec)
        assertEquals(RouteType.RAIL, starred.routeType)
    }

    @Test
    fun transportModeHeuristicsInferRailSubwayTramAndBus() {
        assertEquals(
            RouteType.RAIL,
            TransportModeHeuristics.inferForPinnedRoute("sk_rail", "Bratislava", "Žilina"),
        )
        assertEquals(
            RouteType.RAIL,
            TransportModeHeuristics.inferForPinnedRoute("sk_ba", "Bratislava hl. st.", "Petržalka"),
        )
        assertEquals(
            RouteType.SUBWAY,
            TransportModeHeuristics.inferForPinnedRoute("cz_praha", "Muzeum (Metro)", "Florenc"),
        )
        assertEquals(
            RouteType.TRAM,
            TransportModeHeuristics.inferForPinnedRoute("sk_ba", "Električka Račianske mýto", "Centrum"),
        )
        assertEquals(
            RouteType.BUS,
            TransportModeHeuristics.inferForPinnedRoute("sk_ba", "Autobusová stanica Nivy", "Letisko"),
        )
        assertEquals(
            RouteType.RAIL,
            TransportModeHeuristics.inferForStopName("Praha hl. n.", "cz_praha"),
        )
        assertNull(TransportModeHeuristics.inferForStopName("Hodžovo nám.", "sk_ba"))
    }
}
