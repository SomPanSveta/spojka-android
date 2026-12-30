package dev.spojka.transit.feature.search

import dev.spojka.transit.core.database.meta.AppMetaDatabase
import dev.spojka.transit.core.database.meta.CommuteWatchDao
import dev.spojka.transit.core.database.meta.PinnedRouteDao
import dev.spojka.transit.core.routing.LocalRaptorRoutingEngine
import dev.spojka.transit.core.routing.RoutingDataProvider
import dev.spojka.transit.core.routing.RoutingEngine
import dev.spojka.transit.data.gtfs.RegionRoutingDataProvider
import dev.spojka.transit.data.realtime.ElevatorOutageProvider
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
            pinnedRouteDao = getOrNull<PinnedRouteDao>() ?: get<AppMetaDatabase>().pinnedRouteDao(),
            searchHistoryDao = get(),
            userPreferencesDao = get(),
            addressGeocoder = get(),
            realtimeRegistry = get(),
            routingEngine = get(),
            commuteWatchDao = getOrNull<CommuteWatchDao>() ?: get<AppMetaDatabase>().commuteWatchDao(),
            elevatorOutageProvider = getOrNull<ElevatorOutageProvider>() ?: ElevatorOutageProvider(httpClient = get()),
        )
    }
    viewModel {
        val ctx = androidContext()
        HomeSearchViewModel(
            repository = get(),
            locationProvider = get(),
            onSyncCommuteWatchSchedule = { hasEnabled ->
                CommuteWatchScheduler.syncSchedule(ctx, hasEnabled)
            },
        )
    }
    viewModel { PlaceSearchViewModel(repository = get()) }
    viewModel { ConnectionResultsViewModel(repository = get()) }
}
