package dev.spojka.transit.data.gtfs

import dev.spojka.transit.core.database.region.AndroidReadOnlySqlOpener
import dev.spojka.transit.core.database.region.ReadOnlySqlDatabase
import dev.spojka.transit.core.database.region.ReadOnlySqlOpener
import dev.spojka.transit.core.database.region.RegionDao
import dev.spojka.transit.core.database.region.RegionDatabaseManager
import dev.spojka.transit.core.model.GtfsDate
import dev.spojka.transit.core.model.GtfsTime
import dev.spojka.transit.core.model.Stop
import dev.spojka.transit.core.model.StopTime
import dev.spojka.transit.core.model.Transfer
import dev.spojka.transit.core.model.Trip
import dev.spojka.transit.core.routing.RaptorGraph
import dev.spojka.transit.core.routing.RaptorGraphBuilder
import dev.spojka.transit.core.routing.RaptorPattern
import dev.spojka.transit.core.routing.RaptorTimetableData
import dev.spojka.transit.core.routing.RaptorTripSchedule
import dev.spojka.transit.core.routing.RoutingDataProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.time.LocalDate

/**
 * Production SQLite-backed [RoutingDataProvider] that builds daily [RaptorGraph] snapshots
 * directly from `region_<id>.db` for [dev.spojka.transit.core.routing.LocalRaptorRoutingEngine].
 *
 * Android-optimized loading strategy:
 * - Filters `trips` in SQL using `idx_trips_service` (`WHERE service_id IN (...)`).
 * - Queries extra yesterday/tomorrow spillover services with `EXISTS` predicates so only the
 *   tiny handful of post-midnight / early-morning spillover trips are loaded.
 * - Reads `stop_times` in 300-trip chunks (`WHERE trip_id IN (...)`), utilizing the `WITHOUT ROWID`
 *   primary key `(trip_id, stop_sequence)` so every chunk fits in a single 2 MB Android
 *   `CursorWindow` (zero quadratic re-scans and zero `ORDER BY` temp B-tree).
 * - [loadRaptorGraph] streams rows directly into [RaptorGraphBuilder.StreamingBuilder] with
 *   zero intermediate [StopTime] object allocations.
 */
class RegionRoutingDataProvider(
    private val regionDatabaseManager: RegionDatabaseManager,
    private val sqlOpener: ReadOnlySqlOpener = AndroidReadOnlySqlOpener,
) : RoutingDataProvider {

    override suspend fun isRegionAvailable(regionId: String): Boolean =
        regionDatabaseManager.isRegionInstalledOnDisk(regionId)

    override suspend fun loadRaptorGraph(
        regionId: String,
        serviceDate: LocalDate,
        maxIndexedWalkMeters: Int,
    ): RaptorGraph? = withContext(Dispatchers.IO) {
        val dbFile = regionDatabaseManager.getRegionDbFile(regionId)
        if (!dbFile.exists() || dbFile.length() == 0L) {
            return@withContext null
        }

        sqlOpener.openReadOnly(dbFile).use { db ->
            val dao = RegionDao(db)
            val meta = dao.getFeedMeta()
            val stops = loadAllStops(db)
            val routes = dao.getAllRoutes()
            val transfers = loadAllTransfers(db)

            val builder = RaptorGraphBuilder.StreamingBuilder(
                regionId = regionId,
                serviceDate = serviceDate,
                timezone = meta.timezone,
                stopsList = stops,
                routesList = routes,
                transfers = transfers,
                maxIndexedWalkMeters = maxIndexedWalkMeters,
            )

            val todayInt = GtfsDate.toInt(serviceDate)
            val yesterdayInt = GtfsDate.toInt(serviceDate.minusDays(1))
            val tomorrowInt = GtfsDate.toInt(serviceDate.plusDays(1))

            val todayServices = dao.getActiveServiceIds(todayInt)
            val yesterdayServices = dao.getActiveServiceIds(yesterdayInt)
            val tomorrowServices = dao.getActiveServiceIds(tomorrowInt)

            if (todayServices.isEmpty() && yesterdayServices.isEmpty() && tomorrowServices.isEmpty()) {
                return@use builder.build()
            }

            // Load only needed trips:
            //  1) all todayServices trips (via idx_trips_service),
            //  2) extra yesterdayServices trips that actually run past 24:00:00,
            //  3) extra tomorrowServices trips that actually start <= 04:00:00.
            val tripsById = HashMap<String, CompactTripMeta>(24_000)
            loadCompactTripsForServices(db, todayServices, extraExistsPredicate = null, target = tripsById)

            val extraYesterday = yesterdayServices - todayServices
            if (extraYesterday.isNotEmpty()) {
                loadCompactTripsForServices(
                    db = db,
                    serviceIds = extraYesterday,
                    extraExistsPredicate = "EXISTS (SELECT 1 FROM stop_times st WHERE st.trip_id = t.trip_id AND st.arrival_sec >= ${GtfsTime.SECONDS_PER_DAY})",
                    target = tripsById,
                )
            }

            val extraTomorrow = tomorrowServices - todayServices
            if (extraTomorrow.isNotEmpty()) {
                loadCompactTripsForServices(
                    db = db,
                    serviceIds = extraTomorrow,
                    extraExistsPredicate = "EXISTS (SELECT 1 FROM stop_times st WHERE st.trip_id = t.trip_id AND st.departure_sec <= $EARLY_MORNING_CUTOFF_SEC)",
                    target = tripsById,
                )
            }

            if (tripsById.isEmpty()) {
                return@use builder.build()
            }

            // Sort trip_ids so each 300-trip chunk scans contiguous WITHOUT ROWID B-tree pages.
            val tripIdList = ArrayList<String>(tripsById.size)
            tripIdList.addAll(tripsById.keys)
            tripIdList.sort()

            var scratchStops = IntArray(64)
            var scratchArrs = IntArray(64)
            var scratchDeps = IntArray(64)
            var scratchFlags = ByteArray(64)

            fun flushTrip(trip: CompactTripMeta?, count: Int) {
                if (trip == null || count < 2) return
                val svc = trip.serviceId
                if (svc in todayServices) {
                    builder.addTrip(
                        tripId = trip.tripId,
                        routeId = trip.routeId,
                        headsign = trip.headsign,
                        shapeId = trip.shapeId,
                        wheelchairAccessible = trip.wheelchairAccessible,
                        bikesAllowed = trip.bikesAllowed,
                        stopIndices = scratchStops,
                        arrivals = scratchArrs,
                        departures = scratchDeps,
                        flags = scratchFlags,
                        count = count,
                        timeOffsetSec = 0,
                    )
                }
                if (svc in yesterdayServices && scratchArrs[count - 1] >= GtfsTime.SECONDS_PER_DAY) {
                    builder.addTrip(
                        tripId = trip.tripId,
                        routeId = trip.routeId,
                        headsign = trip.headsign,
                        shapeId = trip.shapeId,
                        wheelchairAccessible = trip.wheelchairAccessible,
                        bikesAllowed = trip.bikesAllowed,
                        stopIndices = scratchStops,
                        arrivals = scratchArrs,
                        departures = scratchDeps,
                        flags = scratchFlags,
                        count = count,
                        timeOffsetSec = -GtfsTime.SECONDS_PER_DAY,
                    )
                }
                if (svc in tomorrowServices && scratchDeps[0] <= EARLY_MORNING_CUTOFF_SEC) {
                    builder.addTrip(
                        tripId = trip.tripId,
                        routeId = trip.routeId,
                        headsign = trip.headsign,
                        shapeId = trip.shapeId,
                        wheelchairAccessible = trip.wheelchairAccessible,
                        bikesAllowed = trip.bikesAllowed,
                        stopIndices = scratchStops,
                        arrivals = scratchArrs,
                        departures = scratchDeps,
                        flags = scratchFlags,
                        count = count,
                        timeOffsetSec = GtfsTime.SECONDS_PER_DAY,
                    )
                }
            }

            var offset = 0
            while (offset < tripIdList.size) {
                val end = minOf(offset + STOP_TIMES_TRIP_CHUNK_SIZE, tripIdList.size)
                val chunkSize = end - offset
                val args = Array(chunkSize) { tripIdList[offset + it] }
                val sql = buildString(96 + chunkSize * 2) {
                    append(
                        "SELECT trip_id, stop_id, arrival_sec, departure_sec, pickup_type, drop_off_type " +
                            "FROM stop_times WHERE trip_id IN ("
                    )
                    appendPlaceholders(chunkSize)
                    append(')')
                }

                var currentTripId: String? = null
                var currentTrip: CompactTripMeta? = null
                var count = 0

                db.rawQuery(sql, args).use { c ->
                    while (c.moveToNext()) {
                        val tid = c.getString(0) ?: continue
                        if (tid != currentTripId) {
                            flushTrip(currentTrip, count)
                            currentTripId = tid
                            currentTrip = tripsById[tid]
                            count = 0
                        }
                        if (currentTrip == null) continue
                        val stopId = c.getString(1) ?: continue
                        val sIdx = builder.resolveStopIndex(stopId)
                        if (sIdx < 0) continue

                        if (count == scratchStops.size) {
                            val newCap = scratchStops.size * 2
                            scratchStops = scratchStops.copyOf(newCap)
                            scratchArrs = scratchArrs.copyOf(newCap)
                            scratchDeps = scratchDeps.copyOf(newCap)
                            scratchFlags = scratchFlags.copyOf(newCap)
                        }
                        scratchStops[count] = sIdx
                        scratchArrs[count] = c.getInt(2)
                        scratchDeps[count] = c.getInt(3)
                        var f = 0
                        if (c.getInt(4) == 1) f = f or RaptorPattern.FLAG_NO_PICKUP
                        if (c.getInt(5) == 1) f = f or RaptorPattern.FLAG_NO_DROPOFF
                        scratchFlags[count] = f.toByte()
                        count++
                    }
                }
                flushTrip(currentTrip, count)
                offset = end
            }

            builder.build()
        }
    }

    override suspend fun loadTimetableData(
        regionId: String,
        serviceDate: LocalDate,
    ): RaptorTimetableData? = withContext(Dispatchers.IO) {
        val dbFile = regionDatabaseManager.getRegionDbFile(regionId)
        if (!dbFile.exists() || dbFile.length() == 0L) {
            return@withContext null
        }

        sqlOpener.openReadOnly(dbFile).use { db ->
            val dao = RegionDao(db)
            val meta = dao.getFeedMeta()
            val stops = loadAllStops(db)
            val routes = dao.getAllRoutes()
            val transfers = loadAllTransfers(db)

            val todayInt = GtfsDate.toInt(serviceDate)
            val yesterdayInt = GtfsDate.toInt(serviceDate.minusDays(1))
            val tomorrowInt = GtfsDate.toInt(serviceDate.plusDays(1))

            val todayServices = dao.getActiveServiceIds(todayInt)
            val yesterdayServices = dao.getActiveServiceIds(yesterdayInt)
            val tomorrowServices = dao.getActiveServiceIds(tomorrowInt)

            if (todayServices.isEmpty() && yesterdayServices.isEmpty() && tomorrowServices.isEmpty()) {
                return@use RaptorTimetableData(
                    regionId = regionId,
                    serviceDate = serviceDate,
                    timezone = meta.timezone,
                    stops = stops,
                    routes = routes,
                    trips = emptyList(),
                    transfers = transfers,
                )
            }

            val tripsById = HashMap<String, Trip>(24_000)
            loadTripsForServices(db, todayServices, extraExistsPredicate = null, target = tripsById)

            val extraYesterday = yesterdayServices - todayServices
            if (extraYesterday.isNotEmpty()) {
                loadTripsForServices(
                    db = db,
                    serviceIds = extraYesterday,
                    extraExistsPredicate = "EXISTS (SELECT 1 FROM stop_times st WHERE st.trip_id = t.trip_id AND st.arrival_sec >= ${GtfsTime.SECONDS_PER_DAY})",
                    target = tripsById,
                )
            }

            val extraTomorrow = tomorrowServices - todayServices
            if (extraTomorrow.isNotEmpty()) {
                loadTripsForServices(
                    db = db,
                    serviceIds = extraTomorrow,
                    extraExistsPredicate = "EXISTS (SELECT 1 FROM stop_times st WHERE st.trip_id = t.trip_id AND st.departure_sec <= $EARLY_MORNING_CUTOFF_SEC)",
                    target = tripsById,
                )
            }

            val stopTimesByTrip = loadStopTimesForTrips(db, tripsById.keys)
            val schedules = ArrayList<RaptorTripSchedule>(tripsById.size)

            for (trip in tripsById.values) {
                val st = stopTimesByTrip[trip.tripId] ?: continue
                if (st.size < 2) continue
                val svc = trip.serviceId
                if (svc in yesterdayServices && st.last().arrivalSec >= GtfsTime.SECONDS_PER_DAY) {
                    schedules.add(
                        RaptorTripSchedule(
                            trip = trip,
                            stopTimes = st,
                            timeOffsetSec = -GtfsTime.SECONDS_PER_DAY,
                        )
                    )
                }
                if (svc in todayServices) {
                    schedules.add(
                        RaptorTripSchedule(
                            trip = trip,
                            stopTimes = st,
                            timeOffsetSec = 0,
                        )
                    )
                }
                if (svc in tomorrowServices && st.first().departureSec <= EARLY_MORNING_CUTOFF_SEC) {
                    schedules.add(
                        RaptorTripSchedule(
                            trip = trip,
                            stopTimes = st,
                            timeOffsetSec = GtfsTime.SECONDS_PER_DAY,
                        )
                    )
                }
            }

            RaptorTimetableData(
                regionId = regionId,
                serviceDate = serviceDate,
                timezone = meta.timezone,
                stops = stops,
                routes = routes,
                trips = schedules,
                transfers = transfers,
            )
        }
    }

    override suspend fun getNearbyStops(
        regionId: String,
        lat: Double,
        lon: Double,
        radiusMeters: Double,
    ): List<Stop> = regionDatabaseManager.withRegionDao(regionId) { dao ->
        dao.getNearbyStops(lat, lon, radiusMeters, limit = 50).map { it.stop }
    }.orEmpty()

    override suspend fun getTransfersFrom(regionId: String, stopId: String): List<Transfer> =
        regionDatabaseManager.withRegionDao(regionId) { dao ->
            dao.getTransfersFrom(stopId)
        }.orEmpty()

    override suspend fun getTripStopTimes(regionId: String, tripId: String): List<StopTime> =
        regionDatabaseManager.withRegionDao(regionId) { dao ->
            dao.getTripStopTimes(tripId)
        }.orEmpty()

    private class CompactTripMeta(
        val tripId: String,
        val routeId: String,
        val serviceId: String,
        val headsign: String?,
        val shapeId: String?,
        val wheelchairAccessible: Boolean,
        val bikesAllowed: Boolean,
    )

    private fun loadAllStops(db: ReadOnlySqlDatabase): List<Stop> {
        val sql = """
            SELECT stop_id, stop_name, stop_name_ascii, stop_lat, stop_lon,
                   location_type, parent_station, platform_code, zone_id, wheelchair_boarding
            FROM stops
        """.trimIndent()
        return db.rawQuery(sql).use { c ->
            buildList {
                while (c.moveToNext()) {
                    add(
                        Stop(
                            stopId = c.getString(0).orEmpty(),
                            stopName = c.getString(1).orEmpty(),
                            stopNameAscii = c.getString(2).orEmpty(),
                            lat = c.getDouble(3),
                            lon = c.getDouble(4),
                            locationType = c.getInt(5),
                            parentStation = c.getString(6),
                            platformCode = c.getString(7),
                            zoneId = c.getString(8),
                            wheelchairBoarding = c.getInt(9),
                        )
                    )
                }
            }
        }
    }

    private fun loadAllTransfers(db: ReadOnlySqlDatabase): List<Transfer> {
        val sql = "SELECT from_stop_id, to_stop_id, transfer_type, min_transfer_time FROM transfers"
        return db.rawQuery(sql).use { c ->
            buildList {
                while (c.moveToNext()) {
                    add(
                        Transfer(
                            fromStopId = c.getString(0).orEmpty(),
                            toStopId = c.getString(1).orEmpty(),
                            transferType = c.getInt(2),
                            minTransferTimeSec = if (c.isNull(3)) null else c.getInt(3),
                        )
                    )
                }
            }
        }
    }

    private fun loadCompactTripsForServices(
        db: ReadOnlySqlDatabase,
        serviceIds: Set<String>,
        extraExistsPredicate: String?,
        target: MutableMap<String, CompactTripMeta>,
    ) {
        if (serviceIds.isEmpty()) return
        val list = serviceIds.toList()
        var offset = 0
        while (offset < list.size) {
            val end = minOf(offset + SERVICE_IN_CHUNK_SIZE, list.size)
            val chunkSize = end - offset
            val args = Array(chunkSize) { list[offset + it] }
            val sql = buildString(180 + chunkSize * 2) {
                append(
                    "SELECT t.trip_id, t.route_id, t.service_id, t.trip_headsign, " +
                        "t.shape_id, t.wheelchair_accessible, t.bikes_allowed " +
                        "FROM trips t WHERE t.service_id IN ("
                )
                appendPlaceholders(chunkSize)
                append(')')
                if (extraExistsPredicate != null) {
                    append(" AND ")
                    append(extraExistsPredicate)
                }
            }
            db.rawQuery(sql, args).use { c ->
                while (c.moveToNext()) {
                    val tid = c.getString(0) ?: continue
                    if (tid in target) continue
                    target[tid] = CompactTripMeta(
                        tripId = tid,
                        routeId = c.getString(1).orEmpty(),
                        serviceId = c.getString(2).orEmpty(),
                        headsign = c.getString(3),
                        shapeId = c.getString(4),
                        wheelchairAccessible = c.getInt(5) == 1,
                        bikesAllowed = c.getInt(6) == 1,
                    )
                }
            }
            offset = end
        }
    }

    private fun loadTripsForServices(
        db: ReadOnlySqlDatabase,
        serviceIds: Set<String>,
        extraExistsPredicate: String?,
        target: MutableMap<String, Trip>,
    ) {
        if (serviceIds.isEmpty()) return
        val list = serviceIds.toList()
        var offset = 0
        while (offset < list.size) {
            val end = minOf(offset + SERVICE_IN_CHUNK_SIZE, list.size)
            val chunkSize = end - offset
            val args = Array(chunkSize) { list[offset + it] }
            val sql = buildString(200 + chunkSize * 2) {
                append(
                    "SELECT t.trip_id, t.route_id, t.service_id, t.trip_headsign, t.direction_id, " +
                        "t.block_id, t.shape_id, t.wheelchair_accessible, t.bikes_allowed " +
                        "FROM trips t WHERE t.service_id IN ("
                )
                appendPlaceholders(chunkSize)
                append(')')
                if (extraExistsPredicate != null) {
                    append(" AND ")
                    append(extraExistsPredicate)
                }
            }
            db.rawQuery(sql, args).use { c ->
                while (c.moveToNext()) {
                    val tid = c.getString(0) ?: continue
                    if (tid in target) continue
                    target[tid] = Trip(
                        tripId = tid,
                        routeId = c.getString(1).orEmpty(),
                        serviceId = c.getString(2).orEmpty(),
                        headsign = c.getString(3),
                        directionId = c.getInt(4),
                        blockId = c.getString(5),
                        shapeId = c.getString(6),
                        wheelchairAccessible = c.getInt(7),
                        bikesAllowed = c.getInt(8),
                    )
                }
            }
            offset = end
        }
    }

    private fun loadStopTimesForTrips(
        db: ReadOnlySqlDatabase,
        tripIds: Set<String>,
    ): Map<String, MutableList<StopTime>> {
        if (tripIds.isEmpty()) return emptyMap()
        val result = HashMap<String, MutableList<StopTime>>(tripIds.size)
        val tripIdList = ArrayList<String>(tripIds)
        tripIdList.sort()
        var offset = 0
        while (offset < tripIdList.size) {
            val end = minOf(offset + STOP_TIMES_TRIP_CHUNK_SIZE, tripIdList.size)
            val chunkSize = end - offset
            val args = Array(chunkSize) { tripIdList[offset + it] }
            val sql = buildString(140 + chunkSize * 2) {
                append(
                    "SELECT trip_id, stop_sequence, stop_id, arrival_sec, departure_sec, " +
                        "pickup_type, drop_off_type " +
                        "FROM stop_times WHERE trip_id IN ("
                )
                appendPlaceholders(chunkSize)
                append(')')
            }
            db.rawQuery(sql, args).use { c ->
                while (c.moveToNext()) {
                    val tripId = c.getString(0).orEmpty()
                    val st = StopTime(
                        tripId = tripId,
                        stopSequence = c.getInt(1),
                        stopId = c.getString(2).orEmpty(),
                        arrivalSec = c.getInt(3),
                        departureSec = c.getInt(4),
                        pickupType = c.getInt(5),
                        dropOffType = c.getInt(6),
                        shapeDistTraveled = null,
                    )
                    result.getOrPut(tripId) { ArrayList(16) }.add(st)
                }
            }
            offset = end
        }
        return result
    }

    private fun StringBuilder.appendPlaceholders(count: Int) {
        for (i in 0 until count) {
            if (i > 0) append(',')
            append('?')
        }
    }

    companion object {
        private const val EARLY_MORNING_CUTOFF_SEC = 4 * GtfsTime.SECONDS_PER_HOUR
        private const val SERVICE_IN_CHUNK_SIZE = 450
        private const val STOP_TIMES_TRIP_CHUNK_SIZE = 300
    }
}
