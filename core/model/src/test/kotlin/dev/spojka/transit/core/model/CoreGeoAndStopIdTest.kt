package dev.spojka.transit.core.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class CoreGeoAndStopIdTest {

    @Test
    fun `GtfsStopIdNormalizer strips KORDIS leading zeros without regex and preserves non-KORDIS IDs`() {
        assertEquals("U1664Z1", GtfsStopIdNormalizer.normalize("U01664Z01"))
        assertEquals("U1664Z1", GtfsStopIdNormalizer.normalize("  u001664z001 "))
        assertEquals("U0Z0", GtfsStopIdNormalizer.normalize("U000Z00"))

        // Already normalized instance returns exact same reference (zero allocation fast path)
        val alreadyCanonical = "U1664Z1"
        assertSame(alreadyCanonical, GtfsStopIdNormalizer.normalize(alreadyCanonical))

        // Non-KORDIS stop IDs remain untouched
        assertEquals("U1664Z1P", GtfsStopIdNormalizer.normalize("U1664Z1P"))
        assertEquals("STOP_123", GtfsStopIdNormalizer.normalize("STOP_123"))
        assertEquals("", GtfsStopIdNormalizer.normalize("   "))
        assertEquals("", GtfsStopIdNormalizer.normalize(null))

        assertTrue(GtfsStopIdNormalizer.areEquivalent("U01664Z01", "U1664Z1"))
        assertFalse(GtfsStopIdNormalizer.areEquivalent("U01664Z01", "U1664Z2"))
        assertEquals(listOf("U01664Z01", "U1664Z1"), GtfsStopIdNormalizer.candidateIds("U01664Z01"))
        assertEquals(listOf("U1664Z1"), GtfsStopIdNormalizer.candidateIds("U1664Z1"))
    }

    @Test
    fun `GeoCoordinates rejects sentinels and computes accurate distance and bearing`() {
        assertTrue(GeoCoordinates.isValid(49.1905, 16.6130))
        assertFalse(GeoCoordinates.isValid(-1.0, -1.0))
        assertFalse(GeoCoordinates.isValid(0.0, 0.0))
        assertFalse(GeoCoordinates.isValid(Double.NaN, 16.61))
        assertFalse(GeoCoordinates.isValid(95.0, 16.61))

        // Brno Hlavní nádraží -> Česká (~950 m)
        val dist = GeoCoordinates.haversineMeters(49.1905, 16.6130, 49.1976, 16.6056)
        assertTrue("Expected ~950m, got $dist", dist in 900.0..1000.0)

        val bearingNorth = GeoCoordinates.bearingDegrees(49.1900, 16.6100, 49.2000, 16.6100)
        assertEquals(0f, bearingNorth, 0.5f)
        assertEquals("S", GeoCoordinates.cardinalLabel(bearingNorth))
        assertEquals("V", GeoCoordinates.cardinalLabel(90f))
        assertEquals("J", GeoCoordinates.cardinalLabel(180f))
        assertEquals("Z", GeoCoordinates.cardinalLabel(270f))
    }
}
