package dev.spojka.transit.feature.departures

import org.koin.core.module.dsl.viewModel
import org.koin.dsl.module

val featureDeparturesModule = module {
    single<DeparturesRepository> {
        DefaultDeparturesRepository(
            regionDatabaseManager = get(),
            installedRegionDao = get(),
            favoriteStopDao = get(),
            userPreferencesDao = get(),
            realtimeRegistry = get(),
            regionRegistry = getOrNull(),
            elevatorOutageProvider = getOrNull(),
        )
    }
    viewModel { DeparturesViewModel(repository = get()) }
    viewModel { TripTimelineViewModel(repository = get()) }
    viewModel { LineTimetableViewModel(repository = get()) }
}
