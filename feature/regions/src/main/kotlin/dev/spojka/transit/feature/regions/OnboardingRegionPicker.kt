package dev.spojka.transit.feature.regions

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.CloudDownload
import androidx.compose.material.icons.rounded.DirectionsTransit
import androidx.compose.material.icons.rounded.MyLocation
import androidx.compose.material3.AssistChip
import androidx.compose.material3.AssistChipDefaults
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import dev.spojka.transit.core.model.RegionCapability
import dev.spojka.transit.core.model.RegionDataStatus
import dev.spojka.transit.core.ui.R as CoreUiR
import dev.spojka.transit.data.gtfs.RegionUpdateProgress

/**
 * Reusable Material 3 first-launch Welcome & Region Picker screen.
 * Highlights the GPS-detected city (if any) at the top with 1-tap offline download cards
 * showing real `.db.gz` sizes, validity dates, and live download/import progress.
 */
@Composable
fun OnboardingRegionPicker(
    enabledRegions: List<RegionCardUiModel>,
    detectedRegionId: String?,
    progressMap: Map<String, RegionUpdateProgress>,
    onDownloadRegion: (String) -> Unit,
    onSkip: () -> Unit,
    modifier: Modifier = Modifier,
    languageTag: String = "sk",
) {
    var searchQuery by rememberSaveable { mutableStateOf("") }
    var selectedFilter by rememberSaveable { mutableStateOf(RegionQuickFilter.ALL) }

    val orderedRegions = remember(enabledRegions, detectedRegionId, searchQuery, selectedFilter) {
        RegionSearchMatcher.filterAndSort(
            regions = enabledRegions,
            query = searchQuery,
            filter = selectedFilter,
            detectedRegionId = detectedRegionId,
        )
    }
    val hasInstalledAny = remember(enabledRegions) { enabledRegions.any { it.isInstalled } }

    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(horizontal = 20.dp),
    ) {
        LazyColumn(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth(),
            contentPadding = PaddingValues(top = 24.dp, bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item(key = "onboarding_hero") {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 4.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Surface(
                        shape = CircleShape,
                        color = MaterialTheme.colorScheme.primaryContainer,
                        modifier = Modifier.size(56.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.DirectionsTransit,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onPrimaryContainer,
                            modifier = Modifier
                                .padding(12.dp)
                                .fillMaxSize(),
                        )
                    }
                    Text(
                        text = stringResource(R.string.onboarding_welcome_title),
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.Bold,
                        textAlign = TextAlign.Center,
                    )
                    Text(
                        text = stringResource(R.string.onboarding_welcome_subtitle),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                    )
                }
            }

            item(key = "onboarding_search_filters") {
                RegionSearchBarAndFilters(
                    query = searchQuery,
                    onQueryChange = { searchQuery = it },
                    selectedFilter = selectedFilter,
                    onFilterSelected = { selectedFilter = it },
                    allRegions = enabledRegions,
                    showInstalledFilter = false,
                )
            }

            if (orderedRegions.isEmpty()) {
                item(key = "onboarding_empty") {
                    RegionEmptySearchState(
                        onReset = {
                            searchQuery = ""
                            selectedFilter = RegionQuickFilter.ALL
                        },
                    )
                }
            } else {
                if (searchQuery.isNotBlank() || selectedFilter != RegionQuickFilter.ALL) {
                    item(key = "onboarding_results_count") {
                        Text(
                            text = stringResource(R.string.regions_search_results_count, orderedRegions.size),
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                items(orderedRegions, key = { it.definition.id }) { card ->
                    val isDetected = detectedRegionId != null && card.definition.id == detectedRegionId
                    val liveProgress = progressMap[card.definition.id] ?: card.progress
                    OnboardingRegionCard(
                        card = card,
                        isDetectedByGps = isDetected,
                        progress = liveProgress,
                        languageTag = languageTag,
                        onDownload = { onDownloadRegion(card.definition.id) },
                    )
                }
            }
        }

        if (hasInstalledAny) {
            Button(
                onClick = onSkip,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 12.dp),
            ) {
                Text(text = stringResource(R.string.onboarding_continue))
            }
        } else {
            TextButton(
                onClick = onSkip,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 12.dp),
            ) {
                Text(text = stringResource(R.string.onboarding_skip))
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun OnboardingRegionCard(
    card: RegionCardUiModel,
    isDetectedByGps: Boolean,
    progress: RegionUpdateProgress?,
    languageTag: String,
    onDownload: () -> Unit,
) {
    val isBusy = progress?.status == RegionDataStatus.DOWNLOADING ||
        progress?.status == RegionDataStatus.IMPORTING ||
        card.isBusy

    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(18.dp),
        border = if (isDetectedByGps) {
            BorderStroke(1.5.dp, MaterialTheme.colorScheme.primary)
        } else {
            null
        },
        colors = CardDefaults.cardColors(
            containerColor = if (isDetectedByGps) {
                MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.28f)
            } else {
                MaterialTheme.colorScheme.surface
            },
        ),
        elevation = CardDefaults.cardElevation(defaultElevation = if (isDetectedByGps) 2.dp else 1.dp),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            if (isDetectedByGps) {
                AssistChip(
                    onClick = {},
                    label = {
                        Text(
                            text = stringResource(R.string.onboarding_detected_gps_badge),
                            fontWeight = FontWeight.SemiBold,
                        )
                    },
                    leadingIcon = {
                        Icon(
                            imageVector = Icons.Rounded.MyLocation,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp),
                        )
                    },
                    colors = AssistChipDefaults.assistChipColors(
                        containerColor = MaterialTheme.colorScheme.primaryContainer,
                        labelColor = MaterialTheme.colorScheme.onPrimaryContainer,
                        leadingIconContentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                    ),
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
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
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.weight(1f),
                )
            }

            Text(
                text = card.definition.description.forLocale(languageTag),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                if (RegionCapability.OFFLINE_SCHEDULE in card.definition.capabilities) {
                    OnboardingCapabilityChip(stringResource(CoreUiR.string.regions_cap_offline))
                }
                if (RegionCapability.LIVE_GPS in card.definition.capabilities) {
                    OnboardingCapabilityChip(stringResource(CoreUiR.string.regions_cap_live_gps))
                }
                if (RegionCapability.SCHEDULE_INTERPOLATION in card.definition.capabilities) {
                    OnboardingCapabilityChip(stringResource(CoreUiR.string.regions_cap_estimated))
                }
            }

            val validFrom = card.installedInfo?.validFrom ?: card.manifestEntry?.validFrom ?: 0
            val validTo = card.installedInfo?.validTo ?: card.manifestEntry?.validTo ?: 0
            if (validFrom > 0 && validTo > 0) {
                Text(
                    text = stringResource(
                        CoreUiR.string.regions_validity,
                        RegionFormatters.formatGtfsDate(validFrom),
                        RegionFormatters.formatGtfsDate(validTo),
                    ),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            if (card.downloadSizeBytes > 0L) {
                val sizeLabel = if (card.diskSizeBytes > 0L) {
                    stringResource(
                        CoreUiR.string.regions_size_info,
                        RegionFormatters.formatBytes(card.downloadSizeBytes),
                        RegionFormatters.formatBytes(card.diskSizeBytes),
                    )
                } else {
                    RegionFormatters.formatBytes(card.downloadSizeBytes)
                }
                Text(
                    text = sizeLabel,
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            if (isBusy) {
                val pct = (progress?.progressPercent ?: 0).coerceIn(0, 100)
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    LinearProgressIndicator(
                        progress = { pct / 100f },
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Text(
                        text = "${stringResource(RegionFormatters.stageLabelResId(progress?.stage))} ($pct%)",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary,
                    )
                }
            }

            Spacer(Modifier.height(2.dp))

            if (card.isInstalled) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.CheckCircle,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(18.dp),
                    )
                    Text(
                        text = stringResource(R.string.onboarding_installed_badge),
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.primary,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
            } else {
                Button(
                    onClick = onDownload,
                    enabled = !isBusy,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.CloudDownload,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(Modifier.width(8.dp))
                    val sizeSuffix = card.downloadSizeBytes
                        .takeIf { it > 0L }
                        ?.let { " (${RegionFormatters.formatBytes(it)})" }
                        .orEmpty()
                    Text(text = stringResource(CoreUiR.string.regions_action_download) + sizeSuffix)
                }
            }
        }
    }
}

@Composable
private fun OnboardingCapabilityChip(label: String) {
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
