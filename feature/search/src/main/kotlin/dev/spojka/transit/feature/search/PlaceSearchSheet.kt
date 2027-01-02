package dev.spojka.transit.feature.search

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DirectionsTransit
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.LocationOn
import androidx.compose.material.icons.rounded.MyLocation
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.spojka.transit.core.database.region.StopDisambiguationFormatter
import dev.spojka.transit.core.model.Route
import dev.spojka.transit.core.routing.RoutePlace
import dev.spojka.transit.core.ui.components.LineBadge

/**
 * Intelligent fuzzy search picker across:
 *  - Grouped offline Stops (diacritics + CZ/SK abbreviations + expandable individual platforms)
 *  - OpenStreetMap Addresses (Photon/Nominatim, bbox-scoped & offline-safe)
 *  - Transit Line Numbers (opens line timetable)
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun PlaceSearchSheet(
    regionId: String?,
    target: PlacePickerTarget,
    currentLocation: LocationSnapshot?,
    viewModel: PlaceSearchViewModel,
    onPlaceSelected: (RoutePlace) -> Unit,
    onRouteSelected: (Route) -> Unit,
    onDismiss: () -> Unit,
    canRemoveShortcut: Boolean = false,
    onRemoveShortcut: (() -> Unit)? = null,
    onCrossRegionPlaceSelected: ((regionId: String, place: RoutePlace) -> Unit)? = null,
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val focusRequester = remember { FocusRequester() }
    val isShortcutTarget = target == PlacePickerTarget.SHORTCUT_HOME || target == PlacePickerTarget.SHORTCUT_WORK

    LaunchedEffect(Unit) {
        runCatching { focusRequester.requestFocus() }
    }

    val title = when (target) {
        PlacePickerTarget.ORIGIN -> stringResource(R.string.picker_title_origin)
        PlacePickerTarget.DESTINATION -> stringResource(R.string.picker_title_destination)
        PlacePickerTarget.SHORTCUT_HOME -> stringResource(R.string.picker_title_shortcut, stringResource(R.string.shortcut_home))
        PlacePickerTarget.SHORTCUT_WORK -> stringResource(R.string.picker_title_shortcut, stringResource(R.string.shortcut_work))
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier.weight(1f),
                )
                if (canRemoveShortcut && onRemoveShortcut != null) {
                    TextButton(onClick = onRemoveShortcut) {
                        Text(
                            text = stringResource(R.string.shortcut_remove_action),
                            color = MaterialTheme.colorScheme.error,
                        )
                    }
                }
            }

            OutlinedTextField(
                value = state.query,
                onValueChange = { viewModel.onQueryChanged(regionId, it) },
                placeholder = { Text(stringResource(R.string.picker_search_hint)) },
                leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
                trailingIcon = if (state.query.isNotEmpty()) {
                    {
                        IconButton(onClick = { viewModel.onQueryChanged(regionId, "") }) {
                            Icon(
                                imageVector = Icons.Rounded.Close,
                                contentDescription = stringResource(R.string.action_clear),
                            )
                        }
                    }
                } else {
                    null
                },
                singleLine = true,
                modifier = Modifier
                    .fillMaxWidth()
                    .focusRequester(focusRequester),
            )

            if (state.isSearching) {
                LinearProgressIndicator(modifier = Modifier.fillMaxWidth().height(2.dp))
            }

            if (currentLocation != null) {
                val locRowLabel = stringResource(
                    if (isShortcutTarget) R.string.picker_use_current_location else R.string.search_my_location
                )
                val gpsSavedLabel = stringResource(R.string.picker_current_location_saved_label)
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable {
                            onPlaceSelected(
                                RoutePlace.CoordinatePlace(
                                    lat = currentLocation.lat,
                                    lon = currentLocation.lon,
                                    label = if (isShortcutTarget) gpsSavedLabel else null,
                                )
                            )
                        },
                    shape = RoundedCornerShape(10.dp),
                    color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.4f),
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Icon(Icons.Rounded.MyLocation, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                        Text(text = locRowLabel, style = MaterialTheme.typography.titleSmall)
                    }
                }
            }

            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(420.dp),
                contentPadding = PaddingValues(bottom = 24.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                // Matching lines
                if (state.matchingRoutes.isNotEmpty()) {
                    item(key = "section_lines") {
                        Text(
                            text = stringResource(R.string.picker_section_lines),
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.primary,
                        )
                        Spacer(Modifier.height(4.dp))
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            state.matchingRoutes.forEach { route ->
                                LineBadge(
                                    routeShortName = route.shortName,
                                    routeType = route.routeType,
                                    routeColorHex = route.color,
                                    routeTextColorHex = route.textColor,
                                    modifier = Modifier.clickable { onRouteSelected(route) },
                                )
                            }
                        }
                        Spacer(Modifier.height(6.dp))
                        HorizontalDivider()
                    }
                }

                // Grouped stops with expandable individual platforms
                if (state.stopGroups.isNotEmpty()) {
                    val duplicateNames = StopDisambiguationFormatter.findDuplicateNormalizedNames(state.stopGroups)
                    item(key = "section_stops") {
                        Text(
                            text = stringResource(R.string.picker_section_stops),
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.primary,
                        )
                    }
                    itemsIndexed(state.stopGroups, key = { idx, it -> "sg_${idx}_${it.primaryStop.stopId}" }) { _, group ->
                        val isExpanded = group.primaryStop.stopId in state.expandedStopGroupKeys
                        val platformPrefix = stringResource(R.string.stop_disambig_platform_short)
                        val directionPrefix = stringResource(R.string.stop_disambig_direction_prefix)
                        val isDuplicateName = StopDisambiguationFormatter.normalizedNameKey(group.primaryStop) in duplicateNames
                        val disambigSubtitle = StopDisambiguationFormatter.formatGroupSubtitle(
                            group = group,
                            isDuplicateName = isDuplicateName,
                            platformPrefix = platformPrefix,
                            directionPrefix = directionPrefix,
                        )
                        val distanceText = currentLocation?.let { loc ->
                            StopDistanceFormatter.formatDistance(
                                userLat = loc.lat,
                                userLon = loc.lon,
                                stopLat = group.primaryStop.lat,
                                stopLon = group.primaryStop.lon,
                            )
                        }
                        Column {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        val place = if (group.platforms.size > 1) {
                                            RoutePlace.StationGroupPlace(
                                                stationName = group.primaryStop.stopName,
                                                stopIds = group.allStopIds,
                                                parentStationId = group.primaryStop.stopId,
                                                lat = group.primaryStop.lat,
                                                lon = group.primaryStop.lon,
                                            )
                                        } else {
                                            RoutePlace.StopPlace(
                                                stopId = group.primaryStop.stopId,
                                                stopName = group.primaryStop.stopName,
                                                lat = group.primaryStop.lat,
                                                lon = group.primaryStop.lon,
                                            )
                                        }
                                        onPlaceSelected(place)
                                    }
                                    .padding(vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Icon(
                                    Icons.Rounded.DirectionsTransit,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(20.dp),
                                )
                                Spacer(Modifier.width(10.dp))
                                Column(
                                    modifier = Modifier.weight(1f),
                                    verticalArrangement = Arrangement.spacedBy(2.dp),
                                ) {
                                    Text(
                                        text = group.primaryStop.stopName,
                                        style = MaterialTheme.typography.bodyMedium,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    if (disambigSubtitle != null) {
                                        Text(
                                            text = disambigSubtitle,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    }
                                    if (group.routeTypes.isNotEmpty() || group.platforms.size > 1) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                                        ) {
                                            if (group.routeTypes.isNotEmpty()) {
                                                StopModeBadgesRow(routeTypes = group.routeTypes)
                                            }
                                            if (group.platforms.size > 1) {
                                                Text(
                                                    text = stringResource(R.string.picker_platforms_expand, group.platforms.size),
                                                    style = MaterialTheme.typography.labelMedium,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                )
                                            }
                                        }
                                    }
                                }
                                if (distanceText != null) {
                                    Text(
                                        text = distanceText,
                                        style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum"),
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.padding(horizontal = 6.dp),
                                    )
                                }
                                if (group.platforms.size > 1) {
                                    IconButton(onClick = { viewModel.toggleStopGroupExpanded(group.primaryStop.stopId) }) {
                                        Icon(
                                            imageVector = if (isExpanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                                            contentDescription = null,
                                        )
                                    }
                                }
                            }

                            if (isExpanded) {
                                group.platforms.forEach { platform ->
                                    val platLabel = platform.platformCode?.takeIf { it.isNotBlank() } ?: platform.stopId
                                    val platText = StopDisambiguationFormatter.formatPlatformSubtitle(
                                        platform = platform,
                                        headsigns = group.platformHeadsigns[platform.stopId].orEmpty(),
                                        platformPrefix = platformPrefix,
                                        directionPrefix = directionPrefix,
                                    )
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clickable {
                                                onPlaceSelected(
                                                    RoutePlace.StopPlace(
                                                        stopId = platform.stopId,
                                                        stopName = "${platform.stopName} ($platLabel)",
                                                        lat = platform.lat,
                                                        lon = platform.lon,
                                                    )
                                                )
                                            }
                                            .padding(start = 36.dp, top = 6.dp, bottom = 6.dp, end = 8.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        Text(
                                            text = platText,
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    }
                                }
                            }
                            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
                        }
                    }
                }

                // OSM Addresses
                if (state.addresses.isNotEmpty() || state.isAddressesOffline) {
                    item(key = "section_addresses") {
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = stringResource(R.string.picker_section_addresses),
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.primary,
                        )
                    }
                    if (state.isAddressesOffline) {
                        item(key = "addr_offline") {
                            Text(
                                text = stringResource(R.string.picker_addresses_offline),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    } else {
                        itemsIndexed(state.addresses, key = { idx, it -> "addr_${idx}_${it.lat}_${it.lon}_${it.label}" }) { _, addr ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        onPlaceSelected(
                                            RoutePlace.CoordinatePlace(
                                                lat = addr.lat,
                                                lon = addr.lon,
                                                label = addr.label,
                                            )
                                        )
                                    }
                                    .padding(vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                Icon(
                                    Icons.Rounded.LocationOn,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.secondary,
                                    modifier = Modifier.size(20.dp),
                                )
                                Text(
                                    text = addr.label,
                                    style = MaterialTheme.typography.bodyMedium,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
                        }
                    }
                }

                if (state.crossRegionMatches.isNotEmpty() && onCrossRegionPlaceSelected != null) {
                    item(key = "section_other_regions") {
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = stringResource(R.string.picker_section_other_regions),
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.primary,
                        )
                    }
                    itemsIndexed(
                        state.crossRegionMatches,
                        key = { idx, it -> "cr_${idx}_${it.regionId}_${it.stopGroup.primaryStop.stopId}" },
                    ) { _, match ->
                        val group = match.stopGroup
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    val place = if (group.platforms.size > 1) {
                                        RoutePlace.StationGroupPlace(
                                            stationName = group.primaryStop.stopName,
                                            stopIds = group.allStopIds,
                                            parentStationId = group.primaryStop.stopId,
                                            lat = group.primaryStop.lat,
                                            lon = group.primaryStop.lon,
                                        )
                                    } else {
                                        RoutePlace.StopPlace(
                                            stopId = group.primaryStop.stopId,
                                            stopName = group.primaryStop.stopName,
                                            lat = group.primaryStop.lat,
                                            lon = group.primaryStop.lon,
                                        )
                                    }
                                    onCrossRegionPlaceSelected(match.regionId, place)
                                }
                                .padding(vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Public,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.tertiary,
                                modifier = Modifier.size(20.dp),
                            )
                            Column(
                                modifier = Modifier.weight(1f),
                                verticalArrangement = Arrangement.spacedBy(2.dp),
                            ) {
                                Text(
                                    text = group.primaryStop.stopName,
                                    style = MaterialTheme.typography.bodyMedium,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Text(
                                    text = stringResource(R.string.picker_switch_region_hint, match.regionName),
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.primary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
                    }
                }

                if (state.query.trim().length < 2 && state.matchingRoutes.isEmpty()) {
                    item(key = "picker_hint") {
                        Text(
                            text = stringResource(R.string.picker_empty),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(top = 8.dp),
                        )
                    }
                } else if (!state.isSearching &&
                    state.query.trim().length >= 2 &&
                    state.stopGroups.isEmpty() &&
                    state.addresses.isEmpty() &&
                    state.matchingRoutes.isEmpty() &&
                    state.crossRegionMatches.isEmpty()
                ) {
                    item(key = "picker_no_results") {
                        Text(
                            text = stringResource(R.string.picker_no_results),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(top = 8.dp),
                        )
                    }
                }
            }
        }
    }
}
