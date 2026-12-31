package dev.spojka.transit.core.routing

import dev.spojka.transit.core.model.CalendarDateException
import dev.spojka.transit.core.model.GtfsDate
import dev.spojka.transit.core.model.GtfsTime
import dev.spojka.transit.core.model.Route
import dev.spojka.transit.core.model.RouteType
import dev.spojka.transit.core.model.ServiceCalendar
import dev.spojka.transit.core.model.ServiceCalendarResolver
import dev.spojka.transit.core.model.Stop
import dev.spojka.transit.core.model.StopTime
import dev.spojka.transit.core.model.Transfer
import dev.spojka.transit.core.model.Trip
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.File
import java.sql.DriverManager
import java.time.LocalDate

/**
 * Real-world offline RAPTOR routing audit against downloaded live Brno IDS JMK & Trenčín TSK
 * SQLite region databases. Activated when `-Dspoj.liveAuditDir=<dir>` points to downloaded DBs.
 */
class LiveDataRoutingAuditTest {

    private fun liveDb(fileName: String): File? {
        val dirProp = System.getenv("SPOJ_LIVE_AUDIT_DIR") ?: System.getProperty("spoj.liveAuditDir") ?: return null
        val file = File(dirProp, fileName)
        return file.takeIf { it.isFile && it.length() > 0L }
    }

    private class LiveJdbcRoutingDataProvider(
        private val regionId: String,
        private val dbFile: File,
    ) : RoutingDataProvider {

        override suspend fun isRegionAvailable(regionId: String): Boolean =
            regionId == this.regionId && dbFile.isFile

        override suspend fun loadTimetableData(
            regionId: String,
            serviceDate: LocalDate,
        ): RaptorTimetableData? = null

        override suspend fun loadRaptorGraph(
            regionId: String,
            serviceDate: LocalDate,
            maxIndexedWalkMeters: Int,
        ): RaptorGraph? {
            if (!isRegionAvailable(regionId)) return null
            DriverManager.getConnection("jdbc:sqlite:${dbFile.absolutePath}").use { conn ->
                var timezone = "Europe/Prague"
                conn.createStatement().use { st ->
                    st.executeQuery("SELECT value FROM feed_meta WHERE key = 'timezone'").use { rs ->
                        if (rs.next()) timezone = rs.getString(1) ?: timezone
                    }
                }
                val stops = ArrayList<Stop>(12_000)
                conn.createStatement().use { st ->
                    st.executeQuery(
                        """
                        SELECT stop_id, stop_name, stop_name_ascii, stop_lat, stop_lon,
                               location_type, parent_station, platform_code, zone_id, wheelchair_boarding
                        FROM stops
                        """.trimIndent()
                    ).use { rs ->
                        while (rs.next()) {
                            stops.add(
                                Stop(
                                    stopId = rs.getString(1),
                                    stopName = rs.getString(2),
                                    stopNameAscii = rs.getString(3),
                                    lat = rs.getDouble(4),
                                    lon = rs.getDouble(5),
                                    locationType = rs.getInt(6),
                                    parentStation = rs.getString(7),
                                    platformCode = rs.getString(8),
                                    zoneId = rs.getString(9),
                                    wheelchairBoarding = rs.getInt(10),
                                )
                            )
                        }
                    }
                }
                val routes = ArrayList<Route>(512)
                conn.createStatement().use { st ->
                    st.executeQuery(
                        """
                        SELECT route_id, agency_id, route_short_name, route_long_name,
                               route_type, route_color, route_text_color
                        FROM routes
                        """.trimIndent()
                    ).use { rs ->
                        while (rs.next()) {
                            val rawType = rs.getInt(5)
                            routes.add(
                                Route(
                                    routeId = rs.getString(1),
                                    agencyId = rs.getString(2),
                                    shortName = rs.getString(3),
                                    longName = rs.getString(4),
                                    routeType = RouteType.fromGtfsCode(rawType),
                                    rawRouteType = rawType,
                                    color = rs.getString(6),
                                    textColor = rs.getString(7),
                                )
                            )
                        }
                    }
                }
                val transfers = ArrayList<Transfer>(10_000)
                conn.createStatement().use { st ->
                    st.executeQuery(
                        "SELECT from_stop_id, to_stop_id, transfer_type, min_transfer_time FROM transfers"
                    ).use { rs ->
                        while (rs.next()) {
                            val minRaw = rs.getObject(4)
                            transfers.add(
                                Transfer(
                                    fromStopId = rs.getString(1),
                                    toStopId = rs.getString(2),
                                    transferType = rs.getInt(3),
                                    minTransferTimeSec = (minRaw as? Number)?.toInt(),
                                )
                            )
                        }
                    }
                }

                val builder = RaptorGraphBuilder.StreamingBuilder(
                    regionId = regionId,
                    serviceDate = serviceDate,
                    timezone = timezone,
                    stopsList = stops,
                    routesList = routes,
                    transfers = transfers,
                    maxIndexedWalkMeters = maxIndexedWalkMeters,
                )

                val calendars = ArrayList<ServiceCalendar>()
                conn.createStatement().use { st ->
                    st.executeQuery(
                        """
                        SELECT service_id, monday, tuesday, wednesday, thursday, friday, saturday, sunday,
                               start_date, end_date
                        FROM calendar
                        """.trimIndent()
                    ).use { rs ->
                        while (rs.next()) {
                            calendars.add(
                                ServiceCalendar(
                                    serviceId = rs.getString(1),
                                    monday = rs.getInt(2) == 1,
                                    tuesday = rs.getInt(3) == 1,
                                    wednesday = rs.getInt(4) == 1,
                                    thursday = rs.getInt(5) == 1,
                                    friday = rs.getInt(6) == 1,
                                    saturday = rs.getInt(7) == 1,
                                    sunday = rs.getInt(8) == 1,
                                    startDate = rs.getInt(9),
                                    endDate = rs.getInt(10),
                                )
                            )
                        }
                    }
                }
                val todayInt = GtfsDate.toInt(serviceDate)
                val yesterdayInt = GtfsDate.toInt(serviceDate.minusDays(1))
                val exceptions = ArrayList<CalendarDateException>()
                conn.prepareStatement(
                    "SELECT service_id, date, exception_type FROM calendar_dates WHERE date IN (?, ?)"
                ).use { ps ->
                    ps.setInt(1, todayInt)
                    ps.setInt(2, yesterdayInt)
                    ps.executeQuery().use { rs ->
                        while (rs.next()) {
                            exceptions.add(
                                CalendarDateException(
                                    serviceId = rs.getString(1),
                                    date = rs.getInt(2),
                                    exceptionType = rs.getInt(3),
                                )
                            )
                        }
                    }
                }
                val todayServices = ServiceCalendarResolver.resolveActiveServiceIds(todayInt, calendars, exceptions)
                val yesterdayServices = ServiceCalendarResolver.resolveActiveServiceIds(yesterdayInt, calendars, exceptions)
                if (todayServices.isEmpty() && yesterdayServices.isEmpty()) return builder.build()

                data class CompactTrip(
                    val tripId: String,
                    val routeId: String,
                    val serviceId: String,
                    val headsign: String?,
                    val shapeId: String?,
                    val wheelchair: Boolean,
                    val bikes: Boolean,
                )

                val tripsById = HashMap<String, CompactTrip>(24_000)
                val svcList = (todayServices + yesterdayServices).toList()
                val placeholders = svcList.joinToString(",") { "?" }
                conn.prepareStatement(
                    "SELECT trip_id, route_id, service_id, trip_headsign, shape_id, wheelchair_accessible, bikes_allowed " +
                        "FROM trips WHERE service_id IN ($placeholders)"
                ).use { ps ->
                    svcList.forEachIndexed { idx, svc -> ps.setString(idx + 1, svc) }
                    ps.executeQuery().use { rs ->
                        while (rs.next()) {
                            val tid = rs.getString(1)
                            tripsById[tid] = CompactTrip(
                                tripId = tid,
                                routeId = rs.getString(2),
                                serviceId = rs.getString(3),
                                headsign = rs.getString(4),
                                shapeId = rs.getString(5),
                                wheelchair = rs.getInt(6) == 1,
                                bikes = rs.getInt(7) == 1,
                            )
                        }
                    }
                }

                var scratchStops = IntArray(64)
                var scratchArrs = IntArray(64)
                var scratchDeps = IntArray(64)
                var scratchFlags = ByteArray(64)

                fun flush(t: CompactTrip?, count: Int) {
                    if (t == null || count < 2) return
                    if (t.serviceId in todayServices) {
                        builder.addTrip(t.tripId, t.routeId, t.headsign, t.shapeId, t.wheelchair, t.bikes, scratchStops, scratchArrs, scratchDeps, scratchFlags, count, 0)
                    }
                    if (t.serviceId in yesterdayServices && scratchArrs[count - 1] >= GtfsTime.SECONDS_PER_DAY) {
                        builder.addTrip("${t.tripId}#prev", t.routeId, t.headsign, t.shapeId, t.wheelchair, t.bikes, scratchStops, scratchArrs, scratchDeps, scratchFlags, count, -GtfsTime.SECONDS_PER_DAY)
                    }
                }

                val tripIdList = ArrayList<String>(tripsById.keys)
                tripIdList.sort()
                var offset = 0
                while (offset < tripIdList.size) {
                    val end = minOf(offset + 300, tripIdList.size)
                    val chunkSize = end - offset
                    val ph = (0 until chunkSize).joinToString(",") { "?" }
                    var curTid: String? = null
                    var curTrip: CompactTrip? = null
                    var count = 0
                    conn.prepareStatement(
                        "SELECT trip_id, stop_id, arrival_sec, departure_sec, pickup_type, drop_off_type " +
                            "FROM stop_times WHERE trip_id IN ($ph)"
                    ).use { ps ->
                        for (i in 0 until chunkSize) ps.setString(i + 1, tripIdList[offset + i])
                        ps.executeQuery().use { rs ->
                            while (rs.next()) {
                                val tid = rs.getString(1)
                                if (tid != curTid) {
                                    flush(curTrip, count)
                                    curTid = tid
                                    curTrip = tripsById[tid]
                                    count = 0
                                }
                                if (curTrip == null) continue
                                val sIdx = builder.resolveStopIndex(rs.getString(2))
                                if (sIdx < 0) continue
                                if (count == scratchStops.size) {
                                    val nc = scratchStops.size * 2
                                    scratchStops = scratchStops.copyOf(nc)
                                    scratchArrs = scratchArrs.copyOf(nc)
                                    scratchDeps = scratchDeps.copyOf(nc)
                                    scratchFlags = scratchFlags.copyOf(nc)
                                }
                                scratchStops[count] = sIdx
                                scratchArrs[count] = rs.getInt(3)
                                scratchDeps[count] = rs.getInt(4)
                                var f = 0
                                if (rs.getInt(5) == 1) f = f or RaptorPattern.FLAG_NO_PICKUP
                                if (rs.getInt(6) == 1) f = f or RaptorPattern.FLAG_NO_DROPOFF
                                scratchFlags[count] = f.toByte()
                                count++
                            }
                        }
                    }
                    flush(curTrip, count)
                    offset = end
                }

                return builder.build()
            }
        }
    }

    @Test
    fun `audit Brno live RAPTOR direct, transfer, post-midnight, and wheelchairOnly routing`() = runTest {
        val dbFile = liveDb("region_cz_brno_jmk.db")
        assumeTrue("Set -Dspoj.liveAuditDir to run live Brno routing audit", dbFile != null)

        val serviceDate = LocalDate.of(2027, 1, 13) // Regular Wednesday in valid range 20261230..20270501
        val provider = LiveJdbcRoutingDataProvider("cz_brno_jmk", dbFile!!)
        val engine = LocalRaptorRoutingEngine(provider)
        val graph = engine.preloadGraph("cz_brno_jmk", serviceDate)!!

        fun stopPlace(exactName: String): RoutePlace.StopPlace {
            val s = graph.stops.first { it.stopName == exactName && it.locationType == 0 }
            return RoutePlace.StopPlace(s.stopId, s.stopName, s.lat, s.lon)
        }

        val smahova = stopPlace("Šmahova")
        val hlavni = stopPlace("Hlavní nádraží")
        val ceska = stopPlace("Česká")
        val bystrcPristaviste = stopPlace("Přístaviště")
        val slatinaSidliste = stopPlace("Slatina, sídliště")

        // 1. Direct trip: Šmahova -> Hlavní nádraží at 08:00 (trolleybus 21/31/33 or bus)
        val directRes = engine.planRoute(
            RouteQuery(
                regionId = "cz_brno_jmk",
                origin = smahova,
                destination = hlavni,
                serviceDate = serviceDate,
                departureTimeSec = GtfsTime.parseToSeconds("08:00:00"),
                maxItineraries = 5,
            )
        )
        assertTrue("Expected Šmahova -> Hlavní nádraží success, got $directRes", directRes is RoutingResult.Success)
        val directIts = (directRes as RoutingResult.Success).itineraries
        assertTrue("Expected direct (0-transfer) option for Šmahova -> Hlavní nádraží", directIts.any { it.transferCount == 0 })
        println("AUDIT_ROUTING_BRNO_DIRECT: count=${directIts.size}, best=${directIts.first().summaryLine()} (${directIts.first().totalDurationSec / 60}m, transfers=${directIts.first().transferCount})")

        // 2. Transfer trip: Šmahova -> Česká at 08:00
        val smahovaCeskaRes = engine.planRoute(
            RouteQuery(
                regionId = "cz_brno_jmk",
                origin = smahova,
                destination = ceska,
                serviceDate = serviceDate,
                departureTimeSec = GtfsTime.parseToSeconds("08:00:00"),
                maxItineraries = 5,
            )
        )
        assertTrue("Expected Šmahova -> Česká success, got $smahovaCeskaRes", smahovaCeskaRes is RoutingResult.Success)
        val smahovaCeskaIts = (smahovaCeskaRes as RoutingResult.Success).itineraries
        assertTrue("Expected transfer route Šmahova -> Česká", smahovaCeskaIts.any { it.transferCount >= 1 })
        println("AUDIT_ROUTING_BRNO_TRANSFER_1: count=${smahovaCeskaIts.size}, best=${smahovaCeskaIts.first().summaryLine()} (${smahovaCeskaIts.first().totalDurationSec / 60}m, transfers=${smahovaCeskaIts.first().transferCount})")

        // 3. Cross-city transfer trip: Bystrc (Přístaviště) -> Slatina, sídliště at 08:15
        val bystrcSlatinaRes = engine.planRoute(
            RouteQuery(
                regionId = "cz_brno_jmk",
                origin = bystrcPristaviste,
                destination = slatinaSidliste,
                serviceDate = serviceDate,
                departureTimeSec = GtfsTime.parseToSeconds("08:15:00"),
                maxItineraries = 5,
            )
        )
        assertTrue("Expected Přístaviště -> Slatina, sídliště success, got $bystrcSlatinaRes", bystrcSlatinaRes is RoutingResult.Success)
        val bystrcSlatinaIts = (bystrcSlatinaRes as RoutingResult.Success).itineraries
        assertTrue("Expected transfer route Bystrc -> Slatina", bystrcSlatinaIts.any { it.transferCount >= 1 })
        println("AUDIT_ROUTING_BRNO_TRANSFER_2: count=${bystrcSlatinaIts.size}, best=${bystrcSlatinaIts.first().summaryLine()} (${bystrcSlatinaIts.first().totalDurationSec / 60}m, transfers=${bystrcSlatinaIts.first().transferCount})")

        // 4a. Post-midnight (>24:00) trip departing 23:50 (arriving >= 24:00 / 86400s)
        val lateNightRes = engine.planRoute(
            RouteQuery(
                regionId = "cz_brno_jmk",
                origin = hlavni,
                destination = smahova,
                serviceDate = serviceDate,
                departureTimeSec = GtfsTime.parseToSeconds("23:50:00"),
                maxItineraries = 5,
            )
        )
        assertTrue("Expected late-night 23:50 Hlavní nádraží -> Šmahova success, got $lateNightRes", lateNightRes is RoutingResult.Success)
        val lateNightIts = (lateNightRes as RoutingResult.Success).itineraries
        assertTrue("Expected at least one itinerary crossing midnight (>=86400s)", lateNightIts.any { it.arrivalTimeSec >= 86_400 })
        println("AUDIT_ROUTING_BRNO_POST_MIDNIGHT_2350: count=${lateNightIts.size}, best=${lateNightIts.first().summaryLine()} dep=${GtfsTime.formatToGtfsTime(lateNightIts.first().departureTimeSec)} arr=${GtfsTime.formatToGtfsTime(lateNightIts.first().arrivalTimeSec)}")

        // 4b. Early-morning 00:05 trip using yesterday's >24:00 spillover OR 00:xx night buses
        val afterMidnightRes = engine.planRoute(
            RouteQuery(
                regionId = "cz_brno_jmk",
                origin = hlavni,
                destination = smahova,
                serviceDate = serviceDate,
                departureTimeSec = GtfsTime.parseToSeconds("00:05:00"),
                maxItineraries = 5,
            )
        )
        assertTrue("Expected 00:05 Hlavní nádraží -> Šmahova success, got $afterMidnightRes", afterMidnightRes is RoutingResult.Success)
        val afterMidnightIts = (afterMidnightRes as RoutingResult.Success).itineraries
        assertTrue("Expected night bus departure before 02:00", afterMidnightIts.first().departureTimeSec < 7_200)
        println("AUDIT_ROUTING_BRNO_AFTER_MIDNIGHT_0005: count=${afterMidnightIts.size}, best=${afterMidnightIts.first().summaryLine()} dep=${GtfsTime.formatToGtfsTime(afterMidnightIts.first().departureTimeSec)} arr=${GtfsTime.formatToGtfsTime(afterMidnightIts.first().arrivalTimeSec)}")

        // 5. Wheelchair-only filter on Šmahova -> Česká
        val wcRes = engine.planRoute(
            RouteQuery(
                regionId = "cz_brno_jmk",
                origin = smahova,
                destination = ceska,
                serviceDate = serviceDate,
                departureTimeSec = GtfsTime.parseToSeconds("08:00:00"),
                preferences = RoutingPreferences(wheelchairOnly = true),
                maxItineraries = 5,
            )
        )
        assertTrue("Expected wheelchair-only Šmahova -> Česká success, got $wcRes", wcRes is RoutingResult.Success)
        val wcIts = (wcRes as RoutingResult.Success).itineraries
        assertTrue("All transit legs must be wheelchair accessible", wcIts.all { it -> it.transitLegs.all { it.wheelchairAccessible } })
        println("AUDIT_ROUTING_BRNO_WHEELCHAIR: count=${wcIts.size}, best=${wcIts.first().summaryLine()} (allWc=true)")
    }

    @Test
    fun `audit Trencin live RAPTOR direct, transfer, and sentinel-coordinate safety`() = runTest {
        val dbFile = liveDb("region_sk_trencin_tsk.db")
        assumeTrue("Set -Dspoj.liveAuditDir to run live Trenčín routing audit", dbFile != null)

        val serviceDate = LocalDate.of(2027, 1, 13)
        val provider = LiveJdbcRoutingDataProvider("sk_trencin_tsk", dbFile!!)
        val engine = LocalRaptorRoutingEngine(provider)
        val graph = engine.preloadGraph("sk_trencin_tsk", serviceDate)!!

        val trencinAs = graph.stops.first { it.stopName.contains("Trenčín, AS") }
        val dubnica = graph.stops.first { it.stopName.contains("Dubnica nad Váhom") && GeoUtils.isValidCoordinate(it.lat, it.lon) }
        val povazska = graph.stops.firstOrNull { it.stopName.contains("Považská Bystrica") && GeoUtils.isValidCoordinate(it.lat, it.lon) }
            ?: graph.stops.first { it.stopName.contains("Nové Mesto nad Váhom") && GeoUtils.isValidCoordinate(it.lat, it.lon) }

        val res1 = engine.planRoute(
            RouteQuery(
                regionId = "sk_trencin_tsk",
                origin = RoutePlace.StopPlace(trencinAs.stopId, trencinAs.stopName, trencinAs.lat, trencinAs.lon),
                destination = RoutePlace.StopPlace(dubnica.stopId, dubnica.stopName, dubnica.lat, dubnica.lon),
                serviceDate = serviceDate,
                departureTimeSec = GtfsTime.parseToSeconds("07:00:00"),
                maxItineraries = 5,
            )
        )
        assertTrue("Expected Trenčín, AS -> ${dubnica.stopName} success, got $res1", res1 is RoutingResult.Success)
        val its1 = (res1 as RoutingResult.Success).itineraries
        assertFalse(its1.isEmpty())
        assertTrue("Zero sentinel coordinates in polyline", its1.all { it -> it.polylineCoordinates.all { p -> GeoUtils.isValidCoordinate(p.lat, p.lon) } })
        println("AUDIT_ROUTING_TRENCIN_1: ${trencinAs.stopName} -> ${dubnica.stopName}: count=${its1.size}, best=${its1.first().summaryLine()} (${its1.first().totalDurationSec / 60}m)")

        val res2 = engine.planRoute(
            RouteQuery(
                regionId = "sk_trencin_tsk",
                origin = RoutePlace.StopPlace(trencinAs.stopId, trencinAs.stopName, trencinAs.lat, trencinAs.lon),
                destination = RoutePlace.StopPlace(povazska.stopId, povazska.stopName, povazska.lat, povazska.lon),
                serviceDate = serviceDate,
                departureTimeSec = GtfsTime.parseToSeconds("07:00:00"),
                maxItineraries = 5,
            )
        )
        assertTrue("Expected Trenčín, AS -> ${povazska.stopName} success, got $res2", res2 is RoutingResult.Success)
        val its2 = (res2 as RoutingResult.Success).itineraries
        assertTrue("Zero sentinel coordinates in polyline", its2.all { it -> it.polylineCoordinates.all { p -> GeoUtils.isValidCoordinate(p.lat, p.lon) } })
        println("AUDIT_ROUTING_TRENCIN_2: ${trencinAs.stopName} -> ${povazska.stopName}: count=${its2.size}, best=${its2.first().summaryLine()} (${its2.first().totalDurationSec / 60}m, transfers=${its2.first().transferCount})")
    }

    private fun Itinerary.summaryLine(): String =
        transitLegs.joinToString(" -> ") { "${it.routeShortName}(${it.fromStopName}->${it.toStopName})" }
}
