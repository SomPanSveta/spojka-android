package dev.spojka.transit.core.database.region

import dev.spojka.transit.core.model.GtfsTime
import dev.spojka.transit.core.model.RouteType
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.File
import java.sql.DriverManager
import java.sql.ResultSet
import java.time.LocalDate

/**
 * Real-world SQLite RegionDao audit against downloaded live Brno IDS JMK & Trenčín TSK databases.
 * Activated only when `-Dspoj.liveAuditDir=<dir>` points to downloaded DBs.
 */
class LiveRegionDaoAuditTest {

    private fun liveDir(): File? {
        val prop = System.getenv("SPOJ_LIVE_AUDIT_DIR") ?: System.getProperty("spoj.liveAuditDir") ?: return null
        val dir = File(prop)
        return dir.takeIf { it.isDirectory && File(it, "region_cz_brno_jmk.db").isFile }
    }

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
    fun `audit live Brno and Trencin DB validation, fuzzy search, StopGroup routeTypes, and findAdjacentTripsForLeg`() = runTest {
        val dir = liveDir()
        assumeTrue("Set -Dspoj.liveAuditDir to run live RegionDao audit", dir != null)

        RegionDatabaseManager(dir!!, JdbcReadOnlyOpener()).use { mgr ->
            // 1. Validate both DB files via RegionDatabaseManager
            val brnoVal = mgr.validateRegionDatabaseFile(File(dir, "region_cz_brno_jmk.db"))
            assertTrue("Brno DB invalid: ${brnoVal.errorMessage}", brnoVal.isValid)
            assertEquals(1, brnoVal.schemaVersion)
            assertTrue("Brno stopCount=${brnoVal.stopCount}", brnoVal.stopCount > 10_000)
            println("AUDIT_DAO_BRNO_VALID: schema=${brnoVal.schemaVersion}, stops=${brnoVal.stopCount}, valid=${brnoVal.feedMeta?.validFrom}..${brnoVal.feedMeta?.validTo}")

            val trencinVal = mgr.validateRegionDatabaseFile(File(dir, "region_sk_trencin_tsk.db"))
            assertTrue("Trenčín DB invalid: ${trencinVal.errorMessage}", trencinVal.isValid)
            assertEquals(1, trencinVal.schemaVersion)
            assertTrue("Trenčín stopCount=${trencinVal.stopCount}", trencinVal.stopCount > 1_000)
            println("AUDIT_DAO_TRENCIN_VALID: schema=${trencinVal.schemaVersion}, stops=${trencinVal.stopCount}, valid=${trencinVal.feedMeta?.validFrom}..${trencinVal.feedMeta?.validTo}")

            // 2. Fuzzy search + StopGroup.routeTypes on Brno
            mgr.withRegionDao("cz_brno_jmk") { dao ->
                val ceskaGroups = dao.searchStopsGrouped("ceska")
                val ceskaHub = ceskaGroups.firstOrNull { it.primaryStop.stopName == "Česká" }
                assertTrue("Expected 'Česká' in searchStopsGrouped('ceska')", ceskaHub != null)
                println("AUDIT_DAO_SEARCH_CESKA: rank=${ceskaGroups.indexOf(ceskaHub)}, platforms=${ceskaHub!!.platforms.size}, routeTypes=${ceskaHub.routeTypes}")
                assertTrue("Česká should serve TRAM", RouteType.TRAM in ceskaHub.routeTypes)
                assertTrue("Česká should serve TROLLEYBUS", RouteType.TROLLEYBUS in ceskaHub.routeTypes)

                val hlGroups = dao.searchStopsGrouped("hl. n.")
                val hlHub = hlGroups.firstOrNull { it.primaryStop.stopName == "Hlavní nádraží" }
                assertTrue("Expected 'Hlavní nádraží' in searchStopsGrouped('hl. n.')", hlHub != null)
                println("AUDIT_DAO_SEARCH_HLN: rank=${hlGroups.indexOf(hlHub)}, platforms=${hlHub!!.platforms.size}, routeTypes=${hlHub.routeTypes}")
                assertTrue("Hlavní nádraží must include RAIL, got ${hlHub.routeTypes}", RouteType.RAIL in hlHub.routeTypes)
                assertTrue("Hlavní nádraží must include TRAM, got ${hlHub.routeTypes}", RouteType.TRAM in hlHub.routeTypes)
                assertTrue("Hlavní nádraží must include TROLLEYBUS, got ${hlHub.routeTypes}", RouteType.TROLLEYBUS in hlHub.routeTypes)
                assertTrue("Hlavní nádraží must include BUS, got ${hlHub.routeTypes}", RouteType.BUS in hlHub.routeTypes)

                val smahovaGroups = dao.searchStopsGrouped("smahova")
                val smahovaHub = smahovaGroups.firstOrNull { it.primaryStop.stopName == "Šmahova" }
                assertTrue("Expected 'Šmahova' in searchStopsGrouped('smahova')", smahovaHub != null)
                println("AUDIT_DAO_SEARCH_SMAHOVA: rank=${smahovaGroups.indexOf(smahovaHub)}, platforms=${smahovaHub!!.platforms.size}, routeTypes=${smahovaHub.routeTypes}")
                assertTrue("Šmahova should serve TROLLEYBUS", RouteType.TROLLEYBUS in smahovaHub.routeTypes)
                assertTrue("Šmahova should serve BUS", RouteType.BUS in smahovaHub.routeTypes)

                // 3. findAdjacentTripsForLeg (earlier & later carousel) on real Brno trip: Hlavní nádraží -> Česká on tram 1/4/9/12
                val serviceDate = LocalDate.of(2027, 1, 13)
                val deps = dao.getDepartures(
                    stopIds = hlHub.allStopIds,
                    serviceDate = serviceDate,
                    fromSec = GtfsTime.parseToSeconds("09:00:00"),
                    limit = 50,
                )
                // Pick a tram departure from Hlavní nádraží that visits Česká
                val sampleDep = deps.firstNotNullOfOrNull { dep ->
                    val tl = dao.getTripTimeline(dep.tripId)
                    val fromStop = tl.firstOrNull { it.stopName == "Hlavní nádraží" }
                    val toStop = tl.firstOrNull { it.stopName == "Česká" }
                    if (fromStop != null && toStop != null && fromStop.stopSequence < toStop.stopSequence) {
                        Triple(dep, fromStop, toStop)
                    } else null
                }
                assertTrue("Expected real Hlavní nádraží -> Česká trip at 09:00", sampleDep != null)
                val (dep, fromS, toS) = sampleDep!!

                val earlier = dao.findAdjacentTripsForLeg(
                    routeId = dep.routeId,
                    fromStopId = fromS.stopId,
                    toStopId = toS.stopId,
                    serviceDate = serviceDate,
                    currentScheduledDepartureSec = fromS.departureSec,
                    currentTripId = dep.tripId,
                    direction = -1,
                    limit = 5,
                )
                val later = dao.findAdjacentTripsForLeg(
                    routeId = dep.routeId,
                    fromStopId = fromS.stopId,
                    toStopId = toS.stopId,
                    serviceDate = serviceDate,
                    currentScheduledDepartureSec = fromS.departureSec,
                    currentTripId = dep.tripId,
                    direction = +1,
                    limit = 5,
                )
                assertTrue("Expected earlier trips for carousel on line ${dep.routeShortName}", earlier.isNotEmpty())
                assertTrue("Expected later trips for carousel on line ${dep.routeShortName}", later.isNotEmpty())
                assertTrue("Earlier trips strictly before current", earlier.all { it.departureSec <= fromS.departureSec && it.tripId != dep.tripId })
                assertTrue("Later trips strictly after current", later.all { it.departureSec >= fromS.departureSec && it.tripId != dep.tripId })
                assertTrue("Earlier trips chronologically sorted", earlier.zipWithNext().all { (a, b) -> a.departureSec <= b.departureSec })
                assertTrue("Later trips chronologically sorted", later.zipWithNext().all { (a, b) -> a.departureSec <= b.departureSec })
                assertTrue("All carousel matches have >=2 timeline stops", (earlier + later).all { it.timelineSlice.size >= 2 })
                println("AUDIT_DAO_BRNO_ADJACENT: line=${dep.routeShortName} ref=${GtfsTime.formatToGtfsTime(fromS.departureSec)} earlier=${earlier.map { GtfsTime.formatToGtfsTime(it.departureSec) }} later=${later.map { GtfsTime.formatToGtfsTime(it.departureSec) }}")
            }

            // 4. Fuzzy search + StopGroup.routeTypes + findAdjacentTripsForLeg on Trenčín
            mgr.withRegionDao("sk_trencin_tsk") { dao ->
                val trencinGroups = dao.searchStopsGrouped("trencin")
                assertTrue("Expected Trenčín stops in searchStopsGrouped('trencin')", trencinGroups.isNotEmpty())
                assertTrue("Top match contains Trenčín", trencinGroups.first().primaryStop.stopName.contains("Trenčín"))
                val trencinAs = trencinGroups.firstOrNull { it.primaryStop.stopName.contains("Trenčín, AS") } ?: trencinGroups.first()
                println("AUDIT_DAO_SEARCH_TRENCIN: groups=${trencinGroups.size}, top='${trencinGroups.first().primaryStop.stopName}', AS routeTypes=${trencinAs.routeTypes}")
                assertTrue("Trenčín, AS should serve BUS", RouteType.BUS in trencinAs.routeTypes)

                val serviceDate = LocalDate.of(2027, 1, 13)
                val deps = dao.getDepartures(
                    stopIds = trencinAs.allStopIds,
                    serviceDate = serviceDate,
                    fromSec = GtfsTime.parseToSeconds("09:00:00"),
                    limit = 30,
                )
                assertTrue("Expected Trenčín, AS departures at 09:00", deps.isNotEmpty())
                val adjSample = deps.firstNotNullOfOrNull { dep ->
                    val tl = dao.getTripTimeline(dep.tripId)
                    if (tl.size < 3) return@firstNotNullOfOrNull null
                    val f = tl.first()
                    val t = tl.last()
                    val earlier = dao.findAdjacentTripsForLeg(dep.routeId, f.stopId, t.stopId, serviceDate, f.departureSec, dep.tripId, -1, 3)
                    val later = dao.findAdjacentTripsForLeg(dep.routeId, f.stopId, t.stopId, serviceDate, f.departureSec, dep.tripId, +1, 3)
                    if (earlier.isNotEmpty() || later.isNotEmpty()) Triple(dep, earlier, later) else null
                }
                assertTrue("Expected adjacent carousel trips on real Trenčín route", adjSample != null)
                println("AUDIT_DAO_TRENCIN_ADJACENT: line=${adjSample!!.first.routeShortName} earlier=${adjSample.second.size} later=${adjSample.third.size}")
            }
        }
    }
}
