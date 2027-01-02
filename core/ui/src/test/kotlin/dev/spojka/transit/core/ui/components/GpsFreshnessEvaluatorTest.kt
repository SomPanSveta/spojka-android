package dev.spojka.transit.core.ui.components

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class GpsFreshnessEvaluatorTest {

    @Test
    fun `null or zero timestamp returns null`() {
        assertNull(GpsFreshnessEvaluator.evaluate(null, nowEpochMs = 1_000_000L))
        assertNull(GpsFreshnessEvaluator.evaluate(0L, nowEpochMs = 1_000_000L))
        assertNull(GpsFreshnessEvaluator.evaluate(-500L, nowEpochMs = 1_000_000L))
    }

    @Test
    fun `fresh telemetry up to 120 seconds is classified as FRESH`() {
        val now = 1_700_000_000_000L
        val fresh10s = GpsFreshnessEvaluator.evaluate(now - 10_000L, now)!!
        assertEquals(GpsFreshnessStatus.FRESH, fresh10s.status)
        assertEquals(10L, fresh10s.ageSeconds)

        val fresh120s = GpsFreshnessEvaluator.evaluate(now - 120_000L, now)!!
        assertEquals(GpsFreshnessStatus.FRESH, fresh120s.status)
        assertEquals(120L, fresh120s.ageSeconds)
    }

    @Test
    fun `telemetry between 121 and 300 seconds is classified as STALE`() {
        val now = 1_700_000_000_000L
        val stale = GpsFreshnessEvaluator.evaluate(now - 185_000L, now)!!
        assertEquals(GpsFreshnessStatus.STALE, stale.status)
        assertEquals(3L, stale.ageMinutes)
    }

    @Test
    fun `telemetry older than 300 seconds is classified as VERY_STALE`() {
        val now = 1_700_000_000_000L
        val veryStale = GpsFreshnessEvaluator.evaluate(now - 420_000L, now)!!
        assertEquals(GpsFreshnessStatus.VERY_STALE, veryStale.status)
        assertEquals(7L, veryStale.ageMinutes)
    }

    @Test
    fun `future timestamp clamps age to zero and returns FRESH`() {
        val now = 1_700_000_000_000L
        val future = GpsFreshnessEvaluator.evaluate(now + 25_000L, now)!!
        assertEquals(GpsFreshnessStatus.FRESH, future.status)
        assertEquals(0L, future.ageSeconds)
    }
}
