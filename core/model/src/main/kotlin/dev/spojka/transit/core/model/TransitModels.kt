package dev.spojka.transit.core.model

import kotlinx.serialization.Serializable

@Serializable
enum class RouteType(val gtfsCode: Int) {
    TRAM(0),
    SUBWAY(1),
    RAIL(2),
    BUS(3),
    FERRY(4),
    CABLE_TRAM(5),
    AERIAL_LIFT(6),
    FUNICULAR(7),
    TROLLEYBUS(11),
    MONORAIL(12),
    OTHER(-1);

    companion object {
        fun fromGtfsCode(code: Int): RouteType = when (code) {
            0, in 900..907 -> TRAM
            1, 400, 401, 402 -> SUBWAY
            2, in 100..117 -> RAIL
            3, in 700..717 -> BUS
            4, 1000 -> FERRY
            5 -> CABLE_TRAM
            6, 1300 -> AERIAL_LIFT
            7, 1400 -> FUNICULAR
            11, 800 -> TROLLEYBUS
            12 -> MONORAIL
            else -> OTHER
        }
    }
}

@Serializable
data class Stop(
    val stopId: String,
    val stopName: String,
    val stopNameAscii: String,
    val lat: Double,
    val lon: Double,
    val locationType: Int = 0,
    val parentStation: String? = null,
    val platformCode: String? = null,
    val zoneId: String? = null,
    val wheelchairBoarding: Int = 0,
)

@Serializable
data class NearbyStop(
    val stop: Stop,
    val distanceMeters: Double,
)

@Serializable
data class Route(
    val routeId: String,
    val agencyId: String? = null,
    val shortName: String,
    val longName: String? = null,
    val routeType: RouteType,
    val rawRouteType: Int = routeType.gtfsCode,
    val color: String? = null,
    val textColor: String? = null,
)

@Serializable
data class Trip(
    val tripId: String,
    val routeId: String,
    val serviceId: String,
    val headsign: String? = null,
    val directionId: Int = 0,
    val blockId: String? = null,
    val shapeId: String? = null,
    val wheelchairAccessible: Int = 0,
    val bikesAllowed: Int = 0,
)

@Serializable
data class StopTime(
    val tripId: String,
    val stopSequence: Int,
    val stopId: String,
    val arrivalSec: Int,
    val departureSec: Int,
    val pickupType: Int = 0,
    val dropOffType: Int = 0,
    val shapeDistTraveled: Double? = null,
)

@Serializable
data class ServiceCalendar(
    val serviceId: String,
    val monday: Boolean,
    val tuesday: Boolean,
    val wednesday: Boolean,
    val thursday: Boolean,
    val friday: Boolean,
    val saturday: Boolean,
    val sunday: Boolean,
    val startDate: Int,
    val endDate: Int,
)

@Serializable
data class CalendarDateException(
    val serviceId: String,
    val date: Int,
    /** 1 = Service added for the specified date; 2 = Service removed for the specified date. */
    val exceptionType: Int,
) {
    companion object {
        const val ADDED = 1
        const val REMOVED = 2
    }
}

@Serializable
data class ShapePoint(
    val shapeId: String,
    val sequence: Int,
    val lat: Double,
    val lon: Double,
    val distTraveled: Double? = null,
)

@Serializable
data class Transfer(
    val fromStopId: String,
    val toStopId: String,
    val transferType: Int = 0,
    val minTransferTimeSec: Int? = null,
)

@Serializable
data class Departure(
    val tripId: String,
    val routeId: String,
    val routeShortName: String,
    val routeType: RouteType,
    val routeColor: String? = null,
    val routeTextColor: String? = null,
    val headsign: String,
    val stopId: String,
    val platformCode: String? = null,
    val scheduledDepartureSec: Int,
    val serviceDate: Int,
    /** Effective seconds relative to the queried service date's midnight (handles yesterday's >=24:00 spillover). */
    val effectiveTimeSec: Int,
    val delaySeconds: Int? = null,
    val isRealtime: Boolean = false,
    val isCanceled: Boolean = false,
    val wheelchairAccessible: Boolean = false,
    val bikesAllowed: Boolean = false,
    val occupancyStatus: OccupancyStatus = OccupancyStatus.UNKNOWN,
)

@Serializable
data class FeedMeta(
    val schemaVersion: Int,
    val regionId: String,
    val feedPublisherName: String? = null,
    val feedVersion: String? = null,
    val validFrom: Int = 0,
    val validTo: Int = 0,
    val timezone: String = "Europe/Prague",
    val builtAt: String? = null,
)
