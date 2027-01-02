package dev.spojka.transit.feature.regions

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dev.spojka.transit.core.model.RegionDataStatus
import dev.spojka.transit.core.model.RegionManifestEntry
import dev.spojka.transit.core.network.AppUpdateChecker
import dev.spojka.transit.core.ui.locale.AppLanguage
import dev.spojka.transit.core.ui.theme.SpojThemeMode
import dev.spojka.transit.data.gtfs.RegionExpiryHelper
import dev.spojka.transit.data.gtfs.RegionRegistry
import dev.spojka.transit.data.gtfs.RegionUpdateOutcome
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.time.LocalDate

class RegionsViewModel(
    private val regionRegistry: RegionRegistry,
    private val repository: RegionsRepository,
    private val connectivityChecker: RegionConnectivityChecker,
    private val appUpdateChecker: AppUpdateChecker? = null,
    private val currentVersionName: String = "0.2.0",
    private val todayProvider: () -> LocalDate = { LocalDate.now() },
    private val autoFetchManifestOnInit: Boolean = true,
    private val apkSelfUpdater: ApkSelfUpdater? = null,
) : ViewModel() {

    private val effectiveApkUpdater: ApkSelfUpdater? =
        apkSelfUpdater ?: repository.createApkSelfUpdater()
    private val fallbackApkState = MutableStateFlow<ApkDownloadState>(ApkDownloadState.Idle)
    private var apkDownloadJob: Job? = null
    private var bulkUpdateJob: Job? = null

    private data class LocalTransientState(
        val selectedTab: RegionsTab = RegionsTab.REGIONS,
        val isCheckingUpdates: Boolean = false,
        val isBulkUpdating: Boolean = false,
        val lastCheckMessage: String? = null,
        val manifestEntries: Map<String, RegionManifestEntry> = emptyMap(),
        val pendingCellularDownload: PendingCellularDownload? = null,
        val pendingDeleteRegion: PendingDeleteRegion? = null,
        val appUpdateState: AppUpdateUiState = AppUpdateUiState.Idle,
    )

    private val localState = MutableStateFlow(LocalTransientState())

    init {
        if (autoFetchManifestOnInit) {
            checkForUpdatesNow()
        }
    }

    val uiState: StateFlow<RegionsUiState> = combine(
        repository.observeInstalledRegions(),
        repository.observeSettings(),
        repository.observeProgress(),
        localState,
        effectiveApkUpdater?.state ?: fallbackApkState,
    ) { installedList, settings, progressMap, local, apkState ->
        val installedById = installedList.associateBy { it.regionId }
        val today = todayProvider()

        val cards = regionRegistry.allRegions().map { provider ->
            val def = provider.definition
            val installed = installedById[def.id]
            val manifestEntry = local.manifestEntries[def.gtfsSource.prebuiltRegionKey]
            val progress = progressMap[def.id]
            val expiry = RegionExpiryHelper.assess(
                installed = installed,
                today = today,
                warningDays = settings.expiryWarningDays,
            )

            val effectiveStatus = when {
                progress?.status == RegionDataStatus.DOWNLOADING -> RegionDataStatus.DOWNLOADING
                progress?.status == RegionDataStatus.IMPORTING -> RegionDataStatus.IMPORTING
                progress?.status == RegionDataStatus.ERROR && installed == null -> RegionDataStatus.ERROR
                else -> expiry.status
            }

            val hasRemoteUpdate = manifestEntry != null &&
                installed != null &&
                installed.dbSha256 != null &&
                !installed.dbSha256.equals(manifestEntry.dbSha256, ignoreCase = true)

            val isActive = when {
                settings.activeRegionId != null -> settings.activeRegionId == def.id
                else -> installed?.isActive == true
            }

            RegionCardUiModel(
                definition = def,
                installedInfo = installed,
                manifestEntry = manifestEntry,
                status = effectiveStatus,
                expiryAssessment = expiry,
                progress = progress,
                hasRemoteUpdate = hasRemoteUpdate,
                isActive = isActive,
            )
        }

        RegionsUiState(
            enabledRegions = cards.filter { it.definition.enabled },
            upcomingRegions = cards.filterNot { it.definition.enabled },
            progressMap = progressMap,
            hasLoadedInstalledRegions = true,
            settings = settings,
            selectedTab = local.selectedTab,
            isCheckingUpdates = local.isCheckingUpdates,
            lastCheckMessage = local.lastCheckMessage,
            pendingCellularDownload = local.pendingCellularDownload,
            pendingDeleteRegion = local.pendingDeleteRegion,
            currentVersionName = currentVersionName,
            appUpdateState = local.appUpdateState,
            apkDownloadState = apkState,
            isBulkUpdating = local.isBulkUpdating,
            hasManifestData = local.manifestEntries.isNotEmpty(),
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = RegionsUiState(),
    )

    fun checkForAppUpdate() {
        val checker = appUpdateChecker ?: return
        viewModelScope.launch {
            effectiveApkUpdater?.reset()
            localState.update { it.copy(appUpdateState = AppUpdateUiState.Checking) }
            val result = checker.checkForUpdate(currentVersionName)
            result.fold(
                onSuccess = { release ->
                    localState.update {
                        it.copy(
                            appUpdateState = if (release != null) {
                                AppUpdateUiState.UpdateAvailable(release)
                            } else {
                                AppUpdateUiState.UpToDate(currentVersionName)
                            }
                        )
                    }
                },
                onFailure = { err ->
                    localState.update {
                        it.copy(appUpdateState = AppUpdateUiState.Error(err.message ?: "Offline"))
                    }
                },
            )
        }
    }

    fun downloadAppUpdate(apkUrl: String) {
        val updater = effectiveApkUpdater ?: return
        apkDownloadJob?.cancel()
        apkDownloadJob = viewModelScope.launch {
            updater.downloadApk(apkUrl)
        }
    }

    fun resetApkDownload() {
        apkDownloadJob?.cancel()
        apkDownloadJob = null
        effectiveApkUpdater?.reset()
    }

    fun selectTab(tab: RegionsTab) {
        localState.update { it.copy(selectedTab = tab) }
    }

    fun checkForUpdatesNow() {
        viewModelScope.launch {
            localState.update { it.copy(isCheckingUpdates = true, lastCheckMessage = null) }
            val result = repository.fetchManifest()
            result.fold(
                onSuccess = { manifest ->
                    localState.update {
                        it.copy(
                            isCheckingUpdates = false,
                            manifestEntries = manifest.regions,
                            lastCheckMessage = "OK (${manifest.regions.size})",
                        )
                    }
                },
                onFailure = { err ->
                    localState.update {
                        it.copy(
                            isCheckingUpdates = false,
                            lastCheckMessage = err.message ?: "Offline",
                        )
                    }
                },
            )
        }
    }

    fun requestDownloadOrUpdate(regionId: String, force: Boolean = false, languageTag: String = "sk") {
        val provider = regionRegistry.getById(regionId) ?: return
        val manifestEntry = localState.value.manifestEntries[provider.definition.gtfsSource.prebuiltRegionKey]
        val estimatedBytes = manifestEntry?.compressedSizeBytes ?: 0L

        if (connectivityChecker.isMeteredConnection()) {
            localState.update {
                it.copy(
                    pendingCellularDownload = PendingCellularDownload(
                        regionId = regionId,
                        regionName = provider.definition.name.forLocale(languageTag),
                        estimatedBytes = estimatedBytes,
                        force = force,
                    )
                )
            }
            return
        }

        launchDownload(regionId, force)
    }

    fun requestUpdateAll(languageTag: String = "sk") {
        if (localState.value.isBulkUpdating) return
        val installed = uiState.value.enabledRegions.filter { it.isInstalled && !it.isBusy }
        if (installed.isEmpty()) return
        val needsUpdate = installed.filter { it.hasRemoteUpdate || it.expiryAssessment.needsWarning }
        val targets = if (needsUpdate.isNotEmpty()) needsUpdate else installed
        val targetIds = targets.map { it.definition.id }
        val totalEstimatedBytes = targets.sumOf { it.downloadSizeBytes }

        if (connectivityChecker.isMeteredConnection()) {
            val head = targets.take(2).joinToString(", ") { it.definition.name.forLocale(languageTag) }
            val summaryName = if (targets.size > 2) "$head +${targets.size - 2}" else head
            localState.update {
                it.copy(
                    pendingCellularDownload = PendingCellularDownload(
                        regionId = targetIds.first(),
                        regionName = summaryName,
                        estimatedBytes = totalEstimatedBytes,
                        force = false,
                        regionIds = targetIds,
                    )
                )
            }
            return
        }

        launchBulkUpdate(targetIds, force = false)
    }

    fun confirmCellularDownload() {
        val pending = localState.value.pendingCellularDownload ?: return
        localState.update { it.copy(pendingCellularDownload = null) }
        if (pending.regionIds.size > 1) {
            launchBulkUpdate(pending.regionIds, pending.force)
        } else {
            launchDownload(pending.regionId, pending.force)
        }
    }

    fun dismissCellularDownload() {
        localState.update { it.copy(pendingCellularDownload = null) }
    }

    fun setActiveRegion(regionId: String) {
        viewModelScope.launch {
            repository.setActiveRegion(regionId)
        }
    }

    fun requestDeleteRegion(regionId: String, languageTag: String = "sk") {
        val provider = regionRegistry.getById(regionId) ?: return
        localState.update {
            it.copy(
                pendingDeleteRegion = PendingDeleteRegion(
                    regionId = regionId,
                    regionName = provider.definition.name.forLocale(languageTag),
                )
            )
        }
    }

    fun confirmDeleteRegion() {
        val pending = localState.value.pendingDeleteRegion ?: return
        localState.update { it.copy(pendingDeleteRegion = null) }
        viewModelScope.launch {
            repository.deleteRegion(pending.regionId)
        }
    }

    fun dismissDeleteRegion() {
        localState.update { it.copy(pendingDeleteRegion = null) }
    }

    // --- Settings Actions ---

    fun updateThemeMode(mode: SpojThemeMode) {
        viewModelScope.launch {
            repository.updateSettings { it.copy(themeMode = mode.name) }
        }
    }

    fun updateDynamicColor(enabled: Boolean) {
        viewModelScope.launch {
            repository.updateSettings { it.copy(dynamicColor = enabled) }
        }
    }

    fun updateSearchBarAtBottom(atBottom: Boolean) {
        viewModelScope.launch {
            repository.updateSettings { it.copy(searchBarAtBottom = atBottom) }
        }
    }

    fun updateAppLanguage(language: AppLanguage) {
        viewModelScope.launch {
            repository.updateSettings { it.copy(appLanguage = language.name) }
        }
    }

    fun updateAutoUpdateEnabled(enabled: Boolean) {
        viewModelScope.launch {
            repository.updateSettings { it.copy(autoUpdateEnabled = enabled) }
        }
    }

    fun updateWifiOnlyUpdates(wifiOnly: Boolean) {
        viewModelScope.launch {
            repository.updateSettings { it.copy(wifiOnlyUpdates = wifiOnly) }
        }
    }

    fun updateIncludeWalkingTime(enabled: Boolean) {
        viewModelScope.launch {
            repository.updateSettings { it.copy(includeWalkingTime = enabled) }
        }
    }

    fun updateWheelchairOnly(enabled: Boolean) {
        viewModelScope.launch {
            repository.updateSettings { it.copy(wheelchairAccessibleOnly = enabled) }
        }
    }

    fun updateLargeDepartureTimes(enabled: Boolean) {
        viewModelScope.launch {
            repository.updateSettings { it.copy(largeDepartureTimes = enabled) }
        }
    }

    fun updateMaxTransfers(maxTransfers: Int) {
        viewModelScope.launch {
            repository.updateSettings { it.copy(maxTransfers = maxTransfers.coerceIn(0, 5)) }
        }
    }

    fun updateMinTransferTimeSec(seconds: Int) {
        viewModelScope.launch {
            repository.updateSettings { it.copy(minTransferTimeSec = seconds.coerceIn(60, 600)) }
        }
    }

    fun updateWalkingSpeedMps(speedMps: Double) {
        viewModelScope.launch {
            repository.updateSettings { it.copy(walkingSpeedMps = speedMps.coerceIn(0.8, 2.0)) }
        }
    }

    private fun launchDownload(regionId: String, force: Boolean) {
        viewModelScope.launch {
            val outcome = repository.installOrUpdate(regionId, force)
            if (outcome is RegionUpdateOutcome.Failed) {
                localState.update { it.copy(lastCheckMessage = outcome.message) }
            }
        }
    }

    private fun launchBulkUpdate(regionIds: List<String>, force: Boolean) {
        bulkUpdateJob?.cancel()
        bulkUpdateJob = viewModelScope.launch {
            localState.update { it.copy(isBulkUpdating = true) }
            try {
                for (id in regionIds) {
                    val outcome = repository.installOrUpdate(id, force)
                    if (outcome is RegionUpdateOutcome.Failed) {
                        localState.update { it.copy(lastCheckMessage = outcome.message) }
                    }
                }
            } finally {
                localState.update { it.copy(isBulkUpdating = false) }
            }
        }
    }
}
