package dev.spojka.transit.feature.search

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Accessible
import androidx.compose.material.icons.automirrored.rounded.DirectionsBike
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.MyLocation
import androidx.compose.material.icons.rounded.NightsStay
import androidx.compose.material.icons.rounded.Place
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.SwapVert
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.Umbrella
import androidx.compose.material.icons.rounded.Work
import androidx.compose.material3.AssistChip
import androidx.compose.material3.AssistChipDefaults
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.spojka.transit.core.model.GtfsTime
import dev.spojka.transit.core.model.Route
import dev.spojka.transit.core.routing.RoutePlace
import java.time.LocalDate
import java.time.format.DateTimeFormatter

@Composable
internal fun HomeSearchPanelCard(
    activeRegionId: String,
    state: HomeSearchUiState,
    searchState: PlaceSearchUiState,
    activeInlineField: PlacePickerTarget?,
    originText: String,
    destinationText: String,
    originFocusRequester: FocusRequester,
    destinationFocusRequester: FocusRequester,
    quickPlaces: List<QuickSuggestionItem>,
    showQuickIdleSuggestions: Boolean,
    hasInlineSuggestions: Boolean,
    today: LocalDate,
    shortDateFormatter: DateTimeFormatter,
    suggestionsAbove: Boolean,
    onOriginTextChange: (String) -> Unit,
    onDestinationTextChange: (String) -> Unit,
    onActiveInlineFieldChange: (PlacePickerTarget?) -> Unit,
    onClearOrigin: () -> Unit,
    onClearDestination: () -> Unit,
    onQueryChanged: (regionId: String, query: String) -> Unit,
    onResetPlaceSearch: () -> Unit,
    onToggleStopGroupExpanded: (String) -> Unit,
    onInlinePlacePicked: (RoutePlace) -> Unit,
    onOpenRoute: (regionId: String, route: Route) -> Unit,
    onSwap: () -> Unit,
    onToggleMyLocation: () -> Unit,
    onSelectTimeMode: (SearchTimeMode) -> Unit,
    onOpenTimePicker: (SearchTimeMode) -> Unit,
    onQuickPlusMin: (Int) -> Unit,
    onTomorrowMorning: () -> Unit,
    onLastConnectionToday: () -> Unit = {},
    onToggleWheelchair: () -> Unit,
    onToggleBikes: () -> Unit = {},
    onToggleLessWalking: () -> Unit = {},
    onOpenParameters: () -> Unit,
    onSearchClick: () -> Unit,
    onCrossRegionPlacePicked: (regionId: String, place: RoutePlace) -> Unit = { _, _ -> },
) {
    val focusManager = LocalFocusManager.current
    val haptics = LocalHapticFeedback.current
    val isLightTheme = MaterialTheme.colorScheme.background.luminance() > 0.5f
    val primaryColor = MaterialTheme.colorScheme.primary
    val destinationMarkerColor = MaterialTheme.colorScheme.tertiary
    val spineTrackColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.42f)
    val nestedBg = spojNestedSurfaceColor()

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = if (suggestionsAbove) 10.dp else 12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        if (suggestionsAbove) {
            HomeInlineSuggestionsBlock(
                activeRegionId = activeRegionId,
                searchState = searchState,
                currentLocation = state.currentLocation,
                quickPlaces = quickPlaces,
                showQuickIdleSuggestions = showQuickIdleSuggestions,
                hasInlineSuggestions = hasInlineSuggestions,
                boundedScroll = true,
                onInlinePlacePicked = onInlinePlacePicked,
                onToggleStopGroupExpanded = onToggleStopGroupExpanded,
                onSelectRoute = { route ->
                    onResetPlaceSearch()
                    onActiveInlineFieldChange(null)
                    focusManager.clearFocus()
                    onOpenRoute(activeRegionId, route)
                },
                onDismiss = {
                    onActiveInlineFieldChange(null)
                    onResetPlaceSearch()
                    focusManager.clearFocus()
                },
                onCrossRegionPlacePicked = onCrossRegionPlacePicked,
            )
        }

        // Unified Dribbble A->B Input Well + Left Dotted Connector Spine + Floating Swap Button
        Box(modifier = Modifier.fillMaxWidth()) {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(16.dp),
                color = nestedBg,
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(IntrinsicSize.Min),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    // Left visual route spine: Origin 10.dp hollow ring -> dotted vertical line -> Destination 10.dp filled dot
                    Canvas(
                        modifier = Modifier
                            .width(38.dp)
                            .fillMaxHeight(),
                    ) {
                        val centerX = size.width * 0.54f
                        val yOrigin = size.height * 0.25f
                        val yDest = size.height * 0.75f
                        val lineStart = yOrigin + 7.5.dp.toPx()
                        val lineEnd = yDest - 7.5.dp.toPx()

                        // Origin hollow/tonal ring (10.dp) with primary stroke
                        drawCircle(
                            color = primaryColor.copy(alpha = if (state.useMyLocationAsOrigin) 0.22f else 0.10f),
                            radius = 5.dp.toPx(),
                            center = Offset(centerX, yOrigin),
                        )
                        drawCircle(
                            color = primaryColor,
                            radius = 4.dp.toPx(),
                            center = Offset(centerX, yOrigin),
                            style = Stroke(width = 2.2.dp.toPx()),
                        )

                        // Vertical dotted connector spine
                        if (lineEnd > lineStart) {
                            drawLine(
                                color = spineTrackColor,
                                start = Offset(centerX, lineStart),
                                end = Offset(centerX, lineEnd),
                                strokeWidth = 2.dp.toPx(),
                                cap = StrokeCap.Round,
                                pathEffect = PathEffect.dashPathEffect(
                                    floatArrayOf(2.dp.toPx(), 4.5.dp.toPx()),
                                    0f,
                                ),
                            )
                        }

                        // Destination filled accent dot (10.dp)
                        drawCircle(
                            color = destinationMarkerColor.copy(alpha = 0.18f),
                            radius = 6.8.dp.toPx(),
                            center = Offset(centerX, yDest),
                        )
                        drawCircle(
                            color = destinationMarkerColor,
                            radius = 5.dp.toPx(),
                            center = Offset(centerX, yDest),
                        )
                    }

                    // Stacked borderless input rows separated by a crisp hairline divider
                    Column(modifier = Modifier.weight(1f)) {
                        // Origin ("Odkiaľ") row
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .defaultMinSize(minHeight = 48.dp)
                                .padding(end = 50.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            BasicTextField(
                                value = originText,
                                onValueChange = { value ->
                                    onOriginTextChange(value)
                                    onActiveInlineFieldChange(PlacePickerTarget.ORIGIN)
                                    if (value.isBlank()) onClearOrigin()
                                    onQueryChanged(activeRegionId, value)
                                },
                                singleLine = true,
                                textStyle = MaterialTheme.typography.bodyMedium.copy(
                                    fontSize = 15.sp,
                                    lineHeight = 20.sp,
                                    fontWeight = if (originText.isNotEmpty()) FontWeight.Medium else FontWeight.Normal,
                                    color = if (state.useMyLocationAsOrigin && activeInlineField != PlacePickerTarget.ORIGIN) {
                                        MaterialTheme.colorScheme.primary
                                    } else {
                                        MaterialTheme.colorScheme.onSurface
                                    },
                                ),
                                cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next),
                                keyboardActions = KeyboardActions(
                                    onNext = {
                                        val firstStop = searchState.stopGroups.firstOrNull()
                                        if (activeInlineField == PlacePickerTarget.ORIGIN && firstStop != null && state.origin == null) {
                                            onInlinePlacePicked(
                                                RoutePlace.StationGroupPlace(
                                                    stationName = firstStop.primaryStop.stopName,
                                                    stopIds = firstStop.allStopIds,
                                                    parentStationId = firstStop.primaryStop.stopId,
                                                    lat = firstStop.primaryStop.lat,
                                                    lon = firstStop.primaryStop.lon,
                                                )
                                            )
                                        } else {
                                            destinationFocusRequester.requestFocus()
                                        }
                                    },
                                ),
                                modifier = Modifier
                                    .weight(1f)
                                    .focusRequester(originFocusRequester)
                                    .onFocusChanged { focusState ->
                                        if (focusState.isFocused) {
                                            onActiveInlineFieldChange(PlacePickerTarget.ORIGIN)
                                            if (state.useMyLocationAsOrigin) {
                                                onOriginTextChange("")
                                                onQueryChanged(activeRegionId, "")
                                            } else if (originText.isNotBlank() && state.origin == null) {
                                                onQueryChanged(activeRegionId, originText)
                                            }
                                        }
                                    },
                                decorationBox = { innerTextField ->
                                    Box(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .defaultMinSize(minHeight = 48.dp),
                                        contentAlignment = Alignment.CenterStart,
                                    ) {
                                        if (originText.isEmpty()) {
                                            Text(
                                                text = stringResource(R.string.search_origin_placeholder),
                                                style = MaterialTheme.typography.bodyMedium.copy(fontSize = 15.sp),
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                            )
                                        }
                                        innerTextField()
                                    }
                                },
                            )

                            if (originText.isNotEmpty()) {
                                IconButton(
                                    onClick = {
                                        onOriginTextChange("")
                                        onClearOrigin()
                                        onActiveInlineFieldChange(PlacePickerTarget.ORIGIN)
                                        onQueryChanged(activeRegionId, "")
                                        originFocusRequester.requestFocus()
                                    },
                                    modifier = Modifier.size(width = 36.dp, height = 48.dp),
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Close,
                                        contentDescription = stringResource(R.string.action_clear),
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.size(18.dp),
                                    )
                                }
                            }

                            IconButton(
                                onClick = {
                                    onActiveInlineFieldChange(null)
                                    onResetPlaceSearch()
                                    focusManager.clearFocus()
                                    onToggleMyLocation()
                                },
                                modifier = Modifier.size(width = 40.dp, height = 48.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.MyLocation,
                                    contentDescription = stringResource(R.string.search_my_location),
                                    tint = if (state.useMyLocationAsOrigin) {
                                        MaterialTheme.colorScheme.primary
                                    } else {
                                        MaterialTheme.colorScheme.onSurfaceVariant
                                    },
                                    modifier = Modifier.size(19.dp),
                                )
                            }
                        }

                        HorizontalDivider(
                            modifier = Modifier.padding(end = 50.dp),
                            thickness = 1.dp,
                            color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f),
                        )

                        // Destination ("Kam") row
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .defaultMinSize(minHeight = 48.dp)
                                .padding(end = 50.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            BasicTextField(
                                value = destinationText,
                                onValueChange = { value ->
                                    onDestinationTextChange(value)
                                    onActiveInlineFieldChange(PlacePickerTarget.DESTINATION)
                                    if (value.isBlank()) onClearDestination()
                                    onQueryChanged(activeRegionId, value)
                                },
                                singleLine = true,
                                textStyle = MaterialTheme.typography.bodyMedium.copy(
                                    fontSize = 15.sp,
                                    lineHeight = 20.sp,
                                    fontWeight = if (destinationText.isNotEmpty()) FontWeight.Medium else FontWeight.Normal,
                                    color = MaterialTheme.colorScheme.onSurface,
                                ),
                                cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                                keyboardActions = KeyboardActions(
                                    onSearch = {
                                        val firstStop = searchState.stopGroups.firstOrNull()
                                        if (activeInlineField == PlacePickerTarget.DESTINATION && firstStop != null && state.destination == null) {
                                            onInlinePlacePicked(
                                                RoutePlace.StationGroupPlace(
                                                    stationName = firstStop.primaryStop.stopName,
                                                    stopIds = firstStop.allStopIds,
                                                    parentStationId = firstStop.primaryStop.stopId,
                                                    lat = firstStop.primaryStop.lat,
                                                    lon = firstStop.primaryStop.lon,
                                                )
                                            )
                                        } else if (state.canSearch) {
                                            onActiveInlineFieldChange(null)
                                            focusManager.clearFocus()
                                            onSearchClick()
                                        }
                                    },
                                ),
                                modifier = Modifier
                                    .weight(1f)
                                    .focusRequester(destinationFocusRequester)
                                    .onFocusChanged { focusState ->
                                        if (focusState.isFocused) {
                                            onActiveInlineFieldChange(PlacePickerTarget.DESTINATION)
                                            if (destinationText.isNotBlank() && state.destination == null) {
                                                onQueryChanged(activeRegionId, destinationText)
                                            }
                                        }
                                    },
                                decorationBox = { innerTextField ->
                                    Box(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .defaultMinSize(minHeight = 48.dp),
                                        contentAlignment = Alignment.CenterStart,
                                    ) {
                                        if (destinationText.isEmpty()) {
                                            Text(
                                                text = stringResource(R.string.search_destination_placeholder),
                                                style = MaterialTheme.typography.bodyMedium.copy(fontSize = 15.sp),
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                            )
                                        }
                                        innerTextField()
                                    }
                                },
                            )

                            if (destinationText.isNotEmpty()) {
                                IconButton(
                                    onClick = {
                                        onDestinationTextChange("")
                                        onClearDestination()
                                        onActiveInlineFieldChange(PlacePickerTarget.DESTINATION)
                                        onQueryChanged(activeRegionId, "")
                                        destinationFocusRequester.requestFocus()
                                    },
                                    modifier = Modifier.size(width = 36.dp, height = 48.dp),
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Close,
                                        contentDescription = stringResource(R.string.action_clear),
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.size(18.dp),
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // Floating overlapping circular Swap (⇅) button straddling the divider (40.dp inside 48.dp hit target)
            Box(
                modifier = Modifier
                    .align(Alignment.CenterEnd)
                    .padding(end = 4.dp)
                    .size(48.dp)
                    .clip(CircleShape)
                    .clickable(role = Role.Button) {
                        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        onActiveInlineFieldChange(null)
                        onResetPlaceSearch()
                        focusManager.clearFocus()
                        onSwap()
                    },
                contentAlignment = Alignment.Center,
            ) {
                Surface(
                    modifier = Modifier.size(40.dp),
                    shape = CircleShape,
                    color = if (isLightTheme) {
                        MaterialTheme.colorScheme.surfaceContainerLowest
                    } else {
                        MaterialTheme.colorScheme.surfaceContainerHigh
                    },
                    shadowElevation = 3.dp,
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Rounded.SwapVert,
                            contentDescription = stringResource(R.string.search_swap_cd),
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(20.dp),
                        )
                    }
                }
            }
        }

        if (!suggestionsAbove) {
            HomeInlineSuggestionsBlock(
                activeRegionId = activeRegionId,
                searchState = searchState,
                currentLocation = state.currentLocation,
                quickPlaces = quickPlaces,
                showQuickIdleSuggestions = showQuickIdleSuggestions,
                hasInlineSuggestions = hasInlineSuggestions,
                boundedScroll = false,
                onInlinePlacePicked = onInlinePlacePicked,
                onToggleStopGroupExpanded = onToggleStopGroupExpanded,
                onSelectRoute = { route ->
                    onResetPlaceSearch()
                    onActiveInlineFieldChange(null)
                    focusManager.clearFocus()
                    onOpenRoute(activeRegionId, route)
                },
                onDismiss = {
                    onActiveInlineFieldChange(null)
                    onResetPlaceSearch()
                    focusManager.clearFocus()
                },
                onCrossRegionPlacePicked = onCrossRegionPlacePicked,
            )
        }

        // Borderless tonal pill time selector & quick presets
        val dateSuffix = if (state.timeSelection.serviceDate != today) {
            " (${state.timeSelection.serviceDate.format(shortDateFormatter)})"
        } else {
            ""
        }
        val filterChipColors = FilterChipDefaults.filterChipColors(
            containerColor = nestedBg,
            labelColor = MaterialTheme.colorScheme.onSurfaceVariant,
            iconColor = MaterialTheme.colorScheme.primary,
            selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
            selectedLabelColor = MaterialTheme.colorScheme.onPrimaryContainer,
            selectedLeadingIconColor = MaterialTheme.colorScheme.onPrimaryContainer,
        )
        val assistChipColors = AssistChipDefaults.assistChipColors(
            containerColor = nestedBg,
            labelColor = MaterialTheme.colorScheme.onSurfaceVariant,
            leadingIconContentColor = MaterialTheme.colorScheme.primary,
        )
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            FilterChip(
                selected = state.timeSelection.mode == SearchTimeMode.NOW,
                onClick = { onSelectTimeMode(SearchTimeMode.NOW) },
                shape = RoundedCornerShape(50),
                border = null,
                colors = filterChipColors,
                label = { Text(stringResource(R.string.search_time_now), maxLines = 1, softWrap = false) },
            )
            FilterChip(
                selected = state.timeSelection.mode == SearchTimeMode.DEPART_AT,
                onClick = {
                    onSelectTimeMode(SearchTimeMode.DEPART_AT)
                    onOpenTimePicker(SearchTimeMode.DEPART_AT)
                },
                shape = RoundedCornerShape(50),
                border = null,
                colors = filterChipColors,
                label = {
                    val label = if (state.timeSelection.mode == SearchTimeMode.DEPART_AT) {
                        val timeStr = GtfsTime.formatToDisplayTime(state.timeSelection.timeSec)
                        "${stringResource(R.string.search_time_depart_short)} $timeStr$dateSuffix"
                    } else {
                        stringResource(R.string.search_time_depart_short)
                    }
                    Text(label, maxLines = 1, softWrap = false)
                },
            )
            FilterChip(
                selected = state.timeSelection.mode == SearchTimeMode.ARRIVE_BY,
                onClick = {
                    onSelectTimeMode(SearchTimeMode.ARRIVE_BY)
                    onOpenTimePicker(SearchTimeMode.ARRIVE_BY)
                },
                shape = RoundedCornerShape(50),
                border = null,
                colors = filterChipColors,
                label = {
                    val label = if (state.timeSelection.mode == SearchTimeMode.ARRIVE_BY) {
                        val timeStr = GtfsTime.formatToDisplayTime(state.timeSelection.timeSec)
                        "${stringResource(R.string.search_time_arrive_short)} $timeStr$dateSuffix"
                    } else {
                        stringResource(R.string.search_time_arrive_short)
                    }
                    Text(label, maxLines = 1, softWrap = false)
                },
            )
            AssistChip(
                onClick = { onQuickPlusMin(15) },
                shape = RoundedCornerShape(50),
                border = null,
                colors = assistChipColors,
                label = { Text(stringResource(R.string.search_chip_plus_15)) },
            )
            AssistChip(
                onClick = { onQuickPlusMin(30) },
                shape = RoundedCornerShape(50),
                border = null,
                colors = assistChipColors,
                label = { Text(stringResource(R.string.search_chip_plus_30)) },
            )
            AssistChip(
                onClick = onTomorrowMorning,
                shape = RoundedCornerShape(50),
                border = null,
                colors = assistChipColors,
                label = { Text(stringResource(R.string.search_chip_tomorrow_morning)) },
            )
            AssistChip(
                onClick = onLastConnectionToday,
                shape = RoundedCornerShape(50),
                border = null,
                colors = assistChipColors,
                leadingIcon = {
                    Icon(
                        imageVector = Icons.Rounded.NightsStay,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp),
                    )
                },
                label = { Text(stringResource(R.string.search_chip_last_connection)) },
            )
            FilterChip(
                selected = state.preferences.lessWalking,
                onClick = onToggleLessWalking,
                shape = RoundedCornerShape(50),
                border = null,
                colors = filterChipColors,
                leadingIcon = {
                    Icon(
                        imageVector = Icons.Rounded.Umbrella,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp),
                    )
                },
                label = { Text(stringResource(R.string.search_chip_less_walking)) },
            )
            FilterChip(
                selected = state.preferences.wheelchairOnly,
                onClick = onToggleWheelchair,
                shape = RoundedCornerShape(50),
                border = null,
                colors = filterChipColors,
                leadingIcon = {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.Accessible,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                    )
                },
                label = { Text(stringResource(R.string.search_chip_wheelchair)) },
            )
            FilterChip(
                selected = state.preferences.bikesOnly,
                onClick = onToggleBikes,
                shape = RoundedCornerShape(50),
                border = null,
                colors = filterChipColors,
                leadingIcon = {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.DirectionsBike,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                    )
                },
                label = { Text(stringResource(R.string.search_chip_bikes)) },
            )
        }

        // Compact bottom action bar: circular Tune button + stadium pill Primary Search CTA
        val hasActiveCustomFilters = state.preferences.maxTransfers < 3 ||
            state.preferences.wheelchairOnly ||
            state.preferences.bikesOnly ||
            state.preferences.lessWalking ||
            state.preferences.allowedRouteTypes.isNotEmpty()
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            FilledTonalIconButton(
                onClick = onOpenParameters,
                colors = IconButtonDefaults.filledTonalIconButtonColors(
                    containerColor = if (hasActiveCustomFilters) {
                        MaterialTheme.colorScheme.secondaryContainer
                    } else {
                        nestedBg
                    },
                    contentColor = if (hasActiveCustomFilters) {
                        MaterialTheme.colorScheme.onSecondaryContainer
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    },
                ),
                modifier = Modifier.size(48.dp),
            ) {
                Icon(
                    imageVector = Icons.Rounded.Tune,
                    contentDescription = stringResource(R.string.search_parameters_title),
                    modifier = Modifier.size(20.dp),
                )
            }
            Button(
                onClick = onSearchClick,
                enabled = state.canSearch,
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.primary,
                    contentColor = MaterialTheme.colorScheme.onPrimary,
                    disabledContainerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.72f),
                    disabledContentColor = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.80f),
                ),
                contentPadding = PaddingValues(horizontal = 18.dp, vertical = 0.dp),
                shape = RoundedCornerShape(50),
                modifier = Modifier
                    .weight(1f)
                    .height(48.dp),
            ) {
                Icon(
                    imageVector = Icons.Rounded.Search,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp),
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    text = stringResource(R.string.search_find_button),
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    softWrap = false,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun HomeInlineSuggestionsBlock(
    activeRegionId: String,
    searchState: PlaceSearchUiState,
    currentLocation: LocationSnapshot?,
    quickPlaces: List<QuickSuggestionItem>,
    showQuickIdleSuggestions: Boolean,
    hasInlineSuggestions: Boolean,
    boundedScroll: Boolean,
    onInlinePlacePicked: (RoutePlace) -> Unit,
    onToggleStopGroupExpanded: (String) -> Unit,
    onSelectRoute: (Route) -> Unit,
    onDismiss: () -> Unit,
    onCrossRegionPlacePicked: (regionId: String, place: RoutePlace) -> Unit = { _, _ -> },
) {
    if (!showQuickIdleSuggestions && !hasInlineSuggestions) return
    val containerModifier = if (boundedScroll) {
        Modifier
            .fillMaxWidth()
            .heightIn(max = 220.dp)
            .verticalScroll(rememberScrollState())
    } else {
        Modifier.fillMaxWidth()
    }
    Column(modifier = containerModifier) {
        if (showQuickIdleSuggestions) {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(16.dp),
                color = spojNestedSurfaceColor(),
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 10.dp, vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Text(
                        text = stringResource(R.string.quick_suggestions_title),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.padding(horizontal = 4.dp),
                    )
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        quickPlaces.forEach { item ->
                            val chipIcon = when (item.kind) {
                                QuickSuggestionKind.SHORTCUT_HOME -> Icons.Rounded.Home
                                QuickSuggestionKind.SHORTCUT_WORK -> Icons.Rounded.Work
                                QuickSuggestionKind.FREQUENT_HISTORY -> Icons.Rounded.History
                                QuickSuggestionKind.FAVORITE -> Icons.Rounded.Star
                                QuickSuggestionKind.NEARBY -> Icons.Rounded.Place
                            }
                            AssistChip(
                                onClick = { onInlinePlacePicked(item.place) },
                                shape = RoundedCornerShape(50),
                                border = null,
                                colors = AssistChipDefaults.assistChipColors(
                                    containerColor = spojCardSurfaceColor(),
                                    labelColor = MaterialTheme.colorScheme.onSurface,
                                    leadingIconContentColor = MaterialTheme.colorScheme.primary,
                                ),
                                leadingIcon = {
                                    Icon(
                                        imageVector = chipIcon,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(16.dp),
                                    )
                                },
                                label = {
                                    Text(
                                        text = item.label,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                },
                            )
                        }
                    }
                }
            }
        } else if (hasInlineSuggestions) {
            InlinePlaceSuggestionsPanel(
                searchState = searchState,
                currentLocation = currentLocation,
                onSelectPlace = onInlinePlacePicked,
                onToggleStopGroup = onToggleStopGroupExpanded,
                onSelectRoute = onSelectRoute,
                onDismiss = onDismiss,
                onSelectCrossRegionPlace = onCrossRegionPlacePicked,
            )
        }
    }
}
