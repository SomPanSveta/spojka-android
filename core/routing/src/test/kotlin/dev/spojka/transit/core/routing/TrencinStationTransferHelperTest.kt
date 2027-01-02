package dev.spojka.transit.core.routing

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TrencinStationTransferHelperTest {

    @Test
    fun `detects Trencin rail and bus station corridor transfers`() {
        assertTrue(TrencinStationTransferHelper.isTrencinMainStationHub("Železničná stanica"))
        assertTrue(TrencinStationTransferHelper.isTrencinMainStationHub("Trenčín, Železničná stanica"))
        assertTrue(TrencinStationTransferHelper.isTrencinMainStationHub("Autobusová stanica"))
        assertTrue(TrencinStationTransferHelper.isTrencinMainStationHub("Trenčín, AS"))
        assertFalse(TrencinStationTransferHelper.isTrencinMainStationHub("Hasičská"))

        assertTrue(
            TrencinStationTransferHelper.isTrencinStationCorridorTransfer(
                fromStopName = "Železničná stanica",
                toStopName = "Autobusová stanica",
                regionId = "sk_trencin_tsk",
            ),
        )
        assertTrue(
            TrencinStationTransferHelper.isTrencinStationCorridorTransfer(
                fromStopName = "Trenčín, AS",
                toStopName = "Trenčín, Železničná stanica",
                regionId = "sk_trencin_tsk",
            ),
        )
        assertFalse(
            TrencinStationTransferHelper.isTrencinStationCorridorTransfer(
                fromStopName = "Železničná stanica",
                toStopName = "Autobusová stanica",
                regionId = "cz_brno_jmk",
            ),
        )
        assertFalse(
            TrencinStationTransferHelper.isTrencinStationCorridorTransfer(
                fromStopName = "Hasičská",
                toStopName = "Legionárska",
                regionId = "sk_trencin_tsk",
            ),
        )
    }
}
