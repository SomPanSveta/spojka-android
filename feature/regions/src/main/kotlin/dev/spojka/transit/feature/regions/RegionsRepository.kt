package dev.spojka.transit.feature.regions

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import dev.spojka.transit.core.database.meta.AppSettings
import dev.spojka.transit.core.database.meta.InstalledRegionDao
import dev.spojka.transit.core.database.meta.UserPreferencesDao
import dev.spojka.transit.core.database.region.RegionDatabaseManager
import dev.spojka.transit.core.model.InstalledRegionInfo
import dev.spojka.transit.core.model.RegionManifest
import dev.spojka.transit.core.network.ManifestClient
import dev.spojka.transit.data.gtfs.RegionAutoUpdateWorker
import dev.spojka.transit.data.gtfs.RegionRegistry
import dev.spojka.transit.data.gtfs.RegionUpdateOutcome
import dev.spojka.transit.data.gtfs.RegionUpdateProgress
import dev.spojka.transit.data.gtfs.RegionUpdater
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext

interface RegionConnectivityChecker {
    fun isMeteredConnection(): Boolean
}

class AndroidRegionConnectivityChecker(
    private val context: Context,
) : RegionConnectivityChecker {
    override fun isMeteredConnection(): Boolean {
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
            ?: return false
        val network = cm.activeNetwork ?: return false
        val caps = cm.getNetworkCapabilities(network) ?: return false
        val hasCellular = caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR)
        val isUnmetered = caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_METERED)
        return hasCellular && !isUnmetered
    }
}

interface RegionsRepository {
    fun observeInstalledRegions(): Flow<List<InstalledRegionInfo>>
    fun observeSettings(): Flow<AppSettings>
    fun observeProgress(): StateFlow<Map<String, RegionUpdateProgress>>
    suspend fun fetchManifest(): Result<RegionManifest>
    suspend fun installOrUpdate(regionId: String, force: Boolean): RegionUpdateOutcome
    suspend fun setActiveRegion(regionId: String)
    suspend fun deleteRegion(regionId: String)
    suspend fun updateSettings(transform: (AppSettings) -> AppSettings)
    fun createApkSelfUpdater(): ApkSelfUpdater? = null
}

class DefaultRegionsRepository(
    private val context: Context,
    private val installedRegionDao: InstalledRegionDao,
    private val userPreferencesDao: UserPreferencesDao,
    private val regionDatabaseManager: RegionDatabaseManager,
    private val regionUpdater: RegionUpdater,
    private val manifestClient: ManifestClient,
    private val manifestUrl: String = RegionRegistry.DEFAULT_MANIFEST_URL,
) : RegionsRepository {

    override fun observeInstalledRegions(): Flow<List<InstalledRegionInfo>> =
        installedRegionDao.observeAll().map { list -> list.map { it.toModel() } }

    override fun observeSettings(): Flow<AppSettings> =
        userPreferencesDao.observe().map { it?.toAppSettings() ?: AppSettings() }

    override fun observeProgress(): StateFlow<Map<String, RegionUpdateProgress>> =
        regionUpdater.progress

    override suspend fun fetchManifest(): Result<RegionManifest> =
        runCatching { manifestClient.fetchManifest(manifestUrl) }

    override suspend fun installOrUpdate(regionId: String, force: Boolean): RegionUpdateOutcome {
        val outcome = regionUpdater.installOrUpdate(regionId = regionId, force = force)
        if (outcome is RegionUpdateOutcome.Updated) {
            val currentActive = userPreferencesDao.get()?.activeRegionId
            if (currentActive == null || outcome.installedInfo.isActive) {
                userPreferencesDao.updateActiveRegion(regionId)
            }
        }
        return outcome
    }

    override suspend fun setActiveRegion(regionId: String) {
        installedRegionDao.setActiveRegion(regionId)
        userPreferencesDao.updateActiveRegion(regionId)
    }

    override suspend fun deleteRegion(regionId: String) = withContext(Dispatchers.IO) {
        regionDatabaseManager.closeRegion(regionId)
        val dbFile = regionDatabaseManager.getRegionDbFile(regionId)
        if (dbFile.exists()) {
            dbFile.delete()
        }
        installedRegionDao.deleteById(regionId)
        val remaining = installedRegionDao.getAll()
        val currentActive = userPreferencesDao.get()?.activeRegionId
        if (currentActive == regionId) {
            val nextRegionId = remaining.firstOrNull()?.regionId
            userPreferencesDao.updateActiveRegion(nextRegionId)
            if (nextRegionId != null) {
                installedRegionDao.setActiveRegion(nextRegionId)
            }
        }
    }

    override suspend fun updateSettings(transform: (AppSettings) -> AppSettings) {
        userPreferencesDao.updateSettings(transform)
        val updated = userPreferencesDao.get()?.toAppSettings() ?: AppSettings()
        if (updated.autoUpdateEnabled) {
            RegionAutoUpdateWorker.schedulePeriodic(context, wifiOnly = updated.wifiOnlyUpdates)
        } else {
            RegionAutoUpdateWorker.cancelPeriodic(context)
        }
    }

    override fun createApkSelfUpdater(): ApkSelfUpdater = ApkSelfUpdater(context, manifestClient)
}
