package dev.spoj.transit.di

import dev.spoj.transit.BuildConfig
import dev.spoj.transit.MoreOverviewViewModel
import dev.spoj.transit.core.database.meta.AppMetaDatabase
import dev.spoj.transit.core.database.region.RegionDatabaseManager
import dev.spoj.transit.core.network.AddressGeocoder
import dev.spoj.transit.core.network.AppUpdateChecker
import dev.spoj.transit.core.network.ManifestClient
import dev.spoj.transit.core.network.SpojHttpClientFactory
import dev.spoj.transit.data.gtfs.GtfsZipImporter
import dev.spoj.transit.data.gtfs.RegionRegistry
import dev.spoj.transit.data.gtfs.RegionUpdater
import dev.spoj.transit.data.realtime.ActiveTripDataSource
import dev.spoj.transit.data.realtime.BrnoRealtimeVehicleProvider
import dev.spoj.transit.data.realtime.BrnoServiceAlertProvider
import dev.spoj.transit.data.realtime.GtfsRtRealtimeProvider
import dev.spoj.transit.data.realtime.GtfsRtTripMeta
import dev.spoj.transit.data.realtime.GtfsRtTripStop
import dev.spoj.transit.data.realtime.RealtimeRegistry
import dev.spoj.transit.data.realtime.RealtimeVehicleProvider
import dev.spoj.transit.data.realtime.ScheduleInterpolatedVehicleProvider
import dev.spoj.transit.data.realtime.ServiceAlertProvider
import dev.spoj.transit.data.realtime.TripInterpolationInput
import dev.spoj.transit.feature.departures.featureDeparturesModule
import dev.spoj.transit.feature.map.featureMapModule
import dev.spoj.transit.feature.regions.AndroidRegionConnectivityChecker
import dev.spoj.transit.feature.regions.ApkSelfUpdater
import dev.spoj.transit.feature.regions.DefaultRegionsRepository
import dev.spoj.transit.feature.regions.RegionConnectivityChecker
import dev.spoj.transit.feature.regions.RegionsRepository
import dev.spoj.transit.feature.regions.RegionsViewModel
import dev.spoj.transit.feature.search.featureSearchModule
import dev.spoj.transit.feature.widget.featureWidgetModule
import org.koin.android.ext.koin.androidContext
import org.koin.core.module.dsl.viewModel
import org.koin.dsl.module
import java.io.File
import java.time.LocalDate
import java.time.ZoneId

private class RegionDbActiveTripDataSource(
    private val regionDatabaseManager: RegionDatabaseManager,
) : ActiveTripDataSource {
    override suspend fun loadActiveTrips(
        regionId: String,
        serviceDate: LocalDate,
        currentTimeSec: Int,
        routeShortNames: Set<String>?,
    ): List<TripInterpolationInput> {
        return regionDatabaseManager.withRegionDao(regionId) { dao ->
            val trips = dao.getActiveTripsAtTime(serviceDate, currentTimeSec)
                .filter { summary ->
                    routeShortNames.isNullOrEmpty() || summary.routeShortName in routeShortNames
                }
            trips.mapNotNull { trip ->
                val stopTimes = dao.getTripStopTimes(trip.tripId)
                if (stopTimes.size < 2) return@mapNotNull null
                val stopsById = stopTimes.mapNotNull { st ->
                    dao.getStopById(st.stopId)?.let { st.stopId to it }
                }.toMap()
                val shapePoints = trip.shapeId?.let { dao.getShapePoints(it) }.orEmpty()
                TripInterpolationInput(
                    tripId = trip.tripId,
                    regionId = regionId,
                    routeShortName = trip.routeShortName,
                    routeId = trip.routeId,
                    routeType = trip.routeType,
                    headsign = trip.headsign,
                    isLowFloor = trip.wheelchairAccessible,
                    stopTimes = stopTimes,
                    stopsById = stopsById,
                    shapePoints = shapePoints,
                )
            }
        }.orEmpty()
    }
}

val coreDatabaseModule = module {
    single { AppMetaDatabase.create(androidContext()) }
    single { get<AppMetaDatabase>().installedRegionDao() }
    single { get<AppMetaDatabase>().favoriteStopDao() }
    single { get<AppMetaDatabase>().pinnedShortcutDao() }
    single { get<AppMetaDatabase>().pinnedRouteDao() }
    single { get<AppMetaDatabase>().searchHistoryDao() }
    single { get<AppMetaDatabase>().userPreferencesDao() }
    single {
        val regionsDir = File(androidContext().filesDir, "regions")
        RegionDatabaseManager(regionsDir = regionsDir)
    }
}

val coreNetworkModule = module {
    single { SpojHttpClientFactory.create() }
    single { ManifestClient(get()) }
    single { AddressGeocoder(get()) }
    single { AppUpdateChecker(get()) }
}

val dataGtfsModule = module {
    single { RegionRegistry() }
    single { GtfsZipImporter() }
    single {
        val stagingDir = File(androidContext().cacheDir, "staging")
        RegionUpdater(
            regionRegistry = get(),
            manifestClient = get(),
            regionDatabaseManager = get(),
            installedRegionDao = get(),
            stagingDir = stagingDir,
            gtfsZipImporter = get(),
        )
    }
}

val dataRealtimeModule = module {
    single<ActiveTripDataSource> { RegionDbActiveTripDataSource(get()) }
    single {
        val registry: RegionRegistry = get()
        val dataSource: ActiveTripDataSource = get()
        val httpClient: io.ktor.client.HttpClient = get()
        val estimatedProviders = registry.enabledRegions().map { provider ->
            ScheduleInterpolatedVehicleProvider(
                regionId = provider.id,
                timezone = ZoneId.of(provider.definition.timezone),
                dataSource = dataSource,
            )
        }
        val estimatedByRegion = estimatedProviders.associateBy { it.regionId }

        val regionDatabaseManager: RegionDatabaseManager = get()
        val gtfsRtProviders = registry.enabledRegions().mapNotNull { region ->
            val rt = region.definition.realtimeSource ?: return@mapNotNull null
            if (rt.gtfsRtVehiclePositionsUrl.isNullOrBlank() &&
                rt.gtfsRtTripUpdatesUrl.isNullOrBlank() &&
                rt.gtfsRtAlertsUrl.isNullOrBlank()
            ) {
                return@mapNotNull null
            }
            val regionTz = ZoneId.of(region.definition.timezone)
            GtfsRtRealtimeProvider(
                httpClient = httpClient,
                regionId = region.id,
                vehiclePositionsUrl = rt.gtfsRtVehiclePositionsUrl,
                tripUpdatesUrl = rt.gtfsRtTripUpdatesUrl,
                alertsUrl = rt.gtfsRtAlertsUrl,
                fallbackEstimatedProvider = estimatedByRegion[region.id],
                timezone = regionTz,
                tripMetadataResolver = { tripIds ->
                    regionDatabaseManager.withRegionDao(region.id) { dao ->
                        dao.getTripsWithStopsBatch(tripIds).mapValues { (_, batch) ->
                            GtfsRtTripMeta(
                                tripId = batch.tripId,
                                routeId = batch.routeId,
                                routeShortName = batch.routeShortName,
                                routeType = batch.routeType,
                                headsign = batch.headsign,
                                wheelchairAccessible = batch.wheelchairAccessible,
                                stops = batch.stops.map { s ->
                                    GtfsRtTripStop(
                                        stopSequence = s.stopSequence,
                                        stopId = s.stopId,
                                        arrivalSec = s.arrivalSec,
                                        departureSec = s.departureSec,
                                        lat = s.lat,
                                        lon = s.lon,
                                    )
                                },
                            )
                        }
                    }.orEmpty()
                },
            )
        }

        val gtfsRtRegions = gtfsRtProviders.map { it.regionId }.toSet()
        val liveVehicleProviders: List<RealtimeVehicleProvider> = buildList {
            addAll(gtfsRtProviders)
            if (RegionRegistry.REGION_BRNO_JMK !in gtfsRtRegions) {
                add(BrnoRealtimeVehicleProvider(httpClient = httpClient))
            }
        }
        val alertProviders: List<ServiceAlertProvider> = buildList {
            add(BrnoServiceAlertProvider(httpClient = httpClient))
            addAll(gtfsRtProviders)
        }

        RealtimeRegistry(
            liveVehicleProviders = liveVehicleProviders,
            estimatedVehicleProviders = estimatedProviders,
            alertProviders = alertProviders,
        )
    }
}

val featureRegionsModule = module {
    single<RegionConnectivityChecker> { AndroidRegionConnectivityChecker(androidContext()) }
    single { ApkSelfUpdater(context = androidContext(), manifestClient = get()) }
    single<RegionsRepository> {
        DefaultRegionsRepository(
            context = androidContext(),
            installedRegionDao = get(),
            userPreferencesDao = get(),
            regionDatabaseManager = get(),
            regionUpdater = get(),
            manifestClient = get(),
        )
    }
    viewModel {
        RegionsViewModel(
            regionRegistry = get(),
            repository = get(),
            connectivityChecker = get(),
            appUpdateChecker = get(),
            currentVersionName = BuildConfig.VERSION_NAME,
            apkSelfUpdater = get(),
        )
    }
}

val appShellModule = module {
    viewModel {
        MoreOverviewViewModel(
            installedRegionDao = get(),
            userPreferencesDao = get(),
            favoriteStopDao = get(),
            realtimeRegistry = get(),
        )
    }
}

val spojModules = listOf(
    coreDatabaseModule,
    coreNetworkModule,
    dataGtfsModule,
    dataRealtimeModule,
    featureRegionsModule,
    featureDeparturesModule,
    featureMapModule,
    featureSearchModule,
    featureWidgetModule,
    appShellModule,
)
