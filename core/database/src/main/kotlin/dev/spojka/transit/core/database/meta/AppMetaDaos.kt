package dev.spojka.transit.core.database.meta

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import kotlinx.coroutines.flow.Flow

@Dao
interface InstalledRegionDao {
    @Query("SELECT * FROM installed_regions ORDER BY region_id ASC")
    fun observeAll(): Flow<List<InstalledRegionEntity>>

    @Query("SELECT * FROM installed_regions ORDER BY region_id ASC")
    suspend fun getAll(): List<InstalledRegionEntity>

    @Query("SELECT * FROM installed_regions WHERE region_id = :regionId LIMIT 1")
    suspend fun getById(regionId: String): InstalledRegionEntity?

    @Query("SELECT * FROM installed_regions WHERE is_active = 1 LIMIT 1")
    fun observeActiveRegion(): Flow<InstalledRegionEntity?>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entity: InstalledRegionEntity)

    @Query("UPDATE installed_regions SET is_active = CASE WHEN region_id = :regionId THEN 1 ELSE 0 END")
    suspend fun setActiveRegion(regionId: String)

    @Query("DELETE FROM installed_regions WHERE region_id = :regionId")
    suspend fun deleteById(regionId: String)
}

@Dao
interface FavoriteStopDao {
    @Query("SELECT * FROM favorite_stops ORDER BY sort_order ASC, added_at_epoch_ms DESC")
    fun observeAll(): Flow<List<FavoriteStopEntity>>

    @Query("SELECT * FROM favorite_stops WHERE region_id = :regionId ORDER BY sort_order ASC, added_at_epoch_ms DESC")
    fun observeByRegion(regionId: String): Flow<List<FavoriteStopEntity>>

    @Query("SELECT EXISTS(SELECT 1 FROM favorite_stops WHERE region_id = :regionId AND stop_id = :stopId)")
    fun observeIsFavorite(regionId: String, stopId: String): Flow<Boolean>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entity: FavoriteStopEntity)

    @Query("DELETE FROM favorite_stops WHERE region_id = :regionId AND stop_id = :stopId")
    suspend fun delete(regionId: String, stopId: String)
}

@Dao
interface PinnedShortcutDao {
    @Query("SELECT * FROM pinned_shortcuts ORDER BY id ASC")
    fun observeAll(): Flow<List<PinnedShortcutEntity>>

    @Query("SELECT * FROM pinned_shortcuts WHERE shortcut_type = :type LIMIT 1")
    suspend fun getByType(type: String): PinnedShortcutEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entity: PinnedShortcutEntity): Long

    @Query("DELETE FROM pinned_shortcuts WHERE id = :id")
    suspend fun deleteById(id: Long)
}

@Dao
interface PinnedRouteDao {
    @Query("SELECT * FROM pinned_routes WHERE region_id = :regionId ORDER BY created_at_epoch_ms DESC, id DESC")
    fun observeByRegion(regionId: String): Flow<List<PinnedRouteEntity>>

    @Query(
        "SELECT EXISTS(SELECT 1 FROM pinned_routes " +
            "WHERE region_id = :regionId AND origin_id = :originId AND dest_id = :destId)"
    )
    fun observeIsPinned(regionId: String, originId: String, destId: String): Flow<Boolean>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entity: PinnedRouteEntity): Long

    @Query("DELETE FROM pinned_routes WHERE id = :id")
    suspend fun deleteById(id: Long)

    @Query(
        "DELETE FROM pinned_routes " +
            "WHERE region_id = :regionId AND origin_id = :originId AND dest_id = :destId"
    )
    suspend fun deleteMatching(regionId: String, originId: String, destId: String)
}

@Dao
interface CommuteWatchDao {
    @Query("SELECT * FROM commute_watches ORDER BY departure_minutes_of_day ASC, pinned_route_id ASC")
    fun observeAll(): Flow<List<CommuteWatchEntity>>

    @Query("SELECT * FROM commute_watches WHERE region_id = :regionId ORDER BY departure_minutes_of_day ASC, pinned_route_id ASC")
    fun observeByRegion(regionId: String): Flow<List<CommuteWatchEntity>>

    @Query("SELECT * FROM commute_watches WHERE enabled = 1 ORDER BY departure_minutes_of_day ASC, pinned_route_id ASC")
    suspend fun getAllEnabled(): List<CommuteWatchEntity>

    @Query("SELECT * FROM commute_watches WHERE pinned_route_id = :pinnedRouteId LIMIT 1")
    suspend fun getByRouteId(pinnedRouteId: Long): CommuteWatchEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entity: CommuteWatchEntity)

    @Query("UPDATE commute_watches SET last_notified_date_iso = :dateIso WHERE pinned_route_id = :pinnedRouteId")
    suspend fun updateLastNotified(pinnedRouteId: Long, dateIso: String)

    @Query("DELETE FROM commute_watches WHERE pinned_route_id = :pinnedRouteId")
    suspend fun deleteByRouteId(pinnedRouteId: Long)
}

@Dao
interface SearchHistoryDao {
    @Query(
        "SELECT * FROM search_history WHERE region_id = :regionId " +
            "ORDER BY searched_at_epoch_ms DESC LIMIT :limit"
    )
    fun observeRecent(regionId: String, limit: Int = 20): Flow<List<SearchHistoryEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(entity: SearchHistoryEntity): Long

    @Query("DELETE FROM search_history WHERE id = :id")
    suspend fun deleteById(id: Long)

    @Query("DELETE FROM search_history WHERE region_id = :regionId")
    suspend fun clearForRegion(regionId: String)

    @Query("DELETE FROM search_history WHERE id NOT IN (SELECT id FROM search_history ORDER BY searched_at_epoch_ms DESC LIMIT :keepCount)")
    suspend fun trimTo(keepCount: Int = 100)
}

@Dao
interface UserPreferencesDao {
    @Query("SELECT * FROM user_preferences WHERE id = ${UserPreferencesEntity.SINGLETON_ID} LIMIT 1")
    fun observe(): Flow<UserPreferencesEntity?>

    @Query("SELECT * FROM user_preferences WHERE id = ${UserPreferencesEntity.SINGLETON_ID} LIMIT 1")
    suspend fun get(): UserPreferencesEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entity: UserPreferencesEntity)

    @Transaction
    suspend fun updateWifiOnly(wifiOnly: Boolean) {
        val current = get() ?: UserPreferencesEntity()
        upsert(current.copy(wifiOnlyUpdates = wifiOnly))
    }

    @Transaction
    suspend fun updateActiveRegion(regionId: String?) {
        val current = get() ?: UserPreferencesEntity()
        upsert(current.copy(activeRegionId = regionId))
    }

    @Transaction
    suspend fun updateSettings(transform: (AppSettings) -> AppSettings) {
        val current = (get() ?: UserPreferencesEntity()).toAppSettings()
        upsert(UserPreferencesEntity.fromAppSettings(transform(current)))
    }
}
