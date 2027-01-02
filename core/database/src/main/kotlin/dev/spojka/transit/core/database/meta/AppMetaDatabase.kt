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
        CommuteWatchEntity::class,
    ],
    version = 8,
    exportSchema = false,
)
abstract class AppMetaDatabase : RoomDatabase() {
    abstract fun installedRegionDao(): InstalledRegionDao
    abstract fun favoriteStopDao(): FavoriteStopDao
    abstract fun pinnedShortcutDao(): PinnedShortcutDao
    abstract fun pinnedRouteDao(): PinnedRouteDao
    abstract fun searchHistoryDao(): SearchHistoryDao
    abstract fun userPreferencesDao(): UserPreferencesDao
    abstract fun commuteWatchDao(): CommuteWatchDao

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

        internal const val CREATE_COMMUTE_WATCHES_TABLE_SQL =
            "CREATE TABLE IF NOT EXISTS `commute_watches` (" +
                "`pinned_route_id` INTEGER NOT NULL, " +
                "`region_id` TEXT NOT NULL, " +
                "`label` TEXT NOT NULL, " +
                "`departure_minutes_of_day` INTEGER NOT NULL, " +
                "`days_of_week_mask` INTEGER NOT NULL, " +
                "`lead_minutes` INTEGER NOT NULL, " +
                "`delay_threshold_minutes` INTEGER NOT NULL, " +
                "`enabled` INTEGER NOT NULL, " +
                "`last_notified_date_iso` TEXT, " +
                "PRIMARY KEY(`pinned_route_id`))"

        internal const val CREATE_COMMUTE_WATCHES_INDEX_SQL =
            "CREATE INDEX IF NOT EXISTS `index_commute_watches_region_id` " +
                "ON `commute_watches` (`region_id`)"

        internal const val ADD_SEARCH_BAR_AT_BOTTOM_SQL =
            "ALTER TABLE `user_preferences` ADD COLUMN `search_bar_at_bottom` INTEGER NOT NULL DEFAULT 1"

        internal const val RESET_SEARCH_BAR_DEFAULT_TOP_SQL =
            "UPDATE `user_preferences` SET `search_bar_at_bottom` = 0"

        internal const val ADD_INCLUDE_WALKING_TIME_SQL =
            "ALTER TABLE `user_preferences` ADD COLUMN `include_walking_time` INTEGER NOT NULL DEFAULT 0"

        internal const val ADD_BIKES_ONLY_SQL =
            "ALTER TABLE `user_preferences` ADD COLUMN `bikes_only` INTEGER NOT NULL DEFAULT 0"

        internal const val ADD_LESS_WALKING_SQL =
            "ALTER TABLE `user_preferences` ADD COLUMN `less_walking` INTEGER NOT NULL DEFAULT 0"

        internal const val ADD_LARGE_DEPARTURE_TIMES_SQL =
            "ALTER TABLE `user_preferences` ADD COLUMN `large_departure_times` INTEGER NOT NULL DEFAULT 0"

        val MIGRATION_1_2: Migration = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(CREATE_PINNED_ROUTES_TABLE_SQL)
                db.execSQL(CREATE_PINNED_ROUTES_INDEX_SQL)
            }
        }

        val MIGRATION_2_3: Migration = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(CREATE_COMMUTE_WATCHES_TABLE_SQL)
                db.execSQL(CREATE_COMMUTE_WATCHES_INDEX_SQL)
            }
        }

        val MIGRATION_3_4: Migration = object : Migration(3, 4) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(ADD_SEARCH_BAR_AT_BOTTOM_SQL)
            }
        }

        val MIGRATION_4_5: Migration = object : Migration(4, 5) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(RESET_SEARCH_BAR_DEFAULT_TOP_SQL)
            }
        }

        val MIGRATION_5_6: Migration = object : Migration(5, 6) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(ADD_INCLUDE_WALKING_TIME_SQL)
            }
        }

        val MIGRATION_6_7: Migration = object : Migration(6, 7) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(ADD_BIKES_ONLY_SQL)
            }
        }

        val MIGRATION_7_8: Migration = object : Migration(7, 8) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(ADD_LESS_WALKING_SQL)
                db.execSQL(ADD_LARGE_DEPARTURE_TIMES_SQL)
            }
        }

        fun create(context: Context): AppMetaDatabase =
            Room.databaseBuilder(
                context.applicationContext,
                AppMetaDatabase::class.java,
                DATABASE_NAME,
            )
                .addMigrations(
                    MIGRATION_1_2,
                    MIGRATION_2_3,
                    MIGRATION_3_4,
                    MIGRATION_4_5,
                    MIGRATION_5_6,
                    MIGRATION_6_7,
                    MIGRATION_7_8,
                )
                .build()
    }
}
