package dev.spojka.transit.feature.regions

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.AssistChip
import androidx.compose.material3.AssistChipDefaults
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.spojka.transit.core.model.CountryCode
import dev.spojka.transit.core.model.RegionCapability
import dev.spojka.transit.core.model.RegionDataStatus
import dev.spojka.transit.core.ui.R as CoreUiR
import dev.spojka.transit.core.ui.locale.AppLanguage
import dev.spojka.transit.data.gtfs.RegionUpdateProgress

/**
 * First-launch Welcome & Region Picker screen:
 *  - Quick SK / CZ language switch in the top-right corner
 *  - 1-line value proposition (offline, live delays, zero ads)
 *  - 1-tap GPS auto-detect CTA to pin the user's local region at the top
 *  - Instant diacritics-insensitive search + country/GPS filter chips
 *  - Calm, jargon-free region cards supporting multi-region download before entering the app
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
    onDetectLocation: (() -> Unit)? = null,
    isDetectingLocation: Boolean = false,
    showLanguageSwitch: Boolean = false,
    onLanguageSelected: ((AppLanguage) -> Unit)? = null,
) {
    var searchQuery by rememberSaveable { mutableStateOf("") }
    var selectedFilter by rememberSaveable { mutableStateOf(RegionQuickFilter.ALL) }
    val preferredCountry = if (languageTag.lowercase().startsWith("cs")) {
        CountryCode.CZ
    } else {
        CountryCode.SK
    }

    val orderedRegions = remember(enabledRegions, detectedRegionId, searchQuery, selectedFilter, preferredCountry) {
        RegionSearchMatcher.filterAndSort(
            regions = enabledRegions,
            query = searchQuery,
            filter = selectedFilter,
            detectedRegionId = detectedRegionId,
            preferredCountry = preferredCountry,
        )
    }
    val installedCount = remember(enabledRegions) { enabledRegions.count { it.isInstalled } }

    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(horizontal = 20.dp),
    ) {
        LazyColumn(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth(),
            contentPadding = PaddingValues(top = 12.dp, bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (showLanguageSwitch && onLanguageSelected != null) {
                item(key = "onboarding_language_bar") {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.End,
                    ) {
                        OnboardingLanguageSwitch(
                            languageTag = languageTag,
                            onLanguageSelected = onLanguageSelected,
                        )
                    }
                }
            }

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

                    if (detectedRegionId == null && onDetectLocation != null) {
                        Spacer(Modifier.height(2.dp))
                        FilledTonalButton(
                            onClick = onDetectLocation,
                            enabled = !isDetectingLocation,
                            shape = RoundedCornerShape(50),
                            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                        ) {
                            if (isDetectingLocation) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(16.dp),
                                    strokeWidth = 2.dp,
                                )
                                Spacer(Modifier.width(8.dp))
                                Text(text = stringResource(R.string.onboarding_detecting_gps))
                            } else {
                                Icon(
                                    imageVector = Icons.Rounded.MyLocation,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp),
                                )
                                Spacer(Modifier.width(8.dp))
                                Text(text = stringResource(R.string.onboarding_detect_gps_cta))
                            }
                        }
                    }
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

        if (installedCount > 0) {
            Button(
                onClick = onSkip,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 12.dp),
            ) {
                Text(
                    text = stringResource(R.string.onboarding_continue_count, installedCount),
                    fontWeight = FontWeight.SemiBold,
                )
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

@Composable
private fun OnboardingLanguageSwitch(
    languageTag: String,
    onLanguageSelected: (AppLanguage) -> Unit,
) {
    val isCs = languageTag.lowercase().startsWith("cs")
    Surface(
        shape = RoundedCornerShape(50),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
    ) {
        Row(
            modifier = Modifier.padding(3.dp),
            horizontalArrangement = Arrangement.spacedBy(2.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            LanguagePillOption(
                label = "SK",
                selected = !isCs,
                onClick = { onLanguageSelected(AppLanguage.SK) },
            )
            LanguagePillOption(
                label = "CZ",
                selected = isCs,
                onClick = { onLanguageSelected(AppLanguage.CS) },
            )
        }
    }
}

@Composable
private fun LanguagePillOption(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(50))
            .background(
                if (selected) MaterialTheme.colorScheme.primary
                else MaterialTheme.colorScheme.surfaceContainerHigh,
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 5.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.Bold,
            color = if (selected) MaterialTheme.colorScheme.onPrimary
            else MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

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
    val hasLiveGps = RegionCapability.LIVE_GPS in card.definition.capabilities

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
                // Opaque tint (no alpha) so the card shadow can never show through the container.
                MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.28f)
                    .compositeOver(MaterialTheme.colorScheme.surface)
            } else {
                MaterialTheme.colorScheme.surfaceContainerLow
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
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )

            if (hasLiveGps || card.downloadSizeBytes > 0L) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    if (hasLiveGps) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp),
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(7.dp)
                                    .clip(CircleShape)
                                    .background(MaterialTheme.colorScheme.primary),
                            )
                            Text(
                                text = stringResource(CoreUiR.string.regions_cap_live_gps),
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.primary,
                                fontWeight = FontWeight.Medium,
                            )
                        }
                    }
                    if (card.downloadSizeBytes > 0L) {
                        Text(
                            text = RegionFormatters.formatBytes(card.downloadSizeBytes),
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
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
            } else if (progress?.status == RegionDataStatus.ERROR && !card.isInstalled) {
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
                            imageVector = Icons.Rounded.WarningAmber,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onErrorContainer,
                            modifier = Modifier.size(18.dp),
                        )
                        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(
                                text = stringResource(R.string.region_stage_failed),
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onErrorContainer,
                            )
                            progress.errorMessage?.takeIf { it.isNotBlank() }?.let { err ->
                                Text(
                                    text = err,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onErrorContainer,
                                    maxLines = 3,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                    }
                }
            }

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
                val isRetry = progress?.status == RegionDataStatus.ERROR
                Button(
                    onClick = onDownload,
                    enabled = !isBusy,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Icon(
                        imageVector = if (isRetry) Icons.Rounded.Refresh else Icons.Rounded.CloudDownload,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(Modifier.width(8.dp))
                    val sizeSuffix = card.downloadSizeBytes
                        .takeIf { it > 0L && !isRetry }
                        ?.let { " (${RegionFormatters.formatBytes(it)})" }
                        .orEmpty()
                    Text(
                        text = stringResource(
                            if (isRetry) CoreUiR.string.regions_action_retry else CoreUiR.string.regions_action_download
                        ) + sizeSuffix
                    )
                }
            }
        }
    }
}
