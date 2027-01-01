package dev.spojka.transit.feature.regions

import dev.spojka.transit.core.database.meta.AppSettings
import dev.spojka.transit.core.model.AppReleaseInfo
import dev.spojka.transit.core.model.GtfsDate
import dev.spojka.transit.core.model.InstalledRegionInfo
import dev.spojka.transit.core.model.RegionDataStatus
import dev.spojka.transit.core.model.RegionDefinition
import dev.spojka.transit.core.model.RegionManifestEntry
import dev.spojka.transit.data.gtfs.RegionExpiryAssessment
import dev.spojka.transit.data.gtfs.RegionUpdateProgress
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

enum class RegionsTab {
    REGIONS,
    SETTINGS,
}

data class RegionCardUiModel(
    val definition: RegionDefinition,
    val installedInfo: InstalledRegionInfo?,
    val manifestEntry: RegionManifestEntry?,
    val status: RegionDataStatus,
    val expiryAssessment: RegionExpiryAssessment,
    val progress: RegionUpdateProgress?,
    val hasRemoteUpdate: Boolean,
    val isActive: Boolean,
) {
    val isInstalled: Boolean get() = installedInfo != null
    val isBusy: Boolean
        get() = progress?.status == RegionDataStatus.DOWNLOADING ||
            progress?.status == RegionDataStatus.IMPORTING

    val downloadSizeBytes: Long
        get() = manifestEntry?.compressedSizeBytes?.takeIf { it > 0L }
            ?: installedInfo?.sourceContentLength?.takeIf { it > 0L }
            ?: 0L

    val diskSizeBytes: Long
        get() = installedInfo?.sizeBytes?.takeIf { it > 0L }
            ?: manifestEntry?.uncompressedSizeBytes?.takeIf { it > 0L }
            ?: 0L
}

data class PendingCellularDownload(
    val regionId: String,
    val regionName: String,
    val estimatedBytes: Long,
    val force: Boolean,
    val regionIds: List<String> = listOf(regionId),
)

data class PendingDeleteRegion(
    val regionId: String,
    val regionName: String,
)

sealed interface AppUpdateUiState {
    data object Idle : AppUpdateUiState
    data object Checking : AppUpdateUiState
    data class UpToDate(val currentVersion: String) : AppUpdateUiState
    data class UpdateAvailable(val release: AppReleaseInfo) : AppUpdateUiState
    data class Error(val message: String) : AppUpdateUiState
}

data class RegionsUiState(
    val enabledRegions: List<RegionCardUiModel> = emptyList(),
    val upcomingRegions: List<RegionCardUiModel> = emptyList(),
    val progressMap: Map<String, RegionUpdateProgress> = emptyMap(),
    val hasLoadedInstalledRegions: Boolean = false,
    val settings: AppSettings = AppSettings(),
    val selectedTab: RegionsTab = RegionsTab.REGIONS,
    val isCheckingUpdates: Boolean = false,
    val lastCheckMessage: String? = null,
    val pendingCellularDownload: PendingCellularDownload? = null,
    val pendingDeleteRegion: PendingDeleteRegion? = null,
    val currentVersionName: String = "",
    val appUpdateState: AppUpdateUiState = AppUpdateUiState.Idle,
    val apkDownloadState: ApkDownloadState = ApkDownloadState.Idle,
    val isBulkUpdating: Boolean = false,
    val hasManifestData: Boolean = false,
) {
    val installedRegionsCount: Int
        get() = enabledRegions.count { it.isInstalled }

    val totalInstalledDiskBytes: Long
        get() = enabledRegions.asSequence().filter { it.isInstalled }.sumOf { it.diskSizeBytes }

    val outdatedRegionsCount: Int
        get() = enabledRegions.count { it.isInstalled && it.hasRemoteUpdate }

    val attentionRegionsCount: Int
        get() = enabledRegions.count { it.isInstalled && (it.hasRemoteUpdate || it.expiryAssessment.needsWarning) }
}

object RegionFormatters {
    private val dateDisplay = DateTimeFormatter.ofPattern("d. M. yyyy")
    private val timestampDisplay = DateTimeFormatter.ofPattern("d. M. yyyy HH:mm")

    fun formatBytes(bytes: Long): String {
        if (bytes <= 0L) return "—"
        val kb = bytes / 1024.0
        val mb = kb / 1024.0
        return when {
            mb >= 1.0 -> String.format(Locale.US, "%.1f MB", mb)
            kb >= 1.0 -> String.format(Locale.US, "%.0f KB", kb)
            else -> "$bytes B"
        }
    }

    fun formatGtfsDate(yyyymmdd: Int): String {
        if (yyyymmdd <= 0) return "—"
        return runCatching {
            GtfsDate.toLocalDate(yyyymmdd).format(dateDisplay)
        }.getOrDefault(yyyymmdd.toString())
    }

    fun formatEpochMs(epochMs: Long, zoneId: ZoneId = ZoneId.systemDefault()): String {
        if (epochMs <= 0L) return "—"
        return runCatching {
            Instant.ofEpochMilli(epochMs).atZone(zoneId).format(timestampDisplay)
        }.getOrDefault("—")
    }

    /**
     * Maps internal [RegionUpdateProgress.stage] codes to localized user-facing string resources.
     */
    fun stageLabelResId(stage: String?): Int = when (stage?.trim()?.lowercase(Locale.ROOT)) {
        "downloading_prebuilt", "downloading_gtfs_zip" -> R.string.region_stage_downloading
        "decompressing" -> R.string.region_stage_decompressing
        "importing_gtfs", "schema", "stops", "routes", "trips", "stop_times", "calendar", "shapes", "indexing", "vacuum" ->
            R.string.region_stage_importing
        "validating" -> R.string.region_stage_validating
        "complete", "done" -> R.string.region_stage_complete
        "failed" -> R.string.region_stage_failed
        else -> R.string.region_stage_processing
    }
}
