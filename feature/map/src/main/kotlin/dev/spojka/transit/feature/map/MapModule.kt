package dev.spojka.transit.feature.map

import io.ktor.client.HttpClient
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
            routeGeometrySnapper = getOrNull<HttpClient>()?.let { RouteGeometrySnapper(it) },
            regionUpdater = getOrNull(),
        )
    }
    viewModel {
        MapViewModel(
            regionRegistry = get(),
            repository = get(),
        )
    }
}
