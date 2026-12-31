package dev.spojka.transit.core.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class FareAndTrainCategoryTest {

    @Test
    fun `brno ids jmk estimates 15 min, 60 min, and multi-zone fares`() {
        val shortBrno = FareEstimateEngine.estimate(
            regionId = "cz_brno_jmk",
            durationSec = 12 * 60,
            zoneIds = listOf("100", "101"),
        )
        assertNotNull(shortBrno)
        assertEquals("od 20 Kč", shortBrno!!.priceLabel)
        assertEquals(2, shortBrno.zoneCount)
        assertEquals("2 zóny • od 20 Kč", shortBrno.compactSummary("sk"))

        val regularBrno = FareEstimateEngine.estimate(
            regionId = "cz_brno_jmk",
            durationSec = 35 * 60,
            zoneIds = emptyList(),
        )
        assertEquals("od 25 Kč", regularBrno!!.priceLabel)

        val regionalBrno = FareEstimateEngine.estimate(
            regionId = "cz_brno_jmk",
            durationSec = 50 * 60,
            zoneIds = listOf("100", "101", "510", "520"),
        )
        assertEquals("od 42 Kč", regionalBrno!!.priceLabel)
        assertEquals(4, regionalBrno.zoneCount)
    }

    @Test
    fun `prague pid and bratislava ids bk estimate 30 min and longer trips`() {
        val pid30 = FareEstimateEngine.estimate("cz_praha_pid", durationSec = 25 * 60)
        assertEquals("30 Kč", pid30!!.priceLabel)

        val pid60 = FareEstimateEngine.estimate("cz_praha_pid", durationSec = 55 * 60)
        assertEquals("40 Kč", pid60!!.priceLabel)

        val ba30 = FareEstimateEngine.estimate("sk_bratislava_idsbk", durationSec = 20 * 60)
        assertEquals("1,10 €", ba30!!.priceLabel)

        val ba50 = FareEstimateEngine.estimate("sk_bratislava_idsbk", durationSec = 50 * 60)
        assertEquals("1,60 €", ba50!!.priceLabel)

        val tnMhd = FareEstimateEngine.estimate("sk_trencin_tsk", durationSec = 18 * 60)
        assertEquals("od 0,80 €", tnMhd!!.priceLabel)
    }

    @Test
    fun `train category helper resolves cz and sk train types and ignores buses`() {
        assertEquals("Expres", TrainCategoryHelper.resolve(RouteType.RAIL, "Ex 605")?.label("sk"))
        assertEquals("Rychlík", TrainCategoryHelper.resolve(RouteType.RAIL, "R 704")?.label("cs"))
        assertEquals("Osobný vlak", TrainCategoryHelper.resolve(RouteType.RAIL, "Os 3012")?.label("sk"))
        assertEquals("Prímestský vlak", TrainCategoryHelper.resolve(RouteType.RAIL, "S2")?.label("sk"))
        assertEquals("EuroCity", TrainCategoryHelper.resolve(RouteType.RAIL, "EC 274")?.label("sk"))
        assertNull(TrainCategoryHelper.resolve(RouteType.BUS, "Ex 605"))
    }
}
