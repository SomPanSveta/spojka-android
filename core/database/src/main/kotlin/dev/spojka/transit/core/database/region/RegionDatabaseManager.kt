package dev.spojka.transit.core.database.region

import dev.spojka.transit.core.model.FeedMeta
import dev.spojka.transit.core.model.GtfsDate
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.Closeable
import java.io.File
import java.util.concurrent.ConcurrentHashMap

data class RegionDbValidationResult(
    val isValid: Boolean,
    val errorMessage: String? = null,
    val schemaVersion: Int = 0,
    val stopCount: Int = 0,
    val routeCount: Int = 0,
    val tripCount: Int = 0,
    val stopTimeCount: Int = 0,
    val feedMeta: FeedMeta? = null,
)

/**
 * Manages read-only native SQLiteDatabase handles for per-region GTFS files (`region_<id>.db`).
 *
 * Thread-safe per-region mutex guarantees zero-downtime atomic swaps: readers wait cleanly
 * during the microsecond handle close + file rename, then immediately open the new database file.
 */
class RegionDatabaseManager(
    private val regionsDir: File,
    private val sqlOpener: ReadOnlySqlOpener = AndroidReadOnlySqlOpener,
) : Closeable {

    private val mutexes = ConcurrentHashMap<String, Mutex>()
    private val openHandles = ConcurrentHashMap<String, ReadOnlySqlDatabase>()

    private val _regionUpdates = MutableStateFlow<Map<String, Long>>(emptyMap())
    val regionUpdates: StateFlow<Map<String, Long>> = _regionUpdates.asStateFlow()

    init {
        if (!regionsDir.exists()) {
            regionsDir.mkdirs()
        }
    }

    fun getRegionDbFile(regionId: String): File =
        File(regionsDir, RegionSchema.regionDbFileName(regionId))

    fun isRegionInstalledOnDisk(regionId: String): Boolean {
        val file = getRegionDbFile(regionId)
        return file.exists() && file.length() > 0L
    }

    private fun mutexFor(regionId: String): Mutex =
        mutexes.computeIfAbsent(regionId) { Mutex() }

    /**
     * Runs a read-only query block against [regionId]'s SQLite database under its per-region mutex.
     * Returns null if the region database file is not installed on disk.
     */
    suspend fun <T> withRegionDao(
        regionId: String,
        block: (RegionDao) -> T,
    ): T? = withContext(Dispatchers.IO) {
        mutexFor(regionId).withLock {
            val db = getOrOpenLocked(regionId) ?: return@withLock null
            block(RegionDao(db))
        }
    }

    /**
     * Closes any open handle for [regionId], executes [swapAction] exclusively under the region's
     * mutex (e.g., atomic file rename), and notifies observers via [regionUpdates] if [swapAction] succeeds.
     */
    suspend fun <T> runExclusiveSwap(
        regionId: String,
        swapAction: suspend () -> T,
    ): T = withContext(Dispatchers.IO) {
        mutexFor(regionId).withLock {
            closeLocked(regionId)
            val result = swapAction()
            _regionUpdates.update { current ->
                current + (regionId to System.currentTimeMillis())
            }
            result
        }
    }

    /**
     * Explicitly closes a region database handle (for example before deleting a region).
     */
    suspend fun closeRegion(regionId: String) = withContext(Dispatchers.IO) {
        mutexFor(regionId).withLock {
            closeLocked(regionId)
        }
    }

    /**
     * Validates a candidate staging database file BEFORE swapping it live:
     * checks PRAGMA quick_check == "ok", PRAGMA user_version == 1, and non-empty core tables.
     *
     * Note: Uses `PRAGMA quick_check` instead of `PRAGMA integrity_check` because Android's
     * SQLite (3.42+) invokes virtual-table `xIntegrity` on FTS4 `stops_fts` tables inside
     * read-only connections and fails with "unable to validate the inverted index for FTS4 table"
     * on valid Linux-built prebuilt region databases.
     */
    fun validateRegionDatabaseFile(candidateFile: File): RegionDbValidationResult {
        if (!candidateFile.exists() || candidateFile.length() == 0L) {
            return RegionDbValidationResult(
                isValid = false,
                errorMessage = "Candidate database file does not exist or is empty: ${candidateFile.name}",
            )
        }

        return try {
            sqlOpener.openReadOnly(candidateFile).use { db ->
                val quickCheck = querySingleString(db, "PRAGMA quick_check")
                if (!quickCheck.equals("ok", ignoreCase = true)) {
                    return RegionDbValidationResult(
                        isValid = false,
                        errorMessage = "SQLite quick_check failed: $quickCheck",
                    )
                }

                val userVersion = querySingleInt(db, "PRAGMA user_version")
                if (userVersion != RegionSchema.SCHEMA_VERSION) {
                    return RegionDbValidationResult(
                        isValid = false,
                        errorMessage = "Unsupported schema user_version=$userVersion (expected ${RegionSchema.SCHEMA_VERSION})",
                        schemaVersion = userVersion,
                    )
                }

                val stops = querySingleInt(db, "SELECT COUNT(*) FROM stops")
                val routes = querySingleInt(db, "SELECT COUNT(*) FROM routes")
                val trips = querySingleInt(db, "SELECT COUNT(*) FROM trips")
                val stopTimes = querySingleInt(db, "SELECT COUNT(*) FROM stop_times")

                if (stops <= 0 || routes <= 0 || trips <= 0 || stopTimes <= 0) {
                    return RegionDbValidationResult(
                        isValid = false,
                        errorMessage = "Core GTFS tables must be non-empty (stops=$stops, routes=$routes, trips=$trips, stop_times=$stopTimes)",
                        schemaVersion = userVersion,
                        stopCount = stops,
                        routeCount = routes,
                        tripCount = trips,
                        stopTimeCount = stopTimes,
                    )
                }

                val meta = RegionDao(db).getFeedMeta()
                RegionDbValidationResult(
                    isValid = true,
                    schemaVersion = userVersion,
                    stopCount = stops,
                    routeCount = routes,
                    tripCount = trips,
                    stopTimeCount = stopTimes,
                    feedMeta = meta,
                )
            }
        } catch (t: Throwable) {
            RegionDbValidationResult(
                isValid = false,
                errorMessage = "Failed to validate SQLite file: ${t.message ?: t::class.simpleName}",
            )
        }
    }

    private fun getOrOpenLocked(regionId: String): ReadOnlySqlDatabase? {
        val existing = openHandles[regionId]
        if (existing != null && existing.isOpen) {
            return existing
        }
        val dbFile = getRegionDbFile(regionId)
        if (!dbFile.exists() || dbFile.length() == 0L) {
            return null
        }
        val opened = sqlOpener.openReadOnly(dbFile)
        openHandles[regionId] = opened
        return opened
    }

    private fun closeLocked(regionId: String) {
        val existing = openHandles.remove(regionId)
        runCatching { existing?.close() }
    }

    override fun close() {
        val keys = openHandles.keys.toList()
        for (key in keys) {
            runCatching { openHandles.remove(key)?.close() }
        }
    }

    private fun querySingleString(db: ReadOnlySqlDatabase, sql: String): String? =
        db.rawQuery(sql).use { cursor ->
            if (cursor.moveToNext()) cursor.getString(0) else null
        }

    private fun querySingleInt(db: ReadOnlySqlDatabase, sql: String): Int =
        db.rawQuery(sql).use { cursor ->
            if (cursor.moveToNext()) cursor.getInt(0) else 0
        }
}
