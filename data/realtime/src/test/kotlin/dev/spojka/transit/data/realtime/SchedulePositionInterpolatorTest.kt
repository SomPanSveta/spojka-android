package dev.spojka.transit.data.realtime

import dev.spojka.transit.core.model.RouteType
import dev.spojka.transit.core.model.ShapePoint
import dev.spojka.transit.core.model.Stop
import dev.spojka.transit.core.model.StopTime
import dev.spojka.transit.core.model.VehiclePositionSource
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SchedulePositionInterpolatorTest {

    private val stopA = Stop("A", "Trenčín, AS", "trencin, as", 48.8950, 18.0500)
    private val stopB = Stop("B", "Trenčín, Hasičská", "trencin, hasicska", 48.8950, 18.0700)
    private val stopTimes = listOf(
        StopTime("T1", 1, "A", arrivalSec = 28_800, departureSec = 28_860, shapeDistTraveled = 0.0),
        StopTime("T1", 2, "B", arrivalSec = 29_160, departureSec = 29_160, shapeDistTraveled = 2.0),
    )

    @Test
    fun `interpolates smoothly along shape polyline using shape_dist_traveled`() {
        val shapes = listOf(
            ShapePoint("SHP1", 1, 48.8950, 18.0500, 0.0),
            ShapePoint("SHP1", 2, 48.9050, 18.0600, 1.0), // midpoint detours north
            ShapePoint("SHP1", 3, 48.8950, 18.0700, 2.0),
        )
        val input = TripInterpolationInput(
            tripId = "T1",
            regionId = "sk_trencin_tsk",
            routeShortName = "309418",
            routeId = "R1",
            routeType = RouteType.BUS,
            headsign = "Hasičská",
            isLowFloor = true,
            stopTimes = stopTimes,
            stopsById = mapOf("A" to stopA, "B" to stopB),
            shapePoints = shapes,
        )

        // Exact halfway between 28860 and 29160 is 29010 -> shape_dist = 1.0 -> vertex (48.9050, 18.0600)
        val pos = SchedulePositionInterpolator.interpolateTrip(input, currentTimeSec = 29_010, nowEpochMs = 1_000L)
        assertNotNull(pos)
        assertEquals(VehiclePositionSource.SCHEDULE_ESTIMATED, pos!!.source)
        assertEquals(48.9050, pos.lat, 1e-4)
        assertEquals(18.0600, pos.lon, 1e-4)
        assertEquals(0.5, pos.progressFraction!!, 1e-6)
        assertEquals("B", pos.nextStopId)
        assertEquals("Trenčín, Hasičská", pos.nextStopName)
        assertFalse(pos.isAtStop)
        assertNotNull(pos.bearing)
    }

    @Test
    fun `falls back to straight-line stop-to-stop interpolation when shapes are absent (Brno)`() {
        val input = TripInterpolationInput(
            tripId = "BRNO_T1",
            regionId = "cz_brno_jmk",
            routeShortName = "1",
            routeId = "R1",
            routeType = RouteType.TRAM,
            headsign = "Bystrc",
            isLowFloor = true,
            stopTimes = stopTimes.map { it.copy(shapeDistTraveled = null) },
            stopsById = mapOf("A" to stopA, "B" to stopB),
            shapePoints = emptyList(),
        )

        val pos = SchedulePositionInterpolator.interpolateTrip(input, currentTimeSec = 29_010)
        assertNotNull(pos)
        assertEquals(VehiclePositionSource.SCHEDULE_ESTIMATED, pos!!.source)
        assertEquals(48.8950, pos.lat, 1e-5)
        assertEquals(18.0600, pos.lon, 1e-5)
        // Due East bearing ~ 90 degrees
        assertEquals(90f, pos.bearing!!, 2f)
    }

    @Test
    fun `reports dwelling at stop and skips out-of-range or sentinel coordinates`() {
        val input = TripInterpolationInput(
            tripId = "T1",
            regionId = "sk_trencin_tsk",
            routeShortName = "309418",
            routeId = "R1",
            routeType = RouteType.BUS,
            headsign = "Hasičská",
            isLowFloor = null,
            stopTimes = stopTimes,
            stopsById = mapOf("A" to stopA, "B" to stopB),
        )

        val dwelling = SchedulePositionInterpolator.interpolateTrip(input, currentTimeSec = 28_830)
        assertNotNull(dwelling)
        assertTrue(dwelling!!.isAtStop)
        assertEquals(stopA.lat, dwelling.lat, 1e-6)
        assertEquals("B", dwelling.nextStopId)

        assertNull(SchedulePositionInterpolator.interpolateTrip(input, currentTimeSec = 28_000))
        assertNull(SchedulePositionInterpolator.interpolateTrip(input, currentTimeSec = 30_000))

        // Sentinel (-1.0, -1.0) stop must return null instead of invalid Atlantic marker
        val sentinelInput = input.copy(
            stopsById = mapOf("A" to stopA.copy(lat = -1.0, lon = -1.0), "B" to stopB),
        )
        assertNull(SchedulePositionInterpolator.interpolateTrip(sentinelInput, currentTimeSec = 29_010))
    }
}
