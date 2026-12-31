package dev.spojka.transit.core.database.region

import dev.spojka.transit.core.model.RouteType
import dev.spojka.transit.core.model.TextNormalizer
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.file.Files
import java.sql.Connection
import java.sql.DriverManager
import java.sql.ResultSet

class RegionDaoExpandedTest {

    private class JdbcReadOnlyOpener : ReadOnlySqlOpener {
        override fun openReadOnly(dbFile: File): ReadOnlySqlDatabase {
            val conn = DriverManager.getConnection("jdbc:sqlite:${dbFile.absolutePath}")
            return object : ReadOnlySqlDatabase {
                override val isOpen: Boolean get() = !conn.isClosed
                override fun rawQuery(sql: String, selectionArgs: Array<String>): SqlRowCursor {
                    val ps = conn.prepareStatement(sql)
                    selectionArgs.forEachIndexed { idx, arg -> ps.setString(idx + 1, arg) }
                    val rs: ResultSet = ps.executeQuery()
                    return object : SqlRowCursor {
                        override fun moveToNext(): Boolean = rs.next()
                        override fun getString(index: Int): String? = rs.getString(index + 1)
                        override fun getInt(index: Int): Int = rs.getInt(index + 1)
                        override fun getLong(index: Int): Long = rs.getLong(index + 1)
                        override fun getDouble(index: Int): Double = rs.getDouble(index + 1)
                        override fun isNull(index: Int): Boolean = rs.getObject(index + 1) == null
                        override fun close() {
                            rs.close()
                            ps.close()
                        }
                    }
                }

                override fun close() {
                    if (!conn.isClosed) conn.close()
                }
            }
        }
    }

    @Test
    fun `searchStopsGrouped groups by parent_station and same-name within 250m`() = runTest {
        val dir = Files.createTempDirectory("spoj-group-test").toFile()
        try {
            val dbFile = File(dir, RegionSchema.regionDbFileName("cz_brno_jmk"))
            createExpandedDb(dbFile)

            RegionDatabaseManager(dir, JdbcReadOnlyOpener()).use { mgr ->
                // Parent station grouping ("hl. n." -> Hlavní nádraží with 2 child platforms)
                val hlGroups = mgr.withRegionDao("cz_brno_jmk") { it.searchStopsGrouped("hl. n.") }!!
                assertEquals(1, hlGroups.size)
                assertEquals("STATION_HL", hlGroups[0].primaryStop.stopId)
                assertEquals(listOf("HL_P1", "HL_P2"), hlGroups[0].platforms.map { it.stopId })
                assertEquals(listOf(RouteType.TRAM), hlGroups[0].routeTypes)

                // Proximity same-name grouping without parent_station: Česká P1 & P2 (~50m apart) grouped together,
                // while far-away Česká (~5km away) stays a separate group!
                val ceskaGroups = mgr.withRegionDao("cz_brno_jmk") { it.searchStopsGrouped("ceska") }!!
                assertEquals(2, ceskaGroups.size)
                val mergedGroup = ceskaGroups.first { it.platforms.size == 2 }
                assertEquals(setOf("CESKA_1", "CESKA_2"), mergedGroup.platforms.map { it.stopId }.toSet())

                // getStopsInBounds excludes sentinel (-1, -1) AND abstract parent stations (location_type = 1)
                val inBounds = mgr.withRegionDao("cz_brno_jmk") {
                    it.getStopsInBounds(minLat = -5.0, maxLat = 50.0, minLon = -5.0, maxLon = 20.0)
                }!!
                assertTrue(inBounds.none { it.stopId == "SENTINEL_1" })
                assertTrue(inBounds.none { it.stopId == "STATION_HL" })
                assertTrue(inBounds.any { it.stopId == "HL_P1" })
                assertTrue(inBounds.any { it.stopId == "CESKA_1" })
            }
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test
    fun `timetables, trip timeline, route stops, departures, and active trips snapshot work cleanly`() = runTest {
        val dir = Files.createTempDirectory("spoj-timetable-test").toFile()
        try {
            val dbFile = File(dir, RegionSchema.regionDbFileName("cz_brno_jmk"))
            createExpandedDb(dbFile)

            RegionDatabaseManager(dir, JdbcReadOnlyOpener()).use { mgr ->
                mgr.withRegionDao("cz_brno_jmk") { dao ->
                    // Route directions & stops
                    val dirs = dao.getRouteDirections("R1")
                    assertEquals(1, dirs.size)
                    assertEquals(0, dirs[0].directionId)
                    assertEquals("Bystrc", dirs[0].headsign)

                    val routeStops = dao.getRouteStops("R1", 0)
                    assertEquals(listOf("HL_P1", "CESKA_1"), routeStops.map { it.stopId })

                    // Trip timeline
                    val timeline = dao.getTripTimeline("T_WORK_1")
                    assertEquals(2, timeline.size)
                    assertEquals("Hlavní nádraží", timeline[0].stopName)
                    assertEquals("1", timeline[0].platformCode)
                    assertEquals(28_800, timeline[0].departureSec)

                    // Stop-pole timetable grid: Workdays has 08:00, 08:15, 09:05; Saturdays has 09:30
                    val workGrid = dao.getStopTimetable("HL_P1", "R1", 0, ServiceDayKind.WORKDAYS)
                    assertEquals(mapOf(8 to listOf(0, 15), 9 to listOf(5)), workGrid.departuresByHour)

                    val satGrid = dao.getStopTimetable("HL_P1", "R1", 0, ServiceDayKind.SATURDAYS)
                    assertEquals(mapOf(9 to listOf(30)), satGrid.departuresByHour)

                    // StopGroup departures across platforms with window
                    val deps = dao.getDeparturesForStopGroup(
                        stopIds = listOf("HL_P1", "HL_P2"),
                        dateYyyymmdd = 20261228, // Monday
                        prevDateYyyymmdd = 20261227,
                        nowSec = 28_700,
                        windowSec = 1_500, // up to 08:23:20 -> includes 08:00 & 08:15, excludes 09:05
                    )
                    assertEquals(2, deps.size)
                    assertEquals(listOf(28_800, 29_700), deps.map { it.effectiveTimeSec })

                    // Active trips snapshot at 08:05:00 (29100s) -> T_WORK_1 runs 08:00..08:10
                    val active = dao.getActiveTripsSnapshot(
                        dateYyyymmdd = 20261228,
                        prevDateYyyymmdd = 20261227,
                        nowSec = 29_100,
                    )
                    assertEquals(1, active.size)
                    assertEquals("T_WORK_1", active[0].tripId)

                    // Batched timelines & surrounding leg trips query
                    val batched = dao.getTripTimelinesBatch(listOf("T_WORK_1", "T_WORK_2", "T_WORK_3"))
                    assertEquals(setOf("T_WORK_1", "T_WORK_2", "T_WORK_3"), batched.keys)
                    assertEquals(2, batched["T_WORK_2"]!!.size)

                    val laterTrips = dao.findAdjacentTripsForLeg(
                        routeId = "R1",
                        fromStopId = "HL_P2", // sibling platform of HL_P1 via STATION_HL
                        toStopId = "CESKA_1",
                        serviceDate = java.time.LocalDate.of(2026, 12, 28),
                        currentScheduledDepartureSec = 28_800,
                        currentTripId = "T_WORK_1",
                        direction = +1,
                        limit = 5,
                    )
                    assertEquals(listOf("T_WORK_2", "T_WORK_3"), laterTrips.map { it.tripId })
                }
            }
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test
    fun `enrichStopGroupsWithRouteTypes preserves all modes on large hubs and night-bus saturated platforms`() = runTest {
        val dir = Files.createTempDirectory("spoj-hub-modes-test").toFile()
        try {
            val dbFile = File(dir, RegionSchema.regionDbFileName("cz_brno_jmk"))
            DriverManager.getConnection("jdbc:sqlite:${dbFile.absolutePath}").use { conn ->
                conn.createStatement().use { st ->
                    st.execute(RegionSchema.PRAGMA_PAGE_SIZE)
                    RegionSchema.TABLE_DDL.forEach { st.execute(it) }

                    fun insertStop(
                        id: String,
                        name: String,
                        lat: Double,
                        lon: Double,
                        locType: Int = 0,
                        parent: String? = null,
                        platform: String? = null,
                    ) {
                        val ascii = TextNormalizer.toAsciiLowercase(name)
                        val pSql = parent?.let { "'$it'" } ?: "NULL"
                        val plSql = platform?.let { "'$it'" } ?: "NULL"
                        st.execute(
                            "INSERT INTO stops (stop_id, stop_name, stop_name_ascii, stop_lat, stop_lon, location_type, parent_station, platform_code) " +
                                "VALUES ('$id', '$name', '$ascii', $lat, $lon, $locType, $pSql, $plSql)"
                        )
                        st.execute("INSERT INTO stops_fts (stop_id, stop_name, stop_name_ascii) VALUES ('$id', '$name', '$ascii')")
                    }

                    // Parent station (location_type = 1) with 10 child platforms (> old .take(6) cap)
                    insertStop("STATION_HLN", "Hlavní nádraží", 49.19035, 16.61234, locType = 1)
                    for (i in 1..10) {
                        insertStop(
                            id = "HLN_P%02d".format(i),
                            name = "Hlavní nádraží",
                            lat = 49.19035 + i * 0.00005,
                            lon = 16.61234 + i * 0.00005,
                            parent = "STATION_HLN",
                            platform = i.toString(),
                        )
                    }

                    st.execute("INSERT INTO routes VALUES ('R_NIGHT', '99', 'N99', 'Night bus', 3, '000000', 'FFFFFF')")
                    st.execute("INSERT INTO routes VALUES ('R_TRAM', '99', '1', 'Tram 1', 0, 'E30613', 'FFFFFF')")
                    st.execute("INSERT INTO routes VALUES ('R_TROLLEY', '99', '33', 'Trolley 33', 800, '009640', 'FFFFFF')")
                    st.execute("INSERT INTO routes VALUES ('R_RAIL', '99', 'S2', 'Rail S2', 2, '005CA9', 'FFFFFF')")
                    st.execute("INSERT INTO calendar VALUES ('DAILY', 1, 1, 1, 1, 1, 1, 1, 20261201, 20270501)")

                    // Saturate platform 01 with 45 early-morning night bus trips (> old LIMIT 35)
                    for (n in 1..45) {
                        val depSec = 300 + n * 240
                        st.execute("INSERT INTO trips VALUES ('T_N_$n', 'R_NIGHT', 'DAILY', 'Night', 0, NULL, NULL, 1, 0)")
                        st.execute("INSERT INTO stop_times VALUES ('T_N_$n', 1, 'HLN_P01', $depSec, $depSec, 0, 0, NULL)")
                    }
                    // Daytime tram on the same night-bus-saturated platform 01
                    st.execute("INSERT INTO trips VALUES ('T_TRAM_1', 'R_TRAM', 'DAILY', 'Bystrc', 0, NULL, NULL, 1, 0)")
                    st.execute("INSERT INTO stop_times VALUES ('T_TRAM_1', 1, 'HLN_P01', 28800, 28800, 0, 0, NULL)")

                    // Trolleybus on platform 08 and rail on platform 10 (both beyond old take(6) slice)
                    st.execute("INSERT INTO trips VALUES ('T_TROLLEY_1', 'R_TROLLEY', 'DAILY', 'Slatina', 0, NULL, NULL, 1, 0)")
                    st.execute("INSERT INTO stop_times VALUES ('T_TROLLEY_1', 1, 'HLN_P08', 29400, 29400, 0, 0, NULL)")

                    st.execute("INSERT INTO trips VALUES ('T_RAIL_1', 'R_RAIL', 'DAILY', 'Blansko', 0, NULL, NULL, 1, 0)")
                    st.execute("INSERT INTO stop_times VALUES ('T_RAIL_1', 1, 'HLN_P10', 30000, 30000, 0, 0, NULL)")

                    RegionSchema.INDEX_DDL.forEach { st.execute(it) }
                    st.execute(RegionSchema.PRAGMA_USER_VERSION)
                }
            }

            RegionDatabaseManager(dir, JdbcReadOnlyOpener()).use { mgr ->
                val groups = mgr.withRegionDao("cz_brno_jmk") { it.searchStopsGrouped("hl. n.") }!!
                assertEquals(1, groups.size)
                assertEquals(10, groups[0].platforms.size)
                assertEquals(
                    listOf(RouteType.RAIL, RouteType.TRAM, RouteType.TROLLEYBUS, RouteType.BUS),
                    groups[0].routeTypes,
                )
            }
        } finally {
            dir.deleteRecursively()
        }
    }

    private fun createExpandedDb(dbFile: File) {
        DriverManager.getConnection("jdbc:sqlite:${dbFile.absolutePath}").use { conn ->
            conn.createStatement().use { st ->
                st.execute(RegionSchema.PRAGMA_PAGE_SIZE)
                RegionSchema.TABLE_DDL.forEach { st.execute(it) }

                fun insertStop(
                    id: String,
                    name: String,
                    lat: Double,
                    lon: Double,
                    locType: Int = 0,
                    parent: String? = null,
                    platform: String? = null,
                ) {
                    val ascii = TextNormalizer.toAsciiLowercase(name)
                    val pSql = parent?.let { "'$it'" } ?: "NULL"
                    val plSql = platform?.let { "'$it'" } ?: "NULL"
                    st.execute(
                        "INSERT INTO stops (stop_id, stop_name, stop_name_ascii, stop_lat, stop_lon, location_type, parent_station, platform_code) " +
                            "VALUES ('$id', '$name', '$ascii', $lat, $lon, $locType, $pSql, $plSql)"
                    )
                    st.execute("INSERT INTO stops_fts (stop_id, stop_name, stop_name_ascii) VALUES ('$id', '$name', '$ascii')")
                }

                insertStop("STATION_HL", "Hlavní nádraží", 49.19035, 16.61234, locType = 1)
                insertStop("HL_P1", "Hlavní nádraží", 49.19040, 16.61240, parent = "STATION_HL", platform = "1")
                insertStop("HL_P2", "Hlavní nádraží", 49.19050, 16.61250, parent = "STATION_HL", platform = "2")

                insertStop("CESKA_1", "Česká", 49.19762, 16.60558, platform = "A")
                insertStop("CESKA_2", "Česká", 49.19790, 16.60580, platform = "B") // ~35m away
                insertStop("CESKA_FAR", "Česká", 49.24500, 16.65000, platform = "X") // >5km away

                insertStop("SENTINEL_1", "Sentinel Stop", -1.0, -1.0)

                st.execute("INSERT INTO routes VALUES ('R1', '99', '1', 'Řečkovice - Bystrc', 0, 'E30613', 'FFFFFF')")
                st.execute("INSERT INTO calendar VALUES ('WORK', 1, 1, 1, 1, 1, 0, 0, 20261201, 20270501)")
                st.execute("INSERT INTO calendar VALUES ('SAT', 0, 0, 0, 0, 0, 1, 0, 20261201, 20270501)")

                st.execute("INSERT INTO trips VALUES ('T_WORK_1', 'R1', 'WORK', 'Bystrc', 0, NULL, NULL, 1, 0)")
                st.execute("INSERT INTO trips VALUES ('T_WORK_2', 'R1', 'WORK', 'Bystrc', 0, NULL, NULL, 1, 0)")
                st.execute("INSERT INTO trips VALUES ('T_WORK_3', 'R1', 'WORK', 'Bystrc', 0, NULL, NULL, 1, 0)")
                st.execute("INSERT INTO trips VALUES ('T_SAT_1', 'R1', 'SAT', 'Bystrc', 0, NULL, NULL, 1, 0)")

                // 08:00 -> 08:10
                st.execute("INSERT INTO stop_times VALUES ('T_WORK_1', 1, 'HL_P1', 28800, 28800, 0, 0, NULL)")
                st.execute("INSERT INTO stop_times VALUES ('T_WORK_1', 2, 'CESKA_1', 29400, 29400, 0, 0, NULL)")
                // 08:15 -> 08:25
                st.execute("INSERT INTO stop_times VALUES ('T_WORK_2', 1, 'HL_P1', 29700, 29700, 0, 0, NULL)")
                st.execute("INSERT INTO stop_times VALUES ('T_WORK_2', 2, 'CESKA_1', 30300, 30300, 0, 0, NULL)")
                // 09:05 -> 09:15
                st.execute("INSERT INTO stop_times VALUES ('T_WORK_3', 1, 'HL_P1', 32700, 32700, 0, 0, NULL)")
                st.execute("INSERT INTO stop_times VALUES ('T_WORK_3', 2, 'CESKA_1', 33300, 33300, 0, 0, NULL)")
                // Saturday 09:30
                st.execute("INSERT INTO stop_times VALUES ('T_SAT_1', 1, 'HL_P1', 34200, 34200, 0, 0, NULL)")

                RegionSchema.INDEX_DDL.forEach { st.execute(it) }
                st.execute(RegionSchema.PRAGMA_USER_VERSION)
            }
        }
    }
}
