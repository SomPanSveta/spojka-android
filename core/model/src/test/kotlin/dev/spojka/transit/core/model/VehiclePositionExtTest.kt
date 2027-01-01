package dev.spojka.transit.core.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class VehiclePositionExtTest {

    private fun vehicle(
        id: String,
        tripId: String?,
        delay: Int?,
        source: VehiclePositionSource = VehiclePositionSource.LIVE_GPS,
    ) = VehiclePosition(
        vehicleId = id,
        regionId = "r",
        routeShortName = "1",
        tripId = tripId,
        lat = 49.0,
        lon = 17.0,
        delaySeconds = delay,
        source = source,
        timestampEpochMs = 0L,
    )

    @Test
    fun `associateByTripId skips null and blank trip ids and keeps last duplicate`() {
        val list = listOf(
            vehicle("a", "T1", 10),
            vehicle("b", null, 5),
            vehicle("c", "  ", 5),
            vehicle("d", "T1", 99),
            vehicle("e", "T2", null),
        )
        val map = list.associateByTripId()
        assertEquals(setOf("T1", "T2"), map.keys)
        assertEquals("d", map.getValue("T1").vehicleId)
    }

    @Test
    fun `liveGpsDelaysByTripId requires live GPS, trip id and delay`() {
        val list = listOf(
            vehicle("a", "T1", 120),
            vehicle("b", "T2", null),
            vehicle("c", null, 60),
            vehicle("d", "T3", 30, VehiclePositionSource.SCHEDULE_ESTIMATED),
            vehicle("e", "", 15),
        )
        assertEquals(mapOf("T1" to 120), list.liveGpsDelaysByTripId())
        assertTrue(emptyList<VehiclePosition>().liveGpsDelaysByTripId().isEmpty())
    }
}
