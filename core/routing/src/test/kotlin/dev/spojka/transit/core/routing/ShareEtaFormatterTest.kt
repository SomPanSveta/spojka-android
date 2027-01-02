package dev.spojka.transit.core.routing

import dev.spojka.transit.core.model.RouteType
import org.junit.Assert.assertEquals
import org.junit.Test

class ShareEtaFormatterTest {

    private fun transitLeg(
        routeShortName: String,
        headsign: String,
        alightStopName: String,
        depSec: Int,
        arrSec: Int,
        delaySeconds: Int? = null,
    ) = ItineraryLeg.TransitLeg(
        tripId = "t_$routeShortName",
        routeId = "r_$routeShortName",
        routeShortName = routeShortName,
        routeType = RouteType.TRAM,
        headsign = headsign,
        fromStopId = "s_board",
        fromStopName = "Hlavní nádraží",
        toStopId = "s_alight",
        toStopName = alightStopName,
        startTimeSec = depSec,
        endTimeSec = arrSec,
        delaySeconds = delaySeconds,
    )

    @Test
    fun `formats single delayed leg in Slovak`() {
        val itinerary = Itinerary(
            legs = listOf(transitLeg("1", "Řečkovice", "Semilasso", 14 * 3600 + 10 * 60, 14 * 3600 + 32 * 60, delaySeconds = 180)),
            departureTimeSec = 14 * 3600 + 10 * 60,
            arrivalTimeSec = 14 * 3600 + 32 * 60,
            totalWalkMeters = 0,
            transferCount = 0,
            source = RoutingSource.LOCAL_RAPTOR,
        )
        assertEquals(
            "Idem linkou 1 (smer Řečkovice), na zastávke Semilasso budem o 14:32 (+3 min meškanie).",
            ShareEtaFormatter.format(itinerary, SummaryLocale.SK),
        )
    }

    @Test
    fun `formats multi-leg on-time itinerary in Czech`() {
        val itinerary = Itinerary(
            legs = listOf(
                transitLeg("21", "Hlavní nádraží", "Hlavní nádraží", 8 * 3600 + 14 * 60, 8 * 3600 + 31 * 60),
                transitLeg("1", "Řečkovice", "Semilasso", 8 * 3600 + 35 * 60, 8 * 3600 + 49 * 60),
            ),
            departureTimeSec = 8 * 3600 + 14 * 60,
            arrivalTimeSec = 8 * 3600 + 49 * 60,
            totalWalkMeters = 0,
            transferCount = 1,
            source = RoutingSource.LOCAL_RAPTOR,
        )
        assertEquals(
            "Jedu linkami 21 → 1, na zastávce Semilasso budu v 08:49.",
            ShareEtaFormatter.format(itinerary, SummaryLocale.CS),
        )
    }
}
