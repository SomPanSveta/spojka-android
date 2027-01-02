package dev.spojka.transit.di

import dev.spojka.transit.BuildConfig
import dev.spojka.transit.MoreOverviewViewModel
import dev.spojka.transit.core.database.meta.AppMetaDatabase
import dev.spojka.transit.core.database.region.RegionDatabaseManager
import dev.spojka.transit.core.network.AddressGeocoder
import dev.spojka.transit.core.network.AppUpdateChecker
import dev.spojka.transit.core.network.ManifestClient
import dev.spojka.transit.core.network.SpojHttpClientFactory
import dev.spojka.transit.data.gtfs.GtfsZipImporter
import dev.spojka.transit.data.gtfs.RegionRegistry
import dev.spojka.transit.data.gtfs.RegionUpdater
import dev.spojka.transit.data.realtime.ActiveTripDataSource
import dev.spojka.transit.data.realtime.BrnoRealtimeVehicleProvider
import dev.spojka.transit.data.realtime.BrnoServiceAlertProvider
import dev.spojka.transit.data.realtime.ElevatorOutageProvider
import dev.spojka.transit.data.realtime.GbfsBikeshareProvider
import dev.spojka.transit.data.realtime.GtfsRtRealtimeProvider
import dev.spojka.transit.data.realtime.GtfsRtTripMeta
import dev.spojka.transit.data.realtime.GtfsRtTripStop
import dev.spojka.transit.data.realtime.RealtimeRegistry
import dev.spojka.transit.data.realtime.RealtimeVehicleProvider
import dev.spojka.transit.data.realtime.ScheduleInterpolatedVehicleProvider
import dev.spojka.transit.data.realtime.ServiceAlertProvider
import dev.spojka.transit.data.realtime.TrencinServiceAlertProvider
import dev.spojka.transit.data.realtime.TripInterpolationInput
import dev.spojka.transit.feature.departures.featureDeparturesModule
import dev.spojka.transit.feature.map.featureMapModule
import dev.spojka.transit.feature.regions.AndroidRegionConnectivityChecker
import dev.spojka.transit.feature.regions.ApkSelfUpdater
import dev.spojka.transit.feature.regions.DefaultRegionsRepository
import dev.spojka.transit.feature.regions.RegionConnectivityChecker
import dev.spojka.transit.feature.regions.RegionsRepository
import dev.spojka.transit.feature.regions.RegionsViewModel
import dev.spojka.transit.feature.search.featureSearchModule
import dev.spojka.transit.feature.widget.featureWidgetModule
import dev.spojka.transit.backup.AndroidSpojkaBackupDataSource
import dev.spojka.transit.backup.SpojkaBackupDataSource
import dev.spojka.transit.backup.SpojkaBackupManager
import dev.spojka.transit.billing.BillingGateway
import dev.spojka.transit.billing.BillingGatewayFactory
import dev.spojka.transit.billing.EntitlementPreferences
import dev.spojka.transit.billing.SharedPreferencesEntitlementPreferences
import dev.spojka.transit.billing.SpojkaPlusController
import dev.spojka.transit.core.model.EntitlementChecker
import dev.spojka.transit.update.AppAutoUpdateController
import dev.spojka.transit.update.AppUpdatePreferences
import dev.spojka.transit.update.SharedPreferencesAppUpdatePreferences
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
    single { get<AppMetaDatabase>().commuteWatchDao() }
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
    single { GbfsBikeshareProvider(httpClient = get()) }
    single { ElevatorOutageProvider(httpClient = get()) }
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
            add(TrencinServiceAlertProvider(httpClient = httpClient))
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
    single<AppUpdatePreferences> { SharedPreferencesAppUpdatePreferences(androidContext()) }
    single {
        AppAutoUpdateController(
            appUpdateChecker = get(),
            apkSelfUpdater = get(),
            preferences = get(),
            currentVersionName = BuildConfig.VERSION_NAME,
        )
    }
    single<BillingGateway> { BillingGatewayFactory.create(androidContext()) }
    single<EntitlementPreferences> { SharedPreferencesEntitlementPreferences(androidContext()) }
    single {
        SpojkaPlusController(
            billingGateway = get(),
            preferences = get(),
            enforcementEnabled = false, // Phase 1: core & plus features unlocked; flip to true for Phase 2 gating
            uiEnabled = BuildConfig.SHOW_SPOJKA_PLUS_UI,
        )
    }
    single<EntitlementChecker> { get<SpojkaPlusController>() }
    single<SpojkaBackupDataSource> {
        AndroidSpojkaBackupDataSource(
            context = androidContext(),
            appMetaDatabase = get(),
            favoriteStopDao = get(),
            pinnedShortcutDao = get(),
            pinnedRouteDao = get(),
            userPreferencesDao = get(),
        )
    }
    single { SpojkaBackupManager(dataSource = get()) }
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
