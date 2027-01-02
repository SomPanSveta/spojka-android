package dev.spojka.transit.feature.regions

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.CloudDownload
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.spojka.transit.core.database.meta.AppSettings
import dev.spojka.transit.core.model.RegionCapability
import dev.spojka.transit.core.model.RegionDataStatus
import dev.spojka.transit.core.ui.R
import dev.spojka.transit.feature.regions.R as RegionsR
import dev.spojka.transit.core.ui.locale.AppLanguage
import dev.spojka.transit.core.ui.locale.LocaleHelper
import dev.spojka.transit.core.ui.theme.SpojThemeMode
import java.io.File
import kotlin.math.roundToInt

/**
 * Tabbed Region Manager + App Settings host screen.
 */
@Composable
fun RegionsAndSettingsScreen(
    viewModel: RegionsViewModel,
    modifier: Modifier = Modifier,
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val language = AppLanguage.fromStored(state.settings.appLanguage)
    val languageTag = LocaleHelper.effectiveLanguageTag(language)

    Column(modifier = modifier.fillMaxSize()) {
        PrimaryTabRow(selectedTabIndex = state.selectedTab.ordinal) {
            Tab(
                selected = state.selectedTab == RegionsTab.REGIONS,
                onClick = { viewModel.selectTab(RegionsTab.REGIONS) },
                text = { Text(stringResource(R.string.nav_regions)) },
                icon = { Icon(Icons.Rounded.Public, contentDescription = null) },
            )
            Tab(
                selected = state.selectedTab == RegionsTab.SETTINGS,
                onClick = { viewModel.selectTab(RegionsTab.SETTINGS) },
                text = { Text(stringResource(R.string.nav_settings)) },
                icon = { Icon(Icons.Rounded.Settings, contentDescription = null) },
            )
        }

        when (state.selectedTab) {
            RegionsTab.REGIONS -> RegionsScreen(
                state = state,
                languageTag = languageTag,
                onCheckUpdates = viewModel::checkForUpdatesNow,
                onDownloadOrUpdate = { regionId, force ->
                    viewModel.requestDownloadOrUpdate(regionId, force, languageTag)
                },
                onUpdateAll = { viewModel.requestUpdateAll(languageTag) },
                onActivateRegion = viewModel::setActiveRegion,
                onDeleteRegion = { regionId -> viewModel.requestDeleteRegion(regionId, languageTag) },
                onConfirmCellular = viewModel::confirmCellularDownload,
                onDismissCellular = viewModel::dismissCellularDownload,
                onConfirmDelete = viewModel::confirmDeleteRegion,
                onDismissDelete = viewModel::dismissDeleteRegion,
            )
            RegionsTab.SETTINGS -> SettingsScreen(
                settings = state.settings,
                onThemeModeChange = viewModel::updateThemeMode,
                onDynamicColorChange = viewModel::updateDynamicColor,
                onSearchBarAtBottomChange = viewModel::updateSearchBarAtBottom,
                onLanguageChange = { newLang ->
                    viewModel.updateAppLanguage(newLang)
                    LocaleHelper.applyLanguage(context, newLang)
                },
                onAutoUpdateChange = viewModel::updateAutoUpdateEnabled,
                onWifiOnlyChange = viewModel::updateWifiOnlyUpdates,
                onIncludeWalkingTimeChange = viewModel::updateIncludeWalkingTime,
                onWheelchairOnlyChange = viewModel::updateWheelchairOnly,
                onMaxTransfersChange = viewModel::updateMaxTransfers,
                onMinTransferTimeChange = viewModel::updateMinTransferTimeSec,
                onWalkingSpeedChange = viewModel::updateWalkingSpeedMps,
                currentVersionName = state.currentVersionName,
                appUpdateState = state.appUpdateState,
                onCheckAppUpdate = viewModel::checkForAppUpdate,
                apkDownloadState = state.apkDownloadState,
                onDownloadApk = viewModel::downloadAppUpdate,
                onResetApkDownload = viewModel::resetApkDownload,
            )
        }
    }
}

@Composable
fun RegionsScreen(
    state: RegionsUiState,
    languageTag: String,
    onCheckUpdates: () -> Unit,
    onDownloadOrUpdate: (regionId: String, force: Boolean) -> Unit,
    onUpdateAll: () -> Unit = {},
    onActivateRegion: (regionId: String) -> Unit,
    onDeleteRegion: (regionId: String) -> Unit,
    onConfirmCellular: () -> Unit,
    onDismissCellular: () -> Unit,
    onConfirmDelete: () -> Unit,
    onDismissDelete: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val floatingPillBottomClearance =
        108.dp + WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()

    var searchQuery by rememberSaveable { mutableStateOf("") }
    var selectedFilter by rememberSaveable { mutableStateOf(RegionQuickFilter.ALL) }

    val filteredRegions = remember(state.enabledRegions, searchQuery, selectedFilter) {
        RegionSearchMatcher.filterAndSort(
            regions = state.enabledRegions,
            query = searchQuery,
            filter = selectedFilter,
        )
    }
    val isFiltering = searchQuery.isNotBlank() || selectedFilter != RegionQuickFilter.ALL
    val installedRegions = remember(filteredRegions) {
        filteredRegions.filter { it.isInstalled }.sortedByDescending { it.isActive }
    }
    val availableRegions = remember(filteredRegions) {
        filteredRegions.filterNot { it.isInstalled }
    }

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(
            start = 16.dp,
            top = 16.dp,
            end = 16.dp,
            bottom = floatingPillBottomClearance,
        ),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item(key = "regions_header") {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    text = stringResource(R.string.regions_title),
                    style = MaterialTheme.typography.headlineSmall,
                    modifier = Modifier.semantics { heading() },
                )
            }
            Spacer(Modifier.height(8.dp))
            FilledTonalButton(
                onClick = onCheckUpdates,
                enabled = !state.isCheckingUpdates,
                modifier = Modifier.fillMaxWidth(),
            ) {
                if (state.isCheckingUpdates) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(16.dp),
                        strokeWidth = 2.dp,
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(stringResource(R.string.regions_checking_updates))
                } else {
                    Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(stringResource(R.string.regions_check_updates))
                }
            }
        }

        if (state.installedRegionsCount > 0) {
            item(key = "regions_storage_summary") {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(16.dp),
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                    ),
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 12.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Column(
                                modifier = Modifier.weight(1f),
                                verticalArrangement = Arrangement.spacedBy(2.dp),
                            ) {
                                Text(
                                    text = stringResource(
                                        RegionsR.string.regions_summary_installed_storage,
                                        state.installedRegionsCount,
                                        RegionFormatters.formatBytes(state.totalInstalledDiskBytes),
                                    ),
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.SemiBold,
                                )
                                when {
                                    state.isBulkUpdating -> {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                                        ) {
                                            CircularProgressIndicator(
                                                modifier = Modifier.size(14.dp),
                                                strokeWidth = 2.dp,
                                            )
                                            Text(
                                                text = stringResource(RegionsR.string.regions_summary_updating_all),
                                                style = MaterialTheme.typography.labelMedium,
                                                color = MaterialTheme.colorScheme.primary,
                                            )
                                        }
                                    }
                                    state.outdatedRegionsCount > 0 -> {
                                        Text(
                                            text = stringResource(
                                                RegionsR.string.regions_summary_updates_available,
                                                state.outdatedRegionsCount,
                                            ),
                                            style = MaterialTheme.typography.labelMedium,
                                            fontWeight = FontWeight.SemiBold,
                                            color = MaterialTheme.colorScheme.primary,
                                        )
                                    }
                                    state.attentionRegionsCount > 0 -> {
                                        Text(
                                            text = stringResource(
                                                RegionsR.string.regions_summary_expiring_attention,
                                                state.attentionRegionsCount,
                                            ),
                                            style = MaterialTheme.typography.labelMedium,
                                            color = MaterialTheme.colorScheme.error,
                                        )
                                    }
                                    state.hasManifestData -> {
                                        Text(
                                            text = stringResource(RegionsR.string.regions_summary_all_up_to_date),
                                            style = MaterialTheme.typography.labelMedium,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    }
                                }
                            }
                        }

                        if (state.attentionRegionsCount > 0) {
                            Button(
                                onClick = onUpdateAll,
                                enabled = !state.isBulkUpdating && !state.isCheckingUpdates,
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Icon(
                                    Icons.Rounded.Refresh,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp),
                                )
                                Spacer(Modifier.width(6.dp))
                                Text(
                                    stringResource(
                                        RegionsR.string.regions_action_update_all_count,
                                        state.attentionRegionsCount,
                                    )
                                )
                            }
                        } else if (state.installedRegionsCount >= 2) {
                            OutlinedButton(
                                onClick = onUpdateAll,
                                enabled = !state.isBulkUpdating && !state.isCheckingUpdates,
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Icon(
                                    Icons.Rounded.Refresh,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp),
                                )
                                Spacer(Modifier.width(6.dp))
                                Text(stringResource(RegionsR.string.regions_action_update_all))
                            }
                        }
                    }
                }
            }
        }

        item(key = "regions_search_filters") {
            RegionSearchBarAndFilters(
                query = searchQuery,
                onQueryChange = { searchQuery = it },
                selectedFilter = selectedFilter,
                onFilterSelected = { selectedFilter = it },
                allRegions = state.enabledRegions,
                showInstalledFilter = true,
            )
        }

        if (filteredRegions.isEmpty()) {
            item(key = "regions_empty") {
                RegionEmptySearchState(
                    onReset = {
                        searchQuery = ""
                        selectedFilter = RegionQuickFilter.ALL
                    },
                )
            }
        } else if (isFiltering) {
            item(key = "regions_search_count") {
                Text(
                    text = stringResource(RegionsR.string.regions_search_results_count, filteredRegions.size),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            items(filteredRegions, key = { it.definition.id }) { card ->
                RegionCard(
                    card = card,
                    languageTag = languageTag,
                    onDownloadOrUpdate = { force -> onDownloadOrUpdate(card.definition.id, force) },
                    onActivate = { onActivateRegion(card.definition.id) },
                    onDelete = { onDeleteRegion(card.definition.id) },
                )
            }
        } else {
            if (installedRegions.isNotEmpty()) {
                item(key = "regions_installed_header") {
                    Text(
                        text = stringResource(RegionsR.string.regions_installed_section, installedRegions.size),
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.semantics { heading() },
                    )
                }
                items(installedRegions, key = { "inst_${it.definition.id}" }) { card ->
                    RegionCard(
                        card = card,
                        languageTag = languageTag,
                        onDownloadOrUpdate = { force -> onDownloadOrUpdate(card.definition.id, force) },
                        onActivate = { onActivateRegion(card.definition.id) },
                        onDelete = { onDeleteRegion(card.definition.id) },
                    )
                }
            }

            if (availableRegions.isNotEmpty()) {
                item(key = "regions_available_header") {
                    Text(
                        text = if (installedRegions.isNotEmpty()) {
                            stringResource(RegionsR.string.regions_other_available_section, availableRegions.size)
                        } else {
                            stringResource(R.string.regions_available_section)
                        },
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.semantics { heading() },
                    )
                }
                items(availableRegions, key = { it.definition.id }) { card ->
                    RegionCard(
                        card = card,
                        languageTag = languageTag,
                        onDownloadOrUpdate = { force -> onDownloadOrUpdate(card.definition.id, force) },
                        onActivate = { onActivateRegion(card.definition.id) },
                        onDelete = { onDeleteRegion(card.definition.id) },
                    )
                }
            }
        }

        if (state.upcomingRegions.isNotEmpty()) {
            item {
                Spacer(Modifier.height(6.dp))
                Text(
                    text = stringResource(R.string.regions_upcoming_section),
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            items(state.upcomingRegions, key = { it.definition.id }) { card ->
                UpcomingRegionCard(card = card, languageTag = languageTag)
            }
        }
    }

    state.pendingCellularDownload?.let { pending ->
        AlertDialog(
            onDismissRequest = onDismissCellular,
            title = { Text(stringResource(R.string.dialog_cellular_title)) },
            text = {
                Text(
                    stringResource(
                        R.string.dialog_cellular_body,
                        pending.regionName,
                        RegionFormatters.formatBytes(pending.estimatedBytes),
                    )
                )
            },
            confirmButton = {
                Button(onClick = onConfirmCellular) {
                    Text(stringResource(R.string.dialog_cellular_confirm))
                }
            },
            dismissButton = {
                TextButton(onClick = onDismissCellular) {
                    Text(stringResource(R.string.dialog_cancel))
                }
            },
        )
    }

    state.pendingDeleteRegion?.let { pending ->
        AlertDialog(
            onDismissRequest = onDismissDelete,
            title = { Text(stringResource(R.string.dialog_delete_title)) },
            text = {
                Text(stringResource(R.string.dialog_delete_body, pending.regionName))
            },
            confirmButton = {
                Button(onClick = onConfirmDelete) {
                    Text(stringResource(R.string.dialog_delete_confirm))
                }
            },
            dismissButton = {
                TextButton(onClick = onDismissDelete) {
                    Text(stringResource(R.string.dialog_cancel))
                }
            },
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun RegionCard(
    card: RegionCardUiModel,
    languageTag: String,
    onDownloadOrUpdate: (force: Boolean) -> Unit,
    onActivate: () -> Unit,
    onDelete: () -> Unit,
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(
            containerColor = if (card.isActive) {
                MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.35f)
                    .compositeOver(MaterialTheme.colorScheme.surface)
            } else {
                MaterialTheme.colorScheme.surface
            },
        ),
        border = BorderStroke(
            width = if (card.isActive) 1.5.dp else 1.dp,
            color = if (card.isActive) {
                MaterialTheme.colorScheme.primary
            } else {
                MaterialTheme.colorScheme.outlineVariant
            },
        ),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.weight(1f),
                ) {
                    Surface(
                        shape = RoundedCornerShape(6.dp),
                        color = MaterialTheme.colorScheme.secondaryContainer,
                    ) {
                        Text(
                            text = card.definition.country.name,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Bold,
                        )
                    }
                    Text(
                        text = card.definition.name.forLocale(languageTag),
                        style = MaterialTheme.typography.titleMedium,
                    )
                }
                if (card.isActive) {
                    AssistChip(
                        onClick = {},
                        label = { Text(stringResource(R.string.regions_active_badge)) },
                        leadingIcon = {
                            Icon(
                                Icons.Rounded.CheckCircle,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp),
                            )
                        },
                    )
                }
            }

            Text(
                text = card.definition.description.forLocale(languageTag),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            // Capabilities chips
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                if (RegionCapability.OFFLINE_SCHEDULE in card.definition.capabilities) {
                    CapabilityTag(stringResource(R.string.regions_cap_offline))
                }
                if (RegionCapability.LIVE_GPS in card.definition.capabilities) {
                    CapabilityTag(stringResource(R.string.regions_cap_live_gps))
                }
                if (RegionCapability.SCHEDULE_INTERPOLATION in card.definition.capabilities) {
                    CapabilityTag(stringResource(R.string.regions_cap_estimated))
                }
                if (RegionCapability.SERVICE_ALERTS in card.definition.capabilities) {
                    CapabilityTag(stringResource(R.string.regions_cap_alerts))
                }
            }

            if (card.hasRemoteUpdate && !card.isBusy) {
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = MaterialTheme.colorScheme.primaryContainer,
                ) {
                    Text(
                        text = stringResource(RegionsR.string.regions_update_available_badge),
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                    )
                }
            }

            // Expiry warning banner (<= 3 days or expired)
            if (card.expiryAssessment.needsWarning) {
                val days = card.expiryAssessment.daysRemaining ?: 0L
                val isExpired = card.expiryAssessment.status == RegionDataStatus.EXPIRED
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = if (isExpired) {
                        MaterialTheme.colorScheme.errorContainer
                    } else {
                        MaterialTheme.colorScheme.tertiaryContainer
                    },
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 10.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Icon(
                            Icons.Rounded.WarningAmber,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                        )
                        Text(
                            text = when {
                                isExpired -> stringResource(R.string.regions_expired)
                                days == 0L -> stringResource(R.string.regions_expiry_today)
                                else -> stringResource(R.string.regions_expiry_soon, days.toInt())
                            },
                            style = MaterialTheme.typography.labelMedium,
                        )
                    }
                }
            }

            // Metadata: validity (from installed DB or pre-download manifest), sizes, last updated
            val installed = card.installedInfo
            if (installed != null) {
                Text(
                    text = stringResource(
                        R.string.regions_validity,
                        RegionFormatters.formatGtfsDate(installed.validFrom),
                        RegionFormatters.formatGtfsDate(installed.validTo),
                    ),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(
                    text = stringResource(
                        R.string.regions_last_updated,
                        RegionFormatters.formatEpochMs(installed.installedAtEpochMs),
                    ),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            } else {
                card.manifestEntry?.takeIf { it.validFrom > 0 && it.validTo > 0 }?.let { remote ->
                    Text(
                        text = stringResource(
                            R.string.regions_validity,
                            RegionFormatters.formatGtfsDate(remote.validFrom),
                            RegionFormatters.formatGtfsDate(remote.validTo),
                        ),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            if (card.downloadSizeBytes > 0L || card.diskSizeBytes > 0L) {
                val sizeText = if (card.isInstalled) {
                    if (card.hasRemoteUpdate && card.downloadSizeBytes > 0L && card.diskSizeBytes > 0L) {
                        stringResource(
                            R.string.regions_size_info,
                            RegionFormatters.formatBytes(card.downloadSizeBytes),
                            RegionFormatters.formatBytes(card.diskSizeBytes),
                        )
                    } else {
                        stringResource(
                            R.string.regions_size_disk_only,
                            RegionFormatters.formatBytes(maxOf(card.diskSizeBytes, card.downloadSizeBytes)),
                        )
                    }
                } else {
                    if (card.downloadSizeBytes > 0L && card.diskSizeBytes > 0L) {
                        stringResource(
                            R.string.regions_size_download_unpacked,
                            RegionFormatters.formatBytes(card.downloadSizeBytes),
                            RegionFormatters.formatBytes(card.diskSizeBytes),
                        )
                    } else {
                        stringResource(
                            R.string.regions_size_download_only,
                            RegionFormatters.formatBytes(maxOf(card.downloadSizeBytes, card.diskSizeBytes)),
                        )
                    }
                }
                Text(
                    text = sizeText,
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            // Progress indicator while downloading or importing
            if (card.isBusy) {
                val pct = (card.progress?.progressPercent ?: 0).coerceIn(0, 100)
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    LinearProgressIndicator(
                        progress = { pct / 100f },
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Text(
                        text = "${stringResource(RegionFormatters.stageLabelResId(card.progress?.stage))} ($pct%)",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary,
                    )
                }
            } else if (card.progress?.status == RegionDataStatus.ERROR) {
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = MaterialTheme.colorScheme.errorContainer,
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 10.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.Top,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Icon(
                            Icons.Rounded.WarningAmber,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onErrorContainer,
                            modifier = Modifier.size(18.dp),
                        )
                        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(
                                text = stringResource(RegionsR.string.region_stage_failed),
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onErrorContainer,
                            )
                            card.progress.errorMessage?.takeIf { it.isNotBlank() }?.let { err ->
                                Text(
                                    text = err,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onErrorContainer,
                                    maxLines = 3,
                                )
                            }
                        }
                    }
                }
            }

            // Action row
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (!card.isInstalled) {
                    val isRetry = card.progress?.status == RegionDataStatus.ERROR
                    Button(
                        onClick = { onDownloadOrUpdate(true) },
                        enabled = !card.isBusy,
                    ) {
                        Icon(
                            if (isRetry) Icons.Rounded.Refresh else Icons.Rounded.CloudDownload,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(
                            stringResource(
                                if (isRetry) R.string.regions_action_retry else R.string.regions_action_download
                            )
                        )
                    }
                } else {
                    if (!card.isActive) {
                        Button(onClick = onActivate, enabled = !card.isBusy) {
                            Text(stringResource(R.string.regions_action_activate))
                        }
                    }
                    if (card.hasRemoteUpdate) {
                        FilledTonalButton(
                            onClick = { onDownloadOrUpdate(false) },
                            enabled = !card.isBusy,
                        ) {
                            Text(stringResource(R.string.regions_action_update))
                        }
                    } else {
                        OutlinedButton(
                            onClick = { onDownloadOrUpdate(false) },
                            enabled = !card.isBusy,
                        ) {
                            Text(stringResource(R.string.regions_action_update))
                        }
                    }
                    Spacer(Modifier.weight(1f))
                    IconButton(onClick = onDelete, enabled = !card.isBusy) {
                        Icon(
                            Icons.Rounded.DeleteOutline,
                            contentDescription = stringResource(R.string.regions_action_delete),
                            tint = MaterialTheme.colorScheme.error,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun UpcomingRegionCard(
    card: RegionCardUiModel,
    languageTag: String,
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
        ),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = card.definition.name.forLocale(languageTag),
                    style = MaterialTheme.typography.titleSmall,
                )
                Text(
                    text = card.definition.description.forLocale(languageTag),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Spacer(Modifier.width(8.dp))
            CapabilityTag(stringResource(R.string.regions_coming_soon))
        }
    }
}

@Composable
private fun CapabilityTag(label: String) {
    Surface(
        shape = RoundedCornerShape(8.dp),
        color = MaterialTheme.colorScheme.surfaceVariant,
    ) {
        Text(
            text = label,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SettingsScreen(
    settings: AppSettings,
    onThemeModeChange: (SpojThemeMode) -> Unit,
    onDynamicColorChange: (Boolean) -> Unit,
    onSearchBarAtBottomChange: (Boolean) -> Unit = {},
    onLargeDepartureTimesChange: (Boolean) -> Unit = {},
    onLanguageChange: (AppLanguage) -> Unit,
    onAutoUpdateChange: (Boolean) -> Unit,
    onWifiOnlyChange: (Boolean) -> Unit,
    onIncludeWalkingTimeChange: (Boolean) -> Unit = {},
    onWheelchairOnlyChange: (Boolean) -> Unit,
    onMaxTransfersChange: (Int) -> Unit,
    onMinTransferTimeChange: (Int) -> Unit,
    onWalkingSpeedChange: (Double) -> Unit,
    currentVersionName: String = "",
    appUpdateState: AppUpdateUiState = AppUpdateUiState.Idle,
    onCheckAppUpdate: () -> Unit = {},
    apkDownloadState: ApkDownloadState = ApkDownloadState.Idle,
    onDownloadApk: ((String) -> Unit)? = null,
    onInstallApk: ((File) -> Unit)? = null,
    onResetApkDownload: () -> Unit = {},
    showAppUpdateSection: Boolean = true,
    backupContent: (@Composable () -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val effectiveInstallApk: (File) -> Unit = onInstallApk ?: { file ->
        launchApkInstaller(context, file)
    }

    LaunchedEffect(apkDownloadState) {
        if (apkDownloadState is ApkDownloadState.ReadyToInstall) {
            effectiveInstallApk(apkDownloadState.file)
        }
    }

    val currentTheme = SpojThemeMode.fromStored(settings.themeMode)
    val currentLanguage = AppLanguage.fromStored(settings.appLanguage)
    var advancedExpanded by rememberSaveable { mutableStateOf(false) }
    val floatingPillBottomClearance =
        108.dp + WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(
            start = 16.dp,
            top = 16.dp,
            end = 16.dp,
            bottom = floatingPillBottomClearance,
        ),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        // 1. Everyday essentials: Appearance + One-hand mode + Auto-updates + Backup
        item(key = "settings_essentials") {
            SectionHeader(stringResource(R.string.settings_section_appearance))
            Spacer(Modifier.height(8.dp))
            Text(
                text = stringResource(R.string.settings_theme_label),
                style = MaterialTheme.typography.titleSmall,
            )
            Spacer(Modifier.height(6.dp))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                val themeLabels = listOf(
                    SpojThemeMode.SYSTEM to R.string.settings_theme_system,
                    SpojThemeMode.LIGHT to R.string.settings_theme_light,
                    SpojThemeMode.DARK to R.string.settings_theme_dark,
                    SpojThemeMode.AMOLED to R.string.settings_theme_amoled,
                )
                themeLabels.forEach { (mode, resId) ->
                    FilterChip(
                        selected = currentTheme == mode,
                        onClick = { onThemeModeChange(mode) },
                        label = { Text(stringResource(resId)) },
                    )
                }
            }

            Spacer(Modifier.height(8.dp))
            SettingSwitchRow(
                title = stringResource(R.string.settings_search_bar_bottom),
                subtitle = stringResource(R.string.settings_search_bar_bottom_desc),
                checked = settings.searchBarAtBottom,
                onCheckedChange = onSearchBarAtBottomChange,
            )
            SettingSwitchRow(
                title = stringResource(R.string.settings_auto_update),
                checked = settings.autoUpdateEnabled,
                onCheckedChange = onAutoUpdateChange,
            )
        }

        if (backupContent != null) {
            item(key = "settings_backup_card") {
                backupContent()
            }
        }

        // 2. Collapsible Advanced settings (language, larger departure times, Wi-Fi only, routing defaults)
        item(key = "settings_advanced_section") {
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                ),
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable(role = Role.Button) { advancedExpanded = !advancedExpanded },
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = stringResource(RegionsR.string.settings_section_advanced),
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.primary,
                            )
                            Text(
                                text = stringResource(RegionsR.string.settings_section_advanced_subtitle),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Icon(
                            imageVector = if (advancedExpanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }

                    if (advancedExpanded) {
                        HorizontalDivider()

                        SettingSwitchRow(
                            title = stringResource(RegionsR.string.settings_large_departure_times),
                            subtitle = stringResource(RegionsR.string.settings_large_departure_times_desc),
                            checked = settings.largeDepartureTimes,
                            onCheckedChange = onLargeDepartureTimesChange,
                        )

                        SettingSwitchRow(
                            title = stringResource(R.string.settings_wifi_only),
                            checked = settings.wifiOnlyUpdates,
                            onCheckedChange = onWifiOnlyChange,
                        )

                        Text(
                            text = stringResource(R.string.settings_language_label),
                            style = MaterialTheme.typography.titleSmall,
                        )
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            val languageLabels = listOf(
                                AppLanguage.SYSTEM to R.string.settings_language_system,
                                AppLanguage.SK to R.string.settings_language_sk,
                                AppLanguage.CS to R.string.settings_language_cs,
                            )
                            languageLabels.forEach { (lang, resId) ->
                                FilterChip(
                                    selected = currentLanguage == lang,
                                    onClick = { onLanguageChange(lang) },
                                    label = { Text(stringResource(resId)) },
                                )
                            }
                        }

                        HorizontalDivider()

                        SectionHeader(stringResource(R.string.settings_section_routing))
                        SettingSwitchRow(
                            title = stringResource(R.string.settings_include_walking_time),
                            subtitle = stringResource(R.string.settings_include_walking_time_desc),
                            checked = settings.includeWalkingTime,
                            onCheckedChange = onIncludeWalkingTimeChange,
                        )
                        SettingSwitchRow(
                            title = stringResource(R.string.settings_wheelchair_only),
                            checked = settings.wheelchairAccessibleOnly,
                            onCheckedChange = onWheelchairOnlyChange,
                        )

                        Text(
                            text = stringResource(R.string.settings_max_transfers, settings.maxTransfers),
                            style = MaterialTheme.typography.bodyMedium,
                        )
                        Slider(
                            value = settings.maxTransfers.toFloat(),
                            onValueChange = { onMaxTransfersChange(it.roundToInt()) },
                            valueRange = 0f..5f,
                            steps = 4,
                        )

                        val transferMin = (settings.minTransferTimeSec / 60).coerceIn(1, 10)
                        Text(
                            text = stringResource(R.string.settings_min_transfer_time, transferMin),
                            style = MaterialTheme.typography.bodyMedium,
                        )
                        Slider(
                            value = transferMin.toFloat(),
                            onValueChange = { onMinTransferTimeChange(it.roundToInt() * 60) },
                            valueRange = 1f..10f,
                            steps = 8,
                        )

                        Text(
                            text = stringResource(R.string.settings_walking_speed),
                            style = MaterialTheme.typography.titleSmall,
                        )
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            val speeds = listOf(
                                1.0 to R.string.settings_walk_slow,
                                1.35 to R.string.settings_walk_normal,
                                1.65 to R.string.settings_walk_fast,
                            )
                            speeds.forEach { (mps, resId) ->
                                FilterChip(
                                    selected = kotlin.math.abs(settings.walkingSpeedMps - mps) < 0.15,
                                    onClick = { onWalkingSpeedChange(mps) },
                                    label = { Text(stringResource(resId)) },
                                )
                            }
                        }
                    }
                }
            }
        }

        if (showAppUpdateSection) {
            item { HorizontalDivider() }

            // In-App GitHub Update Checker section
            item {
                SectionHeader(stringResource(RegionsR.string.settings_section_app_update))
            Spacer(Modifier.height(8.dp))
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(14.dp),
                colors = CardDefaults.cardColors(
                    containerColor = if (appUpdateState is AppUpdateUiState.UpdateAvailable) {
                        MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f)
                    } else {
                        MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f)
                    },
                ),
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    if (currentVersionName.isNotBlank()) {
                        Text(
                            text = stringResource(RegionsR.string.settings_app_version_current, currentVersionName),
                            style = MaterialTheme.typography.titleSmall,
                        )
                    }

                    when (appUpdateState) {
                        AppUpdateUiState.Idle -> Unit
                        AppUpdateUiState.Checking -> {
                            Text(
                                text = stringResource(RegionsR.string.settings_app_update_checking),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        is AppUpdateUiState.UpToDate -> {
                            Text(
                                text = stringResource(RegionsR.string.settings_app_update_up_to_date),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.primary,
                            )
                        }
                        is AppUpdateUiState.UpdateAvailable -> {
                            Text(
                                text = stringResource(
                                    RegionsR.string.settings_app_update_available,
                                    appUpdateState.release.tagName,
                                ),
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.primary,
                            )

                            val apkUrl = appUpdateState.release.apkDownloadUrl
                            if (!apkUrl.isNullOrBlank() && onDownloadApk != null) {
                                when (apkDownloadState) {
                                    ApkDownloadState.Idle -> {
                                        Button(
                                            onClick = { onDownloadApk(apkUrl) },
                                            modifier = Modifier.fillMaxWidth(),
                                        ) {
                                            Icon(
                                                Icons.Rounded.CloudDownload,
                                                contentDescription = null,
                                                modifier = Modifier.size(18.dp),
                                            )
                                            Spacer(Modifier.width(8.dp))
                                            Text(stringResource(RegionsR.string.settings_app_update_download_install))
                                        }
                                    }

                                    is ApkDownloadState.Downloading -> {
                                        val total = apkDownloadState.totalBytes
                                        if (total != null && total > 0L) {
                                            LinearProgressIndicator(
                                                progress = { apkDownloadState.percent / 100f },
                                                modifier = Modifier.fillMaxWidth(),
                                            )
                                            Text(
                                                text = stringResource(
                                                    RegionsR.string.settings_app_update_downloading,
                                                    apkDownloadState.percent,
                                                    RegionFormatters.formatBytes(apkDownloadState.bytesRead),
                                                    RegionFormatters.formatBytes(total),
                                                ),
                                                style = MaterialTheme.typography.labelMedium,
                                                color = MaterialTheme.colorScheme.primary,
                                            )
                                        } else {
                                            LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                                            Text(
                                                text = stringResource(
                                                    RegionsR.string.settings_app_update_downloading_unknown,
                                                    RegionFormatters.formatBytes(apkDownloadState.bytesRead),
                                                ),
                                                style = MaterialTheme.typography.labelMedium,
                                                color = MaterialTheme.colorScheme.primary,
                                            )
                                        }
                                    }

                                    is ApkDownloadState.ReadyToInstall -> {
                                        Button(
                                            onClick = { effectiveInstallApk(apkDownloadState.file) },
                                            modifier = Modifier.fillMaxWidth(),
                                        ) {
                                            Text(stringResource(RegionsR.string.settings_app_update_install_now))
                                        }
                                        Text(
                                            text = stringResource(RegionsR.string.settings_app_update_ready_hint),
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    }

                                    is ApkDownloadState.Error -> {
                                        Text(
                                            text = stringResource(
                                                RegionsR.string.settings_app_update_download_error,
                                                apkDownloadState.message,
                                            ),
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.error,
                                        )
                                        Button(
                                            onClick = {
                                                onResetApkDownload()
                                                onDownloadApk(apkUrl)
                                            },
                                            modifier = Modifier.fillMaxWidth(),
                                        ) {
                                            Text(stringResource(RegionsR.string.settings_app_update_retry))
                                        }
                                        TextButton(
                                            onClick = {
                                                runCatching {
                                                    context.startActivity(
                                                        Intent(
                                                            Intent.ACTION_VIEW,
                                                            Uri.parse(appUpdateState.release.htmlUrl),
                                                        ).apply {
                                                            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                                        }
                                                    )
                                                }
                                            },
                                            modifier = Modifier.fillMaxWidth(),
                                        ) {
                                            Text(stringResource(RegionsR.string.settings_app_update_open_browser))
                                        }
                                    }
                                }
                            } else {
                                // Fallback to browser when release has no direct APK asset or no in-app downloader callback
                                Button(
                                    onClick = {
                                        val url = apkUrl ?: appUpdateState.release.htmlUrl
                                        runCatching {
                                            context.startActivity(
                                                Intent(Intent.ACTION_VIEW, Uri.parse(url)).apply {
                                                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                                }
                                            )
                                        }
                                    },
                                    modifier = Modifier.fillMaxWidth(),
                                ) {
                                    Text(stringResource(RegionsR.string.settings_app_update_download))
                                }
                            }
                        }
                        is AppUpdateUiState.Error -> {
                            Text(
                                text = stringResource(
                                    RegionsR.string.settings_app_update_error,
                                    appUpdateState.message,
                                ),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.error,
                            )
                        }
                    }

                    OutlinedButton(
                        onClick = onCheckAppUpdate,
                        enabled = appUpdateState !is AppUpdateUiState.Checking,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(stringResource(RegionsR.string.settings_app_update_check))
                    }
                }
            }
            }
        }
    }
}

@Composable
private fun SectionHeader(title: String) {
    Text(
        text = title,
        style = MaterialTheme.typography.titleMedium,
        color = MaterialTheme.colorScheme.primary,
    )
}

@Composable
private fun SettingSwitchRow(
    title: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    subtitle: String? = null,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyMedium,
            )
            if (!subtitle.isNullOrBlank()) {
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}
