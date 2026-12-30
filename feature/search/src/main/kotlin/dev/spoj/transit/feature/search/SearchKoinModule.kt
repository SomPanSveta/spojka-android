package dev.spoj.transit.feature.search

import dev.spoj.transit.core.routing.LocalRaptorRoutingEngine
import dev.spoj.transit.core.routing.RoutingDataProvider
import dev.spoj.transit.core.routing.RoutingEngine
import dev.spoj.transit.data.gtfs.RegionRoutingDataProvider
import org.koin.android.ext.koin.androidContext
import org.koin.core.module.dsl.viewModel
import org.koin.dsl.module

val featureSearchModule = module {
    single<RoutingDataProvider> { RegionRoutingDataProvider(regionDatabaseManager = get()) }
    single<RoutingEngine> { LocalRaptorRoutingEngine(dataProvider = get()) }
    single<UserLocationProvider> { AndroidLastLocationProvider(androidContext()) }
    single<SearchRepository> {
        DefaultSearchRepository(
            regionRegistry = get(),
            regionDatabaseManager = get(),
            installedRegionDao = get(),
            favoriteStopDao = get(),
            pinnedShortcutDao = get(),
            searchHistoryDao = get(),
            userPreferencesDao = get(),
            addressGeocoder = get(),
            realtimeRegistry = get(),
            routingEngine = get(),
        )
    }
    viewModel { HomeSearchViewModel(repository = get(), locationProvider = get()) }
    viewModel { PlaceSearchViewModel(repository = get()) }
    viewModel { ConnectionResultsViewModel(repository = get()) }
}
