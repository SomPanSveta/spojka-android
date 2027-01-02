package dev.spojka.transit.data.gtfs

import dev.spojka.transit.core.database.meta.InstalledRegionDao
import dev.spojka.transit.core.database.meta.InstalledRegionEntity
import dev.spojka.transit.core.database.region.RegionDatabaseManager
import dev.spojka.transit.core.database.region.RegionDbValidationResult
import dev.spojka.transit.core.database.region.RegionSchema
import dev.spojka.transit.core.model.InstalledRegionInfo
import dev.spojka.transit.core.model.RegionDataStatus
import dev.spojka.transit.core.model.RegionManifest
import dev.spojka.transit.core.model.RegionManifestEntry
import dev.spojka.transit.core.network.ManifestClient
import dev.spojka.transit.core.network.RemoteChangeDetector
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.BufferedInputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.security.MessageDigest
import java.util.concurrent.ConcurrentHashMap
import java.util.zip.GZIPInputStream

data class RegionUpdateProgress(
    val regionId: String,
    val status: RegionDataStatus,
    val stage: String,
    val progressPercent: Int,
    val errorMessage: String? = null,
)

sealed interface RegionUpdateOutcome {
    data class Updated(
        val regionId: String,
        val installedInfo: InstalledRegionInfo,
        val sourceMode: UpdateSourceMode,
    ) : RegionUpdateOutcome

    data class UpToDate(
        val regionId: String,
        val reason: String,
    ) : RegionUpdateOutcome

    data class Failed(
        val regionId: String,
        val message: String,
        val cause: Throwable? = null,
    ) : RegionUpdateOutcome
}

enum class UpdateSourceMode {
    PREBUILT_DB_GZ,
    DIRECT_GTFS_ZIP,
}

/**
 * Orchestrates safe, zero-downtime downloads, SHA-256 verification, decompression/import,
 * SQLite validation, and atomic swaps for per-region GTFS databases.
 *
 * Supports BOTH:
 *  (a) Prebuilt `.db.gz` via `manifest.json` (primary fast path), AND
 *  (b) Direct GTFS `.zip` download + on-device streaming import (fallback & offline-capable path).
 */
class RegionUpdater(
    private val regionRegistry: RegionRegistry,
    private val manifestClient: ManifestClient,
    private val regionDatabaseManager: RegionDatabaseManager,
    private val installedRegionDao: InstalledRegionDao,
    private val stagingDir: File,
    private val gtfsZipImporter: GtfsZipImporter = GtfsZipImporter(),
    private val manifestUrl: String = RegionRegistry.DEFAULT_MANIFEST_URL,
) {
    private val _progress = MutableStateFlow<Map<String, RegionUpdateProgress>>(emptyMap())
    val progress: StateFlow<Map<String, RegionUpdateProgress>> = _progress.asStateFlow()

    private val manifestCacheMutex = Mutex()
    private val regionDownloadMutexes = ConcurrentHashMap<String, Mutex>()
    private var cachedManifestAtMs: Long = 0L
    private var cachedManifest: RegionManifest? = null

    init {
        if (!stagingDir.exists()) {
            stagingDir.mkdirs()
        }
    }

    private suspend fun fetchManifestCached(ttlMs: Long = 60_000L): RegionManifest? =
        manifestCacheMutex.withLock {
            val now = System.currentTimeMillis()
            val hit = cachedManifest
            if (hit != null && (now - cachedManifestAtMs) < ttlMs) {
                return@withLock hit
            }
            val fetched = runCatching { manifestClient.fetchManifest(manifestUrl) }.getOrNull()
            if (fetched != null) {
                cachedManifest = fetched
                cachedManifestAtMs = now
            }
            fetched
        }

    /**
     * Light (~2 KB cached) check against `manifest.json` returning the remote [RegionManifestEntry]
     * when an installed region has a newer prebuilt SQLite snapshot available.
     */
    suspend fun checkAvailableUpdate(regionId: String): RegionManifestEntry? = withContext(Dispatchers.IO) {
        val provider = regionRegistry.getById(regionId) ?: return@withContext null
        val existing = installedRegionDao.getById(regionId) ?: return@withContext null
        if (!regionDatabaseManager.isRegionInstalledOnDisk(regionId)) return@withContext null

        val manifest = fetchManifestCached() ?: return@withContext null
        if (manifest.schemaVersion != RegionSchema.SCHEMA_VERSION) return@withContext null
        val entry = manifest.regions[provider.definition.gtfsSource.prebuiltRegionKey] ?: return@withContext null
        if (existing.dbSha256 != null && existing.dbSha256.equals(entry.dbSha256, ignoreCase = true)) {
            null
        } else {
            entry
        }
    }

    /**
     * Silently updates any installed regions whose prebuilt `dbSha256` differs from `manifest.json`
     * whenever the user is on an unmetered Wi-Fi network (or has allowed mobile-data updates).
     */
    suspend fun silentAutoUpdateInstalledRegions(
        isUnmeteredNetwork: Boolean,
        wifiOnlyPref: Boolean,
        autoUpdateEnabled: Boolean,
    ): List<String> = withContext(Dispatchers.IO) {
        if (!autoUpdateEnabled) return@withContext emptyList()
        if (wifiOnlyPref && !isUnmeteredNetwork) return@withContext emptyList()

        val installed = installedRegionDao.getAll()
        if (installed.isEmpty()) return@withContext emptyList()

        val manifest = fetchManifestCached(ttlMs = 15_000L) ?: return@withContext emptyList()
        if (manifest.schemaVersion != RegionSchema.SCHEMA_VERSION) return@withContext emptyList()

        val updatedIds = mutableListOf<String>()
        for (reg in installed) {
            val provider = regionRegistry.getById(reg.regionId) ?: continue
            val entry = manifest.regions[provider.definition.gtfsSource.prebuiltRegionKey] ?: continue
            val isSameSha = reg.dbSha256 != null &&
                reg.dbSha256.equals(entry.dbSha256, ignoreCase = true) &&
                regionDatabaseManager.isRegionInstalledOnDisk(reg.regionId)
            if (isSameSha) continue

            val outcome = installOrUpdateFromManifestEntry(reg.regionId, entry, force = false)
            if (outcome is RegionUpdateOutcome.Updated) {
                updatedIds.add(reg.regionId)
            }
        }
        updatedIds
    }

    /**
     * Installs or updates [regionId]. Tries prebuilt `.db.gz` from [manifestUrl] first,
     * falling back to direct GTFS ZIP streaming import if the manifest or region entry is unavailable.
     */
    suspend fun installOrUpdate(
        regionId: String,
        force: Boolean = false,
        preferDirectZip: Boolean = false,
    ): RegionUpdateOutcome {
        val provider = regionRegistry.getById(regionId)
            ?: return RegionUpdateOutcome.Failed(regionId, "Unknown region: $regionId")

        val regionMutex = regionDownloadMutexes.computeIfAbsent(regionId) { Mutex() }
        return regionMutex.withLock {
            var prebuiltError: String? = null
            if (!preferDirectZip) {
                val manifestResult = fetchManifestCached(ttlMs = 15_000L)
                val entry = manifestResult?.regions?.get(provider.definition.gtfsSource.prebuiltRegionKey)
                if (entry != null && manifestResult.schemaVersion == RegionSchema.SCHEMA_VERSION) {
                    val prebuiltOutcome = installOrUpdateFromManifestEntry(regionId, entry, force)
                    if (prebuiltOutcome !is RegionUpdateOutcome.Failed) {
                        return@withLock prebuiltOutcome
                    }
                    prebuiltError = prebuiltOutcome.message
                }
            }

            val directOutcome = installOrUpdateFromDirectGtfs(regionId, force)
            if (directOutcome is RegionUpdateOutcome.Failed && !prebuiltError.isNullOrBlank()) {
                val combined = "Prebuilt: $prebuiltError | ZIP: ${directOutcome.message}"
                emitProgress(regionId, RegionDataStatus.ERROR, "failed", 0, combined)
                return@withLock directOutcome.copy(message = combined)
            }
            directOutcome
        }
    }

    /**
     * Downloads a prebuilt `.db.gz` described by [entry], verifies SHA-256, decompresses into
     * `cache/staging/`, validates SQLite integrity & schema_version == 1, and atomically swaps it live.
     */
    suspend fun installOrUpdateFromManifestEntry(
        regionId: String,
        entry: RegionManifestEntry,
        force: Boolean = false,
    ): RegionUpdateOutcome = withContext(Dispatchers.IO) {
        val existing = installedRegionDao.getById(regionId)
        if (!force &&
            existing != null &&
            existing.dbSha256 != null &&
            existing.dbSha256.equals(entry.dbSha256, ignoreCase = true) &&
            regionDatabaseManager.isRegionInstalledOnDisk(regionId)
        ) {
            return@withContext RegionUpdateOutcome.UpToDate(
                regionId = regionId,
                reason = "Installed database SHA-256 matches manifest (${entry.version})",
            )
        }

        val gzFile = File(stagingDir, "${regionId}_${System.nanoTime()}.db.gz")
        val stagingDb = File(stagingDir, "${RegionSchema.stagingDbFileName(regionId)}.${System.nanoTime()}")

        try {
            emitProgress(regionId, RegionDataStatus.DOWNLOADING, "downloading_prebuilt", 5)
            val download = manifestClient.downloadToFile(entry.dbUrl, gzFile) { read, total ->
                val pct = if (total != null && total > 0L) {
                    (5 + (read * 55 / total)).toInt().coerceIn(5, 60)
                } else {
                    30
                }
                emitProgress(regionId, RegionDataStatus.DOWNLOADING, "downloading_prebuilt", pct)
            }

            if (entry.dbSha256.isNotBlank() &&
                !download.sha256Hex.equals(entry.dbSha256, ignoreCase = true)
            ) {
                error("SHA-256 mismatch for ${entry.dbUrl}: expected ${entry.dbSha256}, got ${download.sha256Hex}")
            }

            emitProgress(regionId, RegionDataStatus.IMPORTING, "decompressing", 70)
            val uncompressedSha = gunzipWithSha256(gzFile, stagingDb)
            if (!entry.uncompressedDbSha256.isNullOrBlank() &&
                !uncompressedSha.equals(entry.uncompressedDbSha256, ignoreCase = true)
            ) {
                error("Uncompressed SQLite SHA-256 mismatch: expected ${entry.uncompressedDbSha256}, got $uncompressedSha")
            }

            emitProgress(regionId, RegionDataStatus.IMPORTING, "validating", 85)
            val installedInfo = validateAndSwapAtomically(
                regionId = regionId,
                stagingDb = stagingDb,
                version = entry.version,
                sourceEtag = entry.sourceEtag ?: download.etag,
                sourceLastModified = download.lastModified,
                sourceContentLength = download.contentLength,
                dbSha256 = entry.dbSha256,
                fallbackValidFrom = entry.validFrom,
                fallbackValidTo = entry.validTo,
                wasActive = existing?.isActive ?: (installedRegionDao.getAll().isEmpty()),
            )

            emitProgress(regionId, RegionDataStatus.READY, "complete", 100)
            RegionUpdateOutcome.Updated(regionId, installedInfo, UpdateSourceMode.PREBUILT_DB_GZ)
        } catch (t: Throwable) {
            if (t is CancellationException) throw t
            emitProgress(regionId, RegionDataStatus.ERROR, "failed", 0, t.message)
            RegionUpdateOutcome.Failed(regionId, t.message ?: "Prebuilt update failed", t)
        } finally {
            runCatching { if (gzFile.exists()) gzFile.delete() }
            runCatching { if (stagingDb.exists()) stagingDb.delete() }
        }
    }

    /**
     * Checks HTTP HEAD headers (ETag / Last-Modified / Content-Length) for changes, downloads the
     * GTFS `.zip` to `cache/staging/`, streams it into `region_<id>_staging.db`, validates SQLite
     * integrity + schema_version == 1, and atomically swaps it live.
     */
    suspend fun installOrUpdateFromDirectGtfs(
        regionId: String,
        force: Boolean = false,
    ): RegionUpdateOutcome = withContext(Dispatchers.IO) {
        val provider = regionRegistry.getById(regionId)
            ?: return@withContext RegionUpdateOutcome.Failed(regionId, "Unknown region: $regionId")

        val gtfsUrl = provider.definition.gtfsSource.directZipUrl
        val existing = installedRegionDao.getById(regionId)

        if (!force && existing != null && regionDatabaseManager.isRegionInstalledOnDisk(regionId)) {
            val head = runCatching { manifestClient.fetchHead(gtfsUrl) }.getOrNull()
            if (head != null && head.statusCode in 200..299) {
                val changed = RemoteChangeDetector.hasRemoteChanged(
                    localEtag = existing.sourceEtag,
                    localLastModified = existing.sourceLastModified,
                    localContentLength = existing.sourceContentLength,
                    remote = head,
                )
                if (!changed) {
                    return@withContext RegionUpdateOutcome.UpToDate(
                        regionId = regionId,
                        reason = "Remote GTFS feed headers unchanged (ETag/Last-Modified Smart Skip)",
                    )
                }
            }
        }

        val zipFile = File(stagingDir, "${regionId}_${System.nanoTime()}.gtfs.zip")
        val stagingDb = File(stagingDir, "${RegionSchema.stagingDbFileName(regionId)}.${System.nanoTime()}")

        try {
            emitProgress(regionId, RegionDataStatus.DOWNLOADING, "downloading_gtfs_zip", 5)
            val download = manifestClient.downloadToFile(gtfsUrl, zipFile) { read, total ->
                val pct = if (total != null && total > 0L) {
                    (5 + (read * 40 / total)).toInt().coerceIn(5, 45)
                } else {
                    25
                }
                emitProgress(regionId, RegionDataStatus.DOWNLOADING, "downloading_gtfs_zip", pct)
            }

            emitProgress(regionId, RegionDataStatus.IMPORTING, "importing_gtfs", 50)
            val importSummary = gtfsZipImporter.importZipToStagingDb(
                zipFile = zipFile,
                stagingDbFile = stagingDb,
                regionId = regionId,
                defaultTimezone = provider.definition.timezone,
            ) { stage, pct ->
                val mapped = 50 + (pct * 35 / 100)
                emitProgress(regionId, RegionDataStatus.IMPORTING, stage, mapped.coerceIn(50, 85))
            }

            emitProgress(regionId, RegionDataStatus.IMPORTING, "validating", 90)
            val installedInfo = validateAndSwapAtomically(
                regionId = regionId,
                stagingDb = stagingDb,
                version = importSummary.feedVersion ?: download.sha256Hex.take(12),
                sourceEtag = download.etag,
                sourceLastModified = download.lastModified,
                sourceContentLength = download.contentLength,
                dbSha256 = download.sha256Hex,
                fallbackValidFrom = importSummary.validFrom,
                fallbackValidTo = importSummary.validTo,
                wasActive = existing?.isActive ?: (installedRegionDao.getAll().isEmpty()),
            )

            emitProgress(regionId, RegionDataStatus.READY, "complete", 100)
            RegionUpdateOutcome.Updated(regionId, installedInfo, UpdateSourceMode.DIRECT_GTFS_ZIP)
        } catch (t: Throwable) {
            if (t is CancellationException) throw t
            emitProgress(regionId, RegionDataStatus.ERROR, "failed", 0, t.message)
            RegionUpdateOutcome.Failed(regionId, t.message ?: "Direct GTFS import failed", t)
        } finally {
            runCatching { if (zipFile.exists()) zipFile.delete() }
            runCatching { if (stagingDb.exists()) stagingDb.delete() }
        }
    }

    private suspend fun validateAndSwapAtomically(
        regionId: String,
        stagingDb: File,
        version: String,
        sourceEtag: String?,
        sourceLastModified: String?,
        sourceContentLength: Long?,
        dbSha256: String?,
        fallbackValidFrom: Int,
        fallbackValidTo: Int,
        wasActive: Boolean,
    ): InstalledRegionInfo {
        val validation: RegionDbValidationResult = regionDatabaseManager.validateRegionDatabaseFile(stagingDb)
        if (!validation.isValid) {
            error("Staging DB validation failed: ${validation.errorMessage}")
        }

        val targetFile = regionDatabaseManager.getRegionDbFile(regionId)

        regionDatabaseManager.runExclusiveSwap(regionId) {
            AtomicFileSwapper.swapWithRollback(
                stagingFile = stagingDb,
                targetFile = targetFile,
                validateStaging = { file ->
                    val check = regionDatabaseManager.validateRegionDatabaseFile(file)
                    check(check.isValid) { check.errorMessage ?: "Invalid SQLite database" }
                },
            )
        }

        val validFrom = validation.feedMeta?.validFrom?.takeIf { it > 0 } ?: fallbackValidFrom
        val validTo = validation.feedMeta?.validTo?.takeIf { it > 0 } ?: fallbackValidTo
        val installedInfo = InstalledRegionInfo(
            regionId = regionId,
            version = version,
            dbPath = targetFile.absolutePath,
            schemaVersion = validation.schemaVersion,
            validFrom = validFrom,
            validTo = validTo,
            installedAtEpochMs = System.currentTimeMillis(),
            sourceEtag = sourceEtag,
            sourceLastModified = sourceLastModified,
            sourceContentLength = sourceContentLength,
            dbSha256 = dbSha256,
            sizeBytes = targetFile.length(),
            isActive = wasActive,
        )
        installedRegionDao.upsert(InstalledRegionEntity.fromModel(installedInfo))
        return installedInfo
    }

    private fun gunzipWithSha256(gzFile: File, outputFile: File): String {
        outputFile.parentFile?.mkdirs()
        val digest = MessageDigest.getInstance("SHA-256")
        val buffer = ByteArray(DEFAULT_BUFFER_SIZE * 4)
        GZIPInputStream(BufferedInputStream(FileInputStream(gzFile))).use { gis ->
            FileOutputStream(outputFile).use { fos ->
                while (true) {
                    val read = gis.read(buffer)
                    if (read <= 0) break
                    fos.write(buffer, 0, read)
                    digest.update(buffer, 0, read)
                }
                fos.fd.sync()
            }
        }
        return digest.digest().joinToString(separator = "") { "%02x".format(it) }
    }

    private fun emitProgress(
        regionId: String,
        status: RegionDataStatus,
        stage: String,
        percent: Int,
        error: String? = null,
    ) {
        _progress.update { current ->
            current + (
                regionId to RegionUpdateProgress(
                    regionId = regionId,
                    status = status,
                    stage = stage,
                    progressPercent = percent,
                    errorMessage = error,
                )
            )
        }
    }
}
