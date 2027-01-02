package dev.spojka.transit.core.database.region

import dev.spojka.transit.core.model.CalendarDateException
import dev.spojka.transit.core.model.Departure
import dev.spojka.transit.core.model.FeedMeta
import dev.spojka.transit.core.model.GeoCoordinates
import dev.spojka.transit.core.model.GtfsDate
import dev.spojka.transit.core.model.GtfsTime
import dev.spojka.transit.core.model.NearbyStop
import dev.spojka.transit.core.model.Route
import dev.spojka.transit.core.model.RouteType
import dev.spojka.transit.core.model.ServiceCalendar
import dev.spojka.transit.core.model.ServiceCalendarResolver
import dev.spojka.transit.core.model.ShapePoint
import dev.spojka.transit.core.model.Stop
import dev.spojka.transit.core.model.StopNameSanitizer
import dev.spojka.transit.core.model.StopTime
import dev.spojka.transit.core.model.TextNormalizer
import dev.spojka.transit.core.model.Transfer
import java.time.DayOfWeek
import java.time.LocalDate
import kotlin.math.cos

data class ActiveTripSummary(
    val tripId: String,
    val routeId: String,
    val routeShortName: String,
    val routeType: RouteType,
    val headsign: String?,
    val shapeId: String?,
    val serviceDate: Int,
    val effectiveQueryTimeSec: Int,
    val wheelchairAccessible: Boolean,
)

/**
 * Logical transit station grouping child platforms by `parent_station` or identical
 * normalized stop name within 250 meters.
 */
data class StopGroup(
    val primaryStop: Stop,
    val platforms: List<Stop>,
    val routeTypes: List<RouteType> = emptyList(),
    val typicalHeadsigns: List<String> = emptyList(),
    val platformHeadsigns: Map<String, List<String>> = emptyMap(),
) {
    val allStopIds: List<String>
        get() = (listOf(primaryStop.stopId) + platforms.map { it.stopId }).distinct()
}

data class TripTimelineStop(
    val stopSequence: Int,
    val stopId: String,
    val stopName: String,
    val platformCode: String?,
    val arrivalSec: Int,
    val departureSec: Int,
    val lat: Double,
    val lon: Double,
    val wheelchairBoarding: Int,
    val zoneId: String? = null,
)

/**
 * Result of finding the previous (`direction < 0`) or next (`direction > 0`) scheduled trip
 * on the same route connecting the boarding stop (or sibling platform) to the alighting stop.
 */
data class AdjacentLegTripMatch(
    val tripId: String,
    val boardStopSequence: Int,
    val alightStopSequence: Int,
    val departureSec: Int,
    val arrivalSec: Int,
    val headsign: String,
    val shapeId: String?,
    val wheelchairAccessible: Boolean,
    val bikesAllowed: Boolean,
    val timelineSlice: List<TripTimelineStop>,
)

data class RouteDirectionInfo(
    val directionId: Int,
    val headsign: String,
    val tripCount: Int,
)

enum class ServiceDayKind {
    WORKDAYS,
    SATURDAYS,
    SUNDAYS_HOLIDAYS,
}

/**
 * Classic CZ/SK stop-pole timetable grid grouping scheduled departure minutes by hour.
 */
data class StopTimetableGrid(
    val stopId: String,
    val routeId: String,
    val directionId: Int,
    val serviceDayKind: ServiceDayKind,
    val departuresByHour: Map<Int, List<Int>>,
    val headsign: String?,
)

data class BatchTripStopInfo(
    val stopSequence: Int,
    val stopId: String,
    val arrivalSec: Int,
    val departureSec: Int,
    val lat: Double,
    val lon: Double,
)

data class BatchTripMeta(
    val tripId: String,
    val routeId: String,
    val routeShortName: String,
    val routeType: RouteType,
    val headsign: String?,
    val wheelchairAccessible: Boolean,
    val stops: List<BatchTripStopInfo>,
)

/**
 * Pure SQL query layer over a single per-region SQLite GTFS database (`region_<id>.db`).
 */
class RegionDao(
    private val db: ReadOnlySqlDatabase,
) {

    /**
     * Checks `PRAGMA table_info(trips)` once per DAO/connection so older prebuilt SQLite DBs
     * lacking `bikes_allowed` never crash on bike-aware queries.
     */
    val hasBikesAllowedColumn: Boolean by lazy(LazyThreadSafetyMode.NONE) {
        runCatching {
            db.rawQuery("PRAGMA table_info(trips)").use { cursor ->
                while (cursor.moveToNext()) {
                    val colName = cursor.getString(1)
                    if (colName.equals("bikes_allowed", ignoreCase = true)) {
                        return@use true
                    }
                }
                false
            }
        }.getOrDefault(false)
    }

    private val bikesAllowedSelectExpr: String
        get() = if (hasBikesAllowedColumn) "COALESCE(t.bikes_allowed, 0)" else "0"

    fun getFeedMeta(): FeedMeta {
        val map = mutableMapOf<String, String>()
        db.rawQuery("SELECT key, value FROM feed_meta").use { cursor ->
            while (cursor.moveToNext()) {
                val k = cursor.getString(0) ?: continue
                val v = cursor.getString(1) ?: continue
                map[k] = v
            }
        }
        return FeedMeta(
            schemaVersion = map["schema_version"]?.toIntOrNull() ?: RegionSchema.SCHEMA_VERSION,
            regionId = map["region_id"].orEmpty(),
            feedPublisherName = map["feed_publisher_name"],
            feedVersion = map["feed_version"],
            validFrom = map["valid_from"]?.let { runCatching { GtfsDate.parseFlexible(it) }.getOrDefault(0) } ?: 0,
            validTo = map["valid_to"]?.let { runCatching { GtfsDate.parseFlexible(it) }.getOrDefault(0) } ?: 0,
            timezone = map["timezone"] ?: "Europe/Prague",
            builtAt = map["built_at"],
        )
    }

    fun getStopById(stopId: String): Stop? {
        val sql = """
            SELECT stop_id, stop_name, stop_name_ascii, stop_lat, stop_lon,
                   location_type, parent_station, platform_code, zone_id, wheelchair_boarding
            FROM stops
            WHERE stop_id = ?
            LIMIT 1
        """.trimIndent()
        return db.rawQuery(sql, arrayOf(stopId)).use { cursor ->
            if (cursor.moveToNext()) cursor.readStop() else null
        }
    }

    fun getChildStops(parentStationId: String): List<Stop> {
        val sql = """
            SELECT stop_id, stop_name, stop_name_ascii, stop_lat, stop_lon,
                   location_type, parent_station, platform_code, zone_id, wheelchair_boarding
            FROM stops
            WHERE parent_station = ?
            ORDER BY platform_code ASC, stop_id ASC
        """.trimIndent()
        return db.rawQuery(sql, arrayOf(parentStationId)).use { cursor ->
            buildList {
                while (cursor.moveToNext()) add(cursor.readStop())
            }
        }
    }

    /**
     * Diacritic-insensitive FTS4 prefix search with Czech/Slovak abbreviation expansion
     * ("hl. n." -> "hlavni nadrazi" / "hlavna stanica").
     * Uses standard FTS4 syntax compatible with stock Android SQLiteDatabase across API 26–36.
     */
    fun searchStops(query: String, limit: Int = 30): List<Stop> {
        val variants = TextNormalizer.expandSearchVariants(query)
        if (variants.isEmpty()) return emptyList()

        val ftsSql = """
            SELECT s.stop_id, s.stop_name, s.stop_name_ascii, s.stop_lat, s.stop_lon,
                   s.location_type, s.parent_station, s.platform_code, s.zone_id, s.wheelchair_boarding
            FROM stops_fts f
            JOIN stops s ON s.stop_id = f.stop_id
            WHERE stops_fts MATCH ?
            ORDER BY (s.stop_name_ascii = ?) DESC,
                     (s.stop_name_ascii LIKE ?) DESC,
                     s.location_type DESC,
                     length(s.stop_name) ASC
            LIMIT ?
        """.trimIndent()

        val collected = LinkedHashMap<String, Stop>()
        for (variant in variants) {
            val tokens = variant.split(' ').map { it.trim() }.filter { it.isNotEmpty() }
            if (tokens.isEmpty()) continue
            val ftsMatch = tokens.joinToString(separator = " ") { token -> "${token.replace("\"", "")}*" }
            val exact = variant
            val prefix = "$variant%"
            val variantResults = runCatching {
                db.rawQuery(ftsSql, arrayOf(ftsMatch, exact, prefix, limit.toString())).use { cursor ->
                    buildList {
                        while (cursor.moveToNext()) add(cursor.readStop())
                    }
                }
            }.getOrDefault(emptyList())
            for (stop in variantResults) {
                collected.putIfAbsent(stop.stopId, stop)
                if (collected.size >= limit) break
            }
            if (collected.size >= limit) break
        }

        if (collected.isNotEmpty()) {
            return collected.values.take(limit)
        }

        val ascii = TextNormalizer.toAsciiLowercase(query)
        if (ascii.isEmpty()) return emptyList()
        val fallbackSql = """
            SELECT stop_id, stop_name, stop_name_ascii, stop_lat, stop_lon,
                   location_type, parent_station, platform_code, zone_id, wheelchair_boarding
            FROM stops
            WHERE stop_name_ascii LIKE ?
            ORDER BY (stop_name_ascii = ?) DESC,
                     (stop_name_ascii LIKE ?) DESC,
                     length(stop_name) ASC
            LIMIT ?
        """.trimIndent()
        return db.rawQuery(fallbackSql, arrayOf("%$ascii%", ascii, "$ascii%", limit.toString())).use { cursor ->
            buildList {
                while (cursor.moveToNext()) add(cursor.readStop())
            }
        }
    }

    /**
     * Searches stops via FTS5 + CZ/SK abbreviation expansion and groups child platforms by
     * `parent_station` or identical normalized stop name within 250 meters into [StopGroup]s.
     */
    fun searchStopsGrouped(query: String, limit: Int = 25): List<StopGroup> {
        val rawMatches = searchStops(query, limit = (limit * 6).coerceAtLeast(60))
        if (rawMatches.isEmpty()) return emptyList()

        val parentIdsToLoad = rawMatches.mapNotNull { stop ->
            when {
                stop.locationType == 1 -> stop.stopId
                !stop.parentStation.isNullOrBlank() -> stop.parentStation
                else -> null
            }
        }.distinct()

        val parentsById = HashMap<String, Stop>(parentIdsToLoad.size)
        val childrenByParent = HashMap<String, MutableList<Stop>>(parentIdsToLoad.size)
        if (parentIdsToLoad.isNotEmpty()) {
            val parentSet = parentIdsToLoad.toHashSet()
            for (chunk in parentIdsToLoad.chunked(200)) {
                val ph = chunk.joinToString(",") { "?" }
                val batchSql = """
                    SELECT stop_id, stop_name, stop_name_ascii, stop_lat, stop_lon,
                           location_type, parent_station, platform_code, zone_id, wheelchair_boarding
                    FROM stops
                    WHERE stop_id IN ($ph) OR parent_station IN ($ph)
                    ORDER BY platform_code ASC, stop_id ASC
                """.trimIndent()
                val args = Array(chunk.size * 2) { idx -> chunk[idx % chunk.size] }
                db.rawQuery(batchSql, args).use { cursor ->
                    while (cursor.moveToNext()) {
                        val row = cursor.readStop()
                        if (row.stopId in parentSet) {
                            parentsById[row.stopId] = row
                        }
                        val pId = row.parentStation
                        if (!pId.isNullOrBlank() && pId in parentSet) {
                            childrenByParent.getOrPut(pId) { ArrayList(4) }.add(row)
                        }
                    }
                }
            }
        }

        val groups = mutableListOf<StopGroup>()
        val handledParentIds = mutableSetOf<String>()
        val standaloneBuckets = mutableListOf<MutableList<Stop>>()

        for (stop in rawMatches) {
            val resolvedParentId = when {
                stop.locationType == 1 -> stop.stopId
                !stop.parentStation.isNullOrBlank() -> stop.parentStation
                else -> null
            }

            if (resolvedParentId != null) {
                if (handledParentIds.add(resolvedParentId)) {
                    val children = childrenByParent[resolvedParentId].orEmpty()
                    val primary = parentsById[resolvedParentId] ?: children.firstOrNull() ?: stop
                    val platforms = if (children.isNotEmpty()) children else listOf(stop)
                    groups.add(StopGroup(primaryStop = primary, platforms = platforms))
                }
            } else {
                val matchingBucket = standaloneBuckets.firstOrNull { bucket ->
                    val anchor = bucket.first()
                    anchor.stopNameAscii == stop.stopNameAscii && areSameStationProximity(anchor, stop)
                }
                if (matchingBucket != null) {
                    if (matchingBucket.none { it.stopId == stop.stopId }) {
                        matchingBucket.add(stop)
                    }
                } else {
                    standaloneBuckets.add(mutableListOf(stop))
                }
            }
        }

        for (bucket in standaloneBuckets) {
            val sorted = bucket.sortedWith(
                compareBy<Stop> { it.platformCode.orEmpty() }.thenBy { it.stopId }
            )
            groups.add(StopGroup(primaryStop = sorted.first(), platforms = sorted))
        }

        val topGroups = groups.take(limit)
        val withModes = enrichStopGroupsWithRouteTypes(topGroups)
        return enrichStopGroupsWithHeadsigns(withModes)
    }

    /**
     * Returns up to [limit] distinct non-blank `trip_headsign` values departing from [stopId]
     * (excluding drop-off-only stops and preferring destinations distinct from [excludeStopName]).
     */
    fun getTypicalHeadsignsForStop(
        stopId: String,
        limit: Int = 2,
        excludeStopName: String? = null,
    ): List<String> {
        if (stopId.isBlank() || limit <= 0) return emptyList()
        val fetchLimit = (limit + 1).coerceAtLeast(limit)
        val sql = """
            SELECT DISTINCT t.trip_headsign
            FROM stop_times st
            JOIN trips t ON t.trip_id = st.trip_id
            WHERE st.stop_id = ?
              AND t.trip_headsign IS NOT NULL
              AND trim(t.trip_headsign) != ''
              AND st.pickup_type != 1
            LIMIT ?
        """.trimIndent()
        val raw = runCatching {
            db.rawQuery(sql, arrayOf(stopId, fetchLimit.toString())).use { cursor ->
                buildList(fetchLimit) {
                    while (cursor.moveToNext()) {
                        cursor.getString(0)?.trim()?.takeIf { it.isNotEmpty() }?.let { add(it) }
                    }
                }
            }
        }.getOrDefault(emptyList())

        if (raw.isEmpty()) return emptyList()
        val excluded = excludeStopName?.trim()?.takeIf { it.isNotEmpty() }
        val filtered = if (excluded != null) {
            raw.filterNot { it.equals(excluded, ignoreCase = true) }
        } else {
            raw
        }
        return (filtered.ifEmpty { raw }).distinct().take(limit)
    }

    private fun enrichStopGroupsWithHeadsigns(groups: List<StopGroup>): List<StopGroup> {
        if (groups.isEmpty()) return groups
        return groups.map { group ->
            val stopName = group.primaryStop.stopName
            val perPlatform = LinkedHashMap<String, List<String>>()
            val groupHeadsigns = LinkedHashSet<String>()

            val platformsToProbe = group.platforms.take(MAX_PLATFORMS_FOR_HEADSIGN_PROBE)
            for (platform in platformsToProbe) {
                val headsigns = getTypicalHeadsignsForStop(
                    stopId = platform.stopId,
                    limit = 2,
                    excludeStopName = stopName,
                )
                if (headsigns.isNotEmpty()) {
                    perPlatform[platform.stopId] = headsigns
                    for (hs in headsigns) {
                        if (groupHeadsigns.size < 2) {
                            groupHeadsigns.add(hs)
                        }
                    }
                }
            }

            if (groupHeadsigns.isEmpty() && group.primaryStop.locationType == 0 && group.primaryStop.stopId !in perPlatform) {
                val primaryHeadsigns = getTypicalHeadsignsForStop(
                    stopId = group.primaryStop.stopId,
                    limit = 2,
                    excludeStopName = stopName,
                )
                if (primaryHeadsigns.isNotEmpty()) {
                    perPlatform[group.primaryStop.stopId] = primaryHeadsigns
                    groupHeadsigns.addAll(primaryHeadsigns.take(2))
                }
            }

            group.copy(
                typicalHeadsigns = groupHeadsigns.toList(),
                platformHeadsigns = perPlatform,
            )
        }
    }

    /**
     * Resolves all distinct [RouteType]s serving each [StopGroup] via a single batched index query
     * over all child platform stop IDs (`idx_stop_times_stop_dep`). Avoids truncating multi-platform
     * hubs (e.g. 21-platform main stations) and avoids night-bus saturation of early-day LIMIT probes.
     */
    private fun enrichStopGroupsWithRouteTypes(groups: List<StopGroup>): List<StopGroup> {
        if (groups.isEmpty()) return groups

        val groupStopIds = groups.map { group ->
            val concreteIds = buildList(group.platforms.size + 1) {
                for (platform in group.platforms) {
                    add(platform.stopId)
                }
                if (group.primaryStop.locationType == 0) {
                    add(group.primaryStop.stopId)
                }
            }.distinct()
            concreteIds.ifEmpty { group.allStopIds }
        }

        val allUniqueStopIds = groupStopIds.asSequence().flatten().distinct().toList()
        if (allUniqueStopIds.isEmpty()) return groups

        val typesByStopId = HashMap<String, MutableSet<RouteType>>(allUniqueStopIds.size)
        for (chunk in allUniqueStopIds.chunked(400)) {
            val ph = chunk.joinToString(",") { "?" }
            val batchSql = """
                SELECT DISTINCT st.stop_id, r.route_type
                FROM stop_times st
                JOIN trips t ON t.trip_id = st.trip_id
                JOIN routes r ON r.route_id = t.route_id
                WHERE st.stop_id IN ($ph)
            """.trimIndent()
            runCatching {
                db.rawQuery(batchSql, chunk.toTypedArray()).use { cursor ->
                    while (cursor.moveToNext()) {
                        val stopId = cursor.getString(0) ?: continue
                        val routeType = RouteType.fromGtfsCode(cursor.getInt(1))
                        typesByStopId.getOrPut(stopId) { linkedSetOf() }.add(routeType)
                    }
                }
            }
        }

        return groups.mapIndexed { index, group ->
            val types = linkedSetOf<RouteType>()
            for (stopId in groupStopIds[index]) {
                typesByStopId[stopId]?.let { types.addAll(it) }
            }
            val ordered = types.sortedBy { modeSortRank(it) }
            group.copy(routeTypes = ordered)
        }
    }

    private fun modeSortRank(type: RouteType): Int = when (type) {
        RouteType.SUBWAY -> 0
        RouteType.RAIL -> 1
        RouteType.TRAM -> 2
        RouteType.TROLLEYBUS -> 3
        RouteType.BUS -> 4
        RouteType.FERRY -> 5
        else -> 6
    }

    /**
     * Returns stops within the visible map viewport bounding box, strictly excluding sentinel
     * coordinates (`stop_lat <= 1.0 OR stop_lon <= 1.0`), ordered by proximity to the viewport
     * center so central stops are never truncated alphabetically.
     */
    fun getStopsInBounds(
        minLat: Double,
        maxLat: Double,
        minLon: Double,
        maxLon: Double,
        limit: Int = 500,
    ): List<Stop> {
        val centerLat = (minLat + maxLat) / 2.0
        val centerLon = (minLon + maxLon) / 2.0
        val sql = """
            SELECT stop_id, stop_name, stop_name_ascii, stop_lat, stop_lon,
                   location_type, parent_station, platform_code, zone_id, wheelchair_boarding
            FROM stops
            WHERE stop_lat > 1.0 AND stop_lon > 1.0
              AND location_type = 0
              AND stop_lat BETWEEN ? AND ?
              AND stop_lon BETWEEN ? AND ?
            ORDER BY ((stop_lat - ?) * (stop_lat - ?) + (stop_lon - ?) * (stop_lon - ?)) ASC
            LIMIT ?
        """.trimIndent()
        val cLat = centerLat.toString()
        val cLon = centerLon.toString()
        val args = arrayOf(
            minLat.toString(),
            maxLat.toString(),
            minLon.toString(),
            maxLon.toString(),
            cLat,
            cLat,
            cLon,
            cLon,
            limit.toString(),
        )
        return db.rawQuery(sql, args).use { cursor ->
            buildList {
                while (cursor.moveToNext()) add(cursor.readStop())
            }
        }
    }

    fun getNearbyStops(
        lat: Double,
        lon: Double,
        radiusMeters: Double,
        limit: Int = 20,
    ): List<NearbyStop> {
        val latDelta = radiusMeters / 111_320.0
        val cosLat = cos(Math.toRadians(lat)).coerceAtLeast(0.01)
        val lonDelta = radiusMeters / (111_320.0 * cosLat)

        val sql = """
            SELECT stop_id, stop_name, stop_name_ascii, stop_lat, stop_lon,
                   location_type, parent_station, platform_code, zone_id, wheelchair_boarding
            FROM stops
            WHERE stop_lat > 1.0 AND stop_lon > 1.0
              AND location_type = 0
              AND stop_lat BETWEEN ? AND ?
              AND stop_lon BETWEEN ? AND ?
        """.trimIndent()

        val args = arrayOf(
            (lat - latDelta).toString(),
            (lat + latDelta).toString(),
            (lon - lonDelta).toString(),
            (lon + lonDelta).toString(),
        )

        val candidates = db.rawQuery(sql, args).use { cursor ->
            buildList {
                while (cursor.moveToNext()) {
                    val stop = cursor.readStop()
                    val dist = haversineMeters(lat, lon, stop.lat, stop.lon)
                    if (dist <= radiusMeters) {
                        add(NearbyStop(stop = stop, distanceMeters = dist))
                    }
                }
            }
        }

        return candidates.sortedBy { it.distanceMeters }.take(limit)
    }

    fun getAllRoutes(): List<Route> = getRoutes()

    fun getRoutes(): List<Route> {
        val sql = """
            SELECT route_id, agency_id, route_short_name, route_long_name,
                   route_type, route_color, route_text_color
            FROM routes
            ORDER BY route_type ASC, length(route_short_name) ASC, route_short_name ASC
        """.trimIndent()
        return db.rawQuery(sql).use { cursor ->
            buildList {
                while (cursor.moveToNext()) {
                    val rawType = cursor.getInt(4)
                    add(
                        Route(
                            routeId = cursor.getString(0).orEmpty(),
                            agencyId = cursor.getString(1),
                            shortName = cursor.getString(2).orEmpty(),
                            longName = cursor.getString(3),
                            routeType = RouteType.fromGtfsCode(rawType),
                            rawRouteType = rawType,
                            color = cursor.getString(5),
                            textColor = cursor.getString(6),
                        )
                    )
                }
            }
        }
    }

    fun getRouteDirections(routeId: String): List<RouteDirectionInfo> {
        val sql = """
            SELECT direction_id, COALESCE(trip_headsign, ''), COUNT(*) AS cnt
            FROM trips
            WHERE route_id = ?
            GROUP BY direction_id, trip_headsign
            ORDER BY direction_id ASC, cnt DESC
        """.trimIndent()
        val byDirection = linkedMapOf<Int, Pair<String, Int>>()
        val totalCounts = mutableMapOf<Int, Int>()
        db.rawQuery(sql, arrayOf(routeId)).use { cursor ->
            while (cursor.moveToNext()) {
                val dirId = cursor.getInt(0)
                val headsign = cursor.getString(1).orEmpty()
                val cnt = cursor.getInt(2)
                totalCounts[dirId] = (totalCounts[dirId] ?: 0) + cnt
                if (!byDirection.containsKey(dirId) && headsign.isNotBlank()) {
                    byDirection[dirId] = headsign to cnt
                } else if (!byDirection.containsKey(dirId)) {
                    byDirection[dirId] = "" to cnt
                }
            }
        }
        return byDirection.entries.map { (dirId, pair) ->
            RouteDirectionInfo(
                directionId = dirId,
                headsign = pair.first,
                tripCount = totalCounts[dirId] ?: pair.second,
            )
        }
    }

    fun getRouteStops(routeId: String, directionId: Int): List<Stop> {
        val repTripSql = """
            SELECT st.trip_id
            FROM trips t
            JOIN stop_times st ON st.trip_id = t.trip_id
            WHERE t.route_id = ? AND t.direction_id = ?
            GROUP BY st.trip_id
            ORDER BY COUNT(*) DESC
            LIMIT 1
        """.trimIndent()
        val repTripId = db.rawQuery(repTripSql, arrayOf(routeId, directionId.toString())).use { cursor ->
            if (cursor.moveToNext()) cursor.getString(0) else null
        } ?: return emptyList()

        val stopsSql = """
            SELECT s.stop_id, s.stop_name, s.stop_name_ascii, s.stop_lat, s.stop_lon,
                   s.location_type, s.parent_station, s.platform_code, s.zone_id, s.wheelchair_boarding
            FROM stop_times st
            JOIN stops s ON s.stop_id = st.stop_id
            WHERE st.trip_id = ?
            ORDER BY st.stop_sequence ASC
        """.trimIndent()
        return db.rawQuery(stopsSql, arrayOf(repTripId)).use { cursor ->
            buildList {
                while (cursor.moveToNext()) add(cursor.readStop())
            }
        }
    }

    /**
     * Classic stop-pole timetable grid (`hour -> sorted minutes`) for a given stop, route, direction,
     * and [ServiceDayKind] (Workdays / Saturdays / Sundays & Holidays).
     */
    fun getStopTimetable(
        stopId: String,
        routeId: String,
        directionId: Int,
        serviceDayKind: ServiceDayKind,
    ): StopTimetableGrid {
        val serviceIds = getServiceIdsForDayKind(serviceDayKind)
        if (serviceIds.isEmpty()) {
            return StopTimetableGrid(stopId, routeId, directionId, serviceDayKind, emptyMap(), null)
        }

        val placeholders = serviceIds.joinToString(",") { "?" }
        val sql = """
            SELECT DISTINCT st.departure_sec, COALESCE(t.trip_headsign, '')
            FROM stop_times st
            JOIN trips t ON t.trip_id = st.trip_id
            WHERE st.stop_id = ?
              AND t.route_id = ?
              AND t.direction_id = ?
              AND st.pickup_type != 1
              AND t.service_id IN ($placeholders)
            ORDER BY st.departure_sec ASC
        """.trimIndent()

        val args = buildList {
            add(stopId)
            add(routeId)
            add(directionId.toString())
            addAll(serviceIds)
        }.toTypedArray()

        val byHour = linkedMapOf<Int, MutableSet<Int>>()
        var sampleHeadsign: String? = null
        db.rawQuery(sql, args).use { cursor ->
            while (cursor.moveToNext()) {
                val depSec = cursor.getInt(0)
                val hs = cursor.getString(1)?.takeIf { it.isNotBlank() }
                if (sampleHeadsign == null && hs != null) {
                    sampleHeadsign = hs
                }
                val wrappedSec = depSec % GtfsTime.SECONDS_PER_DAY
                val hour = wrappedSec / GtfsTime.SECONDS_PER_HOUR
                val minute = (wrappedSec % GtfsTime.SECONDS_PER_HOUR) / GtfsTime.SECONDS_PER_MINUTE
                byHour.getOrPut(hour) { linkedSetOf() }.add(minute)
            }
        }

        val sortedGrid = byHour.entries
            .sortedBy { it.key }
            .associate { (hour, mins) -> hour to mins.sorted() }

        return StopTimetableGrid(
            stopId = stopId,
            routeId = routeId,
            directionId = directionId,
            serviceDayKind = serviceDayKind,
            departuresByHour = sortedGrid,
            headsign = sampleHeadsign,
        )
    }

    fun getTripTimeline(tripId: String): List<TripTimelineStop> =
        getTripTimelinesBatch(listOf(tripId))[tripId].orEmpty()

    /**
     * Batch-loads ordered stop timelines for multiple [tripIds] in a single SQLite query
     * (leveraging the `WITHOUT ROWID` `(trip_id, stop_sequence)` primary key).
     */
    fun getTripTimelinesBatch(tripIds: Collection<String>): Map<String, List<TripTimelineStop>> {
        val uniqueIds = tripIds.filter { it.isNotBlank() }.distinct()
        if (uniqueIds.isEmpty()) return emptyMap()

        val result = HashMap<String, MutableList<TripTimelineStop>>(uniqueIds.size)
        for (chunk in uniqueIds.chunked(250)) {
            val ph = chunk.joinToString(",") { "?" }
            val sql = """
                SELECT st.trip_id, st.stop_sequence, st.stop_id, s.stop_name, s.platform_code,
                       st.arrival_sec, st.departure_sec, s.stop_lat, s.stop_lon, s.wheelchair_boarding,
                       s.zone_id
                FROM stop_times st
                JOIN stops s ON s.stop_id = st.stop_id
                WHERE st.trip_id IN ($ph)
                ORDER BY st.trip_id ASC, st.stop_sequence ASC
            """.trimIndent()
            db.rawQuery(sql, chunk.toTypedArray()).use { cursor ->
                while (cursor.moveToNext()) {
                    val tid = cursor.getString(0) ?: continue
                    result.getOrPut(tid) { ArrayList(24) }.add(
                        TripTimelineStop(
                            stopSequence = cursor.getInt(1),
                            stopId = cursor.getString(2).orEmpty(),
                            stopName = cursor.getString(3).orEmpty(),
                            platformCode = cursor.getString(4),
                            arrivalSec = cursor.getInt(5),
                            departureSec = cursor.getInt(6),
                            lat = cursor.getDouble(7),
                            lon = cursor.getDouble(8),
                            wheelchairBoarding = cursor.getInt(9),
                            zoneId = cursor.getString(10),
                        )
                    )
                }
            }
        }
        return result
    }

    /**
     * Finds the immediately previous (`direction < 0`) or next (`direction > 0`) trip on [routeId]
     * connecting [fromStopId] to [toStopId] (also matching sibling platforms of the same
     * `parent_station` so platform changes on trains/hubs work seamlessly).
     */
    fun findAdjacentTripForLeg(
        routeId: String,
        fromStopId: String,
        toStopId: String,
        serviceDate: LocalDate,
        currentScheduledDepartureSec: Int,
        currentTripId: String,
        direction: Int,
    ): AdjacentLegTripMatch? = findAdjacentTripsForLeg(
        routeId = routeId,
        fromStopId = fromStopId,
        toStopId = toStopId,
        serviceDate = serviceDate,
        currentScheduledDepartureSec = currentScheduledDepartureSec,
        currentTripId = currentTripId,
        direction = direction,
        limit = 1,
    ).firstOrNull()

    /**
     * Finds up to [limit] previous (`direction < 0`) or next (`direction > 0`) trips on [routeId]
     * connecting [fromStopId] to [toStopId], always returned in ascending chronological order
     * so a leg carousel can render earlier and later departures seamlessly.
     */
    fun findAdjacentTripsForLeg(
        routeId: String,
        fromStopId: String,
        toStopId: String,
        serviceDate: LocalDate,
        currentScheduledDepartureSec: Int,
        currentTripId: String,
        direction: Int,
        limit: Int = 5,
    ): List<AdjacentLegTripMatch> {
        if (direction == 0 || limit <= 0 || routeId.isBlank() || fromStopId.isBlank() || toStopId.isBlank()) {
            return emptyList()
        }

        val fromStopIds = expandSiblingPlatformIds(fromStopId)
        val toStopIds = expandSiblingPlatformIds(toStopId)

        val todayServices = getActiveServiceIds(GtfsDate.toInt(serviceDate))
        val yesterdayServices = if (currentScheduledDepartureSec < 5 * GtfsTime.SECONDS_PER_HOUR) {
            getActiveServiceIds(GtfsDate.toInt(serviceDate.minusDays(1)))
        } else {
            emptySet()
        }

        data class RawCandidate(
            val tripId: String,
            val boardSeq: Int,
            val alightSeq: Int,
            val depSec: Int,
            val arrSec: Int,
            val headsign: String,
            val shapeId: String?,
            val wheelchair: Boolean,
            val bikes: Boolean,
            val timeOffsetSec: Int,
        )

        fun queryServiceSet(services: Set<String>, timeOffsetSec: Int): List<RawCandidate> {
            if (services.isEmpty()) return emptyList()
            val shiftedCurrentSec = currentScheduledDepartureSec - timeOffsetSec
            val svcList = services.toList()
            val fromPh = fromStopIds.joinToString(",") { "?" }
            val toPh = toStopIds.joinToString(",") { "?" }
            val svcPh = svcList.joinToString(",") { "?" }
            val cmpOp = if (direction > 0) ">" else "<"
            val orderDir = if (direction > 0) "ASC" else "DESC"
            val extraNightFilter = if (timeOffsetSec < 0) " AND st1.departure_sec >= ${GtfsTime.SECONDS_PER_DAY}" else ""

            val sql = """
                SELECT t.trip_id, st1.stop_sequence, st2.stop_sequence,
                       st1.departure_sec, st2.arrival_sec,
                       COALESCE(t.trip_headsign, ''), t.shape_id,
                       t.wheelchair_accessible, $bikesAllowedSelectExpr
                FROM trips t
                JOIN stop_times st1 ON st1.trip_id = t.trip_id
                  AND st1.stop_id IN ($fromPh)
                  AND st1.pickup_type != 1
                JOIN stop_times st2 ON st2.trip_id = t.trip_id
                  AND st2.stop_id IN ($toPh)
                  AND st2.drop_off_type != 1
                WHERE t.route_id = ?
                  AND t.service_id IN ($svcPh)
                  AND st1.stop_sequence < st2.stop_sequence
                  $extraNightFilter
                  AND (st1.departure_sec $cmpOp ? OR (st1.departure_sec = ? AND t.trip_id $cmpOp ?))
                ORDER BY st1.departure_sec $orderDir, st2.arrival_sec $orderDir, t.trip_id $orderDir
                LIMIT ?
            """.trimIndent()

            val args = buildList<String>(fromStopIds.size + toStopIds.size + svcList.size + 5) {
                addAll(fromStopIds)
                addAll(toStopIds)
                add(routeId)
                addAll(svcList)
                add(shiftedCurrentSec.toString())
                add(shiftedCurrentSec.toString())
                add(currentTripId)
                add((limit * 2).coerceAtLeast(limit).toString())
            }.toTypedArray()

            val list = ArrayList<RawCandidate>(limit)
            db.rawQuery(sql, args).use { c ->
                while (c.moveToNext()) {
                    list.add(
                        RawCandidate(
                            tripId = c.getString(0).orEmpty(),
                            boardSeq = c.getInt(1),
                            alightSeq = c.getInt(2),
                            depSec = c.getInt(3) + timeOffsetSec,
                            arrSec = c.getInt(4) + timeOffsetSec,
                            headsign = c.getString(5).orEmpty(),
                            shapeId = c.getString(6),
                            wheelchair = c.getInt(7) == 1,
                            bikes = c.getInt(8) == 1,
                            timeOffsetSec = timeOffsetSec,
                        )
                    )
                }
            }
            return list
        }

        val combined = queryServiceSet(todayServices, 0) +
            queryServiceSet(yesterdayServices, -GtfsTime.SECONDS_PER_DAY)
        if (combined.isEmpty()) return emptyList()

        // Deduplicate by (tripId, depSec) keeping best candidate per trip, pick closest `limit`,
        // then normalize to ascending chronological order.
        val deduped = combined
            .distinctBy { "${it.tripId}_${it.depSec}" }
            .let { list ->
                if (direction > 0) {
                    list.sortedWith(compareBy<RawCandidate> { it.depSec }.thenBy { it.arrSec }.thenBy { it.tripId })
                        .take(limit)
                } else {
                    list.sortedWith(compareByDescending<RawCandidate> { it.depSec }.thenByDescending { it.arrSec }.thenByDescending { it.tripId })
                        .take(limit)
                        .asReversed()
                }
            }

        val timelinesByTrip = getTripTimelinesBatch(deduped.map { it.tripId })
        return deduped.mapNotNull { candidate ->
            val fullTimeline = timelinesByTrip[candidate.tripId].orEmpty()
            val slice = fullTimeline
                .filter { it.stopSequence in candidate.boardSeq..candidate.alightSeq }
                .map { stop ->
                    if (candidate.timeOffsetSec == 0) {
                        stop
                    } else {
                        stop.copy(
                            arrivalSec = stop.arrivalSec + candidate.timeOffsetSec,
                            departureSec = stop.departureSec + candidate.timeOffsetSec,
                        )
                    }
                }
            if (slice.size < 2) return@mapNotNull null

            AdjacentLegTripMatch(
                tripId = candidate.tripId,
                boardStopSequence = candidate.boardSeq,
                alightStopSequence = candidate.alightSeq,
                departureSec = candidate.depSec,
                arrivalSec = candidate.arrSec,
                headsign = candidate.headsign.ifBlank { slice.last().stopName },
                shapeId = candidate.shapeId,
                wheelchairAccessible = candidate.wheelchair,
                bikesAllowed = candidate.bikes,
                timelineSlice = slice,
            )
        }
    }

    private fun expandSiblingPlatformIds(stopId: String): List<String> {
        val stop = getStopById(stopId) ?: return listOf(stopId)
        val parentId = when {
            stop.locationType == 1 -> stop.stopId
            !stop.parentStation.isNullOrBlank() -> stop.parentStation
            else -> null
        } ?: return listOf(stopId)
        val kids = getChildStops(parentId).map { it.stopId }
        return if (kids.isEmpty()) listOf(stopId) else (listOf(stopId) + kids).distinct()
    }

    fun getActiveServiceIds(yyyymmdd: Int): Set<String> {
        val calendars = db.rawQuery(
            """
            SELECT service_id, monday, tuesday, wednesday, thursday, friday, saturday, sunday,
                   start_date, end_date
            FROM calendar
            WHERE start_date <= ? AND end_date >= ?
            """.trimIndent(),
            arrayOf(yyyymmdd.toString(), yyyymmdd.toString()),
        ).use { cursor ->
            buildList {
                while (cursor.moveToNext()) {
                    add(
                        ServiceCalendar(
                            serviceId = cursor.getString(0).orEmpty(),
                            monday = cursor.getInt(1) == 1,
                            tuesday = cursor.getInt(2) == 1,
                            wednesday = cursor.getInt(3) == 1,
                            thursday = cursor.getInt(4) == 1,
                            friday = cursor.getInt(5) == 1,
                            saturday = cursor.getInt(6) == 1,
                            sunday = cursor.getInt(7) == 1,
                            startDate = cursor.getInt(8),
                            endDate = cursor.getInt(9),
                        )
                    )
                }
            }
        }

        val exceptions = db.rawQuery(
            "SELECT service_id, date, exception_type FROM calendar_dates WHERE date = ?",
            arrayOf(yyyymmdd.toString()),
        ).use { cursor ->
            buildList {
                while (cursor.moveToNext()) {
                    add(
                        CalendarDateException(
                            serviceId = cursor.getString(0).orEmpty(),
                            date = cursor.getInt(1),
                            exceptionType = cursor.getInt(2),
                        )
                    )
                }
            }
        }

        return ServiceCalendarResolver.resolveActiveServiceIds(yyyymmdd, calendars, exceptions)
    }

    /**
     * Queries upcoming departures across one or more [stopIds] (e.g. all platforms of a station),
     * automatically combining today's services with yesterday's midnight-spillover trips (>= 24:00:00).
     */
    fun getDepartures(
        stopIds: Collection<String>,
        serviceDate: LocalDate,
        fromSec: Int,
        limit: Int = 30,
    ): List<Departure> = getDeparturesForStopGroup(
        stopIds = stopIds,
        dateYyyymmdd = GtfsDate.toInt(serviceDate),
        prevDateYyyymmdd = GtfsDate.toInt(serviceDate.minusDays(1)),
        nowSec = fromSec,
        windowSec = 0,
        limit = limit,
    )

    /**
     * Fast departure board query across all platforms of a [StopGroup] (or single platform),
     * supporting midnight spillover from [prevDateYyyymmdd] and an optional time window [windowSec].
     */
    fun getDeparturesForStopGroup(
        stopIds: Collection<String>,
        dateYyyymmdd: Int,
        prevDateYyyymmdd: Int,
        nowSec: Int,
        windowSec: Int = 7_200,
        limit: Int = 40,
    ): List<Departure> {
        if (stopIds.isEmpty()) return emptyList()

        val todayServices = getActiveServiceIds(dateYyyymmdd)
        val yesterdayServices = getActiveServiceIds(prevDateYyyymmdd)
        val maxTodaySec = if (windowSec > 0) nowSec + windowSec else null

        val departures = mutableListOf<Departure>()

        if (yesterdayServices.isNotEmpty() && nowSec < 6 * GtfsTime.SECONDS_PER_HOUR) {
            departures += queryDeparturesForServiceSet(
                stopIds = stopIds,
                serviceIds = yesterdayServices,
                serviceDateInt = prevDateYyyymmdd,
                minDepartureSec = nowSec + GtfsTime.SECONDS_PER_DAY,
                maxDepartureSec = maxTodaySec?.let { it + GtfsTime.SECONDS_PER_DAY },
                timeOffsetToTodaySec = -GtfsTime.SECONDS_PER_DAY,
                limit = limit,
            )
        }

        if (todayServices.isNotEmpty()) {
            departures += queryDeparturesForServiceSet(
                stopIds = stopIds,
                serviceIds = todayServices,
                serviceDateInt = dateYyyymmdd,
                minDepartureSec = nowSec,
                maxDepartureSec = maxTodaySec,
                timeOffsetToTodaySec = 0,
                limit = limit,
            )
        }

        return departures
            .sortedBy { it.effectiveTimeSec }
            .take(limit)
    }

    fun getTripStopTimes(tripId: String): List<StopTime> {
        val sql = """
            SELECT trip_id, stop_sequence, stop_id, arrival_sec, departure_sec,
                   pickup_type, drop_off_type, shape_dist_traveled
            FROM stop_times
            WHERE trip_id = ?
            ORDER BY stop_sequence ASC
        """.trimIndent()
        return db.rawQuery(sql, arrayOf(tripId)).use { cursor ->
            buildList {
                while (cursor.moveToNext()) {
                    add(
                        StopTime(
                            tripId = cursor.getString(0).orEmpty(),
                            stopSequence = cursor.getInt(1),
                            stopId = cursor.getString(2).orEmpty(),
                            arrivalSec = cursor.getInt(3),
                            departureSec = cursor.getInt(4),
                            pickupType = cursor.getInt(5),
                            dropOffType = cursor.getInt(6),
                            shapeDistTraveled = if (cursor.isNull(7)) null else cursor.getDouble(7),
                        )
                    )
                }
            }
        }
    }

    fun getShapePoints(shapeId: String): List<ShapePoint> {
        val sql = """
            SELECT shape_id, shape_pt_sequence, shape_pt_lat, shape_pt_lon, shape_dist_traveled
            FROM shapes
            WHERE shape_id = ?
            ORDER BY shape_pt_sequence ASC
        """.trimIndent()
        return db.rawQuery(sql, arrayOf(shapeId)).use { cursor ->
            buildList {
                while (cursor.moveToNext()) {
                    add(
                        ShapePoint(
                            shapeId = cursor.getString(0).orEmpty(),
                            sequence = cursor.getInt(1),
                            lat = cursor.getDouble(2),
                            lon = cursor.getDouble(3),
                            distTraveled = if (cursor.isNull(4)) null else cursor.getDouble(4),
                        )
                    )
                }
            }
        }
    }

    fun getTransfersFrom(stopId: String): List<Transfer> {
        val sql = """
            SELECT from_stop_id, to_stop_id, transfer_type, min_transfer_time
            FROM transfers
            WHERE from_stop_id = ?
        """.trimIndent()
        return db.rawQuery(sql, arrayOf(stopId)).use { cursor ->
            buildList {
                while (cursor.moveToNext()) {
                    add(
                        Transfer(
                            fromStopId = cursor.getString(0).orEmpty(),
                            toStopId = cursor.getString(1).orEmpty(),
                            transferType = cursor.getInt(2),
                            minTransferTimeSec = if (cursor.isNull(3)) null else cursor.getInt(3),
                        )
                    )
                }
            }
        }
    }

    /**
     * Finds trips currently in motion at [timeSec] on [serviceDate] (including yesterday's night spillover)
     * so SchedulePositionInterpolator can estimate vehicle positions offline.
     */
    fun getActiveTripsAtTime(
        serviceDate: LocalDate,
        timeSec: Int,
        routeIds: Collection<String>? = null,
        limit: Int = 200,
    ): List<ActiveTripSummary> = getActiveTripsSnapshot(
        dateYyyymmdd = GtfsDate.toInt(serviceDate),
        prevDateYyyymmdd = GtfsDate.toInt(serviceDate.minusDays(1)),
        nowSec = timeSec,
        routeIds = routeIds,
        limit = limit,
    )

    fun getActiveTripsSnapshot(
        dateYyyymmdd: Int,
        prevDateYyyymmdd: Int,
        nowSec: Int,
        routeIds: Collection<String>? = null,
        limit: Int = 200,
    ): List<ActiveTripSummary> {
        val todayServices = getActiveServiceIds(dateYyyymmdd)
        val yesterdayServices = getActiveServiceIds(prevDateYyyymmdd)

        val result = mutableListOf<ActiveTripSummary>()

        if (yesterdayServices.isNotEmpty() && nowSec < 6 * GtfsTime.SECONDS_PER_HOUR) {
            result += queryActiveTripsForServiceSet(
                serviceIds = yesterdayServices,
                serviceDateInt = prevDateYyyymmdd,
                querySec = nowSec + GtfsTime.SECONDS_PER_DAY,
                routeIds = routeIds,
                limit = limit,
            )
        }

        if (todayServices.isNotEmpty() && result.size < limit) {
            result += queryActiveTripsForServiceSet(
                serviceIds = todayServices,
                serviceDateInt = dateYyyymmdd,
                querySec = nowSec,
                routeIds = routeIds,
                limit = limit - result.size,
            )
        }

        return result
    }

    private fun getServiceIdsForDayKind(kind: ServiceDayKind): Set<String> {
        val whereClause = when (kind) {
            ServiceDayKind.WORKDAYS -> "(monday = 1 OR tuesday = 1 OR wednesday = 1 OR thursday = 1 OR friday = 1)"
            ServiceDayKind.SATURDAYS -> "saturday = 1"
            ServiceDayKind.SUNDAYS_HOLIDAYS -> "sunday = 1"
        }
        val fromCalendar = db.rawQuery("SELECT service_id FROM calendar WHERE $whereClause").use { cursor ->
            buildSet {
                while (cursor.moveToNext()) {
                    cursor.getString(0)?.let { add(it) }
                }
            }
        }
        if (fromCalendar.isNotEmpty()) return fromCalendar

        // Fallback for calendar_dates-only feeds
        return db.rawQuery("SELECT service_id, date FROM calendar_dates WHERE exception_type = 1").use { cursor ->
            buildSet {
                while (cursor.moveToNext()) {
                    val sid = cursor.getString(0) ?: continue
                    val date = cursor.getInt(1)
                    val dow = runCatching { GtfsDate.dayOfWeek(date) }.getOrNull() ?: continue
                    val matches = when (kind) {
                        ServiceDayKind.WORKDAYS -> dow in DayOfWeek.MONDAY..DayOfWeek.FRIDAY
                        ServiceDayKind.SATURDAYS -> dow == DayOfWeek.SATURDAY
                        ServiceDayKind.SUNDAYS_HOLIDAYS -> dow == DayOfWeek.SUNDAY
                    }
                    if (matches) add(sid)
                }
            }
        }
    }

    private fun queryDeparturesForServiceSet(
        stopIds: Collection<String>,
        serviceIds: Set<String>,
        serviceDateInt: Int,
        minDepartureSec: Int,
        maxDepartureSec: Int?,
        timeOffsetToTodaySec: Int,
        limit: Int,
    ): List<Departure> {
        val stopPlaceholders = stopIds.joinToString(",") { "?" }
        val servicePlaceholders = serviceIds.joinToString(",") { "?" }
        val maxClause = if (maxDepartureSec != null) " AND st.departure_sec <= ?" else ""
        val sql = """
            SELECT st.trip_id, t.route_id, r.route_short_name, r.route_type,
                   r.route_color, r.route_text_color, COALESCE(t.trip_headsign, r.route_long_name, ''),
                   st.stop_id, s.platform_code, st.departure_sec,
                   t.wheelchair_accessible, $bikesAllowedSelectExpr
            FROM stop_times st
            JOIN trips t ON t.trip_id = st.trip_id
            JOIN routes r ON r.route_id = t.route_id
            JOIN stops s ON s.stop_id = st.stop_id
            WHERE st.stop_id IN ($stopPlaceholders)
              AND st.departure_sec >= ?
              $maxClause
              AND st.pickup_type != 1
              AND t.service_id IN ($servicePlaceholders)
            ORDER BY st.departure_sec ASC
            LIMIT ?
        """.trimIndent()

        val args = buildList {
            addAll(stopIds)
            add(minDepartureSec.toString())
            if (maxDepartureSec != null) add(maxDepartureSec.toString())
            addAll(serviceIds)
            add(limit.toString())
        }.toTypedArray()

        return db.rawQuery(sql, args).use { cursor ->
            buildList {
                while (cursor.moveToNext()) {
                    val depSec = cursor.getInt(9)
                    add(
                        Departure(
                            tripId = cursor.getString(0).orEmpty(),
                            routeId = cursor.getString(1).orEmpty(),
                            routeShortName = cursor.getString(2).orEmpty(),
                            routeType = RouteType.fromGtfsCode(cursor.getInt(3)),
                            routeColor = cursor.getString(4),
                            routeTextColor = cursor.getString(5),
                            headsign = StopNameSanitizer.cleanDisplayName(cursor.getString(6).orEmpty()),
                            stopId = cursor.getString(7).orEmpty(),
                            platformCode = cursor.getString(8),
                            scheduledDepartureSec = depSec,
                            serviceDate = serviceDateInt,
                            effectiveTimeSec = depSec + timeOffsetToTodaySec,
                            wheelchairAccessible = cursor.getInt(10) == 1,
                            bikesAllowed = cursor.getInt(11) == 1,
                        )
                    )
                }
            }
        }
    }

    private fun queryActiveTripsForServiceSet(
        serviceIds: Set<String>,
        serviceDateInt: Int,
        querySec: Int,
        routeIds: Collection<String>?,
        limit: Int,
    ): List<ActiveTripSummary> {
        val servicePlaceholders = serviceIds.joinToString(",") { "?" }
        val routeFilter = if (!routeIds.isNullOrEmpty()) {
            " AND t.route_id IN (${routeIds.joinToString(",") { "?" }})"
        } else {
            ""
        }

        // Probe only the first and last stop_sequence leaf of each active-service trip via the
        // WITHOUT ROWID primary key (trip_id, stop_sequence) instead of scanning all stop_times rows.
        val sql = """
            SELECT t.trip_id, t.route_id, r.route_short_name, r.route_type,
                   t.trip_headsign, t.shape_id, t.wheelchair_accessible
            FROM trips t
            JOIN routes r ON r.route_id = t.route_id
            WHERE t.service_id IN ($servicePlaceholders)
            $routeFilter
              AND (
                  SELECT st1.departure_sec FROM stop_times st1
                  WHERE st1.trip_id = t.trip_id
                  ORDER BY st1.stop_sequence ASC
                  LIMIT 1
              ) <= CAST(? AS INTEGER)
              AND (
                  SELECT st2.arrival_sec FROM stop_times st2
                  WHERE st2.trip_id = t.trip_id
                  ORDER BY st2.stop_sequence DESC
                  LIMIT 1
              ) >= CAST(? AS INTEGER)
            LIMIT ?
        """.trimIndent()

        val args = buildList {
            addAll(serviceIds)
            if (!routeIds.isNullOrEmpty()) {
                addAll(routeIds)
            }
            add(querySec.toString())
            add(querySec.toString())
            add(limit.toString())
        }.toTypedArray()

        return db.rawQuery(sql, args).use { cursor ->
            buildList {
                while (cursor.moveToNext()) {
                    add(
                        ActiveTripSummary(
                            tripId = cursor.getString(0).orEmpty(),
                            routeId = cursor.getString(1).orEmpty(),
                            routeShortName = cursor.getString(2).orEmpty(),
                            routeType = RouteType.fromGtfsCode(cursor.getInt(3)),
                            headsign = cursor.getString(4),
                            shapeId = cursor.getString(5),
                            serviceDate = serviceDateInt,
                            effectiveQueryTimeSec = querySec,
                            wheelchairAccessible = cursor.getInt(6) == 1,
                        )
                    )
                }
            }
        }
    }

    /**
     * Batch-loads trip/route metadata and ordered stop_times + coordinates for live GTFS-RT
     * trip enrichment and GPS-based real-time delay calculation.
     */
    fun getTripsWithStopsBatch(tripIds: Collection<String>): Map<String, BatchTripMeta> {
        val uniqueIds = tripIds.filter { it.isNotBlank() }.distinct()
        if (uniqueIds.isEmpty()) return emptyMap()

        val result = LinkedHashMap<String, BatchTripMeta>(uniqueIds.size)
        for (chunk in uniqueIds.chunked(400)) {
            val placeholders = chunk.joinToString(",") { "?" }
            val args = chunk.toTypedArray()

            val headers = LinkedHashMap<String, Array<Any?>>(chunk.size)
            val tripSql = """
                SELECT t.trip_id, t.route_id, r.route_short_name, r.route_type,
                       t.trip_headsign, t.wheelchair_accessible
                FROM trips t
                JOIN routes r ON r.route_id = t.route_id
                WHERE t.trip_id IN ($placeholders)
            """.trimIndent()
            db.rawQuery(tripSql, args).use { cursor ->
                while (cursor.moveToNext()) {
                    val tid = cursor.getString(0) ?: continue
                    headers[tid] = arrayOf(
                        cursor.getString(1).orEmpty(),
                        cursor.getString(2).orEmpty(),
                        RouteType.fromGtfsCode(cursor.getInt(3)),
                        cursor.getString(4),
                        cursor.getInt(5) == 1,
                    )
                }
            }
            if (headers.isEmpty()) continue

            val stopsByTrip = LinkedHashMap<String, MutableList<BatchTripStopInfo>>(headers.size)
            val stopSql = """
                SELECT st.trip_id, st.stop_sequence, st.stop_id,
                       st.arrival_sec, st.departure_sec, s.stop_lat, s.stop_lon
                FROM stop_times st
                JOIN stops s ON s.stop_id = st.stop_id
                WHERE st.trip_id IN ($placeholders)
                ORDER BY st.trip_id ASC, st.stop_sequence ASC
            """.trimIndent()
            db.rawQuery(stopSql, args).use { cursor ->
                while (cursor.moveToNext()) {
                    val tid = cursor.getString(0) ?: continue
                    stopsByTrip.getOrPut(tid) { mutableListOf() }.add(
                        BatchTripStopInfo(
                            stopSequence = cursor.getInt(1),
                            stopId = cursor.getString(2).orEmpty(),
                            arrivalSec = cursor.getInt(3),
                            departureSec = cursor.getInt(4),
                            lat = cursor.getDouble(5),
                            lon = cursor.getDouble(6),
                        )
                    )
                }
            }

            for ((tid, h) in headers) {
                result[tid] = BatchTripMeta(
                    tripId = tid,
                    routeId = h[0] as String,
                    routeShortName = h[1] as String,
                    routeType = h[2] as RouteType,
                    headsign = h[3] as String?,
                    wheelchairAccessible = h[4] as Boolean,
                    stops = stopsByTrip[tid].orEmpty(),
                )
            }
        }
        return result
    }

    private fun areSameStationProximity(a: Stop, b: Stop): Boolean {
        val aValid = a.lat > 1.0 && a.lon > 1.0
        val bValid = b.lat > 1.0 && b.lon > 1.0
        if (!aValid && !bValid) return true
        if (!aValid || !bValid) return false
        return haversineMeters(a.lat, a.lon, b.lat, b.lon) <= GROUP_PROXIMITY_METERS
    }

    private fun SqlRowCursor.readStop(): Stop {
        val cleanedName = StopNameSanitizer.cleanDisplayName(getString(1).orEmpty())
        val rawAscii = getString(2).orEmpty()
        val cleanedAscii = if (rawAscii.isNotBlank()) StopNameSanitizer.cleanDisplayName(rawAscii) else cleanedName
        return Stop(
            stopId = getString(0).orEmpty(),
            stopName = cleanedName,
            stopNameAscii = cleanedAscii,
            lat = getDouble(3),
            lon = getDouble(4),
            locationType = getInt(5),
            parentStation = getString(6),
            platformCode = getString(7),
            zoneId = getString(8),
            wheelchairBoarding = getInt(9),
        )
    }

    companion object {
        private const val GROUP_PROXIMITY_METERS = 250.0
        private const val MAX_PLATFORMS_FOR_HEADSIGN_PROBE = 12

        fun haversineMeters(lat1: Double, lon1: Double, lat2: Double, lon2: Double): Double =
            GeoCoordinates.haversineMeters(lat1, lon1, lat2, lon2)
    }
}
