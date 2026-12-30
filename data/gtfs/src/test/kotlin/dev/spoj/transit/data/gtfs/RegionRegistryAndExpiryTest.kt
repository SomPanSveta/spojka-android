package dev.spoj.transit.data.gtfs

import dev.spoj.transit.core.model.InstalledRegionInfo
import dev.spoj.transit.core.model.RegionCapability
import dev.spoj.transit.core.model.RegionDataStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class RegionRegistryAndExpiryTest {

    @Test
    fun `RegionRegistry exposes Brno and Trencin as enabled launch regions and matches coordinates`() {
        val registry = RegionRegistry()

        val enabledIds = registry.enabledRegions().map { it.id }.toSet()
        assertEquals(setOf(RegionRegistry.REGION_BRNO_JMK, RegionRegistry.REGION_TRENCIN_TSK), enabledIds)

        val brno = registry.getById(RegionRegistry.REGION_BRNO_JMK)
        assertNotNull(brno)
        assertTrue(brno!!.supports(RegionCapability.SERVICE_ALERTS))
        assertTrue(brno.supports(RegionCapability.SCHEDULE_INTERPOLATION))

        val trencin = registry.getById(RegionRegistry.REGION_TRENCIN_TSK)
        assertNotNull(trencin)
        assertFalse(trencin!!.supports(RegionCapability.LIVE_GPS))
        assertTrue(trencin.supports(RegionCapability.SCHEDULE_INTERPOLATION))

        // Brno city center coordinates
        val brnoHits = registry.findByCoordinates(49.1951, 16.6068)
        assertEquals(RegionRegistry.REGION_BRNO_JMK, brnoHits.first().id)

        // Trencin city center coordinates
        val trencinHits = registry.findByCoordinates(48.8945, 18.0444)
        assertEquals(RegionRegistry.REGION_TRENCIN_TSK, trencinHits.first().id)
    }

    @Test
    fun `RegionExpiryHelper flags ready, 3-day expiring-soon warning, and expired states`() {
        val today = LocalDate.of(2026, 12, 30)

        fun installedWithValidTo(validTo: Int) = InstalledRegionInfo(
            regionId = "cz_brno_jmk",
            version = "v1",
            dbPath = "/tmp/region_cz_brno_jmk.db",
            schemaVersion = 1,
            validFrom = 20261201,
            validTo = validTo,
            installedAtEpochMs = 0L,
            sourceEtag = null,
            sourceLastModified = null,
            sourceContentLength = null,
            dbSha256 = null,
            sizeBytes = 100L,
            isActive = true,
        )

        val ready = RegionExpiryHelper.assess(installedWithValidTo(20270115), today)
        assertEquals(RegionDataStatus.READY, ready.status)
        assertFalse(ready.needsWarning)

        val expiring = RegionExpiryHelper.assess(installedWithValidTo(20270101), today, warningDays = 3)
        assertEquals(RegionDataStatus.EXPIRING_SOON, expiring.status)
        assertEquals(2L, expiring.daysRemaining)
        assertTrue(expiring.needsWarning)

        val expired = RegionExpiryHelper.assess(installedWithValidTo(20261229), today)
        assertEquals(RegionDataStatus.EXPIRED, expired.status)
        assertEquals(-1L, expired.daysRemaining)
        assertTrue(expired.needsWarning)
    }
}
