package dev.spojka.transit

import android.app.Application
import dev.spojka.transit.core.database.meta.UserPreferencesDao
import dev.spojka.transit.core.database.region.RegionDatabaseManager
import dev.spojka.transit.core.routing.RoutingEngine
import dev.spojka.transit.data.gtfs.RegionAutoUpdateWorker
import dev.spojka.transit.di.spojModules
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
        startKoin {
            androidContext(this@SpojApplication)
            modules(spojModules)
        }

        // Invalidate cached offline RAPTOR graphs whenever any region database is atomically swapped
        appScope.launch {
            val dbManager = get<RegionDatabaseManager>()
            val routingEngine = get<RoutingEngine>()
            var lastTimestamps: Map<String, Long> = emptyMap()
            dbManager.regionUpdates.collectLatest { updates ->
                for ((regionId, ts) in updates) {
                    if (lastTimestamps[regionId] != ts) {
                        runCatching { routingEngine.invalidateCache(regionId) }
                    }
                }
                lastTimestamps = updates
            }
        }

        // Sync 24h periodic offline GTFS auto-update worker with persisted user preferences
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
            }
        }
    }
}
