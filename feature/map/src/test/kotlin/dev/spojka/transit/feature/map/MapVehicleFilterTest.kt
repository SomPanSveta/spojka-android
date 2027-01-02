package dev.spojka.transit.feature.map

import dev.spojka.transit.core.model.RouteType
import dev.spojka.transit.core.model.Stop
import dev.spojka.transit.core.model.VehiclePosition
import dev.spojka.transit.core.model.VehiclePositionSource
import org.junit.Assert.assertEquals
import org.junit.Test

class MapVehicleFilterTest {

    private val vehicles = listOf(
        VehiclePosition(
            vehicleId = "tram1",
            regionId = "cz_brno_jmk",
            routeShortName = "1",
            routeType = RouteType.TRAM,
            lat = 49.19,
            lon = 16.61,
            nextStopId = "stop_hlavni",
            source = VehiclePositionSource.LIVE_GPS,
            timestampEpochMs = 1000L,
        ),
        VehiclePosition(
            vehicleId = "bus44",
            regionId = "cz_brno_jmk",
            routeShortName = "44",
            routeType = RouteType.BUS,
            lat = 49.20,
            lon = 16.62,
            nextStopId = "stop_mendlak",
            source = VehiclePositionSource.LIVE_GPS,
            timestampEpochMs = 1000L,
        ),
        VehiclePosition(
            vehicleId = "tbus25",
            regionId = "cz_brno_jmk",
            routeShortName = "25",
            routeType = RouteType.TROLLEYBUS,
            lat = 49.21,
            lon = 16.63,
            lastStopId = "stop_fav",
            source = VehiclePositionSource.LIVE_GPS,
            timestampEpochMs = 1000L,
        ),
        VehiclePosition(
            vehicleId = "railS3",
            regionId = "cz_brno_jmk",
            routeShortName = "S3",
            routeType = RouteType.RAIL,
            lat = 49.18,
            lon = 16.61,
            source = VehiclePositionSource.SCHEDULE_ESTIMATED,
            timestampEpochMs = 1000L,
        ),
    )

    @Test
    fun `filters by transport category`() {
        assertEquals(4, MapVehicleFilter.filter(vehicles, MapFilterState(MapFilterCategory.ALL)).size)
        assertEquals(
            listOf("tram1"),
            MapVehicleFilter.filter(vehicles, MapFilterState(MapFilterCategory.TRAM)).map { it.vehicleId },
        )
        assertEquals(
            listOf("bus44"),
            MapVehicleFilter.filter(vehicles, MapFilterState(MapFilterCategory.BUS)).map { it.vehicleId },
        )
        assertEquals(
            listOf("tbus25"),
            MapVehicleFilter.filter(vehicles, MapFilterState(MapFilterCategory.TROLLEYBUS)).map { it.vehicleId },
        )
        assertEquals(
            listOf("railS3"),
            MapVehicleFilter.filter(vehicles, MapFilterState(MapFilterCategory.RAIL)).map { it.vehicleId },
        )
    }

    @Test
    fun `filters by favorites matching either favorite routes or favorite stop ids`() {
        val result = MapVehicleFilter.filter(
            vehicles = vehicles,
            filterState = MapFilterState(category = MapFilterCategory.FAVORITES),
            favoriteRouteShortNames = setOf("44"),
            favoriteStopIds = setOf("stop_fav"),
        )
        assertEquals(listOf("bus44", "tbus25"), result.map { it.vehicleId })
    }

    @Test
    fun `filters by specific routeShortName case-insensitively`() {
        val result = MapVehicleFilter.filter(
            vehicles = vehicles,
            filterState = MapFilterState(category = MapFilterCategory.ALL, routeShortName = "s3"),
        )
        assertEquals(listOf("railS3"), result.map { it.vehicleId })
    }

    @Test
    fun `filterStops removes sentinel coords and applies favorite filter`() {
        val stops = listOf(
            Stop("s1", "Hlavni", "hlavni", 49.19, 16.61),
            Stop("s2", "Ceska", "ceska", 49.195, 16.605),
            Stop("sentinel", "Invalid", "invalid", -1.0, -1.0),
        )

        val allValid = MapVehicleFilter.filterStops(stops, MapFilterState(MapFilterCategory.ALL), setOf("s2"))
        assertEquals(listOf("s1", "s2"), allValid.map { it.stopId })

        val favOnly = MapVehicleFilter.filterStops(stops, MapFilterState(MapFilterCategory.FAVORITES), setOf("s2"))
        assertEquals(listOf("s2"), favOnly.map { it.stopId })
    }

    @Test
    fun `availableCategories hides tram, trolleybus, and rail in bus-only regions`() {
        val busOnly = vehicles.filter { it.routeType == RouteType.BUS }
        val cats = MapVehicleFilter.availableCategories(busOnly)
        assertEquals(
            setOf(MapFilterCategory.ALL, MapFilterCategory.BUS, MapFilterCategory.FAVORITES),
            cats,
        )
    }
}
