package dev.spojka.transit.data.gtfs

import dev.spojka.transit.core.model.InstalledRegionInfo
import dev.spojka.transit.core.model.RegionCapability
import dev.spojka.transit.core.model.RegionDataStatus
import dev.spojka.transit.core.model.SmartTariffRecommender
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class RegionRegistryAndExpiryTest {

    @Test
    fun `RegionRegistry exposes all 10 CZ SK enabled regions, live GTFS-RT feeds, SMS tickets, and coordinate matching`() {
        val registry = RegionRegistry()

        val enabledIds = registry.enabledRegions().map { it.id }.toSet()
        assertEquals(10, enabledIds.size)
        assertEquals(
            setOf(
                RegionRegistry.REGION_BRNO_JMK,
                RegionRegistry.REGION_TRENCIN_TSK,
                RegionRegistry.REGION_CZ_PRAHA_PID,
                RegionRegistry.REGION_CZ_NATIONAL_RAIL,
                RegionRegistry.REGION_CZ_NATIONAL_BUS,
                RegionRegistry.REGION_SK_NATIONAL_RAIL,
                RegionRegistry.REGION_SK_BRATISLAVA_IDSBK,
                RegionRegistry.REGION_SK_KOSICE_KSK,
                RegionRegistry.REGION_SK_ZILINA_ZSK,
                RegionRegistry.REGION_SK_PRESOV_PSK,
            ),
            enabledIds,
        )

        val brno = registry.getById(RegionRegistry.REGION_BRNO_JMK)
        assertNotNull(brno)
        assertTrue(brno!!.supports(RegionCapability.LIVE_GPS))
        assertTrue(brno.supports(RegionCapability.SERVICE_ALERTS))
        assertTrue(brno.supports(RegionCapability.SCHEDULE_INTERPOLATION))
        assertEquals("https://kordis-jmk.cz/gtfs/gtfsReal.dat", brno.definition.realtimeSource?.gtfsRtVehiclePositionsUrl)
        assertEquals(listOf("BRNO20", "BRNO75", "BRNO24"), brno.definition.smsTickets.map { it.smsCode })
        assertTrue(brno.definition.smsTickets.all { it.phoneNumber == "90206" })

        val trencin = registry.getById(RegionRegistry.REGION_TRENCIN_TSK)
        assertNotNull(trencin)
        assertFalse(trencin!!.supports(RegionCapability.LIVE_GPS))
        assertTrue(trencin.supports(RegionCapability.SCHEDULE_INTERPOLATION))
        assertEquals(listOf("TN"), trencin.definition.smsTickets.map { it.smsCode })
        assertEquals("1100", trencin.definition.smsTickets.first().phoneNumber)

        val praha = registry.getById(RegionRegistry.REGION_CZ_PRAHA_PID)!!
        assertTrue(praha.supports(RegionCapability.LIVE_GPS))
        assertTrue(praha.supports(RegionCapability.SERVICE_ALERTS))
        assertEquals(
            "https://api.golemio.cz/v2/vehiclepositions/gtfsrt/vehicle_positions.pb",
            praha.definition.realtimeSource?.gtfsRtVehiclePositionsUrl,
        )
        assertEquals(
            "https://api.golemio.cz/v2/vehiclepositions/gtfsrt/trip_updates.pb",
            praha.definition.realtimeSource?.gtfsRtTripUpdatesUrl,
        )
        assertEquals(
            "https://api.golemio.cz/v2/vehiclepositions/gtfsrt/alerts.pb",
            praha.definition.realtimeSource?.gtfsRtAlertsUrl,
        )
        assertEquals(listOf("DPT31", "DPT42", "DPT120"), praha.definition.smsTickets.map { it.smsCode })
        assertTrue(praha.definition.smsTickets.all { it.phoneNumber == "90206" })

        val czRail = registry.getById(RegionRegistry.REGION_CZ_NATIONAL_RAIL)!!
        assertTrue(czRail.supports(RegionCapability.LIVE_GPS))
        assertEquals(
            "https://motis.obehy.cz/get-feeds/cz-czptt-gtfs-rt.pb",
            czRail.definition.realtimeSource?.gtfsRtVehiclePositionsUrl,
        )

        val czBus = registry.getById(RegionRegistry.REGION_CZ_NATIONAL_BUS)!!
        assertTrue(czBus.supports(RegionCapability.LIVE_GPS))
        assertEquals(
            "https://motis.obehy.cz/get-feeds/cz-jdf-gtfs-rt.pb",
            czBus.definition.realtimeSource?.gtfsRtVehiclePositionsUrl,
        )

        val skRail = registry.getById(RegionRegistry.REGION_SK_NATIONAL_RAIL)!!
        assertTrue(skRail.supports(RegionCapability.LIVE_GPS))
        assertTrue(skRail.supports(RegionCapability.SERVICE_ALERTS))
        assertEquals(
            "https://jbb.ghsq.de/gtfs/zsr/VehiclePositions",
            skRail.definition.realtimeSource?.gtfsRtVehiclePositionsUrl,
        )
        assertEquals(
            "https://jbb.ghsq.de/gtfs/zsr/TripUpdates",
            skRail.definition.realtimeSource?.gtfsRtTripUpdatesUrl,
        )
        assertEquals(
            "https://jbb.ghsq.de/gtfs/zsr/Alerts",
            skRail.definition.realtimeSource?.gtfsRtAlertsUrl,
        )

        val bratislava = registry.getById(RegionRegistry.REGION_SK_BRATISLAVA_IDSBK)!!
        assertEquals(listOf("BA40", "BA70", "BA24"), bratislava.definition.smsTickets.map { it.smsCode })
        assertTrue(bratislava.definition.smsTickets.all { it.phoneNumber == "1100" })

        val kosice = registry.getById(RegionRegistry.REGION_SK_KOSICE_KSK)!!
        assertEquals(listOf("KE"), kosice.definition.smsTickets.map { it.smsCode })
        assertEquals("1166", kosice.definition.smsTickets.first().phoneNumber)

        val presov = registry.getById(RegionRegistry.REGION_SK_PRESOV_PSK)!!
        assertEquals(listOf("PO"), presov.definition.smsTickets.map { it.smsCode })
        assertEquals("1144", presov.definition.smsTickets.first().phoneNumber)

        // City center coordinates prefer regional feeds over national feeds
        assertEquals(RegionRegistry.REGION_BRNO_JMK, registry.findByCoordinates(49.1951, 16.6068).first().id)
        assertEquals(RegionRegistry.REGION_TRENCIN_TSK, registry.findByCoordinates(48.8945, 18.0444).first().id)
        assertEquals(RegionRegistry.REGION_CZ_PRAHA_PID, registry.findByCoordinates(50.0755, 14.4378).first().id)
        assertEquals(RegionRegistry.REGION_SK_BRATISLAVA_IDSBK, registry.findByCoordinates(48.1486, 17.1077).first().id)
        assertEquals(RegionRegistry.REGION_SK_KOSICE_KSK, registry.findByCoordinates(48.7164, 21.2611).first().id)
        assertEquals(RegionRegistry.REGION_SK_ZILINA_ZSK, registry.findByCoordinates(49.2231, 18.7394).first().id)
        assertEquals(RegionRegistry.REGION_SK_PRESOV_PSK, registry.findByCoordinates(48.9984, 21.2393).first().id)

        // All SMS tickets carry numeric validity + price metadata for SmartTariffRecommender
        for (region in registry.enabledRegions()) {
            assertTrue(
                "Region ${region.id} should define at least one carrier app link",
                region.definition.carrierApps.isNotEmpty(),
            )
            for (ticket in region.definition.smsTickets) {
                assertNotNull("validityMinutes missing on ${ticket.id}", ticket.validityMinutes)
                assertTrue("validityMinutes <= 0 on ${ticket.id}", (ticket.validityMinutes ?: 0) > 0)
                assertNotNull("priceNumeric missing on ${ticket.id}", ticket.priceNumeric)
                assertTrue("priceNumeric <= 0 on ${ticket.id}", (ticket.priceNumeric ?: 0.0) > 0.0)
            }
        }

        assertEquals(listOf("cz.kordis.poseidon"), brno.definition.carrierApps.map { it.packageName })
        assertEquals(listOf("cz.dpp.pidlitacka"), praha.definition.carrierApps.map { it.packageName })
        assertEquals(listOf("sk.idsbk.mobileapp"), bratislava.definition.carrierApps.map { it.packageName })
        assertEquals(listOf("cz.cd.mujvlak.an"), czRail.definition.carrierApps.map { it.packageName })
        assertEquals(listOf("sk.zssk.idemevlakom"), skRail.definition.carrierApps.map { it.packageName })
        assertEquals(listOf("sk.emtest.ubian"), trencin.definition.carrierApps.map { it.packageName })

        // Verified GBFS bikeshare discovery URLs and PID elevator outage feed
        assertEquals(
            listOf("https://gbfs.nextbike.net/maps/gbfs/v2/nextbike_te/gbfs.json"),
            brno.definition.realtimeSource?.gbfsDiscoveryUrls,
        )
        assertEquals(
            listOf("https://gbfs.nextbike.net/maps/gbfs/v2/nextbike_tg/gbfs.json"),
            praha.definition.realtimeSource?.gbfsDiscoveryUrls,
        )
        assertEquals(
            listOf(
                "https://gbfs.nextbike.net/maps/gbfs/v2/nextbike_bi/gbfs.json",
                "https://whitebikes.info/gbfs.json",
            ),
            bratislava.definition.realtimeSource?.gbfsDiscoveryUrls,
        )
        assertEquals(
            "https://www.dpp.cz/cestovani/bezbarierove-cestovani/stav-vytahu-a-plosin",
            praha.definition.realtimeSource?.elevatorOutagesUrl,
        )

        // End-to-end check with SmartTariffRecommender on Brno & PID tickets
        assertEquals("brno_20", SmartTariffRecommender.recommend(12 * 60, brno.definition.smsTickets)?.id)
        assertEquals("brno_75", SmartTariffRecommender.recommend(35 * 60, brno.definition.smsTickets)?.id)
        assertEquals("pid_30", SmartTariffRecommender.recommend(20 * 60, praha.definition.smsTickets)?.id)
        assertEquals("pid_90", SmartTariffRecommender.recommend(40 * 60, praha.definition.smsTickets)?.id)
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
