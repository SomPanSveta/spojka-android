package dev.spojka.transit.feature.regions

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.content.FileProvider
import dev.spojka.transit.core.network.ManifestClient
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.io.File

sealed interface ApkDownloadState {
    data object Idle : ApkDownloadState

    data class Downloading(
        val percent: Int,
        val bytesRead: Long,
        val totalBytes: Long?,
    ) : ApkDownloadState

    data class ReadyToInstall(val file: File) : ApkDownloadState

    data class Error(val message: String) : ApkDownloadState
}

/**
 * Streams a release `.apk` into `cacheDir/updates/spoj-update.apk` with live progress reporting
 * so the user can self-update directly inside Settings without leaving the app.
 */
class ApkSelfUpdater(
    private val manifestClient: ManifestClient,
    private val updatesDirProvider: () -> File,
) {
    constructor(
        context: Context,
        manifestClient: ManifestClient,
    ) : this(
        manifestClient = manifestClient,
        updatesDirProvider = { File(context.cacheDir, UPDATES_DIR_NAME) },
    )

    private val _state = MutableStateFlow<ApkDownloadState>(ApkDownloadState.Idle)
    val state: StateFlow<ApkDownloadState> = _state.asStateFlow()

    suspend fun downloadApk(url: String): Result<File> {
        if (url.isBlank()) {
            val err = IllegalArgumentException("APK download URL is blank")
            _state.value = ApkDownloadState.Error(err.message ?: "Invalid URL")
            return Result.failure(err)
        }

        val updatesDir = updatesDirProvider()
        val partFile = File(updatesDir, "$APK_FILE_NAME.part")
        val targetFile = File(updatesDir, APK_FILE_NAME)

        _state.value = ApkDownloadState.Downloading(
            percent = 0,
            bytesRead = 0L,
            totalBytes = null,
        )

        return try {
            manifestClient.downloadToFile(
                url = url,
                targetFile = partFile,
            ) { bytesRead, totalBytes ->
                _state.value = ApkDownloadState.Downloading(
                    percent = computeDownloadPercent(bytesRead, totalBytes),
                    bytesRead = bytesRead,
                    totalBytes = totalBytes,
                )
            }

            if (targetFile.exists()) {
                targetFile.delete()
            }
            if (!partFile.renameTo(targetFile)) {
                partFile.copyTo(targetFile, overwrite = true)
                partFile.delete()
            }

            _state.value = ApkDownloadState.ReadyToInstall(targetFile)
            Result.success(targetFile)
        } catch (ce: CancellationException) {
            partFile.delete()
            _state.value = ApkDownloadState.Idle
            throw ce
        } catch (t: Throwable) {
            partFile.delete()
            _state.value = ApkDownloadState.Error(t.message ?: "Download failed")
            Result.failure(t)
        }
    }

    fun reset() {
        _state.value = ApkDownloadState.Idle
    }

    companion object {
        const val UPDATES_DIR_NAME = "updates"
        const val APK_FILE_NAME = "spoj-update.apk"

        internal fun computeDownloadPercent(bytesRead: Long, totalBytes: Long?): Int {
            if (totalBytes == null || totalBytes <= 0L) return 0
            return ((bytesRead.coerceAtLeast(0L) * 100L) / totalBytes).toInt().coerceIn(0, 100)
        }
    }
}

/**
 * Launches Android's system package installer for [apkFile] via [FileProvider],
 * or redirects to unknown-app-sources settings on API 26+ when permission has not yet been granted.
 *
 * @return `true` if the package installer activity was launched, `false` if redirected to settings or failed.
 */
fun launchApkInstaller(
    context: Context,
    apkFile: File,
    authority: String = "${context.packageName}.fileprovider",
): Boolean {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O &&
        !context.packageManager.canRequestPackageInstalls()
    ) {
        runCatching {
            val settingsIntent = Intent(
                Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                Uri.parse("package:${context.packageName}"),
            ).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(settingsIntent)
        }
        return false
    }

    return runCatching {
        val apkUri = FileProvider.getUriForFile(context, authority, apkFile)
        val installIntent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(apkUri, "application/vnd.android.package-archive")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(installIntent)
        true
    }.getOrDefault(false)
}
