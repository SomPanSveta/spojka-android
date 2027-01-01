package dev.spojka.transit.update

import android.content.Intent
import androidx.core.net.toUri
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.SystemUpdate
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import dev.spojka.transit.R
import dev.spojka.transit.feature.regions.ApkDownloadState
import dev.spojka.transit.feature.regions.RegionFormatters
import dev.spojka.transit.feature.regions.launchApkInstaller

@Composable
fun AppUpdateDialog(
    state: AppAutoUpdateUiState,
    onStartDownload: () -> Unit,
    onLaunchInstall: (java.io.File) -> Unit,
    onDismissLater: () -> Unit,
    onSkipVersion: () -> Unit,
) {
    val release = state.availableRelease ?: return
    val context = LocalContext.current
    val downloadState = state.downloadState
    val isDownloading = downloadState is ApkDownloadState.Downloading
    val formattedNotes = remember(release.releaseNotes) {
        AppUpdatePolicy.formatReleaseNotesPreview(release.releaseNotes)
    }

    AlertDialog(
        onDismissRequest = { if (!isDownloading) onDismissLater() },
        icon = {
            Icon(
                imageVector = Icons.Rounded.SystemUpdate,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
            )
        },
        title = {
            Text(
                text = stringResource(R.string.app_update_dialog_title),
                fontWeight = FontWeight.SemiBold,
            )
        },
        text = {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.65f),
                ) {
                    Text(
                        text = stringResource(
                            R.string.app_update_version_transition,
                            state.currentVersionName,
                            release.tagName,
                        ),
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                    )
                }

                if (formattedNotes != null) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 180.dp)
                            .verticalScroll(rememberScrollState()),
                    ) {
                        Text(
                            text = formattedNotes,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                } else {
                    Text(
                        text = stringResource(R.string.app_update_dialog_default_body, release.tagName),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }

                when (downloadState) {
                    is ApkDownloadState.Downloading -> {
                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            LinearProgressIndicator(
                                progress = { downloadState.percent / 100f },
                                modifier = Modifier.fillMaxWidth(),
                            )
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    text = stringResource(R.string.app_update_downloading, downloadState.percent),
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.primary,
                                )
                                val sizeLabel = downloadState.totalBytes?.let { total ->
                                    "${RegionFormatters.formatBytes(downloadState.bytesRead)} / ${RegionFormatters.formatBytes(total)}"
                                } ?: RegionFormatters.formatBytes(downloadState.bytesRead)
                                Text(
                                    text = sizeLabel,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    }

                    is ApkDownloadState.ReadyToInstall -> {
                        if (state.awaitingInstallPermission) {
                            Text(
                                text = stringResource(R.string.app_update_permission_hint),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.tertiary,
                            )
                        }
                    }

                    is ApkDownloadState.Error -> {
                        Text(
                            text = stringResource(R.string.app_update_download_error, downloadState.message),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error,
                        )
                    }

                    ApkDownloadState.Idle -> Unit
                }

                if (!isDownloading) {
                    Spacer(modifier = Modifier.height(2.dp))
                    TextButton(
                        onClick = onSkipVersion,
                        modifier = Modifier.align(Alignment.Start),
                    ) {
                        Text(
                            text = stringResource(R.string.app_update_skip_version),
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        },
        confirmButton = {
            when (downloadState) {
                is ApkDownloadState.ReadyToInstall -> {
                    Button(onClick = { onLaunchInstall(downloadState.file) }) {
                        Text(stringResource(R.string.app_update_install_now))
                    }
                }

                else -> {
                    Button(
                        onClick = {
                            if (!release.apkDownloadUrl.isNullOrBlank()) {
                                onStartDownload()
                            } else {
                                runCatching {
                                    context.startActivity(
                                        Intent(Intent.ACTION_VIEW, release.htmlUrl.toUri()).apply {
                                            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                        }
                                    )
                                }
                                onDismissLater()
                            }
                        },
                        enabled = !isDownloading,
                    ) {
                        Text(
                            text = if (isDownloading) {
                                stringResource(R.string.app_update_downloading_short)
                            } else {
                                stringResource(R.string.app_update_action_now)
                            },
                        )
                    }
                }
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismissLater,
                enabled = !isDownloading,
            ) {
                Text(stringResource(R.string.app_update_later))
            }
        },
    )
}
