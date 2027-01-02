package dev.spojka.transit.core.routing

import dev.spojka.transit.core.model.GtfsTime
import dev.spojka.transit.core.model.Route
import dev.spojka.transit.core.model.RouteType
import dev.spojka.transit.core.model.Stop
import dev.spojka.transit.core.model.StopTime
import dev.spojka.transit.core.model.Transfer
import dev.spojka.transit.core.model.Trip
import kotlinx.serialization.Serializable
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

@Serializable
enum class RoutingSource {
    LOCAL_RAPTOR,
    REMOTE_OTP,
    REMOTE_MOTIS,
}

@Serializable
enum class TransferRisk {
    SAFE,
    TIGHT,
    MISSED,
}

@Serializable
enum class RealtimeTripStatus {
    SCHEDULED,
    LIVE,
    CANCELED,
    SKIPPED,
}

@Serializable
data class RealtimeTripUpdate(
    val tripId: String,
    val delaySeconds: Int = 0,
    val status: RealtimeTripStatus = RealtimeTripStatus.LIVE,
    val skippedStopIds: Set<String> = emptySet(),
)

@Serializable
data class GeoPoint(
    val lat: Double,
    val lon: Double,
)

@Serializable
data class IntermediateStop(
    val stopId: String,
    val stopName: String,
    val lat: Double,
    val lon: Double,
    val arrivalSec: Int,
    val departureSec: Int,
    val platformCode: String? = null,
    val zoneId: String? = null,
)

@Serializable
enum class TimelineSegmentType {
    WALK,
    TRANSIT,
    WAIT,
}

@Serializable
data class TimelineSegment(
    val type: TimelineSegmentType,
    val durationSec: Int,
    val proportion: Float,
    val routeShortName: String? = null,
    val routeType: RouteType? = null,
    val routeColor: String? = null,
)

@Serializable
sealed interface RoutePlace {
    @Serializable
    data class StopPlace(
        val stopId: String,
        val stopName: String,
        val lat: Double,
        val lon: Double,
    ) : RoutePlace

    @Serializable
    data class StationGroupPlace(
        val stationName: String,
        val stopIds: List<String>,
        val parentStationId: String? = null,
        val lat: Double = 0.0,
        val lon: Double = 0.0,
    ) : RoutePlace

    @Serializable
    data class CoordinatePlace(
        val lat: Double,
        val lon: Double,
        val label: String? = null,
    ) : RoutePlace
}

@Serializable
data class RoutingPreferences(
    val maxTransfers: Int = 3,
    val minTransferTimeSec: Int = 180,
    val maxWalkDistanceMeters: Int = 600,
    val walkSpeedMps: Double = 1.35,
    val wheelchairOnly: Boolean = false,
    val bikesOnly: Boolean = false,
    val lessWalking: Boolean = false,
    /**
     * When `false` (default), access/egress walking legs from GPS/address to the boarding stop
     * and from the alighting stop to the destination are excluded so itinerary departure/arrival
     * times match exact transit vehicle departure/arrival times.
     */
    val includeWalkingTime: Boolean = false,
    /** Empty set allows all transit route types. */
    val allowedRouteTypes: Set<RouteType> = emptySet(),
) {
    /** Backwards-compatible aliases for earlier Phase 1 callers. */
    val maxWalkMeters: Int
        get() = maxWalkDistanceMeters

    val minTransferBufferSec: Int
        get() = minTransferTimeSec

    fun isRouteTypeAllowed(routeType: RouteType): Boolean =
        allowedRouteTypes.isEmpty() || routeType in allowedRouteTypes
}

data class RouteQuery(
    val regionId: String,
    val origin: RoutePlace,
    val destination: RoutePlace,
    val serviceDate: LocalDate,
    val departureTimeSec: Int,
    val maxItineraries: Int = 6,
    val preferences: RoutingPreferences = RoutingPreferences(),
    val isArriveBy: Boolean = false,
    val queryTimeEpochMillis: Long? = null,
    val timezone: String = "Europe/Prague",
) {
    /** Effective target time in seconds since serviceDate 00:00:00 (departure time or arrive-by deadline). */
    val queryTimeSec: Int
        get() = departureTimeSec

    companion object {
        fun fromEpochMillis(
            regionId: String,
            origin: RoutePlace,
            destination: RoutePlace,
            queryTimeEpochMillis: Long,
            timezone: String = "Europe/Prague",
            isArriveBy: Boolean = false,
            maxItineraries: Int = 6,
            preferences: RoutingPreferences = RoutingPreferences(),
        ): RouteQuery {
            val zone = runCatching { ZoneId.of(timezone) }.getOrElse { ZoneId.of("Europe/Prague") }
            val zoned = Instant.ofEpochMilli(queryTimeEpochMillis).atZone(zone)
            val secOfDay = zoned.toLocalTime().toSecondOfDay()
            return RouteQuery(
                regionId = regionId,
                origin = origin,
                destination = destination,
                serviceDate = zoned.toLocalDate(),
                departureTimeSec = secOfDay,
                maxItineraries = maxItineraries,
                preferences = preferences,
                isArriveBy = isArriveBy,
                queryTimeEpochMillis = queryTimeEpochMillis,
                timezone = zone.id,
            )
        }
    }
}

@Serializable
sealed interface ItineraryLeg {
    val startTimeSec: Int
    val endTimeSec: Int
    val transferRisk: TransferRisk
    val durationSec: Int
        get() = (endTimeSec - startTimeSec).coerceAtLeast(0)

    @Serializable
    data class WalkLeg(
        val fromName: String,
        val fromLat: Double,
        val fromLon: Double,
        val toName: String,
        val toLat: Double,
        val toLon: Double,
        val distanceMeters: Int,
        override val startTimeSec: Int,
        override val endTimeSec: Int,
        override val transferRisk: TransferRisk = TransferRisk.SAFE,
    ) : ItineraryLeg

    @Serializable
    data class TransitLeg(
        val tripId: String,
        val routeId: String,
        val routeShortName: String,
        val routeType: RouteType,
        val routeColor: String? = null,
        val headsign: String,
        val fromStopId: String,
        val fromStopName: String,
        val fromPlatformCode: String? = null,
        val toStopId: String,
        val toStopName: String,
        val toPlatformCode: String? = null,
        val intermediateStopCount: Int = 0,
        val shapeId: String? = null,
        override val startTimeSec: Int,
        override val endTimeSec: Int,
        val routeTextColor: String? = null,
        val fromLat: Double = 0.0,
        val fromLon: Double = 0.0,
        val toLat: Double = 0.0,
        val toLon: Double = 0.0,
        val fromZoneId: String? = null,
        val toZoneId: String? = null,
        val intermediateStops: List<IntermediateStop> = emptyList(),
        val wheelchairAccessible: Boolean = false,
        val bikesAllowed: Boolean = false,
        val bikesAllowedCode: Int = if (bikesAllowed) 1 else 0,
        val scheduledStartTimeSec: Int = startTimeSec,
        val scheduledEndTimeSec: Int = endTimeSec,
        val delaySeconds: Int? = null,
        val realtimeStatus: RealtimeTripStatus = RealtimeTripStatus.SCHEDULED,
        override val transferRisk: TransferRisk = TransferRisk.SAFE,
        val transferMarginSec: Int? = null,
        val polylineCoordinates: List<GeoPoint> = emptyList(),
    ) : ItineraryLeg {
        val isCanceled: Boolean
            get() = realtimeStatus == RealtimeTripStatus.CANCELED
    }

    @Serializable
    data class TransferLeg(
        val fromStopId: String,
        val toStopId: String,
        val distanceMeters: Int,
        override val startTimeSec: Int,
        override val endTimeSec: Int,
        val fromStopName: String = "",
        val toStopName: String = "",
        val fromLat: Double = 0.0,
        val fromLon: Double = 0.0,
        val toLat: Double = 0.0,
        val toLon: Double = 0.0,
        val waitDurationSec: Int = 0,
        val transferMarginSec: Int? = null,
        val isSameStation: Boolean = false,
        override val transferRisk: TransferRisk = TransferRisk.SAFE,
    ) : ItineraryLeg
}

@Serializable
data class Itinerary(
    val legs: List<ItineraryLeg>,
    val departureTimeSec: Int,
    val arrivalTimeSec: Int,
    val totalWalkMeters: Int,
    val transferCount: Int,
    val source: RoutingSource,
    val serviceDateIso: String? = null,
    val timezone: String = "Europe/Prague",
    val zoneIds: List<String> = emptyList(),
    val totalWalkSec: Int = 0,
    val totalTransitSec: Int = 0,
    val totalWaitSec: Int = 0,
    val timelineSegments: List<TimelineSegment> = emptyList(),
    val hasAtRiskTransfer: Boolean = false,
    val hasCanceledLeg: Boolean = false,
    val polylineCoordinates: List<GeoPoint> = emptyList(),
) {
    val totalDurationSec: Int
        get() = (arrivalTimeSec - departureTimeSec).coerceAtLeast(0)

    val transitLegs: List<ItineraryLeg.TransitLeg>
        get() = legs.filterIsInstance<ItineraryLeg.TransitLeg>()
}

sealed interface RoutingResult {
    data class Success(
        val itineraries: List<Itinerary>,
        val source: RoutingSource,
        val computeTimeMs: Long,
    ) : RoutingResult

    data class NoRouteFound(
        val reason: String,
        val source: RoutingSource,
    ) : RoutingResult

    data class RegionNotInstalled(
        val regionId: String,
    ) : RoutingResult

    data class Error(
        val message: String,
        val cause: Throwable? = null,
    ) : RoutingResult
}

/**
 * A single active trip instance normalized onto the queried service date's timeline.
 *
 * [timeOffsetSec] shifts GTFS stop_times onto the queried service date:
 * - `0` for trips belonging to the queried service date (including their >= 24:00:00 post-midnight times),
 * - `-86400` for yesterday's night spillover trips running past 24:00:00,
 * - `+86400` for tomorrow's early-morning trips (00:00–04:00) reachable after midnight rollover.
 */
data class RaptorTripSchedule(
    val trip: Trip,
    val stopTimes: List<StopTime>,
    val timeOffsetSec: Int = 0,
) {
    fun effectiveArrivalSec(stopTime: StopTime): Int = stopTime.arrivalSec + timeOffsetSec
    fun effectiveDepartureSec(stopTime: StopTime): Int = stopTime.departureSec + timeOffsetSec
}

/**
 * Complete daily timetable snapshot loaded once per `(regionId, serviceDate)` to construct
 * a compact in-memory [RaptorGraph].
 */
data class RaptorTimetableData(
    val regionId: String,
    val serviceDate: LocalDate,
    val timezone: String = "Europe/Prague",
    val stops: List<Stop>,
    val routes: List<Route>,
    val trips: List<RaptorTripSchedule>,
    val transfers: List<Transfer>,
)

/**
 * Abstract routing contract implemented by the offline RAPTOR engine
 * and optional remote OTP / MOTIS engines.
 */
interface RoutingEngine {
    val source: RoutingSource
    suspend fun planRoute(query: RouteQuery): RoutingResult

    /**
     * Optional eager warm-up hook so the UI can preload the region's timetable graph
     * in the background before the user submits a search.
     */
    suspend fun preload(regionId: String, serviceDate: LocalDate) {}

    /**
     * Invalidates any cached routing state for [regionId] (or all regions if null),
     * e.g. after an atomic region database swap.
     */
    suspend fun invalidateCache(regionId: String? = null) {}
}

/**
 * Decoupled read-only data port allowing `:core:routing` to remain pure JVM
 * without Android SQLite dependencies.
 */
interface RoutingDataProvider {
    suspend fun isRegionAvailable(regionId: String): Boolean
    suspend fun loadTimetableData(regionId: String, serviceDate: LocalDate): RaptorTimetableData?

    /**
     * Optional direct fast-path that streams storage directly into a [RaptorGraph] without
     * allocating intermediate [StopTime] objects. Returning `null` falls back to [loadTimetableData].
     */
    suspend fun loadRaptorGraph(
        regionId: String,
        serviceDate: LocalDate,
        maxIndexedWalkMeters: Int,
    ): RaptorGraph? = null

    suspend fun getNearbyStops(
        regionId: String,
        lat: Double,
        lon: Double,
        radiusMeters: Double,
    ): List<Stop> = emptyList()

    suspend fun getTransfersFrom(regionId: String, stopId: String): List<Transfer> = emptyList()
    suspend fun getTripStopTimes(regionId: String, tripId: String): List<StopTime> = emptyList()
}

/**
 * Simple in-memory [RoutingDataProvider] useful for unit tests, fixtures, and previews.
 */
class InMemoryRoutingDataProvider(
    private val timetablesByRegion: Map<String, RaptorTimetableData>,
) : RoutingDataProvider {

    constructor(vararg timetables: RaptorTimetableData) : this(
        timetables.associateBy { it.regionId }
    )

    override suspend fun isRegionAvailable(regionId: String): Boolean =
        timetablesByRegion.containsKey(regionId)

    override suspend fun loadTimetableData(
        regionId: String,
        serviceDate: LocalDate,
    ): RaptorTimetableData? {
        val base = timetablesByRegion[regionId] ?: return null
        return if (base.serviceDate == serviceDate) base else base.copy(serviceDate = serviceDate)
    }

    override suspend fun getNearbyStops(
        regionId: String,
        lat: Double,
        lon: Double,
        radiusMeters: Double,
    ): List<Stop> {
        if (!GeoUtils.isValidCoordinate(lat, lon)) return emptyList()
        val data = timetablesByRegion[regionId] ?: return emptyList()
        return data.stops
            .filter { GeoUtils.isValidCoordinate(it.lat, it.lon) }
            .map { it to GeoUtils.haversineMeters(lat, lon, it.lat, it.lon) }
            .filter { it.second <= radiusMeters }
            .sortedBy { it.second }
            .map { it.first }
    }

    override suspend fun getTransfersFrom(regionId: String, stopId: String): List<Transfer> =
        timetablesByRegion[regionId]?.transfers?.filter { it.fromStopId == stopId }.orEmpty()

    override suspend fun getTripStopTimes(regionId: String, tripId: String): List<StopTime> =
        timetablesByRegion[regionId]?.trips?.firstOrNull { it.trip.tripId == tripId }?.stopTimes.orEmpty()
}

/**
 * Backwards-compatible Phase 1 placeholder kept so existing DI modules continue to compile
 * until wired directly to [LocalRaptorRoutingEngine].
 */
class LocalRaptorRoutingEngineStub(
    private val dataProvider: RoutingDataProvider? = null,
) : RoutingEngine {
    override val source: RoutingSource = RoutingSource.LOCAL_RAPTOR

    override suspend fun planRoute(query: RouteQuery): RoutingResult {
        if (dataProvider != null) {
            return LocalRaptorRoutingEngine(dataProvider).planRoute(query)
        }
        return RoutingResult.NoRouteFound(
            reason = "Local RAPTOR routing engine has no RoutingDataProvider configured",
            source = source,
        )
    }
}

internal fun computeTimelineSummary(
    legs: List<ItineraryLeg>,
    departureTimeSec: Int,
    arrivalTimeSec: Int,
): Triple<IntArray, List<TimelineSegment>, List<GeoPoint>> {
    var walkSec = 0
    var transitSec = 0
    var waitSec = 0
    val rawSegments = mutableListOf<TimelineSegment>()
    val polyPoints = mutableListOf<GeoPoint>()

    fun appendPoint(lat: Double, lon: Double) {
        if (!GeoUtils.isValidCoordinate(lat, lon)) return
        val last = polyPoints.lastOrNull()
        if (last == null || last.lat != lat || last.lon != lon) {
            polyPoints.add(GeoPoint(lat, lon))
        }
    }

    var cursorTime = departureTimeSec
    for (leg in legs) {
        if (leg.startTimeSec > cursorTime) {
            val gap = leg.startTimeSec - cursorTime
            waitSec += gap
            rawSegments.add(
                TimelineSegment(
                    type = TimelineSegmentType.WAIT,
                    durationSec = gap,
                    proportion = 0f,
                )
            )
        }
        when (leg) {
            is ItineraryLeg.WalkLeg -> {
                val dur = leg.durationSec
                walkSec += dur
                if (dur > 0) {
                    rawSegments.add(
                        TimelineSegment(
                            type = TimelineSegmentType.WALK,
                            durationSec = dur,
                            proportion = 0f,
                        )
                    )
                }
                appendPoint(leg.fromLat, leg.fromLon)
                appendPoint(leg.toLat, leg.toLon)
            }
            is ItineraryLeg.TransferLeg -> {
                val dur = leg.durationSec
                walkSec += dur
                if (dur > 0) {
                    rawSegments.add(
                        TimelineSegment(
                            type = TimelineSegmentType.WALK,
                            durationSec = dur,
                            proportion = 0f,
                        )
                    )
                }
                appendPoint(leg.fromLat, leg.fromLon)
                appendPoint(leg.toLat, leg.toLon)
            }
            is ItineraryLeg.TransitLeg -> {
                val dur = leg.durationSec
                transitSec += dur
                if (dur > 0) {
                    rawSegments.add(
                        TimelineSegment(
                            type = TimelineSegmentType.TRANSIT,
                            durationSec = dur,
                            proportion = 0f,
                            routeShortName = leg.routeShortName,
                            routeType = leg.routeType,
                            routeColor = leg.routeColor,
                        )
                    )
                }
                if (leg.polylineCoordinates.isNotEmpty()) {
                    for (pt in leg.polylineCoordinates) {
                        appendPoint(pt.lat, pt.lon)
                    }
                } else {
                    appendPoint(leg.fromLat, leg.fromLon)
                    for (mid in leg.intermediateStops) {
                        appendPoint(mid.lat, mid.lon)
                    }
                    appendPoint(leg.toLat, leg.toLon)
                }
            }
        }
        if (leg.endTimeSec > cursorTime) {
            cursorTime = leg.endTimeSec
        }
    }

    val totalDur = (arrivalTimeSec - departureTimeSec).coerceAtLeast(1)
    val normalizedSegments = rawSegments.map { seg ->
        seg.copy(proportion = (seg.durationSec.toFloat() / totalDur.toFloat()).coerceIn(0f, 1f))
    }

    return Triple(intArrayOf(walkSec, transitSec, waitSec), normalizedSegments, polyPoints)
}

internal fun formatDisplayTime(sec: Int): String = GtfsTime.formatToDisplayTime(sec)
