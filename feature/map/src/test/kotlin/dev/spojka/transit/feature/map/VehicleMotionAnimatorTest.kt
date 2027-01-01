package dev.spojka.transit.feature.map

import dev.spojka.transit.core.model.RouteType
import dev.spojka.transit.core.model.VehiclePosition
import dev.spojka.transit.core.model.VehiclePositionSource
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class VehicleMotionAnimatorTest {

    private fun vehicle(
        id: String = "v1",
        lat: Double,
        lon: Double,
        bearing: Float? = null,
        source: VehiclePositionSource = VehiclePositionSource.LIVE_GPS,
    ): VehiclePosition = VehiclePosition(
        vehicleId = id,
        regionId = "cz_brno_jmk",
        routeShortName = "1",
        routeType = RouteType.TRAM,
        lat = lat,
        lon = lon,
        bearing = bearing,
        source = source,
        timestampEpochMs = 1_000L,
    )

    @Test
    fun `interpolates lat lon smoothly between consecutive polls`() {
        val animator = VehicleMotionAnimator(transitionDurationMs = 5_000L)
        animator.submitPoll(listOf(vehicle(lat = 49.1900, lon = 16.6000, bearing = 90f)), nowMs = 1_000L)
        animator.submitPoll(listOf(vehicle(lat = 49.1920, lon = 16.6040, bearing = 110f)), nowMs = 6_000L)

        assertTrue(animator.hasActiveTransitions(nowMs = 6_000L))
        assertTrue(animator.hasActiveTransitions(nowMs = 8_500L))

        val mid = animator.sampleAt(nowMs = 8_500L).single()
        assertEquals(49.1910, mid.lat, 1e-6)
        assertEquals(16.6020, mid.lon, 1e-6)
        assertEquals(100f, mid.bearing!!, 0.05f)

        val end = animator.sampleAt(nowMs = 11_000L).single()
        assertEquals(49.1920, end.lat, 1e-6)
        assertEquals(16.6040, end.lon, 1e-6)
        assertEquals(110f, end.bearing!!, 0.05f)
        assertFalse(animator.hasActiveTransitions(nowMs = 11_000L))

        // Clamps cleanly past transition duration
        val after = animator.sampleAt(nowMs = 20_000L).single()
        assertEquals(49.1920, after.lat, 1e-6)
        assertEquals(16.6040, after.lon, 1e-6)
    }

    @Test
    fun `bearing shortest-angle wrap-around interpolates 355 to 5 through 0 degrees`() {
        val animator = VehicleMotionAnimator(transitionDurationMs = 1_000L)
        animator.submitPoll(listOf(vehicle(lat = 49.1900, lon = 16.6000, bearing = 355f)), nowMs = 0L)
        animator.submitPoll(listOf(vehicle(lat = 49.1905, lon = 16.6005, bearing = 5f)), nowMs = 1_000L)

        val at30 = animator.sampleAt(nowMs = 1_300L).single()
        assertEquals(358f, at30.bearing!!, 0.05f)

        val at50 = animator.sampleAt(nowMs = 1_500L).single()
        assertEquals(0f, at50.bearing!!, 0.05f)

        val at80 = animator.sampleAt(nowMs = 1_800L).single()
        assertEquals(3f, at80.bearing!!, 0.05f)
    }

    @Test
    fun `bearing shortest-angle wrap-around interpolates 5 to 355 counter-clockwise through 0`() {
        assertEquals(0f, VehicleMotionAnimator.interpolateAngleDegrees(5f, 355f, 0.5f), 0.05f)
        assertEquals(357f, VehicleMotionAnimator.interpolateAngleDegrees(5f, 355f, 0.8f), 0.05f)
        assertEquals(2f, VehicleMotionAnimator.interpolateAngleDegrees(5f, 355f, 0.3f), 0.05f)
    }

    @Test
    fun `mid-transition poll smoothly continues from interpolated position`() {
        val animator = VehicleMotionAnimator(transitionDurationMs = 4_000L)
        animator.submitPoll(listOf(vehicle(lat = 49.1900, lon = 16.6000, bearing = 0f)), nowMs = 0L)
        animator.submitPoll(listOf(vehicle(lat = 49.1940, lon = 16.6000, bearing = 0f)), nowMs = 1_000L)

        // At t = 3000 (halfway through 1000..5000), vehicle is at 49.1920
        // New poll arrives targeting 49.1960
        animator.submitPoll(listOf(vehicle(lat = 49.1960, lon = 16.6000, bearing = 0f)), nowMs = 3_000L)

        val immediate = animator.sampleAt(nowMs = 3_000L).single()
        assertEquals(49.1920, immediate.lat, 1e-6)

        val halfSecondSegment = animator.sampleAt(nowMs = 5_000L).single()
        assertEquals(49.1940, halfSecondSegment.lat, 1e-6)
    }

    @Test
    fun `snaps immediately on large teleport jumps and drops stale or invalid vehicles`() {
        val animator = VehicleMotionAnimator(transitionDurationMs = 5_000L, maxSmoothJumpMeters = 1_000.0)
        animator.submitPoll(
            listOf(
                vehicle(id = "v1", lat = 49.1900, lon = 16.6000, bearing = 45f),
                vehicle(id = "stale", lat = 49.1950, lon = 16.6100, bearing = 90f),
                vehicle(id = "sentinel", lat = -1.0, lon = -1.0, bearing = 0f),
            ),
            nowMs = 0L,
        )
        assertEquals(2, animator.sampleAt(0L).size)

        // Jump v1 by ~10km -> should snap immediately rather than interpolating
        animator.submitPoll(
            listOf(vehicle(id = "v1", lat = 49.2900, lon = 16.6000, bearing = 180f)),
            nowMs = 5_000L,
        )

        val sampled = animator.sampleAt(nowMs = 5_000L)
        assertEquals(1, sampled.size)
        assertEquals("v1", sampled.single().vehicle.vehicleId)
        assertEquals(49.2900, sampled.single().lat, 1e-6)
        assertFalse(animator.hasActiveTransitions(5_000L))
    }

    @Test
    fun `snapImmediately moves existing vehicles straight to new gps position`() {
        val animator = VehicleMotionAnimator(transitionDurationMs = 900L)
        animator.submitPoll(listOf(vehicle(lat = 49.1900, lon = 16.6000, bearing = 90f)), nowMs = 0L)
        animator.submitPoll(
            vehicles = listOf(vehicle(lat = 49.1925, lon = 16.6030, bearing = 120f)),
            nowMs = 1_000L,
            snapImmediately = true,
        )

        assertFalse(animator.hasActiveTransitions(nowMs = 1_000L))
        val snapped = animator.sampleAt(nowMs = 1_000L).single()
        assertEquals(49.1925, snapped.lat, 1e-6)
        assertEquals(16.6030, snapped.lon, 1e-6)
        assertEquals(120f, snapped.bearing!!, 0.05f)
    }
}
