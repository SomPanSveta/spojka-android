package dev.spojka.transit.feature.search

import androidx.compose.runtime.Composable
import dev.spojka.transit.core.model.Route
import dev.spojka.transit.core.routing.Itinerary
import org.koin.androidx.compose.koinViewModel

@Composable
fun SearchScreenStub(
    onOpenRegions: () -> Unit = {},
    onOpenStopDepartures: (regionId: String, stopId: String) -> Unit = { _, _ -> },
    onOpenRoute: (regionId: String, route: Route) -> Unit = { _, _ -> },
    onShowItineraryOnMap: (regionId: String, itinerary: Itinerary) -> Unit = { _, _ -> },
) {
    HomeSearchScreen(
        homeViewModel = koinViewModel(),
        placeSearchViewModel = koinViewModel(),
        resultsViewModel = koinViewModel(),
        onOpenRegions = onOpenRegions,
        onOpenStopDepartures = onOpenStopDepartures,
        onOpenRoute = onOpenRoute,
        onShowItineraryOnMap = onShowItineraryOnMap,
    )
}
