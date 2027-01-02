package dev.spojka.transit.core.model

/**
 * Classified Brno DPMB vehicle metadata derived from the official fleet number (`evidenční číslo`).
 */
data class BrnoFleetInfo(
    val fleetNumber: Int,
    val modelName: String,
    val hasAirConditioning: Boolean,
)

/**
 * Pure, deterministic classifier mapping verified Brno DPMB fleet numbers (from `gis.brno.cz`
 * live GPS feed) to vehicle model name and passenger-saloon air-conditioning status.
 */
object BrnoFleetClassifier {

    private const val REGION_BRNO_JMK = "cz_brno_jmk"

    fun classify(vehicle: VehiclePosition): BrnoFleetInfo? {
        if (vehicle.regionId != REGION_BRNO_JMK) return null
        if (vehicle.source != VehiclePositionSource.LIVE_GPS) return null
        val raw = vehicle.vehicleLabel?.trim()?.takeIf { it.isNotEmpty() } ?: vehicle.vehicleId.trim()
        return classifyFleetNumber(raw, vehicle.routeType)
    }

    fun classifyFleetNumber(rawId: String, routeType: RouteType? = null): BrnoFleetInfo? {
        val number = rawId.trim().toIntOrNull() ?: return null
        return when {
            // Trams (Šaliny)
            number in 1760..1799 && (routeType == null || routeType == RouteType.TRAM) ->
                BrnoFleetInfo(number, "Škoda 45T ForCity Smart", hasAirConditioning = true)
            number in 1822..1862 && (routeType == null || routeType == RouteType.TRAM) ->
                BrnoFleetInfo(number, "EVO2 Drak", hasAirConditioning = true)
            number in 1901..1949 && (routeType == null || routeType == RouteType.TRAM) ->
                BrnoFleetInfo(number, "Škoda 13T", hasAirConditioning = false)
            number in 1805..1821 && (routeType == null || routeType == RouteType.TRAM) ->
                BrnoFleetInfo(number, "Škoda 03T Anitra", hasAirConditioning = false)
            number in 1701..1738 && (routeType == null || routeType == RouteType.TRAM) ->
                BrnoFleetInfo(number, "Tatra KT8D5R.N2", hasAirConditioning = false)
            number in 1069..1132 && (routeType == null || routeType == RouteType.TRAM) ->
                BrnoFleetInfo(number, "VarioLF2R.E", hasAirConditioning = false)
            number in 1523..1658 && (routeType == null || routeType == RouteType.TRAM) ->
                BrnoFleetInfo(number, "Tatra T3R.P / VarioLF", hasAirConditioning = false)

            // Trolleybuses
            number in 3301..3310 && (routeType == null || routeType == RouteType.TROLLEYBUS) ->
                BrnoFleetInfo(number, "Škoda 26Tr", hasAirConditioning = true)
            number in 3311..3360 && (routeType == null || routeType == RouteType.TROLLEYBUS) ->
                BrnoFleetInfo(number, "Škoda 32Tr", hasAirConditioning = true)
            number in 3601..3660 && (routeType == null || routeType == RouteType.TROLLEYBUS) ->
                BrnoFleetInfo(number, "Škoda 27Tr", hasAirConditioning = true)
            number in 3001..3063 && (routeType == null || routeType == RouteType.TROLLEYBUS) ->
                BrnoFleetInfo(number, "Škoda 21Tr / 25Tr", hasAirConditioning = false)
            number in 3201..3289 && (routeType == null || routeType == RouteType.TROLLEYBUS) ->
                BrnoFleetInfo(number, "Škoda 31Tr", hasAirConditioning = false)

            // Urban buses (DPMB)
            number in 2701..2799 && (routeType == null || routeType == RouteType.BUS) ->
                BrnoFleetInfo(number, "SOR NS 12", hasAirConditioning = true)
            number in 2361..2399 && (routeType == null || routeType == RouteType.BUS) ->
                BrnoFleetInfo(number, "SOR NS 18", hasAirConditioning = true)
            number in 7001..7099 && (routeType == null || routeType == RouteType.BUS) ->
                BrnoFleetInfo(number, "Iveco Urbanway 12M CNG", hasAirConditioning = true)
            number in 7401..7499 && (routeType == null || routeType == RouteType.BUS) ->
                BrnoFleetInfo(number, "Iveco Urbanway 12M", hasAirConditioning = true)
            number in 7801..7899 && (routeType == null || routeType == RouteType.BUS) ->
                BrnoFleetInfo(number, "Solaris Urbino 18", hasAirConditioning = true)

            else -> null
        }
    }
}
