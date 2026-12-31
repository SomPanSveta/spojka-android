package dev.spojka.transit.update

import dev.spojka.transit.core.model.AppReleaseInfo
import dev.spojka.transit.core.network.AppUpdateChecker
import dev.spojka.transit.feature.regions.ApkDownloadState
import dev.spojka.transit.feature.regions.ApkSelfUpdater
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.io.File
import java.util.concurrent.atomic.AtomicBoolean

data class AppAutoUpdateUiState(
    val currentVersionName: String = "",
    val availableRelease: AppReleaseInfo? = null,
    val downloadState: ApkDownloadState = ApkDownloadState.Idle,
    val awaitingInstallPermission: Boolean = false,
)

/**
 * Coordinates automatic startup GitHub Release checks, in-app update prompts,
 * APK download progress via [ApkSelfUpdater], and "Later" / "Skip version" choices.
 */
class AppAutoUpdateController(
    private val appUpdateChecker: AppUpdateChecker,
    private val apkSelfUpdater: ApkSelfUpdater,
    private val preferences: AppUpdatePreferences,
    private val currentVersionName: String,
    private val nowProvider: () -> Long = System::currentTimeMillis,
    ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
) {
    private val scope = CoroutineScope(SupervisorJob() + ioDispatcher)
    private val checkInFlight = AtomicBoolean(false)

    private val _uiState = MutableStateFlow(
        AppAutoUpdateUiState(currentVersionName = currentVersionName)
    )
    val uiState: StateFlow<AppAutoUpdateUiState> = _uiState.asStateFlow()

    init {
        scope.launch {
            apkSelfUpdater.state.collect { dlState ->
                _uiState.update { it.copy(downloadState = dlState) }
            }
        }
    }

    /**
     * Silently checks GitHub Releases on app startup (respecting the 6h cooldown unless [force] is true).
     * Never surfaces network errors to the user.
     */
    fun checkOnStartupIfDue(force: Boolean = false) {
        val now = nowProvider()
        if (!AppUpdatePolicy.isStartupCheckDue(now, preferences.getLastCheckEpochMs(), force = force)) {
            return
        }
        if (!checkInFlight.compareAndSet(false, true)) return

        scope.launch {
            try {
                val result = appUpdateChecker.checkForUpdate(currentVersionName)
                val release = result.getOrNull()
                if (result.isSuccess) {
                    preferences.setLastCheckEpochMs(nowProvider())
                }
                if (release != null &&
                    AppUpdatePolicy.shouldPromptForRelease(
                        remoteVersion = release.versionName,
                        skippedVersion = preferences.getSkippedVersion(),
                        force = force,
                    )
                ) {
                    _uiState.update {
                        it.copy(
                            availableRelease = release,
                            awaitingInstallPermission = false,
                        )
                    }
                }
            } finally {
                checkInFlight.set(false)
            }
        }
    }

    /**
     * Downloads the APK for the currently offered release and invokes [onDownloaded] on success.
     */
    fun startDownload(onDownloaded: (File) -> Unit) {
        val apkUrl = _uiState.value.availableRelease?.apkDownloadUrl ?: return
        if (_uiState.value.downloadState is ApkDownloadState.Downloading) return

        _uiState.update { it.copy(awaitingInstallPermission = false) }
        scope.launch {
            val result = apkSelfUpdater.downloadApk(apkUrl)
            result.onSuccess { file ->
                onDownloaded(file)
            }
        }
    }

    fun markAwaitingInstallPermission(awaiting: Boolean) {
        _uiState.update { it.copy(awaitingInstallPermission = awaiting) }
    }

    fun dismissLater() {
        if (_uiState.value.downloadState !is ApkDownloadState.Downloading) {
            apkSelfUpdater.reset()
        }
        _uiState.update {
            it.copy(
                availableRelease = null,
                awaitingInstallPermission = false,
            )
        }
    }

    fun skipCurrentVersion() {
        val release = _uiState.value.availableRelease
        if (release != null) {
            preferences.setSkippedVersion(AppUpdateChecker.normalizeVersionTag(release.versionName))
        }
        dismissLater()
    }
}
