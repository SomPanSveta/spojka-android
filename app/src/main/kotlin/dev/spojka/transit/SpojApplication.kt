package dev.spojka.transit

import android.app.Application
import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import dev.spojka.transit.billing.CurrentActivityHolder
import dev.spojka.transit.billing.SpojkaPlusController
import dev.spojka.transit.core.database.meta.CommuteWatchDao
import dev.spojka.transit.core.database.meta.InstalledRegionDao
import dev.spojka.transit.core.database.meta.UserPreferencesDao
import dev.spojka.transit.core.database.region.RegionDatabaseManager
import dev.spojka.transit.core.routing.RoutingEngine
import dev.spojka.transit.data.gtfs.RegionAutoUpdateWorker
import dev.spojka.transit.data.gtfs.RegionUpdater
import dev.spojka.transit.data.realtime.RealtimeRegistry
import dev.spojka.transit.di.spojModules
import dev.spojka.transit.feature.map.MapStyleCache
import dev.spojka.transit.feature.search.CommuteWatchScheduler
import dev.spojka.transit.pass.TransitPassExpiryWorker
import dev.spojka.transit.update.AppUpdateCheckWorker
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import org.koin.android.ext.android.get
import org.koin.android.ext.koin.androidContext
import org.koin.core.context.startKoin

class SpojApplication : Application() {

    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onCreate() {
        super.onCreate()
        registerActivityLifecycleCallbacks(CurrentActivityHolder)
        startKoin {
            androidContext(this@SpojApplication)
            modules(spojModules)
        }

        // Reconcile installed-region metadata with files on disk: after an Auto Backup restore / device
        // transfer the Room rows come back but the (excluded) multi-MB region DB files do not, which
        // would otherwise leave regions marked "installed" with missing databases.
        appScope.launch {
            runCatching {
                val dao = get<InstalledRegionDao>()
                val prefsDao = get<UserPreferencesDao>()
                dao.getAll().forEach { region ->
                    if (!java.io.File(region.dbPath).exists()) {
                        dao.deleteById(region.regionId)
                    }
                }
                val remaining = dao.getAll()
                val storedActive = prefsDao.get()?.activeRegionId
                if (storedActive != null && remaining.none { it.regionId == storedActive }) {
                    val fallbackId = remaining.firstOrNull { it.isActive }?.regionId
                        ?: remaining.firstOrNull()?.regionId
                    prefsDao.updateActiveRegion(fallbackId)
                    if (fallbackId != null) {
                        dao.setActiveRegion(fallbackId)
                    }
                }
            }
        }

        // Invalidate cached offline RAPTOR graphs & realtime trip caches whenever any region database is atomically swapped
        appScope.launch {
            val dbManager = get<RegionDatabaseManager>()
            val routingEngine = get<RoutingEngine>()
            val realtimeRegistry = get<RealtimeRegistry>()
            var lastTimestamps: Map<String, Long> = emptyMap()
            dbManager.regionUpdates.collectLatest { updates ->
                for ((regionId, ts) in updates) {
                    if (lastTimestamps[regionId] != ts) {
                        runCatching { routingEngine.invalidateCache(regionId) }
                        runCatching { realtimeRegistry.clearCacheForRegion(regionId) }
                    }
                }
                lastTimestamps = updates
            }
        }

        // Schedule daily background check for newer Spojka GitHub Releases (github flavor only;
        // Google Play Store handles app updates for the play flavor)
        if (BuildConfig.ENABLE_SELF_UPDATE) {
            runCatching { AppUpdateCheckWorker.schedulePeriodic(this@SpojApplication) }
        }
        if (BuildConfig.ENABLE_PLAY_BILLING) {
            runCatching { get<SpojkaPlusController>().restorePurchases() }
        }

        // Schedule daily offline check for expiring local transit passes (<= 3 days remaining)
        runCatching { TransitPassExpiryWorker.schedulePeriodic(this@SpojApplication) }

        // Pre-warm MapLibre native engine & disk-cache OpenFreeMap vector style JSON so
        // the Map tab renders its basemap immediately without waiting on style HTTP fetch.
        MapStyleCache.warmUpMapLibre(this@SpojApplication)
        appScope.launch {
            runCatching { MapStyleCache.prefetchIfStale(this@SpojApplication) }
        }

        // Ensure proactive Commute Watch periodic monitoring stays scheduled after app updates/reboots
        appScope.launch {
            runCatching {
                val enabledWatches = get<CommuteWatchDao>().getAllEnabled()
                CommuteWatchScheduler.syncSchedule(
                    context = this@SpojApplication,
                    hasEnabledWatches = enabledWatches.isNotEmpty(),
                )
            }
        }

        // Sync 24h periodic offline GTFS auto-update worker AND perform a silent startup check on Wi-Fi
        appScope.launch {
            runCatching {
                val prefs = get<UserPreferencesDao>().get()?.toAppSettings()
                val autoEnabled = prefs?.autoUpdateEnabled ?: true
                val wifiOnly = prefs?.wifiOnlyUpdates ?: true
                if (autoEnabled) {
                    RegionAutoUpdateWorker.schedulePeriodic(this@SpojApplication, wifiOnly = wifiOnly)
                } else {
                    RegionAutoUpdateWorker.cancelPeriodic(this@SpojApplication)
                }

                val cm = getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
                val caps = cm?.activeNetwork?.let { cm.getNetworkCapabilities(it) }
                val hasInternet = caps?.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) == true
                val isUnmetered = caps?.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_METERED) == true
                if (hasInternet) {
                    get<RegionUpdater>().silentAutoUpdateInstalledRegions(
                        isUnmeteredNetwork = isUnmetered,
                        wifiOnlyPref = wifiOnly,
                        autoUpdateEnabled = autoEnabled,
                    )
                }
            }
        }
    }
}
