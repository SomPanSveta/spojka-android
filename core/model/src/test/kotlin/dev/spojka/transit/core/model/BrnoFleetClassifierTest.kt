package dev.spojka.transit.core.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class BrnoFleetClassifierTest {

    private fun liveBrnoVehicle(
        id: String,
        type: RouteType,
        regionId: String = "cz_brno_jmk",
        source: VehiclePositionSource = VehiclePositionSource.LIVE_GPS,
    ) = VehiclePosition(
        vehicleId = id,
        regionId = regionId,
        routeShortName = "1",
        routeType = type,
        lat = 49.1951,
        lon = 16.6068,
        source = source,
        timestampEpochMs = 1_700_000_000_000L,
    )

    @Test
    fun `classifies air-conditioned Brno trams, trolleybuses, and buses`() {
        val tram45t = BrnoFleetClassifier.classify(liveBrnoVehicle("1765", RouteType.TRAM))
        assertNotNull(tram45t)
        assertEquals("Škoda 45T ForCity Smart", tram45t!!.modelName)
        assertTrue(tram45t.hasAirConditioning)

        val drak = BrnoFleetClassifier.classify(liveBrnoVehicle("1830", RouteType.TRAM))
        assertNotNull(drak)
        assertEquals("EVO2 Drak", drak!!.modelName)
        assertTrue(drak.hasAirConditioning)

        val trolley32tr = BrnoFleetClassifier.classify(liveBrnoVehicle("3325", RouteType.TROLLEYBUS))
        assertNotNull(trolley32tr)
        assertEquals("Škoda 32Tr", trolley32tr!!.modelName)
        assertTrue(trolley32tr.hasAirConditioning)

        val trolley27tr = BrnoFleetClassifier.classify(liveBrnoVehicle("3615", RouteType.TROLLEYBUS))
        assertNotNull(trolley27tr)
        assertEquals("Škoda 27Tr", trolley27tr!!.modelName)
        assertTrue(trolley27tr.hasAirConditioning)

        val busCng = BrnoFleetClassifier.classify(liveBrnoVehicle("7042", RouteType.BUS))
        assertNotNull(busCng)
        assertEquals("Iveco Urbanway 12M CNG", busCng!!.modelName)
        assertTrue(busCng.hasAirConditioning)
    }

    @Test
    fun `classifies non-AC Brno trams and ignores non-Brno or schedule-estimated vehicles`() {
        val tram13t = BrnoFleetClassifier.classify(liveBrnoVehicle("1920", RouteType.TRAM))
        assertNotNull(tram13t)
        assertEquals("Škoda 13T", tram13t!!.modelName)
        assertFalse(tram13t.hasAirConditioning)

        val kt8 = BrnoFleetClassifier.classify(liveBrnoVehicle("1710", RouteType.TRAM))
        assertNotNull(kt8)
        assertEquals("Tatra KT8D5R.N2", kt8!!.modelName)
        assertFalse(kt8.hasAirConditioning)

        // Schedule-estimated and non-Brno vehicles must not be classified as DPMB fleet.
        assertNull(
            BrnoFleetClassifier.classify(
                liveBrnoVehicle("1765", RouteType.TRAM, source = VehiclePositionSource.SCHEDULE_ESTIMATED),
            ),
        )
        assertNull(
            BrnoFleetClassifier.classify(
                liveBrnoVehicle("1765", RouteType.TRAM, regionId = "cz_praha_pid"),
            ),
        )
        assertNull(BrnoFleetClassifier.classifyFleetNumber("est_1765", RouteType.TRAM))
    }
}
