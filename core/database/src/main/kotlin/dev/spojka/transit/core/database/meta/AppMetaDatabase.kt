package dev.spojka.transit.core.database.meta

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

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
        PinnedRouteEntity::class,
        SearchHistoryEntity::class,
        UserPreferencesEntity::class,
    ],
    version = 2,
    exportSchema = false,
)
abstract class AppMetaDatabase : RoomDatabase() {
    abstract fun installedRegionDao(): InstalledRegionDao
    abstract fun favoriteStopDao(): FavoriteStopDao
    abstract fun pinnedShortcutDao(): PinnedShortcutDao
    abstract fun pinnedRouteDao(): PinnedRouteDao
    abstract fun searchHistoryDao(): SearchHistoryDao
    abstract fun userPreferencesDao(): UserPreferencesDao

    companion object {
        const val DATABASE_NAME = "app_meta.db"

        internal const val CREATE_PINNED_ROUTES_TABLE_SQL =
            "CREATE TABLE IF NOT EXISTS `pinned_routes` (" +
                "`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                "`region_id` TEXT NOT NULL, " +
                "`origin_type` TEXT NOT NULL, " +
                "`origin_id` TEXT NOT NULL, " +
                "`origin_label` TEXT NOT NULL, " +
                "`origin_lat` REAL NOT NULL, " +
                "`origin_lon` REAL NOT NULL, " +
                "`dest_type` TEXT NOT NULL, " +
                "`dest_id` TEXT NOT NULL, " +
                "`dest_label` TEXT NOT NULL, " +
                "`dest_lat` REAL NOT NULL, " +
                "`dest_lon` REAL NOT NULL, " +
                "`created_at_epoch_ms` INTEGER NOT NULL)"

        internal const val CREATE_PINNED_ROUTES_INDEX_SQL =
            "CREATE UNIQUE INDEX IF NOT EXISTS `index_pinned_routes_region_origin_dest` " +
                "ON `pinned_routes` (`region_id`, `origin_id`, `dest_id`)"

        val MIGRATION_1_2: Migration = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(CREATE_PINNED_ROUTES_TABLE_SQL)
                db.execSQL(CREATE_PINNED_ROUTES_INDEX_SQL)
            }
        }

        fun create(context: Context): AppMetaDatabase =
            Room.databaseBuilder(
                context.applicationContext,
                AppMetaDatabase::class.java,
                DATABASE_NAME,
            )
                .addMigrations(MIGRATION_1_2)
                .build()
    }
}
