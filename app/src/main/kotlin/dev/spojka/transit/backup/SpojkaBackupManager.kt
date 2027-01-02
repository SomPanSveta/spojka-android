package dev.spojka.transit.backup

import android.content.Context
import dev.spojka.transit.core.database.meta.AppMetaDatabase
import dev.spojka.transit.core.database.meta.AppSettings
import dev.spojka.transit.core.database.meta.FavoriteStopDao
import dev.spojka.transit.core.database.meta.FavoriteStopEntity
import dev.spojka.transit.core.database.meta.PinnedRouteDao
import dev.spojka.transit.core.database.meta.PinnedRouteEntity
import dev.spojka.transit.core.database.meta.PinnedShortcutDao
import dev.spojka.transit.core.database.meta.PinnedShortcutEntity
import dev.spojka.transit.core.database.meta.UserPreferencesDao
import dev.spojka.transit.core.database.meta.UserPreferencesEntity
import dev.spojka.transit.core.model.RouteType
import dev.spojka.transit.core.model.ShortcutType
import dev.spojka.transit.feature.search.StarredTrip
import dev.spojka.transit.feature.search.StarredTripsStore
import dev.spojka.transit.pass.TransitPass
import dev.spojka.transit.pass.TransitPassStorage
import kotlinx.coroutines.flow.first
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.time.LocalDate

@Serializable
data class SpojkaBackupPayload(
    val version: Int = SpojkaBackupManager.CURRENT_VERSION,
    val exportedAtEpochMs: Long,
    val favoriteStops: List<BackupFavoriteStop> = emptyList(),
    val pinnedShortcuts: List<BackupPinnedShortcut> = emptyList(),
    val pinnedRoutes: List<BackupPinnedRoute> = emptyList(),
    val starredTrips: List<BackupStarredTrip> = emptyList(),
    val transitPasses: List<BackupTransitPass> = emptyList(),
    val userPreferences: BackupUserPreferences? = null,
)

@Serializable
data class BackupFavoriteStop(
    val regionId: String,
    val stopId: String,
    val stopName: String,
    val lat: Double,
    val lon: Double,
    val sortOrder: Int = 0,
    val addedAtEpochMs: Long = 0L,
)

@Serializable
data class BackupPinnedShortcut(
    val shortcutType: String,
    val label: String,
    val regionId: String,
    val stopId: String,
    val stopName: String,
    val lat: Double,
    val lon: Double,
)

@Serializable
data class BackupPinnedRoute(
    val regionId: String,
    val originType: String,
    val originId: String,
    val originLabel: String,
    val originLat: Double,
    val originLon: Double,
    val destType: String,
    val destId: String,
    val destLabel: String,
    val destLat: Double,
    val destLon: Double,
    val createdAtEpochMs: Long = 0L,
)

@Serializable
data class BackupStarredTrip(
    val id: String,
    val regionId: String,
    val routeShortName: String,
    val routeType: String,
    val headsign: String,
    val boardStopId: String,
    val boardStopName: String,
    val scheduledDepartureSec: Int,
)

@Serializable
data class BackupTransitPass(
    val id: String,
    val name: String,
    val expiryDateIso: String,
)

@Serializable
data class BackupUserPreferences(
    val activeRegionId: String? = null,
    val wifiOnlyUpdates: Boolean = true,
    val autoUpdateEnabled: Boolean = true,
    val showEstimatedVehicles: Boolean = true,
    val wheelchairAccessibleOnly: Boolean = false,
    val bikesOnly: Boolean = false,
    val lessWalking: Boolean = false,
    val largeDepartureTimes: Boolean = false,
    val expiryWarningDays: Int = 3,
    val themeMode: String = "SYSTEM",
    val dynamicColor: Boolean = false,
    val appLanguage: String = "SYSTEM",
    val maxTransfers: Int = 3,
    val minTransferTimeSec: Int = 180,
    val walkingSpeedMps: Double = 1.35,
    val searchBarAtBottom: Boolean = false,
    val includeWalkingTime: Boolean = false,
)

data class BackupExportResult(
    val json: String,
    val totalItemCount: Int,
)

data class BackupRestoreSummary(
    val favoriteStopsCount: Int,
    val pinnedShortcutsCount: Int,
    val pinnedRoutesCount: Int,
    val starredTripsCount: Int,
    val transitPassesCount: Int,
    val preferencesRestored: Boolean,
) {
    val totalItemsRestored: Int
        get() = favoriteStopsCount + pinnedShortcutsCount + pinnedRoutesCount +
            starredTripsCount + transitPassesCount + (if (preferencesRestored) 1 else 0)
}

interface SpojkaBackupDataSource {
    suspend fun getFavoriteStops(): List<BackupFavoriteStop>
    suspend fun upsertFavoriteStop(item: BackupFavoriteStop)

    suspend fun getPinnedShortcuts(): List<BackupPinnedShortcut>
    suspend fun upsertPinnedShortcut(item: BackupPinnedShortcut)

    suspend fun getPinnedRoutes(): List<BackupPinnedRoute>
    suspend fun upsertPinnedRoute(item: BackupPinnedRoute)

    suspend fun getStarredTrips(): List<BackupStarredTrip>
    suspend fun upsertStarredTrip(item: BackupStarredTrip)

    suspend fun getTransitPasses(): List<BackupTransitPass>
    suspend fun upsertTransitPass(item: BackupTransitPass)

    suspend fun getUserPreferences(): BackupUserPreferences?
    suspend fun saveUserPreferences(prefs: BackupUserPreferences)
}

class AndroidSpojkaBackupDataSource(
    private val context: Context,
    private val appMetaDatabase: AppMetaDatabase,
    private val favoriteStopDao: FavoriteStopDao,
    private val pinnedShortcutDao: PinnedShortcutDao,
    private val pinnedRouteDao: PinnedRouteDao,
    private val userPreferencesDao: UserPreferencesDao,
) : SpojkaBackupDataSource {

    private val passStorage: TransitPassStorage by lazy { TransitPassStorage(context) }
    private val starredTripsStore: StarredTripsStore by lazy { StarredTripsStore.getInstance(context) }

    override suspend fun getFavoriteStops(): List<BackupFavoriteStop> =
        favoriteStopDao.observeAll().first().map { entity ->
            BackupFavoriteStop(
                regionId = entity.regionId,
                stopId = entity.stopId,
                stopName = entity.stopName,
                lat = entity.lat,
                lon = entity.lon,
                sortOrder = entity.sortOrder,
                addedAtEpochMs = entity.addedAtEpochMs,
            )
        }

    override suspend fun upsertFavoriteStop(item: BackupFavoriteStop) {
        favoriteStopDao.upsert(
            FavoriteStopEntity(
                regionId = item.regionId,
                stopId = item.stopId,
                stopName = item.stopName,
                lat = item.lat,
                lon = item.lon,
                sortOrder = item.sortOrder,
                addedAtEpochMs = if (item.addedAtEpochMs > 0L) item.addedAtEpochMs else System.currentTimeMillis(),
            ),
        )
    }

    override suspend fun getPinnedShortcuts(): List<BackupPinnedShortcut> =
        pinnedShortcutDao.observeAll().first().map { entity ->
            BackupPinnedShortcut(
                shortcutType = entity.shortcutType,
                label = entity.label,
                regionId = entity.regionId,
                stopId = entity.stopId,
                stopName = entity.stopName,
                lat = entity.lat,
                lon = entity.lon,
            )
        }

    override suspend fun upsertPinnedShortcut(item: BackupPinnedShortcut) {
        val existingId = if (
            item.shortcutType == ShortcutType.HOME.name ||
            item.shortcutType == ShortcutType.WORK.name
        ) {
            pinnedShortcutDao.getByType(item.shortcutType)?.id ?: 0L
        } else {
            pinnedShortcutDao.observeAll().first().firstOrNull { existing ->
                existing.shortcutType == item.shortcutType &&
                    existing.regionId == item.regionId &&
                    existing.stopId == item.stopId &&
                    existing.label == item.label
            }?.id ?: 0L
        }
        pinnedShortcutDao.upsert(
            PinnedShortcutEntity(
                id = existingId,
                shortcutType = item.shortcutType,
                label = item.label,
                regionId = item.regionId,
                stopId = item.stopId,
                stopName = item.stopName,
                lat = item.lat,
                lon = item.lon,
            ),
        )
    }

    override suspend fun getPinnedRoutes(): List<BackupPinnedRoute> {
        val db = appMetaDatabase.openHelper.readableDatabase
        val result = mutableListOf<BackupPinnedRoute>()
        db.query(
            "SELECT region_id, origin_type, origin_id, origin_label, origin_lat, origin_lon, " +
                "dest_type, dest_id, dest_label, dest_lat, dest_lon, created_at_epoch_ms " +
                "FROM pinned_routes ORDER BY created_at_epoch_ms DESC, id DESC",
        ).use { cursor ->
            while (cursor.moveToNext()) {
                result += BackupPinnedRoute(
                    regionId = cursor.getString(0),
                    originType = cursor.getString(1),
                    originId = cursor.getString(2),
                    originLabel = cursor.getString(3),
                    originLat = cursor.getDouble(4),
                    originLon = cursor.getDouble(5),
                    destType = cursor.getString(6),
                    destId = cursor.getString(7),
                    destLabel = cursor.getString(8),
                    destLat = cursor.getDouble(9),
                    destLon = cursor.getDouble(10),
                    createdAtEpochMs = cursor.getLong(11),
                )
            }
        }
        return result
    }

    override suspend fun upsertPinnedRoute(item: BackupPinnedRoute) {
        pinnedRouteDao.upsert(
            PinnedRouteEntity(
                id = 0L,
                regionId = item.regionId,
                originType = item.originType,
                originId = item.originId,
                originLabel = item.originLabel,
                originLat = item.originLat,
                originLon = item.originLon,
                destType = item.destType,
                destId = item.destId,
                destLabel = item.destLabel,
                destLat = item.destLat,
                destLon = item.destLon,
                createdAtEpochMs = if (item.createdAtEpochMs > 0L) item.createdAtEpochMs else System.currentTimeMillis(),
            ),
        )
    }

    override suspend fun getStarredTrips(): List<BackupStarredTrip> =
        starredTripsStore.getAll().map { trip ->
            BackupStarredTrip(
                id = trip.id,
                regionId = trip.regionId,
                routeShortName = trip.routeShortName,
                routeType = trip.routeType.name,
                headsign = trip.headsign,
                boardStopId = trip.boardStopId,
                boardStopName = trip.boardStopName,
                scheduledDepartureSec = trip.scheduledDepartureSec,
            )
        }

    override suspend fun upsertStarredTrip(item: BackupStarredTrip) {
        val routeType = runCatching { RouteType.valueOf(item.routeType) }.getOrDefault(RouteType.BUS)
        starredTripsStore.add(
            StarredTrip(
                id = item.id,
                regionId = item.regionId,
                routeShortName = item.routeShortName,
                routeType = routeType,
                headsign = item.headsign,
                boardStopId = item.boardStopId,
                boardStopName = item.boardStopName,
                scheduledDepartureSec = item.scheduledDepartureSec.coerceAtLeast(0),
            ),
        )
    }

    override suspend fun getTransitPasses(): List<BackupTransitPass> =
        passStorage.getAll().map { pass ->
            BackupTransitPass(
                id = pass.id,
                name = pass.name,
                expiryDateIso = pass.expiryDate.toString(),
            )
        }

    override suspend fun upsertTransitPass(item: BackupTransitPass) {
        val expiry = runCatching { LocalDate.parse(item.expiryDateIso) }.getOrNull() ?: return
        val existingMediaPath = passStorage.getAll().firstOrNull { it.id == item.id }?.mediaPath
        passStorage.upsert(
            TransitPass(
                id = item.id,
                name = item.name,
                expiryDate = expiry,
                mediaPath = existingMediaPath,
            ),
        )
    }

    override suspend fun getUserPreferences(): BackupUserPreferences? {
        val settings = userPreferencesDao.get()?.toAppSettings() ?: return null
        return BackupUserPreferences(
            activeRegionId = settings.activeRegionId,
            wifiOnlyUpdates = settings.wifiOnlyUpdates,
            autoUpdateEnabled = settings.autoUpdateEnabled,
            showEstimatedVehicles = settings.showEstimatedVehicles,
            wheelchairAccessibleOnly = settings.wheelchairAccessibleOnly,
            bikesOnly = settings.bikesOnly,
            lessWalking = settings.lessWalking,
            largeDepartureTimes = settings.largeDepartureTimes,
            expiryWarningDays = settings.expiryWarningDays,
            themeMode = settings.themeMode,
            dynamicColor = settings.dynamicColor,
            appLanguage = settings.appLanguage,
            maxTransfers = settings.maxTransfers,
            minTransferTimeSec = settings.minTransferTimeSec,
            walkingSpeedMps = settings.walkingSpeedMps,
            searchBarAtBottom = settings.searchBarAtBottom,
            includeWalkingTime = settings.includeWalkingTime,
        )
    }

    override suspend fun saveUserPreferences(prefs: BackupUserPreferences) {
        val currentActive = userPreferencesDao.get()?.activeRegionId
        val settings = AppSettings(
            activeRegionId = prefs.activeRegionId ?: currentActive,
            wifiOnlyUpdates = prefs.wifiOnlyUpdates,
            autoUpdateEnabled = prefs.autoUpdateEnabled,
            showEstimatedVehicles = prefs.showEstimatedVehicles,
            wheelchairAccessibleOnly = prefs.wheelchairAccessibleOnly,
            bikesOnly = prefs.bikesOnly,
            lessWalking = prefs.lessWalking,
            largeDepartureTimes = prefs.largeDepartureTimes,
            expiryWarningDays = prefs.expiryWarningDays,
            themeMode = prefs.themeMode,
            dynamicColor = prefs.dynamicColor,
            appLanguage = prefs.appLanguage,
            maxTransfers = prefs.maxTransfers,
            minTransferTimeSec = prefs.minTransferTimeSec,
            walkingSpeedMps = prefs.walkingSpeedMps,
            searchBarAtBottom = prefs.searchBarAtBottom,
            includeWalkingTime = prefs.includeWalkingTime,
        )
        userPreferencesDao.upsert(UserPreferencesEntity.fromAppSettings(settings))
    }
}

/**
 * Versioned JSON backup & restore manager for Spojka user data (favorites, Home/Work shortcuts,
 * pinned routes, starred trips, transit passes, and preferences).
 */
class SpojkaBackupManager(
    private val dataSource: SpojkaBackupDataSource,
    private val clockMs: () -> Long = System::currentTimeMillis,
) {
    private val json = Json {
        prettyPrint = true
        ignoreUnknownKeys = true
        encodeDefaults = true
        coerceInputValues = true
    }

    suspend fun exportPayload(): SpojkaBackupPayload = SpojkaBackupPayload(
        version = CURRENT_VERSION,
        exportedAtEpochMs = clockMs(),
        favoriteStops = dataSource.getFavoriteStops(),
        pinnedShortcuts = dataSource.getPinnedShortcuts(),
        pinnedRoutes = dataSource.getPinnedRoutes(),
        starredTrips = dataSource.getStarredTrips(),
        transitPasses = dataSource.getTransitPasses(),
        userPreferences = dataSource.getUserPreferences(),
    )

    suspend fun exportJson(): BackupExportResult {
        val payload = exportPayload()
        val encoded = json.encodeToString(SpojkaBackupPayload.serializer(), payload)
        val count = payload.favoriteStops.size +
            payload.pinnedShortcuts.size +
            payload.pinnedRoutes.size +
            payload.starredTrips.size +
            payload.transitPasses.size +
            (if (payload.userPreferences != null) 1 else 0)
        return BackupExportResult(json = encoded, totalItemCount = count)
    }

    suspend fun importJson(rawJson: String): BackupRestoreSummary {
        require(rawJson.isNotBlank()) { "Backup file is empty." }
        val payload = json.decodeFromString(SpojkaBackupPayload.serializer(), rawJson)
        require(payload.version in 1..CURRENT_VERSION) {
            "Unsupported backup version: ${payload.version}"
        }

        var favCount = 0
        payload.favoriteStops.forEach { fav ->
            if (fav.regionId.isNotBlank() && fav.stopId.isNotBlank()) {
                dataSource.upsertFavoriteStop(fav)
                favCount++
            }
        }

        var shortcutCount = 0
        payload.pinnedShortcuts.forEach { shortcut ->
            if (shortcut.regionId.isNotBlank() && shortcut.stopId.isNotBlank()) {
                dataSource.upsertPinnedShortcut(shortcut)
                shortcutCount++
            }
        }

        var routeCount = 0
        payload.pinnedRoutes.forEach { route ->
            if (route.regionId.isNotBlank() && route.originId.isNotBlank() && route.destId.isNotBlank()) {
                dataSource.upsertPinnedRoute(route)
                routeCount++
            }
        }

        var starredCount = 0
        // Iterate in reverse so the original top-of-list order is preserved when prepending via add()
        payload.starredTrips.asReversed().forEach { trip ->
            if (trip.id.isNotBlank() && trip.regionId.isNotBlank() && trip.boardStopId.isNotBlank()) {
                dataSource.upsertStarredTrip(trip)
                starredCount++
            }
        }

        var passCount = 0
        payload.transitPasses.forEach { pass ->
            if (pass.name.isNotBlank() && runCatching { LocalDate.parse(pass.expiryDateIso) }.isSuccess) {
                dataSource.upsertTransitPass(pass)
                passCount++
            }
        }

        val prefsRestored = payload.userPreferences?.let { prefs ->
            dataSource.saveUserPreferences(prefs)
            true
        } ?: false

        return BackupRestoreSummary(
            favoriteStopsCount = favCount,
            pinnedShortcutsCount = shortcutCount,
            pinnedRoutesCount = routeCount,
            starredTripsCount = starredCount,
            transitPassesCount = passCount,
            preferencesRestored = prefsRestored,
        )
    }

    companion object {
        const val CURRENT_VERSION = 1

        fun defaultBackupFileName(date: LocalDate = LocalDate.now()): String =
            "spojka-zaloha-$date.json"
    }
}
