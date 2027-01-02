package dev.spojka.transit.core.routing

import dev.spojka.transit.core.model.TextNormalizer

/**
 * Recognizes Brno DPMB synchronized night bus departures ("Noční rozjezdy") at Hlavní nádraží,
 * where night lines N89–N99 wait for each other before departing simultaneously.
 */
object BrnoNightHubHelper {

    private const val REGION_BRNO_JMK = "cz_brno_jmk"
    private val BRNO_NIGHT_LINE_REGEX = Regex("^N(89|9[0-9])$", RegexOption.IGNORE_CASE)

    fun isBrnoNightLine(routeShortName: String): Boolean =
        BRNO_NIGHT_LINE_REGEX.matches(routeShortName.trim())

    fun isBrnoHlavniNadrazi(stopName: String): Boolean {
        val norm = TextNormalizer.toAsciiLowercase(stopName)
        return norm.contains("hlavni nadrazi")
    }

    /**
     * Returns `true` when transferring between two Brno night lines (`N89–N99`) at `Hlavní nádraží`.
     * When [regionId] is supplied, restricts matching strictly to `cz_brno_jmk`.
     */
    fun isSynchronizedBrnoNightTransfer(
        prevLeg: ItineraryLeg.TransitLeg,
        nextLeg: ItineraryLeg.TransitLeg,
        regionId: String? = null,
    ): Boolean {
        if (regionId != null && regionId != REGION_BRNO_JMK) return false
        if (!isBrnoNightLine(prevLeg.routeShortName) || !isBrnoNightLine(nextLeg.routeShortName)) {
            return false
        }
        return isBrnoHlavniNadrazi(prevLeg.toStopName) || isBrnoHlavniNadrazi(nextLeg.fromStopName)
    }
}
