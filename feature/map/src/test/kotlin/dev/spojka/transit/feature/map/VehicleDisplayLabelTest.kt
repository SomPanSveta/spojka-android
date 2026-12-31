package dev.spojka.transit.feature.map

import dev.spojka.transit.core.model.RouteType
import dev.spojka.transit.core.model.VehiclePosition
import dev.spojka.transit.core.model.VehiclePositionSource
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class VehicleDisplayLabelTest {

    private fun sampleVehicle(
        vehicleId: String = "36620",
        vehicleLabel: String? = null,
        tripId: String? = "T_100",
        source: VehiclePositionSource = VehiclePositionSource.LIVE_GPS,
    ) = VehiclePosition(
        vehicleId = vehicleId,
        regionId = "sk_trencin_tsk",
        routeShortName = "24",
        routeId = "R_24",
        routeType = RouteType.BUS,
        tripId = tripId,
        headsign = "Sihoť IV",
        lat = 48.8945,
        lon = 18.0444,
        source = source,
        timestampEpochMs = 1_700_000_000_000L,
        vehicleLabel = vehicleLabel,
    )

    @Test
    fun `schedule estimated vehicle returns null even with numeric id`() {
        val estimated = sampleVehicle(
            vehicleId = "est_f0_MHD_TN_24_1234",
            vehicleLabel = null,
            tripId = "f0_MHD_TN_24_1234",
            source = VehiclePositionSource.SCHEDULE_ESTIMATED,
        )
        assertNull(verifiedVehicleDisplayLabel(estimated))

        val estimatedNumeric = sampleVehicle(
            vehicleId = "36620",
            vehicleLabel = "36620",
            source = VehiclePositionSource.SCHEDULE_ESTIMATED,
        )
        assertNull(verifiedVehicleDisplayLabel(estimatedNumeric))
    }

    @Test
    fun `live gps vehicle with verified fleet number returns label`() {
        val brnoIdOnly = sampleVehicle(
            vehicleId = "36620",
            vehicleLabel = null,
            tripId = "12345",
            source = VehiclePositionSource.LIVE_GPS,
        )
        assertEquals("36620", verifiedVehicleDisplayLabel(brnoIdOnly))

        val brnoWithLabel = sampleVehicle(
            vehicleId = "36590",
            vehicleLabel = "3659",
            tripId = "12345",
            source = VehiclePositionSource.LIVE_GPS,
        )
        assertEquals("3659", verifiedVehicleDisplayLabel(brnoWithLabel))

        val trainLabel = sampleVehicle(
            vehicleId = "train_internal_9",
            vehicleLabel = "Ex 605",
            tripId = "T_EX_605",
            source = VehiclePositionSource.LIVE_GPS,
        )
        assertEquals("Ex 605", verifiedVehicleDisplayLabel(trainLabel))
    }

    @Test
    fun `live gps vehicle with synthetic or internal id returns null`() {
        assertNull(
            verifiedVehicleDisplayLabel(
                sampleVehicle(vehicleId = "f0_MHD_TN_24_1234", tripId = "other")
            )
        )
        assertNull(
            verifiedVehicleDisplayLabel(
                sampleVehicle(vehicleId = "24_102", tripId = "other")
            )
        )
        assertNull(
            verifiedVehicleDisplayLabel(
                sampleVehicle(vehicleId = "est_12345", tripId = "other")
            )
        )
        assertNull(
            verifiedVehicleDisplayLabel(
                sampleVehicle(vehicleId = "550e8400-e29b-41d4-a716-446655440000", tripId = "other")
            )
        )
        assertNull(
            verifiedVehicleDisplayLabel(
                sampleVehicle(vehicleId = "TRIP999", tripId = "TRIP999")
            )
        )
        assertNull(
            verifiedVehicleDisplayLabel(
                sampleVehicle(vehicleId = "   ", vehicleLabel = "   ")
            )
        )
    }
}
