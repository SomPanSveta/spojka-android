package dev.spoj.transit.core.database.meta

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

/**
 * Room database ONLY for small user/app metadata (`app_meta.db`).
 * Per-region GTFS databases (`region_<id>.db`) NEVER use Room — they are opened read-only
 * via native Android SQLiteDatabase in RegionDatabaseManager to prevent Room identity hash
 * mismatches and enable instant atomic swaps of prebuilt `.db.gz` files.
 */
@Database(
    entities = [
        InstalledRegionEntity::class,
        FavoriteStopEntity::class,
        PinnedShortcutEntity::class,
        SearchHistoryEntity::class,
        UserPreferencesEntity::class,
    ],
    version = 1,
    exportSchema = false,
)
abstract class AppMetaDatabase : RoomDatabase() {
    abstract fun installedRegionDao(): InstalledRegionDao
    abstract fun favoriteStopDao(): FavoriteStopDao
    abstract fun pinnedShortcutDao(): PinnedShortcutDao
    abstract fun searchHistoryDao(): SearchHistoryDao
    abstract fun userPreferencesDao(): UserPreferencesDao

    companion object {
        const val DATABASE_NAME = "app_meta.db"

        fun create(context: Context): AppMetaDatabase =
            Room.databaseBuilder(
                context.applicationContext,
                AppMetaDatabase::class.java,
                DATABASE_NAME,
            )
                .fallbackToDestructiveMigration(dropAllTables = true)
                .build()
    }
}
