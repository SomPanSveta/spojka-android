package dev.spoj.transit.data.gtfs

import dev.spoj.transit.core.database.region.AndroidReadOnlySqlOpener
import dev.spoj.transit.core.database.region.ReadOnlySqlDatabase
import dev.spoj.transit.core.database.region.ReadOnlySqlOpener
import dev.spoj.transit.core.database.region.RegionDao
import dev.spoj.transit.core.database.region.RegionDatabaseManager
import dev.spoj.transit.core.model.GtfsDate
import dev.spoj.transit.core.model.GtfsTime
import dev.spoj.transit.core.model.Stop
import dev.spoj.transit.core.model.StopTime
import dev.spoj.transit.core.model.Transfer
import dev.spoj.transit.core.model.Trip
import dev.spoj.transit.core.routing.RaptorTimetableData
import dev.spoj.transit.core.routing.RaptorTripSchedule
import dev.spoj.transit.core.routing.RoutingDataProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.time.LocalDate

/**
 * Production SQLite-backed [RoutingDataProvider] that loads a daily [RaptorTimetableData]
 * snapshot from `region_<id>.db` for [dev.spoj.transit.core.routing.LocalRaptorRoutingEngine].
 *
 * Includes:
 * - Today's active services (`timeOffsetSec = 0`, including `>= 24:00:00` night trips),
 * - Yesterday's active night spillover trips (`departure_sec >= 86400`, `timeOffsetSec = -86400`),
 * - Tomorrow's early-morning trips (`departure_sec <= 14400`, `timeOffsetSec = +86400`).
 */
class RegionRoutingDataProvider(
    private val regionDatabaseManager: RegionDatabaseManager,
    private val sqlOpener: ReadOnlySqlOpener = AndroidReadOnlySqlOpener,
) : RoutingDataProvider {

    override suspend fun isRegionAvailable(regionId: String): Boolean =
        regionDatabaseManager.isRegionInstalledOnDisk(regionId)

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

            val allServiceIds = todayServices + yesterdayServices + tomorrowServices
            if (allServiceIds.isEmpty()) {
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

            val tripsByService = loadTripsForServices(db, allServiceIds)
            val allRelevantTripIds = tripsByService.values.flatten().map { it.tripId }.toSet()
            val stopTimesByTrip = loadStopTimesForTrips(db, allRelevantTripIds)

            val schedules = ArrayList<RaptorTripSchedule>(allRelevantTripIds.size)

            // 1. Yesterday's night spillover trips (trips containing any stop_time >= 24:00:00)
            for (serviceId in yesterdayServices) {
                for (trip in tripsByService[serviceId].orEmpty()) {
                    val st = stopTimesByTrip[trip.tripId] ?: continue
                    if (st.size >= 2 && st.last().arrivalSec >= GtfsTime.SECONDS_PER_DAY) {
                        schedules.add(
                            RaptorTripSchedule(
                                trip = trip,
                                stopTimes = st,
                                timeOffsetSec = -GtfsTime.SECONDS_PER_DAY,
                            )
                        )
                    }
                }
            }

            // 2. Today's trips
            for (serviceId in todayServices) {
                for (trip in tripsByService[serviceId].orEmpty()) {
                    val st = stopTimesByTrip[trip.tripId] ?: continue
                    if (st.size >= 2) {
                        schedules.add(
                            RaptorTripSchedule(
                                trip = trip,
                                stopTimes = st,
                                timeOffsetSec = 0,
                            )
                        )
                    }
                }
            }

            // 3. Tomorrow's early-morning trips (00:00..04:00) for post-midnight transfers
            for (serviceId in tomorrowServices) {
                for (trip in tripsByService[serviceId].orEmpty()) {
                    val st = stopTimesByTrip[trip.tripId] ?: continue
                    if (st.size >= 2 && st.first().departureSec <= 4 * GtfsTime.SECONDS_PER_HOUR) {
                        schedules.add(
                            RaptorTripSchedule(
                                trip = trip,
                                stopTimes = st,
                                timeOffsetSec = GtfsTime.SECONDS_PER_DAY,
                            )
                        )
                    }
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

    private fun loadTripsForServices(
        db: ReadOnlySqlDatabase,
        serviceIds: Set<String>,
    ): Map<String, MutableList<Trip>> {
        val result = HashMap<String, MutableList<Trip>>(serviceIds.size)
        val sql = """
            SELECT trip_id, route_id, service_id, trip_headsign, direction_id,
                   block_id, shape_id, wheelchair_accessible, bikes_allowed
            FROM trips
        """.trimIndent()
        db.rawQuery(sql).use { c ->
            while (c.moveToNext()) {
                val serviceId = c.getString(2).orEmpty()
                if (serviceId !in serviceIds) continue
                val trip = Trip(
                    tripId = c.getString(0).orEmpty(),
                    routeId = c.getString(1).orEmpty(),
                    serviceId = serviceId,
                    headsign = c.getString(3),
                    directionId = c.getInt(4),
                    blockId = c.getString(5),
                    shapeId = c.getString(6),
                    wheelchairAccessible = c.getInt(7),
                    bikesAllowed = c.getInt(8),
                )
                result.getOrPut(serviceId) { ArrayList() }.add(trip)
            }
        }
        return result
    }

    private fun loadStopTimesForTrips(
        db: ReadOnlySqlDatabase,
        tripIds: Set<String>,
    ): Map<String, MutableList<StopTime>> {
        if (tripIds.isEmpty()) return emptyMap()
        val result = HashMap<String, MutableList<StopTime>>(tripIds.size)
        val sql = """
            SELECT trip_id, stop_sequence, stop_id, arrival_sec, departure_sec,
                   pickup_type, drop_off_type, shape_dist_traveled
            FROM stop_times
            ORDER BY trip_id, stop_sequence
        """.trimIndent()
        db.rawQuery(sql).use { c ->
            while (c.moveToNext()) {
                val tripId = c.getString(0).orEmpty()
                if (tripId !in tripIds) continue
                val st = StopTime(
                    tripId = tripId,
                    stopSequence = c.getInt(1),
                    stopId = c.getString(2).orEmpty(),
                    arrivalSec = c.getInt(3),
                    departureSec = c.getInt(4),
                    pickupType = c.getInt(5),
                    dropOffType = c.getInt(6),
                    shapeDistTraveled = if (c.isNull(7)) null else c.getDouble(7),
                )
                result.getOrPut(tripId) { ArrayList(16) }.add(st)
            }
        }
        return result
    }
}
