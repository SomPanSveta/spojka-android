package dev.spojka.transit.core.routing

import dev.spojka.transit.core.model.TextNormalizer

/**
 * Recognizes the main Trenčín rail/bus interchange corridor between Železničná stanica (ŽS)
 * and Autobusová stanica (AS), which are ~180 m apart (2–3 min walk).
 */
object TrencinStationTransferHelper {

    private const val REGION_TRENCIN_TSK = "sk_trencin_tsk"

    fun isTrencinRailStation(stopName: String): Boolean {
        val norm = TextNormalizer.toAsciiLowercase(stopName)
        return norm.contains("zeleznicna stanica") ||
            norm == "trencin, zs" ||
            norm.endsWith(", zs")
    }

    fun isTrencinBusStation(stopName: String): Boolean {
        val norm = TextNormalizer.toAsciiLowercase(stopName)
        return norm.contains("autobusova stanica") ||
            norm == "trencin, as" ||
            (norm.contains("trencin") && norm.endsWith(", as"))
    }

    /**
     * Returns `true` when [stopName] is either Železničná stanica or Autobusová stanica in Trenčín.
     */
    fun isTrencinMainStationHub(stopName: String): Boolean =
        isTrencinRailStation(stopName) || isTrencinBusStation(stopName)

    /**
     * Returns `true` when a transfer in `sk_trencin_tsk` connects Železničná stanica and
     * Autobusová stanica (in either direction).
     */
    fun isTrencinStationCorridorTransfer(
        fromStopName: String,
        toStopName: String,
        regionId: String? = null,
    ): Boolean {
        if (regionId != null && regionId != REGION_TRENCIN_TSK) return false
        return (isTrencinRailStation(fromStopName) && isTrencinBusStation(toStopName)) ||
            (isTrencinBusStation(fromStopName) && isTrencinRailStation(toStopName))
    }
}
