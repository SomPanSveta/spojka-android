package dev.spojka.transit.core.database.meta

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import dev.spojka.transit.core.model.FavoriteStop
import dev.spojka.transit.core.model.InstalledRegionInfo
import dev.spojka.transit.core.model.PinnedRoute
import dev.spojka.transit.core.model.PinnedShortcut
import dev.spojka.transit.core.model.SearchHistoryEntry
import dev.spojka.transit.core.model.ShortcutType
import dev.spojka.transit.core.model.UserPreferences

@Entity(tableName = "installed_regions")
data class InstalledRegionEntity(
    @PrimaryKey
    @ColumnInfo(name = "region_id")
    val regionId: String,
    @ColumnInfo(name = "version")
    val version: String,
    @ColumnInfo(name = "db_path")
    val dbPath: String,
    @ColumnInfo(name = "schema_version")
    val schemaVersion: Int,
    @ColumnInfo(name = "valid_from")
    val validFrom: Int,
    @ColumnInfo(name = "valid_to")
    val validTo: Int,
    @ColumnInfo(name = "installed_at_epoch_ms")
    val installedAtEpochMs: Long,
    @ColumnInfo(name = "source_etag")
    val sourceEtag: String?,
    @ColumnInfo(name = "source_last_modified")
    val sourceLastModified: String?,
    @ColumnInfo(name = "source_content_length")
    val sourceContentLength: Long?,
    @ColumnInfo(name = "db_sha256")
    val dbSha256: String?,
    @ColumnInfo(name = "size_bytes")
    val sizeBytes: Long,
    @ColumnInfo(name = "is_active")
    val isActive: Boolean,
) {
    fun toModel(): InstalledRegionInfo = InstalledRegionInfo(
        regionId = regionId,
        version = version,
        dbPath = dbPath,
        schemaVersion = schemaVersion,
        validFrom = validFrom,
        validTo = validTo,
        installedAtEpochMs = installedAtEpochMs,
        sourceEtag = sourceEtag,
        sourceLastModified = sourceLastModified,
        sourceContentLength = sourceContentLength,
        dbSha256 = dbSha256,
        sizeBytes = sizeBytes,
        isActive = isActive,
    )

    companion object {
        fun fromModel(model: InstalledRegionInfo): InstalledRegionEntity = InstalledRegionEntity(
            regionId = model.regionId,
            version = model.version,
            dbPath = model.dbPath,
            schemaVersion = model.schemaVersion,
            validFrom = model.validFrom,
            validTo = model.validTo,
            installedAtEpochMs = model.installedAtEpochMs,
            sourceEtag = model.sourceEtag,
            sourceLastModified = model.sourceLastModified,
            sourceContentLength = model.sourceContentLength,
            dbSha256 = model.dbSha256,
            sizeBytes = model.sizeBytes,
            isActive = model.isActive,
        )
    }
}

@Entity(
    tableName = "favorite_stops",
    primaryKeys = ["region_id", "stop_id"],
)
data class FavoriteStopEntity(
    @ColumnInfo(name = "region_id")
    val regionId: String,
    @ColumnInfo(name = "stop_id")
    val stopId: String,
    @ColumnInfo(name = "stop_name")
    val stopName: String,
    @ColumnInfo(name = "lat")
    val lat: Double,
    @ColumnInfo(name = "lon")
    val lon: Double,
    @ColumnInfo(name = "sort_order")
    val sortOrder: Int = 0,
    @ColumnInfo(name = "added_at_epoch_ms")
    val addedAtEpochMs: Long = System.currentTimeMillis(),
) {
    fun toModel(): FavoriteStop = FavoriteStop(
        regionId = regionId,
        stopId = stopId,
        stopName = stopName,
        lat = lat,
        lon = lon,
        sortOrder = sortOrder,
        addedAtEpochMs = addedAtEpochMs,
    )
}

@Entity(
    tableName = "pinned_shortcuts",
    indices = [Index(value = ["shortcut_type"])],
)
data class PinnedShortcutEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0L,
    @ColumnInfo(name = "shortcut_type")
    val shortcutType: String,
    @ColumnInfo(name = "label")
    val label: String,
    @ColumnInfo(name = "region_id")
    val regionId: String,
    @ColumnInfo(name = "stop_id")
    val stopId: String,
    @ColumnInfo(name = "stop_name")
    val stopName: String,
    @ColumnInfo(name = "lat")
    val lat: Double,
    @ColumnInfo(name = "lon")
    val lon: Double,
) {
    fun toModel(): PinnedShortcut = PinnedShortcut(
        id = id,
        type = runCatching { ShortcutType.valueOf(shortcutType) }.getOrDefault(ShortcutType.CUSTOM),
        label = label,
        regionId = regionId,
        stopId = stopId,
        stopName = stopName,
        lat = lat,
        lon = lon,
    )
}

@Entity(
    tableName = "pinned_routes",
    indices = [
        Index(
            name = "index_pinned_routes_region_origin_dest",
            value = ["region_id", "origin_id", "dest_id"],
            unique = true,
        ),
    ],
)
data class PinnedRouteEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0L,
    @ColumnInfo(name = "region_id")
    val regionId: String,
    @ColumnInfo(name = "origin_type")
    val originType: String,
    @ColumnInfo(name = "origin_id")
    val originId: String,
    @ColumnInfo(name = "origin_label")
    val originLabel: String,
    @ColumnInfo(name = "origin_lat")
    val originLat: Double,
    @ColumnInfo(name = "origin_lon")
    val originLon: Double,
    @ColumnInfo(name = "dest_type")
    val destType: String,
    @ColumnInfo(name = "dest_id")
    val destId: String,
    @ColumnInfo(name = "dest_label")
    val destLabel: String,
    @ColumnInfo(name = "dest_lat")
    val destLat: Double,
    @ColumnInfo(name = "dest_lon")
    val destLon: Double,
    @ColumnInfo(name = "created_at_epoch_ms")
    val createdAtEpochMs: Long = System.currentTimeMillis(),
) {
    fun toModel(): PinnedRoute = PinnedRoute(
        id = id,
        regionId = regionId,
        originType = originType,
        originId = originId,
        originLabel = originLabel,
        originLat = originLat,
        originLon = originLon,
        destType = destType,
        destId = destId,
        destLabel = destLabel,
        destLat = destLat,
        destLon = destLon,
        createdAtEpochMs = createdAtEpochMs,
    )

    companion object {
        fun fromModel(model: PinnedRoute): PinnedRouteEntity = PinnedRouteEntity(
            id = model.id,
            regionId = model.regionId,
            originType = model.originType,
            originId = model.originId,
            originLabel = model.originLabel,
            originLat = model.originLat,
            originLon = model.originLon,
            destType = model.destType,
            destId = model.destId,
            destLabel = model.destLabel,
            destLat = model.destLat,
            destLon = model.destLon,
            createdAtEpochMs = if (model.createdAtEpochMs > 0L) model.createdAtEpochMs else System.currentTimeMillis(),
        )
    }
}

@Entity(
    tableName = "commute_watches",
    indices = [
        Index(
            name = "index_commute_watches_region_id",
            value = ["region_id"],
        ),
    ],
)
data class CommuteWatchEntity(
    @PrimaryKey
    @ColumnInfo(name = "pinned_route_id")
    val pinnedRouteId: Long,
    @ColumnInfo(name = "region_id")
    val regionId: String,
    @ColumnInfo(name = "label")
    val label: String,
    @ColumnInfo(name = "departure_minutes_of_day")
    val departureMinutesOfDay: Int,
    @ColumnInfo(name = "days_of_week_mask")
    val daysOfWeekMask: Int = WEEKDAYS_MASK,
    @ColumnInfo(name = "lead_minutes")
    val leadMinutes: Int = 20,
    @ColumnInfo(name = "delay_threshold_minutes")
    val delayThresholdMinutes: Int = 4,
    @ColumnInfo(name = "enabled")
    val enabled: Boolean = true,
    @ColumnInfo(name = "last_notified_date_iso")
    val lastNotifiedDateIso: String? = null,
) {
    companion object {
        const val DAY_MON: Int = 1
        const val DAY_TUE: Int = 2
        const val DAY_WED: Int = 4
        const val DAY_THU: Int = 8
        const val DAY_FRI: Int = 16
        const val DAY_SAT: Int = 32
        const val DAY_SUN: Int = 64
        const val WEEKDAYS_MASK: Int = DAY_MON or DAY_TUE or DAY_WED or DAY_THU or DAY_FRI
    }
}

@Entity(
    tableName = "search_history",
    indices = [Index(value = ["region_id", "searched_at_epoch_ms"])],
)
data class SearchHistoryEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0L,
    @ColumnInfo(name = "region_id")
    val regionId: String,
    @ColumnInfo(name = "query")
    val query: String,
    @ColumnInfo(name = "stop_id")
    val stopId: String?,
    @ColumnInfo(name = "stop_name")
    val stopName: String?,
    @ColumnInfo(name = "searched_at_epoch_ms")
    val searchedAtEpochMs: Long,
) {
    fun toModel(): SearchHistoryEntry = SearchHistoryEntry(
        id = id,
        regionId = regionId,
        query = query,
        stopId = stopId,
        stopName = stopName,
        searchedAtEpochMs = searchedAtEpochMs,
    )
}

/**
 * Full persisted user & app settings stored in `app_meta.db`.
 */
data class AppSettings(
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

@Entity(tableName = "user_preferences")
data class UserPreferencesEntity(
    @PrimaryKey
    val id: Int = SINGLETON_ID,
    @ColumnInfo(name = "active_region_id")
    val activeRegionId: String? = null,
    @ColumnInfo(name = "wifi_only_updates")
    val wifiOnlyUpdates: Boolean = true,
    @ColumnInfo(name = "auto_update_enabled")
    val autoUpdateEnabled: Boolean = true,
    @ColumnInfo(name = "show_estimated_vehicles")
    val showEstimatedVehicles: Boolean = true,
    @ColumnInfo(name = "wheelchair_accessible_only")
    val wheelchairAccessibleOnly: Boolean = false,
    @ColumnInfo(name = "expiry_warning_days")
    val expiryWarningDays: Int = 3,
    @ColumnInfo(name = "theme_mode")
    val themeMode: String = "SYSTEM",
    @ColumnInfo(name = "dynamic_color")
    val dynamicColor: Boolean = false,
    @ColumnInfo(name = "app_language")
    val appLanguage: String = "SYSTEM",
    @ColumnInfo(name = "max_transfers")
    val maxTransfers: Int = 3,
    @ColumnInfo(name = "min_transfer_time_sec")
    val minTransferTimeSec: Int = 180,
    @ColumnInfo(name = "walking_speed_mps")
    val walkingSpeedMps: Double = 1.35,
    @ColumnInfo(name = "search_bar_at_bottom", defaultValue = "1")
    val searchBarAtBottom: Boolean = false,
    @ColumnInfo(name = "include_walking_time", defaultValue = "0")
    val includeWalkingTime: Boolean = false,
    @ColumnInfo(name = "bikes_only", defaultValue = "0")
    val bikesOnly: Boolean = false,
    @ColumnInfo(name = "less_walking", defaultValue = "0")
    val lessWalking: Boolean = false,
    @ColumnInfo(name = "large_departure_times", defaultValue = "0")
    val largeDepartureTimes: Boolean = false,
) {
    fun toModel(): UserPreferences = UserPreferences(
        activeRegionId = activeRegionId,
        wifiOnlyUpdates = wifiOnlyUpdates,
        autoUpdateEnabled = autoUpdateEnabled,
        showEstimatedVehicles = showEstimatedVehicles,
        wheelchairAccessibleOnly = wheelchairAccessibleOnly,
        bikesOnly = bikesOnly,
        lessWalking = lessWalking,
        largeDepartureTimes = largeDepartureTimes,
        expiryWarningDays = expiryWarningDays,
    )

    fun toAppSettings(): AppSettings = AppSettings(
        activeRegionId = activeRegionId,
        wifiOnlyUpdates = wifiOnlyUpdates,
        autoUpdateEnabled = autoUpdateEnabled,
        showEstimatedVehicles = showEstimatedVehicles,
        wheelchairAccessibleOnly = wheelchairAccessibleOnly,
        bikesOnly = bikesOnly,
        lessWalking = lessWalking,
        largeDepartureTimes = largeDepartureTimes,
        expiryWarningDays = expiryWarningDays,
        themeMode = themeMode,
        dynamicColor = dynamicColor,
        appLanguage = appLanguage,
        maxTransfers = maxTransfers,
        minTransferTimeSec = minTransferTimeSec,
        walkingSpeedMps = walkingSpeedMps,
        searchBarAtBottom = searchBarAtBottom,
        includeWalkingTime = includeWalkingTime,
    )

    companion object {
        const val SINGLETON_ID = 1

        fun fromModel(model: UserPreferences): UserPreferencesEntity = UserPreferencesEntity(
            id = SINGLETON_ID,
            activeRegionId = model.activeRegionId,
            wifiOnlyUpdates = model.wifiOnlyUpdates,
            autoUpdateEnabled = model.autoUpdateEnabled,
            showEstimatedVehicles = model.showEstimatedVehicles,
            wheelchairAccessibleOnly = model.wheelchairAccessibleOnly,
            bikesOnly = model.bikesOnly,
            lessWalking = model.lessWalking,
            largeDepartureTimes = model.largeDepartureTimes,
            expiryWarningDays = model.expiryWarningDays,
        )

        fun fromAppSettings(settings: AppSettings): UserPreferencesEntity = UserPreferencesEntity(
            id = SINGLETON_ID,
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
}
