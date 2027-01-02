package dev.spojka.transit.feature.map

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DarkMode
import androidx.compose.material.icons.rounded.DirectionsBus
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.ElectricCar
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.LayersClear
import androidx.compose.material.icons.rounded.LightMode
import androidx.compose.material.icons.rounded.MyLocation
import androidx.compose.material.icons.rounded.PedalBike
import androidx.compose.material.icons.rounded.Place
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.Train
import androidx.compose.material.icons.rounded.Tram
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.FloatingActionButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.InputChip
import androidx.compose.material3.InputChipDefaults
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SmallFloatingActionButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.spojka.transit.core.database.region.StopGroup
import dev.spojka.transit.core.model.RouteType
import dev.spojka.transit.core.ui.components.DelayBadge
import dev.spojka.transit.core.ui.components.LineBadge

@Composable
internal fun MapFloatingActionControls(
    showClearPolyline: Boolean,
    showGoHome: Boolean,
    isDarkTheme: Boolean = false,
    onToggleMapTheme: (() -> Unit)? = null,
    onClearPolyline: () -> Unit,
    onGoHome: () -> Unit,
    onSwitchRegion: () -> Unit,
    onMyLocation: () -> Unit,
) {
    Column(
        horizontalAlignment = Alignment.End,
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        AnimatedVisibility(
            visible = showClearPolyline,
            enter = fadeIn(),
            exit = fadeOut(),
        ) {
            SmallFloatingActionButton(
                onClick = onClearPolyline,
                shape = CircleShape,
                containerColor = MaterialTheme.colorScheme.errorContainer,
                contentColor = MaterialTheme.colorScheme.onErrorContainer,
            ) {
                Icon(
                    imageVector = Icons.Rounded.LayersClear,
                    contentDescription = stringResource(R.string.map_fab_clear_route),
                )
            }
        }

        if (onToggleMapTheme != null) {
            SmallFloatingActionButton(
                onClick = onToggleMapTheme,
                shape = CircleShape,
                containerColor = MaterialTheme.colorScheme.surface,
                contentColor = MaterialTheme.colorScheme.onSurface,
                elevation = FloatingActionButtonDefaults.elevation(defaultElevation = 4.dp),
            ) {
                Icon(
                    imageVector = if (isDarkTheme) Icons.Rounded.LightMode else Icons.Rounded.DarkMode,
                    contentDescription = stringResource(
                        if (isDarkTheme) R.string.map_fab_switch_to_light else R.string.map_fab_switch_to_dark
                    ),
                )
            }
        }

        if (showGoHome) {
            SmallFloatingActionButton(
                onClick = onGoHome,
                shape = CircleShape,
                containerColor = MaterialTheme.colorScheme.secondaryContainer,
                contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                elevation = FloatingActionButtonDefaults.elevation(defaultElevation = 4.dp),
            ) {
                Icon(
                    imageVector = Icons.Rounded.Home,
                    contentDescription = stringResource(R.string.map_fab_go_home),
                )
            }
        }

        SmallFloatingActionButton(
            onClick = onSwitchRegion,
            shape = CircleShape,
            containerColor = MaterialTheme.colorScheme.surface,
            contentColor = MaterialTheme.colorScheme.onSurface,
            elevation = FloatingActionButtonDefaults.elevation(defaultElevation = 4.dp),
        ) {
            Icon(
                imageVector = Icons.Rounded.Public,
                contentDescription = stringResource(R.string.map_fab_switch_region),
            )
        }

        FloatingActionButton(
            onClick = onMyLocation,
            shape = RoundedCornerShape(18.dp),
            containerColor = MaterialTheme.colorScheme.primaryContainer,
            contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
            elevation = FloatingActionButtonDefaults.elevation(defaultElevation = 6.dp),
        ) {
            Icon(
                imageVector = Icons.Rounded.MyLocation,
                contentDescription = stringResource(R.string.map_fab_my_location),
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun MapRegionSwitcherSheet(
    availableRegions: List<MapRegionOption>,
    activeRegionId: String,
    onSelectRegion: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(bottom = 24.dp),
        ) {
            Text(
                text = stringResource(R.string.map_switch_region_title),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp),
            )
            availableRegions.forEach { option ->
                val isSelected = option.regionId == activeRegionId
                ListItem(
                    headlineContent = {
                        Text(
                            text = option.displayName,
                            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal,
                        )
                    },
                    supportingContent = if (option.isInstalled) {
                        { Text(stringResource(R.string.map_region_installed_tag)) }
                    } else {
                        null
                    },
                    trailingContent = if (isSelected) {
                        {
                            Icon(
                                imageVector = Icons.Rounded.Check,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                            )
                        }
                    } else {
                        null
                    },
                    modifier = Modifier.clickable { onSelectRegion(option.regionId) },
                )
            }
        }
    }
}

@Composable
internal fun MapFilterChipStrip(
    filter: MapFilterState,
    showStopsLayer: Boolean,
    hasBikeshareInRegion: Boolean,
    showBikeshareLayer: Boolean,
    availableCategories: Set<MapFilterCategory> = MapFilterCategory.entries.toSet(),
    onOpenSearch: () -> Unit,
    onSelectCategory: (MapFilterCategory) -> Unit,
    onClearRouteFilter: () -> Unit,
    onToggleStopsLayer: () -> Unit,
    onToggleBikeshareLayer: () -> Unit,
) {
    LazyRow(
        modifier = Modifier.fillMaxWidth(),
        contentPadding = PaddingValues(horizontal = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        item(key = "map_quick_search_btn") {
            Surface(
                modifier = Modifier
                    .size(34.dp)
                    .clickable(role = Role.Button, onClick = onOpenSearch),
                shape = CircleShape,
                color = MaterialTheme.colorScheme.surface.copy(alpha = 0.95f),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.65f)),
                shadowElevation = 3.dp,
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = Icons.Rounded.Search,
                        contentDescription = stringResource(R.string.map_search_button_cd),
                        tint = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.size(18.dp),
                    )
                }
            }
        }

        if (!filter.routeShortName.isNullOrBlank()) {
            item(key = "active_route_filter") {
                InputChip(
                    selected = true,
                    onClick = onClearRouteFilter,
                    label = {
                        Text(
                            text = stringResource(R.string.map_filter_line_chip, filter.routeShortName),
                            fontWeight = FontWeight.Bold,
                        )
                    },
                    trailingIcon = {
                        Icon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = stringResource(R.string.map_close),
                            modifier = Modifier.size(16.dp),
                        )
                    },
                    colors = InputChipDefaults.inputChipColors(
                        selectedContainerColor = MaterialTheme.colorScheme.primary,
                        selectedLabelColor = MaterialTheme.colorScheme.onPrimary,
                        selectedTrailingIconColor = MaterialTheme.colorScheme.onPrimary,
                    ),
                    border = InputChipDefaults.inputChipBorder(
                        enabled = true,
                        selected = true,
                        selectedBorderColor = MaterialTheme.colorScheme.primary,
                        selectedBorderWidth = 1.dp,
                    ),
                )
            }
        }

        val chips: List<Triple<MapFilterCategory, Int, ImageVector?>> = listOf(
            Triple(MapFilterCategory.ALL, R.string.map_filter_all, null),
            Triple(MapFilterCategory.TRAM, R.string.map_filter_tram, Icons.Rounded.Tram),
            Triple(MapFilterCategory.BUS, R.string.map_filter_bus, Icons.Rounded.DirectionsBus),
            Triple(MapFilterCategory.TROLLEYBUS, R.string.map_filter_trolleybus, Icons.Rounded.ElectricCar),
            Triple(MapFilterCategory.RAIL, R.string.map_filter_rail, Icons.Rounded.Train),
            Triple(MapFilterCategory.FAVORITES, R.string.map_filter_favorites, Icons.Rounded.Star),
        ).filter { (category, _, _) -> category in availableCategories }

        chips.forEach { (category, labelRes, icon) ->
            item(key = category.name) {
                val selected = filter.category == category
                val leadingIconVector = icon ?: if (selected) Icons.Rounded.Check else null
                FilterChip(
                    selected = selected,
                    onClick = { onSelectCategory(category) },
                    label = {
                        Text(
                            text = stringResource(labelRes),
                            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                            maxLines = 1,
                            softWrap = false,
                        )
                    },
                    leadingIcon = leadingIconVector?.let { vec ->
                        {
                            Icon(
                                imageVector = vec,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp),
                            )
                        }
                    },
                    colors = FilterChipDefaults.filterChipColors(
                        containerColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.94f),
                        labelColor = MaterialTheme.colorScheme.onSurface,
                        iconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                        selectedContainerColor = MaterialTheme.colorScheme.primary,
                        selectedLabelColor = MaterialTheme.colorScheme.onPrimary,
                        selectedLeadingIconColor = MaterialTheme.colorScheme.onPrimary,
                    ),
                    border = FilterChipDefaults.filterChipBorder(
                        enabled = true,
                        selected = selected,
                        borderColor = MaterialTheme.colorScheme.outline.copy(alpha = 0.65f),
                        borderWidth = 1.dp,
                        selectedBorderColor = MaterialTheme.colorScheme.primary,
                        selectedBorderWidth = 1.dp,
                    ),
                    elevation = FilterChipDefaults.filterChipElevation(
                        elevation = 3.dp,
                        pressedElevation = 4.dp,
                    ),
                )
            }

            if (category == MapFilterCategory.ALL) {
                item(key = "stops_layer_toggle") {
                    FilterChip(
                        selected = showStopsLayer,
                        onClick = onToggleStopsLayer,
                        label = {
                            Text(
                                text = stringResource(R.string.map_filter_stops),
                                fontWeight = if (showStopsLayer) FontWeight.Bold else FontWeight.Medium,
                                maxLines = 1,
                                softWrap = false,
                            )
                        },
                        leadingIcon = {
                            Icon(
                                imageVector = Icons.Rounded.Place,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp),
                            )
                        },
                        colors = FilterChipDefaults.filterChipColors(
                            containerColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.94f),
                            labelColor = MaterialTheme.colorScheme.onSurface,
                            iconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                            selectedContainerColor = MaterialTheme.colorScheme.primary,
                            selectedLabelColor = MaterialTheme.colorScheme.onPrimary,
                            selectedLeadingIconColor = MaterialTheme.colorScheme.onPrimary,
                        ),
                        border = FilterChipDefaults.filterChipBorder(
                            enabled = true,
                            selected = showStopsLayer,
                            borderColor = MaterialTheme.colorScheme.outline.copy(alpha = 0.65f),
                            borderWidth = 1.dp,
                            selectedBorderColor = MaterialTheme.colorScheme.primary,
                            selectedBorderWidth = 1.dp,
                        ),
                        elevation = FilterChipDefaults.filterChipElevation(
                            elevation = 3.dp,
                            pressedElevation = 4.dp,
                        ),
                    )
                }
            }
        }

        if (hasBikeshareInRegion) {
            item(key = "bikeshare_layer_toggle") {
                val bikeshareTeal = Color(0xFF00695C)
                FilterChip(
                    selected = showBikeshareLayer,
                    onClick = onToggleBikeshareLayer,
                    label = {
                        Text(
                            text = stringResource(R.string.map_filter_bikeshare),
                            fontWeight = if (showBikeshareLayer) FontWeight.Bold else FontWeight.Medium,
                            maxLines = 1,
                            softWrap = false,
                        )
                    },
                    leadingIcon = {
                        Icon(
                            imageVector = Icons.Rounded.PedalBike,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp),
                        )
                    },
                    colors = FilterChipDefaults.filterChipColors(
                        containerColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.94f),
                        labelColor = MaterialTheme.colorScheme.onSurface,
                        iconColor = bikeshareTeal,
                        selectedContainerColor = bikeshareTeal,
                        selectedLabelColor = Color.White,
                        selectedLeadingIconColor = Color.White,
                    ),
                    border = FilterChipDefaults.filterChipBorder(
                        enabled = true,
                        selected = showBikeshareLayer,
                        borderColor = MaterialTheme.colorScheme.outline.copy(alpha = 0.65f),
                        borderWidth = 1.dp,
                        selectedBorderColor = bikeshareTeal,
                        selectedBorderWidth = 1.dp,
                    ),
                    elevation = FilterChipDefaults.filterChipElevation(
                        elevation = 3.dp,
                        pressedElevation = 4.dp,
                    ),
                )
            }
        }
    }
}

@Composable
internal fun MapHighlightedVehiclePill(
    routeShortName: String,
    routeType: RouteType,
    routeColorHex: String?,
    headsign: String?,
    delaySeconds: Int?,
    isRealtime: Boolean,
    onReopen: () -> Unit,
    onClear: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier = modifier
            .defaultMinSize(minHeight = 48.dp)
            .clickable(
                role = Role.Button,
                onClickLabel = stringResource(R.string.map_reopen_vehicle_cd),
                onClick = onReopen,
            ),
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.97f),
        shadowElevation = 6.dp,
        tonalElevation = 3.dp,
    ) {
        Row(
            modifier = Modifier.padding(start = 10.dp, end = 4.dp, top = 6.dp, bottom = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            LineBadge(
                routeShortName = routeShortName,
                routeType = routeType,
                routeColorHex = routeColorHex,
                showModeIcon = true,
            )
            Column(modifier = Modifier.weight(1f, fill = false)) {
                Text(
                    text = headsign?.takeIf { it.isNotBlank() }
                        ?: stringResource(R.string.map_filter_line_chip, routeShortName),
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (isRealtime && delaySeconds != null) {
                DelayBadge(
                    delaySeconds = delaySeconds,
                    isRealtime = true,
                )
            }
            IconButton(
                onClick = onClear,
                modifier = Modifier.size(38.dp),
            ) {
                Icon(
                    imageVector = Icons.Rounded.Close,
                    contentDescription = stringResource(R.string.map_fab_clear_route),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(18.dp),
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun MapQuickSearchOverlay(
    query: String,
    routeMatches: List<MapRouteSearchMatch>,
    stopMatches: List<StopGroup>,
    onQueryChange: (String) -> Unit,
    onSelectRoute: (String) -> Unit,
    onSelectStop: (StopGroup) -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val focusRequester = remember { FocusRequester() }
    val focusManager = LocalFocusManager.current

    LaunchedEffect(Unit) {
        runCatching { focusRequester.requestFocus() }
    }

    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.98f),
        shadowElevation = 8.dp,
        tonalElevation = 3.dp,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            OutlinedTextField(
                value = query,
                onValueChange = onQueryChange,
                singleLine = true,
                placeholder = {
                    Text(
                        text = stringResource(R.string.map_search_placeholder),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                },
                leadingIcon = {
                    Icon(
                        imageVector = Icons.Rounded.Search,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(20.dp),
                    )
                },
                trailingIcon = {
                    IconButton(
                        onClick = {
                            if (query.isNotEmpty()) {
                                onQueryChange("")
                            } else {
                                focusManager.clearFocus()
                                onClose()
                            }
                        },
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = stringResource(R.string.map_close),
                            modifier = Modifier.size(18.dp),
                        )
                    }
                },
                shape = RoundedCornerShape(12.dp),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(
                    onSearch = {
                        when {
                            routeMatches.isNotEmpty() && query.trim().length <= 4 -> {
                                focusManager.clearFocus()
                                onSelectRoute(routeMatches.first().routeShortName)
                            }
                            stopMatches.isNotEmpty() -> {
                                focusManager.clearFocus()
                                onSelectStop(stopMatches.first())
                            }
                            routeMatches.isNotEmpty() -> {
                                focusManager.clearFocus()
                                onSelectRoute(routeMatches.first().routeShortName)
                            }
                        }
                    },
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .focusRequester(focusRequester),
            )

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 260.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                if (routeMatches.isNotEmpty()) {
                    Text(
                        text = stringResource(R.string.map_search_active_lines),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.padding(horizontal = 4.dp),
                    )
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        routeMatches.forEach { match ->
                            Surface(
                                modifier = Modifier.clickable(role = Role.Button) {
                                    focusManager.clearFocus()
                                    onSelectRoute(match.routeShortName)
                                },
                                shape = RoundedCornerShape(10.dp),
                                color = MaterialTheme.colorScheme.surfaceContainerLow,
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                ) {
                                    LineBadge(
                                        routeShortName = match.routeShortName,
                                        routeType = match.routeType,
                                    )
                                    Text(
                                        text = stringResource(R.string.map_search_vehicle_count, match.activeVehicleCount),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            }
                        }
                    }
                }

                if (stopMatches.isNotEmpty()) {
                    if (routeMatches.isNotEmpty()) {
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                    }
                    Text(
                        text = stringResource(R.string.map_search_stops),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.padding(horizontal = 4.dp),
                    )
                    stopMatches.forEach { group ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .defaultMinSize(minHeight = 44.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .clickable(role = Role.Button) {
                                    focusManager.clearFocus()
                                    onSelectStop(group)
                                }
                                .padding(horizontal = 8.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Place,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(18.dp),
                            )
                            Text(
                                text = group.primaryStop.stopName,
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.Medium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f),
                            )
                        }
                    }
                }

                if (query.trim().length >= 2 && routeMatches.isEmpty() && stopMatches.isEmpty()) {
                    Text(
                        text = stringResource(R.string.map_search_no_results),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 4.dp),
                    )
                }
            }
        }
    }
}

@Composable
internal fun MapScheduleUpdateBanner(
    sizeBytes: Long?,
    progressPct: Int?,
    onUpdateClick: () -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val sizeMb = sizeBytes?.takeIf { it > 0L }?.let { ((it + 524_288L) / 1_048_576L).toInt().coerceAtLeast(1) }
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.97f),
        shadowElevation = 4.dp,
        tonalElevation = 2.dp,
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 12.dp, end = 6.dp, top = 6.dp, bottom = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            if (progressPct != null) {
                CircularProgressIndicator(
                    modifier = Modifier.size(18.dp),
                    strokeWidth = 2.2.dp,
                )
                Text(
                    text = stringResource(R.string.map_update_banner_progress, progressPct.coerceIn(0, 100)),
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.Medium,
                    modifier = Modifier.weight(1f),
                )
            } else {
                Icon(
                    imageVector = Icons.Rounded.Download,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(18.dp),
                )
                Text(
                    text = if (sizeMb != null) {
                        stringResource(R.string.map_update_banner_title_size, sizeMb)
                    } else {
                        stringResource(R.string.map_update_banner_title)
                    },
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                FilledTonalButton(
                    onClick = onUpdateClick,
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 0.dp),
                    shape = RoundedCornerShape(10.dp),
                ) {
                    Text(
                        text = stringResource(R.string.map_update_banner_action),
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Bold,
                    )
                }
                IconButton(
                    onClick = onDismiss,
                    modifier = Modifier.size(32.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Close,
                        contentDescription = stringResource(R.string.map_close),
                        modifier = Modifier.size(16.dp),
                    )
                }
            }
        }
    }
}
