package dev.spojka.transit.feature.map

import org.koin.core.module.dsl.viewModel
import org.koin.dsl.module

/**
 * Koin DI module for `:feature:map`. Can be included directly in `:app`'s `spojModules`.
 */
val featureMapModule = module {
    single<MapDataRepository> {
        DefaultMapDataRepository(
            regionDatabaseManager = get(),
            realtimeRegistry = get(),
            favoriteStopDao = get(),
            installedRegionDao = get(),
            userPreferencesDao = get(),
            regionRegistry = get(),
            gbfsBikeshareProvider = get(),
            elevatorOutageProvider = get(),
        )
    }
    viewModel {
        MapViewModel(
            regionRegistry = get(),
            repository = get(),
        )
    }
}
