package dev.spojka.transit.data.realtime

import dev.spojka.transit.core.model.BoundingBox
import dev.spojka.transit.core.model.GtfsStopIdNormalizer
import dev.spojka.transit.core.model.RouteType
import dev.spojka.transit.core.model.ServiceAlert
import dev.spojka.transit.core.model.TripDelayUpdate
import dev.spojka.transit.core.model.VehiclePosition
import dev.spojka.transit.core.model.VehiclePositionSource
import io.ktor.client.HttpClient
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.statement.readRawBytes
import io.ktor.http.HttpHeaders
import io.ktor.http.isSuccess
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.time.Instant
import java.time.ZoneId
import kotlin.math.roundToInt

data class GtfsRtTripStop(
    val stopSequence: Int,
    val stopId: String,
    val arrivalSec: Int,
    val departureSec: Int,
    val lat: Double,
    val lon: Double,
)

data class GtfsRtTripMeta(
    val tripId: String,
    val routeId: String,
    val routeShortName: String,
    val routeType: RouteType,
    val headsign: String?,
    val wheelchairAccessible: Boolean = false,
    val stops: List<GtfsRtTripStop> = emptyList(),
)

/**
 * Unified GTFS-Realtime provider implementing both [RealtimeVehicleProvider] and [ServiceAlertProvider]
 * over standard binary Protobuf feeds using [GtfsRtProtoDecoder].
 *
 * Supports:
 * - Resolving route short name, route type, headsign, and stop schedule from `trip_id` via
 *   [tripMetadataResolver] (essential for feeds like KORDIS JMK `gtfsReal.dat` that omit `route_id`).
 * - Computing real-time delays from `TripUpdate` feeds OR directly from live GPS `VehiclePosition`
 *   (`lat`, `lon`, `stop_id`, `current_status`, `timestamp`) projected onto the trip's `stop_times`.
 * - Short in-memory feed cache (10s) so Departure Boards, Home Favorites, Results, and Map share
 *   one live download without hammering upstream.
 * - Automatic fallback to [fallbackEstimatedProvider] on failure or empty feed.
 */
class GtfsRtRealtimeProvider(
    private val httpClient: HttpClient,
    override val regionId: String,
    private val vehiclePositionsUrl: String? = null,
    private val tripUpdatesUrl: String? = null,
    private val alertsUrl: String? = null,
    private val fallbackEstimatedProvider: RealtimeVehicleProvider? = null,
    private val timezone: ZoneId = ZoneId.of("Europe/Prague"),
    private val tripMetadataResolver: (suspend (tripIds: Set<String>) -> Map<String, GtfsRtTripMeta>)? = null,
    private val routeShortNameResolver: (routeId: String?) -> String? = { it },
    private val routeTypeResolver: (routeId: String?) -> RouteType = { RouteType.BUS },
    private val cacheTtlMs: Long = 10_000L,
) : RealtimeVehicleProvider, ServiceAlertProvider {

    override val source: VehiclePositionSource = VehiclePositionSource.LIVE_GPS

    @Volatile
    var hasScheduleMismatch: Boolean = false
        private set

    private val feedCacheMutex = Mutex()
    private val feedCache = HashMap<String, Pair<Long, GtfsRtFeedMessage>>()

    suspend fun clearCache() {
        feedCacheMutex.withLock {
            feedCache.clear()
        }
        hasScheduleMismatch = false
    }

    override suspend fun fetchVehicles(
        bbox: BoundingBox?,
        routeShortNames: Set<String>?,
    ): Result<List<VehiclePosition>> {
        val url = vehiclePositionsUrl?.takeIf { it.isNotBlank() }
        if (url == null) {
            return fallbackEstimatedProvider?.fetchVehicles(bbox, routeShortNames)
                ?: Result.success(emptyList())
        }

        var rawFeedVehicleCount = 0
        val liveResult = runCatching {
            val feed = fetchFeedCached(url)
            rawFeedVehicleCount = feed.vehiclePositions.size
            val tripUpdates = loadTripUpdatesSafe(feed, url)
            val delaysByTripId = tripUpdates.mapNotNull { tu ->
                val tid = tu.tripId ?: return@mapNotNull null
                val delay = tu.delaySeconds ?: return@mapNotNull null
                tid to delay
            }.toMap()
            val canceledTripIds = tripUpdates
                .filter { it.isCanceled }
                .mapNotNull { it.tripId?.takeIf(String::isNotBlank) }
                .toSet()
            val nowMs = System.currentTimeMillis()

            val feedTimestamp = feed.timestampEpochSec
            val candidatePositions = feed.vehiclePositions.filter { vp ->
                if (!SchedulePositionInterpolator.isValidCoordinate(vp.lat, vp.lon)) return@filter false
                if (bbox != null && !bbox.contains(vp.lat, vp.lon)) return@filter false
                // Drop stale vehicles parked in depots (e.g. KORDIS keeps vehicles in feed
                // for hours after their last GPS update).
                if (feedTimestamp != null && vp.timestampEpochSec != null &&
                    (feedTimestamp - vp.timestampEpochSec) > MAX_VEHICLE_AGE_SEC
                ) {
                    return@filter false
                }
                true
            }

            val tripIds = candidatePositions.mapNotNull { it.tripId?.takeIf(String::isNotBlank) }.toSet()
            val resolver = tripMetadataResolver
            val tripMetaById = if (tripIds.isNotEmpty() && resolver != null) {
                runCatching { resolver.invoke(tripIds) }.getOrDefault(emptyMap())
            } else {
                emptyMap()
            }

            var resolvedWithStopsCount = 0
            var rejectedMismatchCount = 0

            val mappedVehicles = candidatePositions.mapNotNull { vp ->
                val meta = vp.tripId?.let { tripMetaById[it] }

                if (meta != null && meta.stops.isNotEmpty()) {
                    resolvedWithStopsCount++
                    if (!isTripMetaConsistentWithVehicle(vp, meta)) {
                        rejectedMismatchCount++
                        return@mapNotNull null
                    }
                }

                val shortName = meta?.routeShortName?.takeIf { it.isNotBlank() }
                    ?: routeShortNameResolver(vp.routeId)?.trim()?.takeIf { it.isNotEmpty() }
                    ?: vp.routeId?.takeIf { it.isNotBlank() }
                    // Only fall back to vehicleLabel when no DB tripMetadataResolver is wired
                    // and the vehicle actually belongs to a trip; otherwise depot vehicles
                    // (tripId == null, vehicleLabel = fleet number like "1101") would appear
                    // as bogus transit lines.
                    ?: if (resolver == null && !vp.tripId.isNullOrBlank()) {
                        vp.vehicleLabel?.takeIf { it.isNotBlank() }
                    } else {
                        null
                    }
                    ?: return@mapNotNull null

                if (!routeShortNames.isNullOrEmpty() && shortName !in routeShortNames) {
                    return@mapNotNull null
                }

                val explicitDelay = vp.tripId?.let { delaysByTripId[it] }
                val computedDelay = explicitDelay
                    ?: if (meta != null && meta.stops.isNotEmpty()) {
                        estimateDelayFromGps(vp = vp, stops = meta.stops, timezone = timezone)
                    } else {
                        null
                    }

                val isTripCanceled = vp.isCanceled || (vp.tripId != null && vp.tripId in canceledTripIds)

                VehiclePosition(
                    vehicleId = vp.vehicleId ?: vp.entityId.ifBlank { "${shortName}_${vp.tripId ?: nowMs}" },
                    regionId = regionId,
                    routeShortName = shortName,
                    routeId = meta?.routeId ?: vp.routeId,
                    routeType = meta?.routeType ?: routeTypeResolver(vp.routeId),
                    tripId = vp.tripId,
                    headsign = meta?.headsign,
                    lat = vp.lat,
                    lon = vp.lon,
                    bearing = vp.bearing,
                    speedMps = vp.speedMps,
                    delaySeconds = computedDelay,
                    lastStopId = vp.stopId,
                    isAtStop = vp.isAtStop,
                    isLowFloor = meta?.wheelchairAccessible ?: false,
                    source = VehiclePositionSource.LIVE_GPS,
                    timestampEpochMs = vp.timestampEpochSec?.let { it * 1_000L } ?: nowMs,
                    occupancyStatus = vp.occupancyStatus,
                    vehicleLabel = vp.vehicleLabel?.trim()?.takeIf { it.isNotEmpty() },
                    isCanceled = isTripCanceled,
                )
            }

            // If the majority of trip_id lookups fail stop/geometry consistency, the local static
            // GTFS database is out of sync with the live GTFS-RT feed (e.g. agency renumbered
            // sequential trip_ids in a newer export). Drop all mismatched live vehicles so the
            // caller cleanly falls back to schedule estimation instead of displaying wrong lines.
            if (resolvedWithStopsCount >= MIN_SAMPLE_FOR_FEED_MISMATCH &&
                rejectedMismatchCount * 2 > resolvedWithStopsCount
            ) {
                hasScheduleMismatch = true
                rawFeedVehicleCount = 0
                emptyList()
            } else {
                if (resolvedWithStopsCount >= MIN_SAMPLE_FOR_FEED_MISMATCH) {
                    hasScheduleMismatch = false
                }
                mappedVehicles
            }
        }

        if (liveResult.isSuccess) {
            val vehicles = liveResult.getOrThrow()
            // Do not falsely fall back to schedule-estimated vehicles when the live feed is
            // healthy and non-empty, merely because a narrow bbox/route filter matched 0 vehicles.
            if (vehicles.isNotEmpty() || rawFeedVehicleCount > 0) {
                return Result.success(vehicles)
            }
        }

        if (fallbackEstimatedProvider != null) {
            return fallbackEstimatedProvider.fetchVehicles(bbox, routeShortNames)
        }

        return liveResult
    }

    suspend fun fetchTripUpdates(): Result<List<GtfsRtTripUpdate>> = runCatching {
        val url = tripUpdatesUrl?.takeIf { it.isNotBlank() }
            ?: vehiclePositionsUrl?.takeIf { it.isNotBlank() }
            ?: return@runCatching emptyList()
        fetchFeedCached(url).tripUpdates
    }

    suspend fun fetchTripDelayUpdates(): Result<List<TripDelayUpdate>> = runCatching {
        val updates = fetchTripUpdates().getOrThrow()
        val nowMs = System.currentTimeMillis()
        updates.mapNotNull { tu ->
            val tid = tu.tripId?.takeIf { it.isNotBlank() } ?: return@mapNotNull null
            if (!tu.isCanceled && tu.delaySeconds == null) return@mapNotNull null
            TripDelayUpdate(
                tripId = tid,
                routeShortName = routeShortNameResolver(tu.routeId)?.trim()?.takeIf { it.isNotEmpty() }
                    ?: tu.routeId.orEmpty(),
                delaySeconds = tu.delaySeconds ?: 0,
                vehicleId = tu.vehicleId,
                timestampEpochMs = tu.timestampEpochSec?.let { it * 1_000L } ?: nowMs,
                isCanceled = tu.isCanceled,
            )
        }
    }

    override suspend fun fetchAlerts(): Result<List<ServiceAlert>> = runCatching {
        val url = alertsUrl?.takeIf { it.isNotBlank() } ?: return@runCatching emptyList()
        val feed = fetchFeedCached(url)

        feed.alerts.map { alert ->
            val firstPeriod = alert.activePeriods.firstOrNull()
            ServiceAlert(
                id = "gtfsrt_${regionId}_${alert.entityId.ifBlank { alert.headerText.hashCode().toString() }}",
                regionId = regionId,
                title = alert.headerText,
                description = alert.descriptionText,
                severity = alert.severity,
                effect = alert.effect,
                affectedRouteShortNames = alert.routeIds.mapNotNull { routeShortNameResolver(it) ?: it }.distinct(),
                affectedStopIds = alert.stopIds,
                activeFromEpochMs = firstPeriod?.startEpochSec?.let { it * 1_000L },
                activeUntilEpochMs = firstPeriod?.endEpochSec?.let { it * 1_000L },
                url = alert.url,
            )
        }
    }

    private suspend fun loadTripUpdatesSafe(
        primaryFeed: GtfsRtFeedMessage,
        primaryUrl: String,
    ): List<GtfsRtTripUpdate> = when {
        tripUpdatesUrl.isNullOrBlank() -> primaryFeed.tripUpdates
        tripUpdatesUrl == primaryUrl -> primaryFeed.tripUpdates
        else -> fetchTripUpdates().getOrDefault(emptyList())
    }

    private suspend fun fetchFeedCached(url: String): GtfsRtFeedMessage = feedCacheMutex.withLock {
        val now = System.currentTimeMillis()
        val cached = feedCache[url]
        if (cached != null && cacheTtlMs > 0L && (now - cached.first) < cacheTtlMs) {
            return@withLock cached.second
        }
        val bytes = fetchBytes(url)
        val decoded = GtfsRtProtoDecoder.decodeFeed(bytes)
        feedCache[url] = now to decoded
        decoded
    }

    private suspend fun fetchBytes(url: String): ByteArray {
        val response = httpClient.get(url) {
            // Explicitly advertise binary protobuf / wildcard so strict servers (e.g. KORDIS IIS)
            // never return HTTP 406 Not Acceptable when Ktor ContentNegotiation adds application/json,
            // and bypass any intermediate proxy cache (KORDIS sets Cache-Control: max-age=86400).
            header(HttpHeaders.Accept, "application/x-protobuf, application/octet-stream, */*")
            header(HttpHeaders.CacheControl, "no-cache")
        }
        check(response.status.isSuccess()) {
            "GTFS-RT feed $url returned HTTP ${response.status.value}"
        }
        return response.readRawBytes()
    }

    companion object {
        /** Maximum allowed age of a vehicle's GPS fix relative to the feed header timestamp. */
        const val MAX_VEHICLE_AGE_SEC: Long = 300L

        /** Minimum sample of resolved trips before concluding the whole static DB is out of sync. */
        const val MIN_SAMPLE_FOR_FEED_MISMATCH: Int = 10

        /** Max GPS distance (km) from any stop on the trip when `vp.stopId` matches `meta.stops`. */
        const val MAX_MATCHED_STOP_DISTANCE_KM: Double = 6.0

        /** Max GPS distance (km) from any stop on the trip when `vp.stopId` is absent. */
        const val MAX_NO_STOP_ID_DISTANCE_KM: Double = 2.5

        /** Max GPS distance (km) when `vp.stopId` is a real stop ID that is NOT in `meta.stops`. */
        const val MAX_UNMATCHED_STOP_DISTANCE_KM: Double = 1.0

        /** Max GPS distance (km) from the active stop-to-stop segment before treating `vp.stopId` as stale. */
        const val MAX_DELAY_SEGMENT_DISTANCE_KM: Double = 2.5

        /** Max GPS distance (km) from the closest stop when estimating delay without a valid `vp.stopId`. */
        const val MAX_DELAY_FALLBACK_STOP_DISTANCE_KM: Double = 1.0

        /** Grace period (seconds) past final-terminus arrival before assuming a completed layover trip. */
        const val FINAL_TERMINUS_LAYOVER_GRACE_SEC: Int = 300

        /** Radius (km) around the final terminus treated as parked on layover once past grace period. */
        const val FINAL_TERMINUS_LAYOVER_RADIUS_KM: Double = 0.5

        /**
         * Verifies that a live GPS fix (`vp`) geometrically and logically matches the static GTFS
         * trip (`meta`) resolved by `trip_id`. Prevents displaying completely wrong lines (e.g. a
         * tram on a suburban road) when an agency renumbers sequential `trip_id`s in a newer GTFS
         * export than the user's offline DB.
         */
        fun isTripMetaConsistentWithVehicle(
            vp: GtfsRtVehiclePosition,
            meta: GtfsRtTripMeta,
        ): Boolean {
            if (meta.stops.isEmpty()) return true
            val minDistKm = minDistanceToStopsKm(vp.lat, vp.lon, meta.stops) ?: return true

            val rawStopId = vp.stopId?.trim().orEmpty()
            val hasMeaningfulStopId = rawStopId.isNotEmpty() && !rawStopId.equals("U00000Z00", ignoreCase = true)
            if (!hasMeaningfulStopId) {
                return minDistKm <= MAX_NO_STOP_ID_DISTANCE_KM
            }

            val normalizedTarget = normalizeStopId(rawStopId)
            val stopBelongsToTrip = meta.stops.any { s ->
                s.stopId == rawStopId || normalizeStopId(s.stopId) == normalizedTarget
            }
            return if (stopBelongsToTrip) {
                minDistKm <= MAX_MATCHED_STOP_DISTANCE_KM
            } else {
                // `vp.stopId` is a concrete stop that does not exist on this trip at all:
                // accept only if the vehicle is right next to the route (e.g. minor detour/platform swap).
                minDistKm <= MAX_UNMATCHED_STOP_DISTANCE_KM
            }
        }

        private fun minDistanceToStopsKm(lat: Double, lon: Double, stops: List<GtfsRtTripStop>): Double? {
            val cosLat = kotlin.math.cos(Math.toRadians(lat))
            var bestKm = Double.MAX_VALUE
            var found = false
            for (s in stops) {
                if (!SchedulePositionInterpolator.isValidCoordinate(s.lat, s.lon)) continue
                val dLatKm = (s.lat - lat) * 111.32
                val dLonKm = (s.lon - lon) * 111.32 * cosLat
                val distKm = kotlin.math.hypot(dLatKm, dLonKm)
                if (distKm < bestKm) {
                    bestKm = distKm
                    found = true
                }
            }
            return if (found) bestKm else null
        }
        /**
         * Normalizes zero-padded KORDIS stop IDs (`U01664Z01` -> `U1664Z1`) so GTFS-RT stop_ids
         * match static GTFS `stop_times.stop_id` rows without regex overhead.
         */
        fun normalizeStopId(stopId: String): String =
            GtfsStopIdNormalizer.normalize(stopId)

        /**
         * Estimates real-time delay in seconds by comparing a vehicle's live GPS fix & target `stop_id`
         * against the trip's scheduled `stop_times`.
         */
        fun estimateDelayFromGps(
            vp: GtfsRtVehiclePosition,
            stops: List<GtfsRtTripStop>,
            timezone: ZoneId,
        ): Int? {
            if (stops.isEmpty()) return null
            val tsSec = vp.timestampEpochSec ?: return null
            val zoned = Instant.ofEpochSecond(tsSec).atZone(timezone)
            var nowSec = zoned.hour * 3600 + zoned.minute * 60 + zoned.second

            // Adjust for post-midnight trips (>= 24:00:00 in GTFS, including trips starting before
            // midnight and continuing past 00:00).
            val firstDep = stops.first().departureSec
            val lastArr = stops.last().arrivalSec
            if ((firstDep >= 86_400 || lastArr >= 86_400) && nowSec < 6 * 3600) {
                nowSec += 86_400
            }

            val rawStopId = vp.stopId?.trim().orEmpty()
            val hasMeaningfulStopId = rawStopId.isNotEmpty() && !rawStopId.equals("U00000Z00", ignoreCase = true)

            // Finished/depot trips reporting sentinel U00000Z00 or blank stop_id well past trip end.
            if (!hasMeaningfulStopId && nowSec > lastArr + FINAL_TERMINUS_LAYOVER_GRACE_SEC) {
                return null
            }

            val matchedIndex = if (hasMeaningfulStopId) {
                val normalizedTarget = normalizeStopId(rawStopId)
                stops.indexOfFirst { s ->
                    s.stopId == rawStopId || normalizeStopId(s.stopId) == normalizedTarget
                }.takeIf { it >= 0 }
            } else {
                null
            }

            var usedMatchedStopId = false
            val idx: Int = if (matchedIndex != null) {
                val curCandidate = stops[matchedIndex]
                val prevCandidate = if (matchedIndex > 0) stops[matchedIndex - 1] else curCandidate
                val segDistKm = distanceToSegmentKm(vp.lat, vp.lon, prevCandidate, curCandidate)
                if (segDistKm == null || segDistKm <= MAX_DELAY_SEGMENT_DISTANCE_KM) {
                    usedMatchedStopId = true
                    matchedIndex
                } else {
                    // `vp.stopId` is stale (GPS is far from the reported segment) — fall back to
                    // the closest stop only if the vehicle is genuinely right on the route.
                    val closest = findClosestStopWithDistanceKm(vp.lat, vp.lon, stops) ?: return null
                    if (closest.second > MAX_DELAY_FALLBACK_STOP_DISTANCE_KM) return null
                    closest.first
                }
            } else {
                val closest = findClosestStopWithDistanceKm(vp.lat, vp.lon, stops) ?: return null
                if (closest.second > MAX_DELAY_FALLBACK_STOP_DISTANCE_KM) return null
                closest.first
            }

            // Vehicle waiting at starting terminus before scheduled departure (many agencies,
            // including KORDIS, already advance `vp.stopId` to `stops[1]` while parked at `stops[0]`).
            if (idx <= 1 && nowSec <= firstDep) {
                return 0
            }

            val cur = stops[idx]
            val effectiveAtStop = vp.isAtStop && usedMatchedStopId
            val frac: Double = if (idx > 0 && !effectiveAtStop) {
                val prev = stops[idx - 1]
                val dx = cur.lat - prev.lat
                val dy = cur.lon - prev.lon
                val denom = dx * dx + dy * dy
                if (denom > 1e-12) {
                    (((vp.lat - prev.lat) * dx + (vp.lon - prev.lon) * dy) / denom).coerceIn(0.0, 1.0)
                } else {
                    0.5
                }
            } else {
                0.0
            }

            // Completed trip parked on layover at/past its final terminus still broadcasting old trip_id.
            if (idx == stops.lastIndex && nowSec > cur.arrivalSec + FINAL_TERMINUS_LAYOVER_GRACE_SEC) {
                val distToLastKm = distanceToStopKm(vp.lat, vp.lon, cur)
                if (effectiveAtStop || distToLastKm == null || distToLastKm <= FINAL_TERMINUS_LAYOVER_RADIUS_KM || frac >= 0.95) {
                    return null
                }
            }

            val expectedSec: Double = when {
                idx == 0 -> cur.departureSec.toDouble()
                effectiveAtStop -> cur.arrivalSec.toDouble()
                else -> {
                    val prev = stops[idx - 1]
                    prev.departureSec + frac * (cur.arrivalSec - prev.departureSec)
                }
            }

            val delaySec = (nowSec - expectedSec).roundToInt()
            // Ignore obvious stale/mismatched trips (e.g. > 90 min late or > 10 min early)
            if (delaySec < -600 || delaySec > 5_400) return null
            return delaySec
        }

        private fun distanceToStopKm(lat: Double, lon: Double, stop: GtfsRtTripStop): Double? {
            if (!SchedulePositionInterpolator.isValidCoordinate(stop.lat, stop.lon)) return null
            val cosLat = kotlin.math.cos(Math.toRadians(lat))
            val dLatKm = (stop.lat - lat) * 111.32
            val dLonKm = (stop.lon - lon) * 111.32 * cosLat
            return kotlin.math.hypot(dLatKm, dLonKm)
        }

        private fun distanceToSegmentKm(
            lat: Double,
            lon: Double,
            a: GtfsRtTripStop,
            b: GtfsRtTripStop,
        ): Double? {
            val validA = SchedulePositionInterpolator.isValidCoordinate(a.lat, a.lon)
            val validB = SchedulePositionInterpolator.isValidCoordinate(b.lat, b.lon)
            if (!validA && !validB) return null
            if (!validA) return distanceToStopKm(lat, lon, b)
            if (!validB) return distanceToStopKm(lat, lon, a)

            val cosLat = kotlin.math.cos(Math.toRadians(lat))
            val ax = (a.lon - lon) * 111.32 * cosLat
            val ay = (a.lat - lat) * 111.32
            val bx = (b.lon - lon) * 111.32 * cosLat
            val by = (b.lat - lat) * 111.32
            val dx = bx - ax
            val dy = by - ay
            val denom = dx * dx + dy * dy
            if (denom < 1e-12) return kotlin.math.hypot(ax, ay)
            val t = (-(ax * dx + ay * dy) / denom).coerceIn(0.0, 1.0)
            return kotlin.math.hypot(ax + t * dx, ay + t * dy)
        }

        private fun findClosestStopWithDistanceKm(
            lat: Double,
            lon: Double,
            stops: List<GtfsRtTripStop>,
        ): Pair<Int, Double>? {
            val cosLat = kotlin.math.cos(Math.toRadians(lat))
            var bestIdx = -1
            var bestKm = Double.MAX_VALUE
            for (i in stops.indices) {
                val s = stops[i]
                if (!SchedulePositionInterpolator.isValidCoordinate(s.lat, s.lon)) continue
                val dLatKm = (s.lat - lat) * 111.32
                val dLonKm = (s.lon - lon) * 111.32 * cosLat
                val km = kotlin.math.hypot(dLatKm, dLonKm)
                if (km < bestKm) {
                    bestKm = km
                    bestIdx = i
                }
            }
            return if (bestIdx >= 0) bestIdx to bestKm else null
        }
    }
}
