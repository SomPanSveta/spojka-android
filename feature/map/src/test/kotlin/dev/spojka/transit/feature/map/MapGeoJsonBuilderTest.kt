package dev.spojka.transit.feature.map

import dev.spojka.transit.core.model.BikeshareStation
import dev.spojka.transit.core.model.RouteType
import dev.spojka.transit.core.model.Stop
import dev.spojka.transit.core.model.VehiclePosition
import dev.spojka.transit.core.model.VehiclePositionSource
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.maplibre.geojson.LineString
import org.maplibre.geojson.Point

class MapGeoJsonBuilderTest {

    @Test
    fun `buildStopsFeatureCollection skips sentinel and invalid coordinates`() {
        val stops = listOf(
            Stop("valid_1", "Hlavní nádraží", "hlavni nadrazi", 49.1905, 16.6130, platformCode = "2"),
            Stop("trencin_sentinel", "Trenčín placeholder", "trencin placeholder", -1.0, -1.0),
            Stop("zero_sentinel", "Zero Island", "zero island", 0.0, 0.0),
            Stop("nan_stop", "Broken", "broken", Double.NaN, 16.6),
            Stop("valid_2", "Česká", "ceska", 49.1965, 16.6058),
        )

        val fc = MapGeoJsonBuilder.buildStopsFeatureCollection(stops, favoriteStopIds = setOf("valid_1"))
        val features = fc.features().orEmpty()
        assertEquals(2, features.size)

        val f1 = features[0]
        assertEquals("valid_1", f1.getStringProperty(MapGeoJsonBuilder.PROP_STOP_ID))
        assertEquals("Hlavní nádraží [2]", f1.getStringProperty(MapGeoJsonBuilder.PROP_DISPLAY_LABEL))
        assertTrue(f1.getBooleanProperty(MapGeoJsonBuilder.PROP_IS_FAVORITE))
        val pt1 = f1.geometry() as Point
        assertEquals(16.6130, pt1.longitude(), 1e-6)
        assertEquals(49.1905, pt1.latitude(), 1e-6)

        val f2 = features[1]
        assertEquals("valid_2", f2.getStringProperty(MapGeoJsonBuilder.PROP_STOP_ID))
        assertEquals("Česká", f2.getStringProperty(MapGeoJsonBuilder.PROP_DISPLAY_LABEL))
        assertFalse(f2.getBooleanProperty(MapGeoJsonBuilder.PROP_IS_FAVORITE))
    }

    @Test
    fun `buildVehiclesFeatureCollection distinguishes LIVE_GPS vs SCHEDULE_ESTIMATED and skips sentinels`() {
        val live = VehiclePosition(
            vehicleId = "v_live",
            regionId = "cz_brno_jmk",
            routeShortName = "1",
            routeType = RouteType.TRAM,
            lat = 49.19,
            lon = 16.61,
            bearing = 123f,
            delaySeconds = 180,
            source = VehiclePositionSource.LIVE_GPS,
            timestampEpochMs = 1_000L,
        )
        val estimated = VehiclePosition(
            vehicleId = "v_est",
            regionId = "sk_trencin_tsk",
            routeShortName = "1",
            routeType = RouteType.TRAM,
            lat = 48.89,
            lon = 18.04,
            bearing = null,
            delaySeconds = null,
            source = VehiclePositionSource.SCHEDULE_ESTIMATED,
            timestampEpochMs = 1_000L,
        )
        val sentinel = live.copy(vehicleId = "v_bad", lat = -1.0, lon = -1.0)

        val fc = MapGeoJsonBuilder.buildVehiclesFeatureCollection(
            vehicles = listOf(
                AnimatedVehiclePosition(live, live.lat, live.lon, live.bearing),
                AnimatedVehiclePosition(estimated, estimated.lat, estimated.lon, estimated.bearing),
                AnimatedVehiclePosition(sentinel, sentinel.lat, sentinel.lon, sentinel.bearing),
            ),
            selectedVehicleId = "v_live",
        )
        val features = fc.features().orEmpty()
        assertEquals(2, features.size)

        val liveFeature = features[0]
        val estFeature = features[1]
        assertTrue(liveFeature.getBooleanProperty(MapGeoJsonBuilder.PROP_IS_SELECTED))
        assertTrue(liveFeature.getBooleanProperty(MapGeoJsonBuilder.PROP_HAS_BEARING))
        assertEquals(MapGeoJsonBuilder.ARROW_ICON_LIVE, liveFeature.getStringProperty(MapGeoJsonBuilder.PROP_ARROW_ICON_ID))
        assertEquals(2.0, liveFeature.getNumberProperty(MapGeoJsonBuilder.PROP_SORT_KEY).toDouble(), 1e-6)

        assertFalse(estFeature.getBooleanProperty(MapGeoJsonBuilder.PROP_IS_SELECTED))
        assertFalse(estFeature.getBooleanProperty(MapGeoJsonBuilder.PROP_HAS_BEARING))
        assertEquals(MapGeoJsonBuilder.ARROW_ICON_ESTIMATED, estFeature.getStringProperty(MapGeoJsonBuilder.PROP_ARROW_ICON_ID))
        assertEquals(0.0, estFeature.getNumberProperty(MapGeoJsonBuilder.PROP_SORT_KEY).toDouble(), 1e-6)

        // Distinct cached marker icon IDs for LIVE_GPS vs SCHEDULE_ESTIMATED
        assertNotEquals(
            liveFeature.getStringProperty(MapGeoJsonBuilder.PROP_ICON_ID),
            estFeature.getStringProperty(MapGeoJsonBuilder.PROP_ICON_ID),
        )
    }

    @Test
    fun `buildPolylineFeatureCollection builds LineString and ignores sentinel coords`() {
        val fc = MapGeoJsonBuilder.buildPolylineFeatureCollection(
            listOf(
                GeoPoint(49.19, 16.61),
                GeoPoint(-1.0, -1.0),
                GeoPoint(49.20, 16.62),
            )
        )
        val features = fc.features().orEmpty()
        assertEquals(1, features.size)
        val line = features.single().geometry() as LineString
        assertEquals(2, line.coordinates().size)

        val emptyFc = MapGeoJsonBuilder.buildPolylineFeatureCollection(listOf(GeoPoint(49.19, 16.61)))
        assertTrue(emptyFc.features().orEmpty().isEmpty())
    }

    @Test
    fun `DelayBucket classifies live delays and scheduled estimates accurately`() {
        assertEquals(DelayBucket.ON_TIME, DelayBucket.from(20, VehiclePositionSource.LIVE_GPS))
        assertEquals(DelayBucket.DELAYED, DelayBucket.from(180, VehiclePositionSource.LIVE_GPS))
        assertEquals(DelayBucket.EARLY, DelayBucket.from(-120, VehiclePositionSource.LIVE_GPS))
        assertEquals(DelayBucket.SCHEDULED, DelayBucket.from(null, VehiclePositionSource.LIVE_GPS))
        assertEquals(DelayBucket.SCHEDULED, DelayBucket.from(180, VehiclePositionSource.SCHEDULE_ESTIMATED))

        val base = VehiclePosition(
            vehicleId = "v1",
            regionId = "cz_brno_jmk",
            routeShortName = "31",
            routeType = RouteType.TROLLEYBUS,
            lat = 49.18,
            lon = 16.65,
            source = VehiclePositionSource.LIVE_GPS,
            timestampEpochMs = 1_000L,
        )
        assertEquals(null, DelayBadgeKey.from(base.copy(delaySeconds = 20)))
        assertEquals("+2", DelayBadgeKey.from(base.copy(delaySeconds = 125))?.label)
        assertEquals("spoj_delay_p2", DelayBadgeKey.iconIdFor(base.copy(delaySeconds = 125)))
        assertEquals("-1", DelayBadgeKey.from(base.copy(delaySeconds = -70))?.label)
        assertEquals("spoj_delay_m1", DelayBadgeKey.iconIdFor(base.copy(delaySeconds = -70)))
        assertEquals(null, DelayBadgeKey.from(base.copy(delaySeconds = 180, source = VehiclePositionSource.SCHEDULE_ESTIMATED)))
    }

    @Test
    fun `buildBikeshareFeatureCollection encodes station properties and skips sentinel coords`() {
        val stations = listOf(
            BikeshareStation(
                stationId = "nb_101",
                providerName = "nextbike Brno",
                name = "Hlavní nádraží",
                lat = 49.1905,
                lon = 16.6130,
                bikesAvailable = 7,
                docksAvailable = 5,
                isFreeFloating = false,
            ),
            BikeshareStation(
                stationId = "wb_free_1",
                providerName = "WhiteBikes",
                name = "Šafárikovo námestie",
                lat = 48.1415,
                lon = 17.1155,
                bikesAvailable = 1,
                docksAvailable = null,
                isFreeFloating = true,
            ),
            BikeshareStation(
                stationId = "bad_sentinel",
                providerName = "Broken",
                name = "Invalid",
                lat = -1.0,
                lon = -1.0,
                bikesAvailable = 3,
            ),
            BikeshareStation(
                stationId = "bad_zero",
                providerName = "Broken",
                name = "Zero Island",
                lat = 0.0,
                lon = 0.0,
                bikesAvailable = 2,
            ),
        )

        val fc = MapGeoJsonBuilder.buildBikeshareFeatureCollection(stations)
        val features = fc.features().orEmpty()
        assertEquals(2, features.size)

        val docked = features[0]
        assertEquals("nb_101", docked.getStringProperty(MapGeoJsonBuilder.PROP_BIKESHARE_STATION_ID))
        assertEquals("Hlavní nádraží", docked.getStringProperty(MapGeoJsonBuilder.PROP_BIKESHARE_NAME))
        assertEquals("nextbike Brno", docked.getStringProperty(MapGeoJsonBuilder.PROP_BIKESHARE_PROVIDER))
        assertEquals(7, docked.getNumberProperty(MapGeoJsonBuilder.PROP_BIKESHARE_BIKES_AVAILABLE).toInt())
        assertEquals("7", docked.getStringProperty(MapGeoJsonBuilder.PROP_BIKESHARE_LABEL))
        assertEquals(5, docked.getNumberProperty(MapGeoJsonBuilder.PROP_BIKESHARE_DOCKS_AVAILABLE).toInt())
        assertFalse(docked.getBooleanProperty(MapGeoJsonBuilder.PROP_BIKESHARE_IS_FREE_FLOATING))
        val pt1 = docked.geometry() as Point
        assertEquals(16.6130, pt1.longitude(), 1e-6)
        assertEquals(49.1905, pt1.latitude(), 1e-6)

        val free = features[1]
        assertEquals("wb_free_1", free.getStringProperty(MapGeoJsonBuilder.PROP_BIKESHARE_STATION_ID))
        assertEquals("1", free.getStringProperty(MapGeoJsonBuilder.PROP_BIKESHARE_LABEL))
        assertFalse(free.hasProperty(MapGeoJsonBuilder.PROP_BIKESHARE_DOCKS_AVAILABLE))
        assertTrue(free.getBooleanProperty(MapGeoJsonBuilder.PROP_BIKESHARE_IS_FREE_FLOATING))
    }

    @Test
    fun `filterVehiclesForCamera keeps nearby padded window and selected vehicle while pruning far-away markers`() {
        val centerBounds = dev.spojka.transit.core.model.BoundingBox(49.18, 16.60, 49.20, 16.63)
        val localVehicles = (1..20).map { i ->
            val v = VehiclePosition("local_$i", "cz_brno_jmk", "1", routeType = RouteType.TRAM, lat = 49.19 + i * 0.0005, lon = 16.61, source = VehiclePositionSource.LIVE_GPS, timestampEpochMs = 1L)
            AnimatedVehiclePosition(v, v.lat, v.lon, 0f)
        }
        val farVehicles = (1..30).map { i ->
            val v = VehiclePosition("far_$i", "cz_brno_jmk", "501", routeType = RouteType.BUS, lat = 48.75 + i * 0.001, lon = 16.88, source = VehiclePositionSource.LIVE_GPS, timestampEpochMs = 1L)
            AnimatedVehiclePosition(v, v.lat, v.lon, 0f)
        }
        val all = localVehicles + farVehicles

        val filtered = filterVehiclesForCamera(all, centerBounds, selectedVehicleId = "far_1")
        val ids = filtered.map { it.vehicle.vehicleId }.toSet()
        assertTrue("All local vehicles inside padded window must remain visible", localVehicles.all { it.vehicle.vehicleId in ids })
        assertTrue("Selected vehicle must always remain visible even outside bounds", "far_1" in ids)
        assertFalse("Unselected far-away regional vehicles should be pruned from tile source", "far_30" in ids)
    }
}
