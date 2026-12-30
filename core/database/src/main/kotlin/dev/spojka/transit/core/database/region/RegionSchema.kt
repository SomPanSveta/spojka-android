package dev.spojka.transit.core.database.region

/**
 * Canonical schema_version = 1 definition for per-region GTFS SQLite databases (`region_<id>.db`).
 * Must stay 100% identical to `transit-data-pipeline/scripts/gtfs_to_sqlite.py`.
 */
object RegionSchema {
    const val SCHEMA_VERSION: Int = 1

    const val PRAGMA_PAGE_SIZE = "PRAGMA page_size = 4096"
    const val PRAGMA_USER_VERSION = "PRAGMA user_version = $SCHEMA_VERSION"
    const val PRAGMA_JOURNAL_DELETE = "PRAGMA journal_mode = DELETE"
    const val PRAGMA_SYNCHRONOUS_OFF = "PRAGMA synchronous = OFF"
    const val PRAGMA_TEMP_STORE_MEMORY = "PRAGMA temp_store = MEMORY"
    const val PRAGMA_CACHE_SIZE_BULK = "PRAGMA cache_size = -64000"

    val TABLE_DDL: List<String> = listOf(
        """
        CREATE TABLE IF NOT EXISTS feed_meta (
            key TEXT PRIMARY KEY,
            value TEXT NOT NULL
        )
        """.trimIndent(),
        """
        CREATE TABLE IF NOT EXISTS stops (
            stop_id TEXT PRIMARY KEY,
            stop_name TEXT NOT NULL,
            stop_name_ascii TEXT NOT NULL,
            stop_lat REAL NOT NULL,
            stop_lon REAL NOT NULL,
            location_type INTEGER NOT NULL DEFAULT 0,
            parent_station TEXT,
            platform_code TEXT,
            zone_id TEXT,
            wheelchair_boarding INTEGER NOT NULL DEFAULT 0
        )
        """.trimIndent(),
        """
        CREATE TABLE IF NOT EXISTS routes (
            route_id TEXT PRIMARY KEY,
            agency_id TEXT,
            route_short_name TEXT NOT NULL,
            route_long_name TEXT,
            route_type INTEGER NOT NULL,
            route_color TEXT,
            route_text_color TEXT
        )
        """.trimIndent(),
        """
        CREATE TABLE IF NOT EXISTS trips (
            trip_id TEXT PRIMARY KEY,
            route_id TEXT NOT NULL,
            service_id TEXT NOT NULL,
            trip_headsign TEXT,
            direction_id INTEGER NOT NULL DEFAULT 0,
            block_id TEXT,
            shape_id TEXT,
            wheelchair_accessible INTEGER NOT NULL DEFAULT 0,
            bikes_allowed INTEGER NOT NULL DEFAULT 0
        )
        """.trimIndent(),
        """
        CREATE TABLE IF NOT EXISTS stop_times (
            trip_id TEXT NOT NULL,
            stop_sequence INTEGER NOT NULL,
            stop_id TEXT NOT NULL,
            arrival_sec INTEGER NOT NULL,
            departure_sec INTEGER NOT NULL,
            pickup_type INTEGER NOT NULL DEFAULT 0,
            drop_off_type INTEGER NOT NULL DEFAULT 0,
            shape_dist_traveled REAL,
            PRIMARY KEY (trip_id, stop_sequence)
        ) WITHOUT ROWID
        """.trimIndent(),
        """
        CREATE TABLE IF NOT EXISTS calendar (
            service_id TEXT PRIMARY KEY,
            monday INTEGER NOT NULL,
            tuesday INTEGER NOT NULL,
            wednesday INTEGER NOT NULL,
            thursday INTEGER NOT NULL,
            friday INTEGER NOT NULL,
            saturday INTEGER NOT NULL,
            sunday INTEGER NOT NULL,
            start_date INTEGER NOT NULL,
            end_date INTEGER NOT NULL
        )
        """.trimIndent(),
        """
        CREATE TABLE IF NOT EXISTS calendar_dates (
            service_id TEXT NOT NULL,
            date INTEGER NOT NULL,
            exception_type INTEGER NOT NULL,
            PRIMARY KEY (service_id, date)
        )
        """.trimIndent(),
        """
        CREATE TABLE IF NOT EXISTS shapes (
            shape_id TEXT NOT NULL,
            shape_pt_sequence INTEGER NOT NULL,
            shape_pt_lat REAL NOT NULL,
            shape_pt_lon REAL NOT NULL,
            shape_dist_traveled REAL,
            PRIMARY KEY (shape_id, shape_pt_sequence)
        ) WITHOUT ROWID
        """.trimIndent(),
        """
        CREATE TABLE IF NOT EXISTS transfers (
            from_stop_id TEXT NOT NULL,
            to_stop_id TEXT NOT NULL,
            transfer_type INTEGER NOT NULL DEFAULT 0,
            min_transfer_time INTEGER,
            PRIMARY KEY (from_stop_id, to_stop_id)
        )
        """.trimIndent(),
        """
        CREATE VIRTUAL TABLE IF NOT EXISTS stops_fts USING fts4(
            stop_id,
            stop_name,
            stop_name_ascii,
            notindexed=stop_id,
            tokenize=unicode61
        )
        """.trimIndent(),
    )

    val INDEX_DDL: List<String> = listOf(
        "CREATE INDEX IF NOT EXISTS idx_stop_times_stop_dep ON stop_times(stop_id, departure_sec)",
        "CREATE INDEX IF NOT EXISTS idx_trips_route ON trips(route_id)",
        "CREATE INDEX IF NOT EXISTS idx_trips_service ON trips(service_id)",
        "CREATE INDEX IF NOT EXISTS idx_stops_parent ON stops(parent_station)",
        "CREATE INDEX IF NOT EXISTS idx_stops_geo ON stops(stop_lat, stop_lon)",
        "CREATE INDEX IF NOT EXISTS idx_calendar_dates_date ON calendar_dates(date)",
        "CREATE INDEX IF NOT EXISTS idx_transfers_from ON transfers(from_stop_id)",
    )

    fun regionDbFileName(regionId: String): String = "region_${regionId}.db"
    fun stagingDbFileName(regionId: String): String = "region_${regionId}_staging.db"
}
