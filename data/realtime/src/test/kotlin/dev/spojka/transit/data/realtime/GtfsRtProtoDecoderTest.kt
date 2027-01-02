package dev.spojka.transit.data.realtime

import dev.spojka.transit.core.model.AlertEffect
import dev.spojka.transit.core.model.AlertSeverity
import dev.spojka.transit.core.model.BoundingBox
import dev.spojka.transit.core.model.OccupancyStatus
import dev.spojka.transit.core.model.RouteType
import dev.spojka.transit.core.model.VehiclePosition
import dev.spojka.transit.core.model.VehiclePositionSource
import dev.spojka.transit.core.network.SpojHttpClientFactory
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayOutputStream

class GtfsRtProtoDecoderTest {

    @Test
    fun `decodes FeedMessage with VehiclePosition, TripUpdate delay and CANCELED, and Alert`() {
        // 1. VehiclePosition entity
        val vpEntity = protoMessage {
            writeString(1, "ent_veh_1")
            writeMessage(4) { // VehiclePosition
                writeMessage(1) { // TripDescriptor
                    writeString(1, "TRIP_101")
                    writeString(5, "L22")
                }
                writeMessage(2) { // Position
                    writeFloat(1, 50.0755f)
                    writeFloat(2, 14.4378f)
                    writeFloat(3, 135.5f)
                    writeFloat(5, 11.2f)
                }
                writeVarint(4, 1L) // STOPPED_AT
                writeVarint(5, 1_767_100_000L) // timestamp
                writeString(7, "STOP_MUZEUM")
                writeMessage(8) { // VehicleDescriptor
                    writeString(1, "VEH_9042")
                    writeString(2, "Tram 22")
                }
            }
        }

        // 2. TripUpdate entity with top-level delay and SKIPPED stop
        val tuDelayedEntity = protoMessage {
            writeString(1, "ent_tu_1")
            writeMessage(3) { // TripUpdate
                writeMessage(1) { // TripDescriptor
                    writeString(1, "TRIP_101")
                    writeString(5, "L22")
                    writeVarint(4, 0L) // SCHEDULED
                }
                writeMessage(2) { // StopTimeUpdate #1 (SKIPPED)
                    writeVarint(1, 5L)
                    writeString(4, "STOP_SKIP")
                    writeVarint(5, 1L) // SKIPPED
                }
                writeMessage(2) { // StopTimeUpdate #2
                    writeVarint(1, 6L)
                    writeMessage(3) { // departure StopTimeEvent
                        writeVarint(1, 180L)
                    }
                    writeString(4, "STOP_NEXT")
                }
                writeVarint(5, 240L) // TripUpdate.delay = +240s
            }
        }

        // 3. TripUpdate entity with CANCELED schedule_relationship and negative stop delay fallback
        val tuCanceledEntity = protoMessage {
            writeString(1, "ent_tu_2")
            writeMessage(3) {
                writeMessage(1) {
                    writeString(1, "TRIP_999")
                    writeString(5, "S9")
                    writeVarint(4, 3L) // CANCELED
                }
                writeMessage(2) {
                    writeMessage(2) { // arrival StopTimeEvent with -60s delay (early)
                        writeVarint(1, -60L)
                    }
                }
            }
        }

        // 4. Alert entity with active_period, informed_entity, and SK/EN translations
        val alertEntity = protoMessage {
            writeString(1, "ent_alert_1")
            writeMessage(5) { // Alert
                writeMessage(1) { // TimeRange
                    writeVarint(1, 1_767_000_000L)
                    writeVarint(2, 1_767_200_000L)
                }
                writeMessage(5) { // EntitySelector
                    writeString(2, "L22")
                    writeString(5, "STOP_MUZEUM")
                }
                writeVarint(7, 4L) // DETOUR
                writeMessage(10) { // header_text
                    writeMessage(1) {
                        writeString(1, "Tram detour on line 22")
                        writeString(2, "en")
                    }
                    writeMessage(1) {
                        writeString(1, "Odklon linky 22")
                        writeString(2, "cs")
                    }
                }
                writeMessage(11) { // description_text
                    writeMessage(1) {
                        writeString(1, "Linka 22 jede odklonem přes Karlovo náměstí.")
                        writeString(2, "cs")
                    }
                }
                writeVarint(14, 4L) // SEVERE
            }
        }

        val feedBytes = protoMessage {
            writeMessage(1) { // FeedHeader
                writeString(1, "2.0")
                writeVarint(3, 1_767_100_050L)
            }
            writeRawField(2, vpEntity)
            writeRawField(2, tuDelayedEntity)
            writeRawField(2, tuCanceledEntity)
            writeRawField(2, alertEntity)
        }

        val decoded = GtfsRtProtoDecoder.decodeFeed(feedBytes)
        assertEquals("2.0", decoded.gtfsRealtimeVersion)
        assertEquals(1_767_100_050L, decoded.timestampEpochSec)

        // VehiclePosition assertions
        assertEquals(1, decoded.vehiclePositions.size)
        val vp = decoded.vehiclePositions.first()
        assertEquals("TRIP_101", vp.tripId)
        assertEquals("L22", vp.routeId)
        assertEquals("VEH_9042", vp.vehicleId)
        assertEquals(50.0755, vp.lat, 1e-4)
        assertEquals(14.4378, vp.lon, 1e-4)
        assertEquals(135.5f, vp.bearing!!, 1e-3f)
        assertEquals(11.2f, vp.speedMps!!, 1e-3f)
        assertTrue(vp.isAtStop)
        assertEquals(1_767_100_000L, vp.timestampEpochSec)

        // TripUpdate assertions
        assertEquals(2, decoded.tripUpdates.size)
        val tu1 = decoded.tripUpdates[0]
        assertEquals("TRIP_101", tu1.tripId)
        assertEquals("L22", tu1.routeId)
        assertEquals(GtfsRtScheduleRelationship.SCHEDULED, tu1.scheduleRelationship)
        assertEquals(240, tu1.delaySeconds)
        assertEquals(GtfsRtScheduleRelationship.SKIPPED, tu1.stopTimeUpdates[0].scheduleRelationship)
        assertEquals(180, tu1.stopTimeUpdates[1].departureDelaySeconds)

        val tu2 = decoded.tripUpdates[1]
        assertEquals("TRIP_999", tu2.tripId)
        assertEquals(GtfsRtScheduleRelationship.CANCELED, tu2.scheduleRelationship)
        assertEquals(-60, tu2.delaySeconds)

        // Alert assertions
        assertEquals(1, decoded.alerts.size)
        val alert = decoded.alerts.first()
        assertEquals("Odklon linky 22", alert.headerText)
        assertEquals("Linka 22 jede odklonem přes Karlovo náměstí.", alert.descriptionText)
        assertEquals(listOf("L22"), alert.routeIds)
        assertEquals(listOf("STOP_MUZEUM"), alert.stopIds)
        assertEquals(AlertEffect.DETOUR, alert.effect)
        assertEquals(AlertSeverity.SEVERE, alert.severity)
        assertEquals(1_767_000_000L, alert.activePeriods.first().startEpochSec)
        assertEquals(1_767_200_000L, alert.activePeriods.first().endEpochSec)
    }

    @Test
    fun `GtfsRtRealtimeProvider merges TripUpdate delays, serves alerts, and falls back to schedule interpolation on failure`() = runTest {
        val vpFeed = protoMessage {
            writeRawField(
                2,
                protoMessage {
                    writeString(1, "v1")
                    writeMessage(4) {
                        writeMessage(1) {
                            writeString(1, "T_PID_1")
                            writeString(5, "R_22")
                        }
                        writeMessage(2) {
                            writeFloat(1, 50.0801f)
                            writeFloat(2, 14.4302f)
                            writeFloat(3, 90f)
                        }
                        writeVarint(5, 1_767_100_100L)
                        writeMessage(8) { writeString(1, "V_8801") }
                    }
                },
            )
        }
        val tuFeed = protoMessage {
            writeRawField(
                2,
                protoMessage {
                    writeString(1, "tu1")
                    writeMessage(3) {
                        writeMessage(1) {
                            writeString(1, "T_PID_1")
                            writeString(5, "R_22")
                        }
                        writeVarint(5, 120L)
                    }
                },
            )
        }
        val alertFeed = protoMessage {
            writeRawField(
                2,
                protoMessage {
                    writeString(1, "a1")
                    writeMessage(5) {
                        writeMessage(5) { writeString(2, "R_22") }
                        writeVarint(7, 3L) // SIGNIFICANT_DELAYS
                        writeMessage(10) {
                            writeMessage(1) {
                                writeString(1, "Zpoždění linky 22")
                                writeString(2, "cs")
                            }
                        }
                    }
                },
            )
        }

        val okEngine = MockEngine { request ->
            val payload = when {
                request.url.encodedPath.endsWith("vp.pb") -> vpFeed
                request.url.encodedPath.endsWith("tu.pb") -> tuFeed
                request.url.encodedPath.endsWith("alerts.pb") -> alertFeed
                else -> ByteArray(0)
            }
            respond(
                content = payload,
                status = HttpStatusCode.OK,
                headers = headersOf(HttpHeaders.ContentType, "application/x-protobuf"),
            )
        }

        val fallback = object : RealtimeVehicleProvider {
            override val regionId: String = "cz_praha_pid"
            override val source: VehiclePositionSource = VehiclePositionSource.SCHEDULE_ESTIMATED
            override suspend fun fetchVehicles(
                bbox: BoundingBox?,
                routeShortNames: Set<String>?,
            ): Result<List<VehiclePosition>> = Result.success(
                listOf(
                    VehiclePosition(
                        vehicleId = "est_T_FALLBACK",
                        regionId = "cz_praha_pid",
                        routeShortName = "22",
                        routeType = RouteType.TRAM,
                        lat = 50.08,
                        lon = 14.43,
                        source = VehiclePositionSource.SCHEDULE_ESTIMATED,
                        timestampEpochMs = 1_000L,
                    )
                )
            )
        }

        val provider = GtfsRtRealtimeProvider(
            httpClient = SpojHttpClientFactory.create(okEngine),
            regionId = "cz_praha_pid",
            vehiclePositionsUrl = "https://example.com/vp.pb",
            tripUpdatesUrl = "https://example.com/tu.pb",
            alertsUrl = "https://example.com/alerts.pb",
            fallbackEstimatedProvider = fallback,
            routeShortNameResolver = { id -> if (id == "R_22") "22" else id },
            routeTypeResolver = { RouteType.TRAM },
        )

        val vehicles = provider.fetchVehicles().getOrThrow()
        assertEquals(1, vehicles.size)
        assertEquals("V_8801", vehicles.first().vehicleId)
        assertEquals("22", vehicles.first().routeShortName)
        assertEquals(120, vehicles.first().delaySeconds)
        assertEquals(VehiclePositionSource.LIVE_GPS, vehicles.first().source)

        val alerts = provider.fetchAlerts().getOrThrow()
        assertEquals(1, alerts.size)
        assertEquals("Zpoždění linky 22", alerts.first().title)
        assertEquals(listOf("22"), alerts.first().affectedRouteShortNames)
        assertEquals(AlertEffect.SIGNIFICANT_DELAYS, alerts.first().effect)

        // When live endpoint fails (HTTP 503), provider automatically falls back to schedule-estimated
        val failingEngine = MockEngine {
            respond(
                content = ByteArray(0),
                status = HttpStatusCode.ServiceUnavailable,
            )
        }
        val failingProvider = GtfsRtRealtimeProvider(
            httpClient = SpojHttpClientFactory.create(failingEngine),
            regionId = "cz_praha_pid",
            vehiclePositionsUrl = "https://example.com/vp.pb",
            fallbackEstimatedProvider = fallback,
        )
        val fallbackVehicles = failingProvider.fetchVehicles().getOrThrow()
        assertEquals(1, fallbackVehicles.size)
        assertEquals(VehiclePositionSource.SCHEDULE_ESTIMATED, fallbackVehicles.first().source)
    }

    // --- Minimal Protobuf wire encoder helper for authentic binary test payloads ---

    private class ProtoBuilder {
        private val out = ByteArrayOutputStream()

        fun writeVarint(fieldNumber: Int, value: Long) {
            writeRawVarint(((fieldNumber shl 3) or 0).toLong())
            writeRawVarint(value)
        }

        fun writeFloat(fieldNumber: Int, value: Float) {
            writeRawVarint(((fieldNumber shl 3) or 5).toLong())
            val bits = value.toRawBits()
            out.write(bits and 0xFF)
            out.write((bits ushr 8) and 0xFF)
            out.write((bits ushr 16) and 0xFF)
            out.write((bits ushr 24) and 0xFF)
        }

        fun writeString(fieldNumber: Int, value: String) {
            writeRawField(fieldNumber, value.encodeToByteArray())
        }

        fun writeMessage(fieldNumber: Int, block: ProtoBuilder.() -> Unit) {
            writeRawField(fieldNumber, ProtoBuilder().apply(block).toByteArray())
        }

        fun writeRawField(fieldNumber: Int, payload: ByteArray) {
            writeRawVarint(((fieldNumber shl 3) or 2).toLong())
            writeRawVarint(payload.size.toLong())
            out.write(payload)
        }

        private fun writeRawVarint(value: Long) {
            var v = value
            while (true) {
                if ((v and 0x7FL.inv()) == 0L) {
                    out.write(v.toInt())
                    return
                }
                out.write(((v.toInt() and 0x7F) or 0x80))
                v = v ushr 7
            }
        }

        fun toByteArray(): ByteArray = out.toByteArray()
    }

    @Test
    fun `GtfsRtRealtimeProvider normalizes KORDIS stop IDs and computes live GPS delay`() {
        assertEquals("U1664Z1", GtfsRtRealtimeProvider.normalizeStopId("U01664Z01"))
        assertEquals("U1266Z2", GtfsRtRealtimeProvider.normalizeStopId("U01266Z02"))
        assertEquals("STOP_A", GtfsRtRealtimeProvider.normalizeStopId("STOP_A"))

        val tz = java.time.ZoneId.of("Europe/Prague")
        // 2026-12-30 15:02:30 CET = 15*3600 + 2*60 + 30 = 54150s
        val tsMidwayLate = java.time.ZonedDateTime.of(2026, 12, 30, 15, 2, 30, 0, tz).toEpochSecond()
        val stops = listOf(
            GtfsRtTripStop(1, "U1256Z2", arrivalSec = 54_000, departureSec = 54_000, lat = 49.176, lon = 16.620),
            GtfsRtTripStop(2, "U1266Z2", arrivalSec = 54_060, departureSec = 54_060, lat = 49.180, lon = 16.620),
        )
        // Vehicle is halfway between stop 1 (15:00:00) and stop 2 (15:01:00) -> expected 15:00:30 -> actual 15:02:30 => +120s (+2 min)
        val vpMidway = GtfsRtVehiclePosition(
            entityId = "v1",
            tripId = "34157",
            routeId = null,
            lat = 49.178,
            lon = 16.620,
            stopId = "U01266Z02",
            isAtStop = false,
            timestampEpochSec = tsMidwayLate,
        )
        assertEquals(120, GtfsRtRealtimeProvider.estimateDelayFromGps(vpMidway, stops, tz))

        // Vehicle waiting at starting terminus before departure -> 0s (on time)
        val tsTerminusEarly = java.time.ZonedDateTime.of(2026, 12, 30, 14, 55, 0, 0, tz).toEpochSecond()
        val vpTerminus = vpMidway.copy(stopId = "U01256Z02", lat = 49.176, timestampEpochSec = tsTerminusEarly)
        assertEquals(0, GtfsRtRealtimeProvider.estimateDelayFromGps(vpTerminus, stops, tz))
    }

    @Test
    fun `decodes GTFS-RT VehiclePosition occupancy_status field 9 and propagates through GtfsRtRealtimeProvider`() = runTest {
        val expectedByCode = listOf(
            0L to OccupancyStatus.EMPTY,
            1L to OccupancyStatus.MANY_SEATS_AVAILABLE,
            2L to OccupancyStatus.FEW_SEATS_AVAILABLE,
            3L to OccupancyStatus.STANDING_ROOM_ONLY,
            4L to OccupancyStatus.CRUSHED_STANDING_ROOM_ONLY,
            5L to OccupancyStatus.FULL,
            6L to OccupancyStatus.NOT_ACCEPTING_PASSENGERS,
            7L to OccupancyStatus.UNKNOWN,
        )

        val feedBytes = protoMessage {
            writeMessage(1) {
                writeString(1, "2.0")
                writeVarint(3, 1_767_100_200L)
            }
            for ((code, _) in expectedByCode) {
                writeRawField(
                    2,
                    protoMessage {
                        writeString(1, "veh_occ_$code")
                        writeMessage(4) {
                            writeMessage(1) {
                                writeString(1, "TRIP_$code")
                                writeString(5, "R_1")
                            }
                            writeMessage(2) {
                                writeFloat(1, 50.08f + code * 0.001f)
                                writeFloat(2, 14.43f)
                            }
                            writeMessage(8) { writeString(1, "V_$code") }
                            writeVarint(9, code) // VehiclePosition.occupancy_status
                        }
                    },
                )
            }
            // Entity without field 9 defaults to UNKNOWN
            writeRawField(
                2,
                protoMessage {
                    writeString(1, "veh_occ_omitted")
                    writeMessage(4) {
                        writeMessage(1) {
                            writeString(1, "TRIP_NONE")
                            writeString(5, "R_1")
                        }
                        writeMessage(2) {
                            writeFloat(1, 50.09f)
                            writeFloat(2, 14.44f)
                        }
                        writeMessage(8) { writeString(1, "V_NONE") }
                    }
                },
            )
        }

        val decoded = GtfsRtProtoDecoder.decodeFeed(feedBytes)
        assertEquals(expectedByCode.size + 1, decoded.vehiclePositions.size)
        expectedByCode.forEachIndexed { idx, (_, expectedStatus) ->
            assertEquals(expectedStatus, decoded.vehiclePositions[idx].occupancyStatus)
        }
        assertEquals(OccupancyStatus.UNKNOWN, decoded.vehiclePositions.last().occupancyStatus)

        val engine = MockEngine {
            respond(
                content = feedBytes,
                status = HttpStatusCode.OK,
                headers = headersOf(HttpHeaders.ContentType, "application/x-protobuf"),
            )
        }
        val provider = GtfsRtRealtimeProvider(
            httpClient = SpojHttpClientFactory.create(engine),
            regionId = "cz_praha_pid",
            vehiclePositionsUrl = "https://example.com/vp_occ.pb",
        )
        val vehicles = provider.fetchVehicles().getOrThrow()
        assertEquals(expectedByCode.size + 1, vehicles.size)
        assertEquals(OccupancyStatus.EMPTY, vehicles[0].occupancyStatus)
        assertEquals(OccupancyStatus.FEW_SEATS_AVAILABLE, vehicles[2].occupancyStatus)
        assertEquals(OccupancyStatus.FULL, vehicles[5].occupancyStatus)
        assertEquals(OccupancyStatus.NOT_ACCEPTING_PASSENGERS, vehicles[6].occupancyStatus)
        assertEquals(OccupancyStatus.UNKNOWN, vehicles.last().occupancyStatus)
    }

    @Test
    fun `GtfsRtRealtimeProvider sends wildcard Accept header and filters stale or depot vehicles`() = runTest {
        val headerTs = 1_798_662_800L
        val feedBytes = protoMessage {
            writeMessage(1) {
                writeString(1, "2.0")
                writeVarint(3, headerTs)
            }
            // 1. Fresh active vehicle (4s old, valid tripId)
            writeRawField(
                2,
                protoMessage {
                    writeString(1, "e_active")
                    writeMessage(4) {
                        writeMessage(1) { writeString(1, "31637") }
                        writeMessage(2) {
                            writeFloat(1, 49.195f)
                            writeFloat(2, 16.607f)
                        }
                        writeVarint(5, headerTs - 4L)
                        writeMessage(8) {
                            writeString(1, "10880")
                            writeString(2, "1088")
                        }
                    }
                },
            )
            // 2. Stale depot vehicle (40 minutes old)
            writeRawField(
                2,
                protoMessage {
                    writeString(1, "e_stale")
                    writeMessage(4) {
                        writeMessage(1) { writeString(1, "34096") }
                        writeMessage(2) {
                            writeFloat(1, 49.192f)
                            writeFloat(2, 16.573f)
                        }
                        writeVarint(5, headerTs - 2_400L)
                        writeMessage(8) {
                            writeString(1, "11170")
                            writeString(2, "1117")
                        }
                    }
                },
            )
            // 3. Out-of-service depot vehicle (fresh timestamp, but no tripId and no routeId)
            writeRawField(
                2,
                protoMessage {
                    writeString(1, "e_depot")
                    writeMessage(4) {
                        writeMessage(2) {
                            writeFloat(1, 49.192f)
                            writeFloat(2, 16.573f)
                        }
                        writeVarint(5, headerTs - 2L)
                        writeMessage(8) {
                            writeString(1, "11010")
                            writeString(2, "1101")
                        }
                    }
                },
            )
        }

        var capturedAccept = ""
        var capturedCacheControl = ""
        val engine = MockEngine { request ->
            capturedAccept = request.headers.getAll(HttpHeaders.Accept).orEmpty().joinToString(", ")
            capturedCacheControl = request.headers[HttpHeaders.CacheControl].orEmpty()
            // Mimic Microsoft IIS strict content negotiation: reject bare Accept: application/json
            if (!capturedAccept.contains("*/*") && !capturedAccept.contains("application/octet-stream")) {
                respond(content = ByteArray(0), status = HttpStatusCode.NotAcceptable)
            } else {
                respond(
                    content = feedBytes,
                    status = HttpStatusCode.OK,
                    headers = headersOf(HttpHeaders.ContentType, "application/octet-stream"),
                )
            }
        }

        val provider = GtfsRtRealtimeProvider(
            httpClient = SpojHttpClientFactory.create(engine),
            regionId = "cz_brno_jmk",
            vehiclePositionsUrl = "https://kordis-jmk.cz/gtfs/gtfsReal.dat",
            tripMetadataResolver = { ids ->
                ids.filter { it == "31637" || it == "34096" }.associateWith { tid ->
                    GtfsRtTripMeta(
                        tripId = tid,
                        routeId = "L1",
                        routeShortName = "1",
                        routeType = RouteType.TRAM,
                        headsign = "Řečkovice",
                    )
                }
            },
        )

        val vehicles = provider.fetchVehicles().getOrThrow()
        assertTrue("Expected Accept header to include */*, got: $capturedAccept", capturedAccept.contains("*/*"))
        assertEquals("no-cache", capturedCacheControl)
        assertEquals(1, vehicles.size)
        assertEquals("10880", vehicles.first().vehicleId)
        assertEquals("1", vehicles.first().routeShortName)
        assertEquals(VehiclePositionSource.LIVE_GPS, vehicles.first().source)
    }

    @Test
    fun `GtfsRtRealtimeProvider propagates ScheduleRelationship CANCELED onto VehiclePosition and TripDelayUpdate`() = runTest {
        val vpFeed = protoMessage {
            writeMessage(1) {
                writeString(1, "2.0")
                writeVarint(3, 1_767_100_500L)
            }
            writeRawField(
                2,
                protoMessage {
                    writeString(1, "vp_canceled_by_tu")
                    writeMessage(4) {
                        writeMessage(1) {
                            writeString(1, "TRIP_CANCEL_WITH_GPS")
                            writeString(5, "R_S2")
                        }
                        writeMessage(2) {
                            writeFloat(1, 49.190f)
                            writeFloat(2, 16.612f)
                        }
                        writeVarint(5, 1_767_100_495L)
                        writeMessage(8) { writeString(1, "V_S2") }
                    }
                },
            )
            writeRawField(
                2,
                protoMessage {
                    writeString(1, "vp_normal")
                    writeMessage(4) {
                        writeMessage(1) {
                            writeString(1, "TRIP_RUNNING")
                            writeString(5, "R_S2")
                        }
                        writeMessage(2) {
                            writeFloat(1, 49.195f)
                            writeFloat(2, 16.615f)
                        }
                        writeVarint(5, 1_767_100_495L)
                        writeMessage(8) { writeString(1, "V_RUN") }
                    }
                },
            )
        }
        val tuFeed = protoMessage {
            writeMessage(1) {
                writeString(1, "2.0")
                writeVarint(3, 1_767_100_500L)
            }
            // Canceled trip that also has a VehiclePosition
            writeRawField(
                2,
                protoMessage {
                    writeString(1, "tu_cancel_1")
                    writeMessage(3) {
                        writeMessage(1) {
                            writeString(1, "TRIP_CANCEL_WITH_GPS")
                            writeString(5, "R_S2")
                            writeVarint(4, 3L) // ScheduleRelationship.CANCELED
                        }
                    }
                },
            )
            // Canceled trip WITHOUT any VehiclePosition (typical for canceled trains)
            writeRawField(
                2,
                protoMessage {
                    writeString(1, "tu_cancel_2")
                    writeMessage(3) {
                        writeMessage(1) {
                            writeString(1, "TRIP_CANCEL_NO_GPS")
                            writeString(5, "R_R8")
                            writeVarint(4, 3L) // ScheduleRelationship.CANCELED
                        }
                    }
                },
            )
            // Delayed running trip
            writeRawField(
                2,
                protoMessage {
                    writeString(1, "tu_delay_1")
                    writeMessage(3) {
                        writeMessage(1) {
                            writeString(1, "TRIP_RUNNING")
                            writeString(5, "R_S2")
                            writeVarint(4, 0L) // SCHEDULED
                        }
                        writeVarint(5, 180L)
                    }
                },
            )
        }

        val engine = MockEngine { request ->
            val payload = if (request.url.encodedPath.endsWith("tu.pb")) tuFeed else vpFeed
            respond(
                content = payload,
                status = HttpStatusCode.OK,
                headers = headersOf(HttpHeaders.ContentType, "application/x-protobuf"),
            )
        }

        val provider = GtfsRtRealtimeProvider(
            httpClient = SpojHttpClientFactory.create(engine),
            regionId = "cz_brno_jmk",
            vehiclePositionsUrl = "https://example.com/vp.pb",
            tripUpdatesUrl = "https://example.com/tu.pb",
            routeShortNameResolver = { id -> id?.removePrefix("R_") },
        )

        val vehicles = provider.fetchVehicles().getOrThrow()
        assertEquals(2, vehicles.size)
        val canceledVp = vehicles.first { it.tripId == "TRIP_CANCEL_WITH_GPS" }
        val runningVp = vehicles.first { it.tripId == "TRIP_RUNNING" }
        assertTrue(canceledVp.isCanceled)
        assertTrue(!runningVp.isCanceled)
        assertEquals(180, runningVp.delaySeconds)

        val tripDelayUpdates = provider.fetchTripDelayUpdates().getOrThrow()
        val byTrip = tripDelayUpdates.associateBy { it.tripId }
        assertEquals(3, byTrip.size)
        assertTrue(byTrip.getValue("TRIP_CANCEL_WITH_GPS").isCanceled)
        assertTrue(byTrip.getValue("TRIP_CANCEL_NO_GPS").isCanceled)
        assertEquals("R8", byTrip.getValue("TRIP_CANCEL_NO_GPS").routeShortName)
        assertTrue(!byTrip.getValue("TRIP_RUNNING").isCanceled)
        assertEquals(180, byTrip.getValue("TRIP_RUNNING").delaySeconds)
    }

    private fun protoMessage(block: ProtoBuilder.() -> Unit): ByteArray =
        ProtoBuilder().apply(block).toByteArray()
}
