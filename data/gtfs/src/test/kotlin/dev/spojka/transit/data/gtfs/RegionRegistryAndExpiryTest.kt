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
    fun `RegionRegistry exposes all 16 CZ SK enabled regions, live GTFS-RT feeds, SMS tickets, and coordinate matching`() {
        val registry = RegionRegistry()

        val enabledIds = registry.enabledRegions().map { it.id }.toSet()
        assertEquals(16, enabledIds.size)
        assertEquals(
            setOf(
                RegionRegistry.REGION_BRNO_JMK,
                RegionRegistry.REGION_TRENCIN_TSK,
                RegionRegistry.REGION_CZ_PRAHA_PID,
                RegionRegistry.REGION_CZ_NATIONAL_RAIL,
                RegionRegistry.REGION_CZ_NATIONAL_BUS,
                RegionRegistry.REGION_CZ_ZLIN_IDZK,
                RegionRegistry.REGION_CZ_PLZEN_PMDP,
                RegionRegistry.REGION_CZ_OLOMOUC_DPMO,
                RegionRegistry.REGION_SK_NATIONAL_RAIL,
                RegionRegistry.REGION_SK_BRATISLAVA_IDSBK,
                RegionRegistry.REGION_SK_KOSICE_KSK,
                RegionRegistry.REGION_SK_ZILINA_ZSK,
                RegionRegistry.REGION_SK_PRESOV_PSK,
                RegionRegistry.REGION_SK_BANSKA_BYSTRICA_BBSK,
                RegionRegistry.REGION_SK_NITRA_NSK,
                RegionRegistry.REGION_SK_TRNAVA_TTSK,
            ),
            enabledIds,
        )

        val brno = registry.getById(RegionRegistry.REGION_BRNO_JMK)
        assertNotNull(brno)
        assertTrue(brno!!.supports(RegionCapability.LIVE_GPS))
        assertTrue(brno.supports(RegionCapability.SERVICE_ALERTS))
        assertTrue(brno.supports(RegionCapability.SCHEDULE_INTERPOLATION))
        assertEquals("https://kordis-jmk.cz/gtfs/gtfsReal.dat", brno.definition.realtimeSource?.gtfsRtVehiclePositionsUrl)
        assertEquals(listOf("BRNO20", "BRNO", "BRNOD"), brno.definition.smsTickets.map { it.smsCode })
        assertTrue(brno.definition.smsTickets.all { it.phoneNumber == "90206" })
        assertNotNull(brno.definition.ticketPaymentHint)
        assertTrue(brno.definition.ticketPaymentHint!!.cs.contains("Beep & Go"))
        assertTrue(brno.definition.ticketPaymentHint!!.sk.contains("Beep & Go"))
        val brnoIdPortal = brno.definition.carrierApps.firstOrNull { it.isWebPortal }
        assertNotNull(brnoIdPortal)
        assertEquals("https://www.brnoid.cz/cs/koupit-jizdenku-brno", brnoIdPortal!!.playStoreUrl)
        assertEquals("Brno iD (Šalinkarta / e-shop)", brnoIdPortal.displayName("sk"))
        assertEquals("Brno iD (Šalinkarta / e-shop)", brnoIdPortal.displayName("cs"))

        val trencin = registry.getById(RegionRegistry.REGION_TRENCIN_TSK)
        assertNotNull(trencin)
        assertFalse(trencin!!.supports(RegionCapability.LIVE_GPS))
        assertTrue(trencin.supports(RegionCapability.SCHEDULE_INTERPOLATION))
        assertTrue(trencin.definition.smsTickets.isEmpty())
        assertNotNull(trencin.definition.ticketPaymentHint)
        assertTrue(trencin.definition.ticketPaymentHint!!.sk.contains("platobná karta"))
        assertTrue(trencin.definition.ticketPaymentHint!!.sk.contains("1,00 €"))
        val transdevWebPortal = trencin.definition.carrierApps.firstOrNull { it.isWebPortal }
        assertNotNull(transdevWebPortal)
        assertEquals("https://eshoptrencin.transdev.sk/#/", transdevWebPortal!!.playStoreUrl)
        assertEquals("Stav dopravnej karty (Transdev web)", transdevWebPortal.displayName("sk"))
        assertEquals("Stav dopravní karty (Transdev web)", transdevWebPortal.displayName("cs"))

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
        assertEquals(listOf("DPT42", "DPT55", "DPT150"), praha.definition.smsTickets.map { it.smsCode })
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
        assertEquals(listOf("1140", "1100", "1124"), bratislava.definition.smsTickets.map { it.phoneNumber })
        assertTrue(bratislava.definition.smsTickets.all { it.smsCode == "A" })

        val kosice = registry.getById(RegionRegistry.REGION_SK_KOSICE_KSK)!!
        assertEquals(listOf("A"), kosice.definition.smsTickets.map { it.smsCode })
        assertEquals("1166", kosice.definition.smsTickets.first().phoneNumber)

        val presov = registry.getById(RegionRegistry.REGION_SK_PRESOV_PSK)!!
        assertEquals(listOf("A", "2"), presov.definition.smsTickets.map { it.smsCode })
        assertTrue(presov.definition.smsTickets.all { it.phoneNumber == "1144" })

        val zlin = registry.getById(RegionRegistry.REGION_CZ_ZLIN_IDZK)!!
        assertTrue(zlin.supports(RegionCapability.LIVE_GPS))
        assertTrue(zlin.supports(RegionCapability.SERVICE_ALERTS))
        assertEquals(
            "https://datahub.idzk.cz/gtfs-rt/vehicle_positions.pb",
            zlin.definition.realtimeSource?.gtfsRtVehiclePositionsUrl,
        )
        assertEquals(
            "https://datahub.idzk.cz/gtfs-rt/trip_updates.pb",
            zlin.definition.realtimeSource?.gtfsRtTripUpdatesUrl,
        )
        assertEquals(
            "https://datahub.idzk.cz/gtfs-rt/alerts.pb",
            zlin.definition.realtimeSource?.gtfsRtAlertsUrl,
        )

        // City center coordinates prefer regional feeds over national feeds
        assertEquals(RegionRegistry.REGION_BRNO_JMK, registry.findByCoordinates(49.1951, 16.6068).first().id)
        assertEquals(RegionRegistry.REGION_TRENCIN_TSK, registry.findByCoordinates(48.8945, 18.0444).first().id)
        assertEquals(RegionRegistry.REGION_CZ_PRAHA_PID, registry.findByCoordinates(50.0755, 14.4378).first().id)
        assertEquals(RegionRegistry.REGION_CZ_ZLIN_IDZK, registry.findByCoordinates(49.2267, 17.6667).first().id)
        assertEquals(RegionRegistry.REGION_CZ_PLZEN_PMDP, registry.findByCoordinates(49.7475, 13.3776).first().id)
        assertEquals(RegionRegistry.REGION_CZ_OLOMOUC_DPMO, registry.findByCoordinates(49.5938, 17.2509).first().id)
        assertEquals(RegionRegistry.REGION_SK_BRATISLAVA_IDSBK, registry.findByCoordinates(48.1486, 17.1077).first().id)
        assertEquals(RegionRegistry.REGION_SK_KOSICE_KSK, registry.findByCoordinates(48.7164, 21.2611).first().id)
        assertEquals(RegionRegistry.REGION_SK_ZILINA_ZSK, registry.findByCoordinates(49.2231, 18.7394).first().id)
        assertEquals(RegionRegistry.REGION_SK_PRESOV_PSK, registry.findByCoordinates(48.9984, 21.2393).first().id)
        assertEquals(RegionRegistry.REGION_SK_BANSKA_BYSTRICA_BBSK, registry.findByCoordinates(48.7363, 19.1462).first().id)
        assertEquals(RegionRegistry.REGION_SK_NITRA_NSK, registry.findByCoordinates(48.3061, 18.0764).first().id)
        assertEquals(RegionRegistry.REGION_SK_TRNAVA_TTSK, registry.findByCoordinates(48.3774, 17.5872).first().id)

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

        assertEquals(
            listOf("cz.kordis.poseidon"),
            brno.definition.carrierApps.filterNot { it.isWebPortal }.map { it.packageName },
        )
        assertEquals(listOf("cz.dpp.pidlitacka"), praha.definition.carrierApps.map { it.packageName })
        assertEquals(listOf("sk.idsbk.mobileapp"), bratislava.definition.carrierApps.map { it.packageName })
        assertEquals(listOf("cz.cd.mujvlak.an"), czRail.definition.carrierApps.map { it.packageName })
        assertEquals(listOf("sk.zssk.idemevlakom"), skRail.definition.carrierApps.map { it.packageName })
        assertEquals(
            listOf("eu.telmax.bustrencin.app", "sk.cyril", "sk.emtest.ubian"),
            trencin.definition.carrierApps.filterNot { it.isWebPortal }.map { it.packageName },
        )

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
    fun `Slovak regions reflect newly integrated MHD networks in localized names and descriptions`() {
        val registry = RegionRegistry()

        val nitra = registry.getById(RegionRegistry.REGION_SK_NITRA_NSK)!!
        assertTrue(nitra.definition.name.sk.contains("MHD Nitra"))
        assertTrue(nitra.definition.name.cs.contains("MHD Nitra"))
        assertTrue(nitra.definition.name.en.contains("MHD Nitra"))
        assertTrue(nitra.definition.description.sk.contains("Transdev Slovensko"))
        assertTrue(nitra.definition.description.cs.contains("Transdev Slovensko"))
        assertTrue(nitra.definition.description.en.contains("Transdev Slovensko"))
        assertEquals(RegionRegistry.REGION_SK_NITRA_NSK, nitra.definition.gtfsSource.prebuiltRegionKey)
        assertEquals("Nitra", nitra.definition.smokeTestStop)

        val banskaBystrica = registry.getById(RegionRegistry.REGION_SK_BANSKA_BYSTRICA_BBSK)!!
        assertTrue(banskaBystrica.definition.name.sk.contains("Banská Bystrica"))
        assertTrue(banskaBystrica.definition.description.sk.contains("MHD Banská Bystrica"))
        assertTrue(banskaBystrica.definition.description.sk.contains("DPMBB"))
        assertTrue(banskaBystrica.definition.description.sk.contains("SAD Zvolen"))
        assertTrue(banskaBystrica.definition.description.cs.contains("DPMBB"))
        assertTrue(banskaBystrica.definition.description.en.contains("DPMBB"))
        assertEquals(RegionRegistry.REGION_SK_BANSKA_BYSTRICA_BBSK, banskaBystrica.definition.gtfsSource.prebuiltRegionKey)
        assertEquals("Banska Bystrica", banskaBystrica.definition.smokeTestStop)

        val trnava = registry.getById(RegionRegistry.REGION_SK_TRNAVA_TTSK)!!
        assertTrue(trnava.definition.name.sk.contains("MHD Trnava"))
        assertTrue(trnava.definition.name.cs.contains("MHD Trnava"))
        assertTrue(trnava.definition.name.en.contains("MHD Trnava"))
        assertTrue(trnava.definition.description.sk.contains("MHD Trnava (ARRIVA Trnava)"))
        assertTrue(trnava.definition.description.cs.contains("MHD Trnava (ARRIVA Trnava)"))
        assertTrue(trnava.definition.description.en.contains("MHD Trnava"))
        assertEquals(RegionRegistry.REGION_SK_TRNAVA_TTSK, trnava.definition.gtfsSource.prebuiltRegionKey)
        assertEquals("Trnava", trnava.definition.smokeTestStop)

        val zilina = registry.getById(RegionRegistry.REGION_SK_ZILINA_ZSK)!!
        assertTrue(zilina.definition.name.sk.contains("Martin / Vrútky"))
        assertTrue(zilina.definition.name.cs.contains("Martin / Vrútky"))
        assertTrue(zilina.definition.name.en.contains("Martin / Vrútky"))
        assertTrue(zilina.definition.description.sk.contains("MHD Martin a Vrútky (DPMM)"))
        assertTrue(zilina.definition.description.cs.contains("MHD Martin a Vrútky (DPMM)"))
        assertTrue(zilina.definition.description.en.contains("MHD Martin & Vrútky"))
        assertTrue(zilina.definition.description.en.contains("DPMM"))
        assertEquals(RegionRegistry.REGION_SK_ZILINA_ZSK, zilina.definition.gtfsSource.prebuiltRegionKey)
        assertEquals("Zilina", zilina.definition.smokeTestStop)

        val presov = registry.getById(RegionRegistry.REGION_SK_PRESOV_PSK)!!
        assertTrue(presov.definition.name.sk.contains("MHD Prešov"))
        assertTrue(presov.definition.name.sk.contains("MHD Poprad"))
        assertTrue(presov.definition.description.sk.contains("MHD Prešov (DPMP)"))
        assertTrue(presov.definition.description.sk.contains("MHD Poprad (SAD Poprad)"))
        assertTrue(presov.definition.description.cs.contains("MHD Poprad (SAD Poprad)"))
        assertTrue(presov.definition.description.en.contains("MHD Poprad (SAD Poprad)"))
        assertEquals(RegionRegistry.REGION_SK_PRESOV_PSK, presov.definition.gtfsSource.prebuiltRegionKey)
        assertEquals("Trojica", presov.definition.smokeTestStop)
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
