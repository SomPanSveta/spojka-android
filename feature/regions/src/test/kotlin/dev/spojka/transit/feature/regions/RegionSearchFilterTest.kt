package dev.spojka.transit.feature.regions

import dev.spojka.transit.core.model.RegionDataStatus
import dev.spojka.transit.data.gtfs.RegionExpiryAssessment
import dev.spojka.transit.data.gtfs.RegionRegistry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class RegionSearchFilterTest {

    private val allCards: List<RegionCardUiModel> = RegionRegistry().enabledRegions().map { provider ->
        RegionCardUiModel(
            definition = provider.definition,
            installedInfo = null,
            manifestEntry = null,
            status = RegionDataStatus.NOT_INSTALLED,
            expiryAssessment = RegionExpiryAssessment(
                status = RegionDataStatus.NOT_INSTALLED,
                daysRemaining = null,
                validToDate = null,
                needsWarning = false,
            ),
            progress = null,
            hasRemoteUpdate = false,
            isActive = false,
        )
    }

    @Test
    fun `search matches diacritics-insensitive city names and regional aliases`() {
        val plzen = RegionSearchMatcher.filterAndSort(allCards, "plzen", RegionQuickFilter.ALL)
        assertEquals(listOf(RegionRegistry.REGION_CZ_PLZEN_PMDP), plzen.map { it.definition.id })

        val ostrava = RegionSearchMatcher.filterAndSort(allCards, "Ostrava", RegionQuickFilter.ALL)
        assertTrue(ostrava.any { it.definition.id == RegionRegistry.REGION_CZ_NATIONAL_BUS })

        val prievidza = RegionSearchMatcher.filterAndSort(allCards, "prievidza", RegionQuickFilter.ALL)
        assertEquals(listOf(RegionRegistry.REGION_TRENCIN_TSK), prievidza.map { it.definition.id })

        val poprad = RegionSearchMatcher.filterAndSort(allCards, "Tatry", RegionQuickFilter.ALL)
        assertEquals(listOf(RegionRegistry.REGION_SK_PRESOV_PSK), poprad.map { it.definition.id })

        val zvolen = RegionSearchMatcher.filterAndSort(allCards, "Zvolen", RegionQuickFilter.ALL)
        assertEquals(listOf(RegionRegistry.REGION_SK_BANSKA_BYSTRICA_BBSK), zvolen.map { it.definition.id })

        val kompa = RegionSearchMatcher.filterAndSort(allCards, "Vojka", RegionQuickFilter.ALL)
        assertEquals(listOf(RegionRegistry.REGION_SK_TRNAVA_TTSK), kompa.map { it.definition.id })

        val trains = RegionSearchMatcher.filterAndSort(allCards, "vlaky", RegionQuickFilter.ALL)
        assertTrue(trains.any { it.definition.id == RegionRegistry.REGION_CZ_NATIONAL_RAIL })
        assertTrue(trains.any { it.definition.id == RegionRegistry.REGION_SK_NATIONAL_RAIL })
    }

    @Test
    fun `search matches newly integrated Slovak MHD networks and operators`() {
        val nitra = RegionSearchMatcher.filterAndSort(allCards, "mhd nitra", RegionQuickFilter.ALL)
        assertEquals(RegionRegistry.REGION_SK_NITRA_NSK, nitra.first().definition.id)

        val transdev = RegionSearchMatcher.filterAndSort(allCards, "transdev", RegionQuickFilter.ALL)
        assertTrue(transdev.any { it.definition.id == RegionRegistry.REGION_SK_NITRA_NSK })

        val banskaBystrica = RegionSearchMatcher.filterAndSort(allCards, "mhd banska bystrica", RegionQuickFilter.ALL)
        assertEquals(listOf(RegionRegistry.REGION_SK_BANSKA_BYSTRICA_BBSK), banskaBystrica.map { it.definition.id })

        val dpmbb = RegionSearchMatcher.filterAndSort(allCards, "dpmbb", RegionQuickFilter.ALL)
        assertEquals(listOf(RegionRegistry.REGION_SK_BANSKA_BYSTRICA_BBSK), dpmbb.map { it.definition.id })

        val trnava = RegionSearchMatcher.filterAndSort(allCards, "mhd trnava", RegionQuickFilter.ALL)
        assertEquals(listOf(RegionRegistry.REGION_SK_TRNAVA_TTSK), trnava.map { it.definition.id })

        val martin = RegionSearchMatcher.filterAndSort(allCards, "mhd martin", RegionQuickFilter.ALL)
        assertEquals(listOf(RegionRegistry.REGION_SK_ZILINA_ZSK), martin.map { it.definition.id })

        val vrutky = RegionSearchMatcher.filterAndSort(allCards, "vrutky", RegionQuickFilter.ALL)
        assertEquals(listOf(RegionRegistry.REGION_SK_ZILINA_ZSK), vrutky.map { it.definition.id })

        val dpmm = RegionSearchMatcher.filterAndSort(allCards, "dpmm", RegionQuickFilter.ALL)
        assertEquals(listOf(RegionRegistry.REGION_SK_ZILINA_ZSK), dpmm.map { it.definition.id })

        val poprad = RegionSearchMatcher.filterAndSort(allCards, "mhd poprad", RegionQuickFilter.ALL)
        assertEquals(listOf(RegionRegistry.REGION_SK_PRESOV_PSK), poprad.map { it.definition.id })
    }

    @Test
    fun `country and live GPS filters narrow down the 16 CZ SK regions accurately`() {
        val cz = RegionSearchMatcher.filterAndSort(allCards, "", RegionQuickFilter.CZ)
        val sk = RegionSearchMatcher.filterAndSort(allCards, "", RegionQuickFilter.SK)
        assertEquals(7, cz.size)
        assertEquals(9, sk.size)

        val live = RegionSearchMatcher.filterAndSort(allCards, "", RegionQuickFilter.LIVE_GPS)
        assertTrue(live.any { it.definition.id == RegionRegistry.REGION_CZ_ZLIN_IDZK })
        assertTrue(live.any { it.definition.id == RegionRegistry.REGION_BRNO_JMK })
        assertTrue(live.any { it.definition.id == RegionRegistry.REGION_CZ_PRAHA_PID })
        assertTrue(live.any { it.definition.id == RegionRegistry.REGION_SK_NATIONAL_RAIL })
    }

    @Test
    fun `detected GPS region stays pinned at top followed by preferred country regions`() {
        val sortedCz = RegionSearchMatcher.filterAndSort(
            regions = allCards,
            query = "",
            filter = RegionQuickFilter.ALL,
            detectedRegionId = RegionRegistry.REGION_SK_NITRA_NSK,
            preferredCountry = dev.spojka.transit.core.model.CountryCode.CZ,
        )
        assertEquals(RegionRegistry.REGION_SK_NITRA_NSK, sortedCz.first().definition.id)
        // Next 7 items must all be CZ regions
        assertTrue(sortedCz.drop(1).take(7).all { it.definition.country == dev.spojka.transit.core.model.CountryCode.CZ })

        val sortedSk = RegionSearchMatcher.filterAndSort(
            regions = allCards,
            query = "",
            filter = RegionQuickFilter.ALL,
            detectedRegionId = RegionRegistry.REGION_BRNO_JMK,
            preferredCountry = dev.spojka.transit.core.model.CountryCode.SK,
        )
        assertEquals(RegionRegistry.REGION_BRNO_JMK, sortedSk.first().definition.id)
        // Next 9 items must all be SK regions
        assertTrue(sortedSk.drop(1).take(9).all { it.definition.country == dev.spojka.transit.core.model.CountryCode.SK })
    }
}
