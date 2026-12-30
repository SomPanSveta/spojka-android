package dev.spojka.transit.feature.departures

import androidx.compose.runtime.Composable
import org.koin.androidx.compose.koinViewModel

@Composable
fun DeparturesScreenStub(
    onTrackVehicleOnMap: (regionId: String, tripId: String, vehicleId: String?) -> Unit = { _, _, _ -> },
    initialRegionId: String? = null,
    initialStopId: String? = null,
) {
    DeparturesScreen(
        departuresViewModel = koinViewModel(),
        tripTimelineViewModel = koinViewModel(),
        lineTimetableViewModel = koinViewModel(),
        onTrackVehicleOnMap = onTrackVehicleOnMap,
        initialRegionId = initialRegionId,
        initialStopId = initialStopId,
    )
}
