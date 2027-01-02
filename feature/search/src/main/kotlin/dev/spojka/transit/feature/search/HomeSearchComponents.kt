package dev.spojka.transit.feature.search

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DirectionsBus
import androidx.compose.material.icons.rounded.DirectionsTransit
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.LocationOn
import androidx.compose.material.icons.rounded.Navigation
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.NotificationsNone
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.Subway
import androidx.compose.material.icons.rounded.Train
import androidx.compose.material.icons.rounded.Tram
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.spojka.transit.core.database.meta.CommuteWatchEntity
import dev.spojka.transit.core.database.region.StopDisambiguationFormatter
import dev.spojka.transit.core.model.GtfsTime
import dev.spojka.transit.core.model.PinnedRoute
import dev.spojka.transit.core.model.Route
import dev.spojka.transit.core.model.RouteType
import dev.spojka.transit.core.routing.RoutePlace
import dev.spojka.transit.core.ui.components.DelayBadge
import dev.spojka.transit.core.ui.components.LineBadge
import dev.spojka.transit.core.ui.components.PulsingLiveDot
import dev.spojka.transit.core.ui.theme.TransportModeStyles

/**
 * Primary zero-border tonal card surface: pure crisp white (`surfaceContainerLowest`) on a cool
 * neutral Light canvas, and elevated charcoal (`surfaceContainerLow`) on Dark / AMOLED canvases.
 */
@Composable
internal fun spojCardSurfaceColor(): Color {
    val scheme = MaterialTheme.colorScheme
    return if (scheme.background.luminance() > 0.5f) {
        scheme.surfaceContainerLowest
    } else {
        scheme.surfaceContainerLow
    }
}

/**
 * Soft nested tonal container used inside primary cards (unified input wells, transfer boxes,
 * inline suggestion panels, and subtle badges) without 1 dp wireframe borders.
 */
@Composable
internal fun spojNestedSurfaceColor(): Color =
    MaterialTheme.colorScheme.surfaceContainer

/**
 * Elevated pill surface used for floating duration pills and active nested badges.
 */
@Composable
internal fun spojPillSurfaceColor(): Color =
    MaterialTheme.colorScheme.surfaceContainerHigh

internal fun transportModeIconFor(routeType: RouteType?): ImageVector = when (routeType) {
    RouteType.RAIL -> Icons.Rounded.Train
    RouteType.TRAM, RouteType.CABLE_TRAM -> Icons.Rounded.Tram
    RouteType.SUBWAY -> Icons.Rounded.Subway
    RouteType.BUS, RouteType.TROLLEYBUS -> Icons.Rounded.DirectionsBus
    else -> Icons.Rounded.DirectionsBus
}

@Composable
internal fun StarredTripsSection(
    trips: List<StarredTrip>,
    onOpenTrip: (StarredTrip) -> Unit,
    onUnstarTrip: (StarredTrip) -> Unit,
    modifier: Modifier = Modifier,
) {
    if (trips.isEmpty()) return

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(
            text = stringResource(R.string.home_starred_trips_title),
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.primary,
            modifier = Modifier.semantics { heading() },
        )

        if (trips.size == 1) {
            StarredTripCompactCard(
                trip = trips.first(),
                onOpenTrip = { onOpenTrip(trips.first()) },
                onUnstarTrip = { onUnstarTrip(trips.first()) },
                modifier = Modifier.fillMaxWidth(),
            )
        } else {
            LazyRow(
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                contentPadding = PaddingValues(end = 4.dp),
            ) {
                items(
                    items = trips,
                    key = { "starred_trip_${it.id}" },
                ) { trip ->
                    StarredTripCompactCard(
                        trip = trip,
                        onOpenTrip = { onOpenTrip(trip) },
                        onUnstarTrip = { onUnstarTrip(trip) },
                        modifier = Modifier.width(216.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun StarredTripCompactCard(
    trip: StarredTrip,
    onOpenTrip: () -> Unit,
    onUnstarTrip: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val modeStyle = TransportModeStyles.resolve(
        routeType = trip.routeType,
        routeShortName = trip.routeShortName,
    )
    Card(
        modifier = modifier
            .defaultMinSize(minHeight = 76.dp)
            .clickable(role = Role.Button, onClick = onOpenTrip),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = spojCardSurfaceColor()),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 12.dp, end = 4.dp, top = 8.dp, bottom = 10.dp),
            verticalArrangement = Arrangement.spacedBy(5.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Surface(
                    shape = CircleShape,
                    color = modeStyle.badgeColor.copy(alpha = 0.14f),
                    modifier = Modifier.size(24.dp),
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = transportModeIconFor(trip.routeType),
                            contentDescription = stringResource(modeStyle.labelRes),
                            tint = modeStyle.badgeColor,
                            modifier = Modifier.size(14.dp),
                        )
                    }
                }
                LineBadge(
                    routeShortName = trip.routeShortName,
                    routeType = trip.routeType,
                )
                Text(
                    text = GtfsTime.formatToDisplayTime(trip.scheduledDepartureSec),
                    style = MaterialTheme.typography.labelLarge.copy(fontFeatureSettings = "tnum"),
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    softWrap = false,
                    modifier = Modifier.weight(1f),
                )
                IconButton(
                    onClick = onUnstarTrip,
                    modifier = Modifier.size(34.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Star,
                        contentDescription = stringResource(R.string.starred_trip_remove_cd),
                        tint = Color(0xFFF59E0B),
                        modifier = Modifier.size(18.dp),
                    )
                }
            }
            Text(
                text = trip.headsign,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(end = 8.dp),
            )
            Text(
                text = trip.boardStopName,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(end = 8.dp),
            )
        }
    }
}

@Composable
internal fun PinnedRouteCard(
    route: PinnedRoute,
    watch: CommuteWatchEntity? = null,
    onClick: () -> Unit,
    onConfigureWatch: () -> Unit = {},
    onRemove: () -> Unit,
) {
    val isWatchEnabled = watch?.enabled == true
    val inferredMode = TransportModeHeuristics.inferForPinnedRoute(
        regionId = route.regionId,
        originLabel = route.originLabel,
        destLabel = route.destLabel,
    )
    val modeStyle = TransportModeStyles.resolve(routeType = inferredMode)
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = 56.dp)
            .clickable(role = Role.Button, onClick = onClick),
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = spojCardSurfaceColor()),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 12.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Surface(
                shape = CircleShape,
                color = modeStyle.badgeColor.copy(alpha = 0.14f),
                modifier = Modifier.size(30.dp),
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = transportModeIconFor(inferredMode),
                        contentDescription = stringResource(modeStyle.labelRes),
                        tint = modeStyle.badgeColor,
                        modifier = Modifier.size(16.dp),
                    )
                }
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "${route.originLabel} → ${route.destLabel}",
                    style = MaterialTheme.typography.titleSmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (watch != null && watch.enabled) {
                    val daysLabel = if (watch.daysOfWeekMask == CommuteWatchEvaluator.EVERY_DAY_MASK) {
                        stringResource(R.string.commute_watch_days_daily)
                    } else {
                        stringResource(R.string.commute_watch_days_weekdays)
                    }
                    Text(
                        text = stringResource(
                            R.string.commute_watch_badge_active,
                            CommuteWatchEvaluator.formatMinutesOfDay(watch.departureMinutesOfDay),
                            daysLabel,
                        ),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            if (route.id > 0L) {
                IconButton(
                    onClick = onConfigureWatch,
                    modifier = Modifier.size(48.dp),
                ) {
                    Icon(
                        imageVector = if (isWatchEnabled) {
                            Icons.Rounded.NotificationsActive
                        } else {
                            Icons.Rounded.NotificationsNone
                        },
                        contentDescription = stringResource(R.string.commute_watch_cd),
                        tint = if (isWatchEnabled) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                        modifier = Modifier.size(20.dp),
                    )
                }
            }
            IconButton(
                onClick = onRemove,
                modifier = Modifier.size(48.dp),
            ) {
                Icon(
                    imageVector = Icons.Rounded.Close,
                    contentDescription = stringResource(R.string.pinned_route_remove_cd),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(18.dp),
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun InlinePlaceSuggestionsPanel(
    searchState: PlaceSearchUiState,
    currentLocation: LocationSnapshot? = null,
    onSelectPlace: (RoutePlace) -> Unit,
    onToggleStopGroup: (String) -> Unit,
    onSelectRoute: (Route) -> Unit,
    onDismiss: () -> Unit,
    onSelectCrossRegionPlace: (regionId: String, place: RoutePlace) -> Unit = { _, _ -> },
) {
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
            if (searchState.isSearching) {
                LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
            }

            if (searchState.stopGroups.isNotEmpty()) {
                val visibleGroups = searchState.stopGroups.take(6)
                val duplicateNames = StopDisambiguationFormatter.findDuplicateNormalizedNames(visibleGroups)
                val platformPrefix = stringResource(R.string.stop_disambig_platform_short)
                val directionPrefix = stringResource(R.string.stop_disambig_direction_prefix)
                Text(
                    text = stringResource(R.string.picker_section_stops),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.padding(horizontal = 4.dp),
                )
                visibleGroups.forEach { group ->
                    val isExpanded = group.primaryStop.stopId in searchState.expandedStopGroupKeys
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
                    Column(modifier = Modifier.fillMaxWidth()) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .defaultMinSize(minHeight = 48.dp)
                                .clickable(role = Role.Button) {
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
                                    onSelectPlace(place)
                                }
                                .padding(horizontal = 6.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Icon(
                                Icons.Rounded.DirectionsTransit,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(18.dp),
                            )
                            Column(
                                modifier = Modifier.weight(1f),
                                verticalArrangement = Arrangement.spacedBy(2.dp),
                            ) {
                                Text(
                                    text = group.primaryStop.stopName,
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = FontWeight.Medium,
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
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            )
                                        }
                                    }
                                }
                            }
                            if (distanceText != null) {
                                Text(
                                    text = distanceText,
                                    style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            if (group.platforms.size > 1) {
                                IconButton(
                                    onClick = { onToggleStopGroup(group.primaryStop.stopId) },
                                    modifier = Modifier.size(48.dp),
                                ) {
                                    Icon(
                                        imageVector = if (isExpanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                                        contentDescription = stringResource(
                                            if (isExpanded) dev.spojka.transit.core.ui.R.string.alerts_collapse
                                            else dev.spojka.transit.core.ui.R.string.alerts_expand
                                        ),
                                        modifier = Modifier.size(20.dp),
                                    )
                                }
                            }
                        }

                        if (isExpanded && group.platforms.size > 1) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(start = 28.dp, bottom = 4.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp),
                            ) {
                                group.platforms.forEach { platform ->
                                    val platLabel = platform.platformCode?.takeIf { it.isNotBlank() } ?: platform.stopId
                                    val platText = StopDisambiguationFormatter.formatPlatformSubtitle(
                                        platform = platform,
                                        headsigns = group.platformHeadsigns[platform.stopId].orEmpty(),
                                        platformPrefix = platformPrefix,
                                        directionPrefix = directionPrefix,
                                    )
                                    Surface(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clickable {
                                                onSelectPlace(
                                                    RoutePlace.StopPlace(
                                                        stopId = platform.stopId,
                                                        stopName = "${platform.stopName} ($platLabel)",
                                                        lat = platform.lat,
                                                        lon = platform.lon,
                                                    )
                                                )
                                            },
                                        shape = RoundedCornerShape(10.dp),
                                        color = spojCardSurfaceColor(),
                                    ) {
                                        Text(
                                            text = platText,
                                            style = MaterialTheme.typography.labelMedium,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            if (searchState.addresses.isNotEmpty()) {
                if (searchState.stopGroups.isNotEmpty()) {
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
                }
                Text(
                    text = stringResource(R.string.picker_section_addresses),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.padding(horizontal = 4.dp),
                )
                searchState.addresses.take(4).forEach { address ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .defaultMinSize(minHeight = 48.dp)
                            .clickable(role = Role.Button) {
                                onSelectPlace(
                                    RoutePlace.CoordinatePlace(
                                        lat = address.lat,
                                        lon = address.lon,
                                        label = address.label,
                                    )
                                )
                            }
                            .padding(horizontal = 6.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Icon(
                            Icons.Rounded.LocationOn,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.secondary,
                            modifier = Modifier.size(18.dp),
                        )
                        Text(
                            text = address.label,
                            style = MaterialTheme.typography.bodyMedium,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
            }

            if (searchState.matchingRoutes.isNotEmpty()) {
                if (searchState.stopGroups.isNotEmpty() || searchState.addresses.isNotEmpty()) {
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
                }
                Text(
                    text = stringResource(R.string.picker_section_lines),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.padding(horizontal = 4.dp),
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.padding(horizontal = 4.dp, vertical = 2.dp),
                ) {
                    searchState.matchingRoutes.take(8).forEach { route ->
                        Surface(
                            modifier = Modifier.clickable { onSelectRoute(route) },
                            shape = RoundedCornerShape(10.dp),
                            color = spojCardSurfaceColor(),
                        ) {
                            LineBadge(
                                routeShortName = route.shortName,
                                routeType = route.routeType,
                                routeColorHex = route.color,
                                routeTextColorHex = route.textColor,
                                modifier = Modifier.padding(4.dp),
                            )
                        }
                    }
                }
            }

            if (searchState.crossRegionMatches.isNotEmpty()) {
                if (searchState.stopGroups.isNotEmpty() ||
                    searchState.addresses.isNotEmpty() ||
                    searchState.matchingRoutes.isNotEmpty()
                ) {
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
                }
                Text(
                    text = stringResource(R.string.picker_section_other_regions),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.padding(horizontal = 4.dp),
                )
                searchState.crossRegionMatches.take(6).forEach { match ->
                    val group = match.stopGroup
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .defaultMinSize(minHeight = 52.dp)
                            .clickable(role = Role.Button) {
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
                                onSelectCrossRegionPlace(match.regionId, place)
                            }
                            .padding(horizontal = 6.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Public,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.tertiary,
                            modifier = Modifier.size(18.dp),
                        )
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(2.dp),
                        ) {
                            Text(
                                text = group.primaryStop.stopName,
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.Medium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                Text(
                                    text = stringResource(R.string.picker_switch_region_hint, match.regionName),
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.SemiBold,
                                    color = MaterialTheme.colorScheme.primary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f, fill = false),
                                )
                                if (group.routeTypes.isNotEmpty()) {
                                    StopModeBadgesRow(routeTypes = group.routeTypes)
                                }
                            }
                        }
                    }
                }
            }

            if (!searchState.isSearching &&
                searchState.stopGroups.isEmpty() &&
                searchState.addresses.isEmpty() &&
                searchState.matchingRoutes.isEmpty() &&
                searchState.crossRegionMatches.isEmpty() &&
                searchState.query.trim().length >= 2
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 6.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(
                        text = stringResource(R.string.picker_no_results),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.weight(1f),
                    )
                    IconButton(onClick = onDismiss, modifier = Modifier.size(48.dp)) {
                        Icon(
                            Icons.Rounded.Close,
                            contentDescription = stringResource(R.string.action_close),
                            modifier = Modifier.size(18.dp),
                        )
                    }
                }
            }
        }
    }
}

@Composable
internal fun StopModeBadgesRow(
    routeTypes: List<RouteType>,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier,
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(3.dp),
    ) {
        routeTypes.take(5).forEach { type ->
            val style = TransportModeStyles.resolve(routeType = type, routeShortName = "")
            Surface(
                shape = RoundedCornerShape(4.dp),
                color = style.badgeColor,
                contentColor = style.onBadgeColor,
            ) {
                Icon(
                    imageVector = style.icon,
                    contentDescription = stringResource(style.labelRes),
                    modifier = Modifier
                        .padding(2.dp)
                        .size(12.dp),
                )
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun ShortcutCard(
    title: String,
    subtitle: String,
    icon: ImageVector,
    preview: ShortcutLivePreviewUiModel? = null,
    isAtLocation: Boolean = false,
    iconContainerColor: Color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.88f),
    iconContentColor: Color = MaterialTheme.colorScheme.onPrimaryContainer,
    onClick: () -> Unit,
    onEdit: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Card(
        modifier = modifier
            .defaultMinSize(minHeight = 84.dp)
            .combinedClickable(
                role = Role.Button,
                onClick = onClick,
                onLongClick = onEdit,
            ),
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = spojCardSurfaceColor()),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .fillMaxHeight()
                .padding(start = 12.dp, end = 10.dp, top = 10.dp, bottom = 10.dp),
            verticalArrangement = Arrangement.SpaceBetween,
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                // Top row: compact tonal icon + title + subtle edit icon
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Surface(
                        shape = CircleShape,
                        color = iconContainerColor,
                        modifier = Modifier.size(28.dp),
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = icon,
                                contentDescription = null,
                                tint = iconContentColor,
                                modifier = Modifier.size(16.dp),
                            )
                        }
                    }
                    Text(
                        text = title,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    IconButton(
                        onClick = onEdit,
                        modifier = Modifier.size(28.dp),
                    ) {
                        Icon(
                            Icons.Rounded.Edit,
                            contentDescription = stringResource(R.string.shortcut_edit_cd),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(15.dp),
                        )
                    }
                }

                // Full-width address / stop subtitle
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(end = 2.dp),
                )
            }

            // Full-width bottom live status tonal pill (keeps both cards visually balanced)
            if (preview != null) {
                val modeStyle = TransportModeStyles.resolve(
                    routeType = preview.firstRouteType,
                    routeShortName = preview.firstRouteShortName,
                    routeColorHex = preview.firstRouteColor,
                )
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 8.dp),
                    shape = RoundedCornerShape(10.dp),
                    color = spojNestedSurfaceColor(),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 8.dp, vertical = 5.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        if (preview.isRealtime) {
                            PulsingLiveDot(
                                color = MaterialTheme.colorScheme.primary,
                                size = 6.dp,
                            )
                        }
                        Surface(
                            shape = RoundedCornerShape(6.dp),
                            color = modeStyle.badgeColor,
                            contentColor = modeStyle.onBadgeColor,
                        ) {
                            Text(
                                text = preview.firstRouteShortName,
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 1.dp),
                            )
                        }
                        val depLabel = if (preview.departInMinutes < 1) {
                            stringResource(R.string.shortcut_preview_now, preview.totalDurationMinutes)
                        } else {
                            stringResource(
                                R.string.shortcut_preview_in_min,
                                preview.departInMinutes,
                                preview.totalDurationMinutes,
                            )
                        }
                        Text(
                            text = depLabel,
                            style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            } else if (isAtLocation) {
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 8.dp),
                    shape = RoundedCornerShape(10.dp),
                    color = spojNestedSurfaceColor(),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 8.dp, vertical = 5.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.LocationOn,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(14.dp),
                        )
                        Text(
                            text = stringResource(R.string.shortcut_here),
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Medium,
                            color = MaterialTheme.colorScheme.primary,
                            maxLines = 1,
                        )
                    }
                }
            }
        }
    }
}

@Composable
internal fun FavoriteStopCard(
    card: FavoriteStopCardUiModel,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val primaryRouteType = card.nextDepartures.firstOrNull()?.departure?.routeType
        ?: TransportModeHeuristics.inferForStopName(
            stopName = card.favorite.stopName,
            regionId = card.favorite.regionId,
        )
    val modeStyle = primaryRouteType?.let { TransportModeStyles.resolve(routeType = it) }
    Card(
        modifier = modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = 48.dp)
            .clickable(role = Role.Button, onClick = onClick)
            .semantics(mergeDescendants = true) {},
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = spojCardSurfaceColor()),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Surface(
                    shape = CircleShape,
                    color = modeStyle?.badgeColor?.copy(alpha = 0.14f)
                        ?: MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.72f),
                    modifier = Modifier.size(28.dp),
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = if (primaryRouteType != null) {
                                transportModeIconFor(primaryRouteType)
                            } else {
                                Icons.Rounded.Star
                            },
                            contentDescription = modeStyle?.let { stringResource(it.labelRes) },
                            tint = modeStyle?.badgeColor ?: MaterialTheme.colorScheme.onPrimaryContainer,
                            modifier = Modifier.size(16.dp),
                        )
                    }
                }
                Text(
                    text = card.favorite.stopName,
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                if (primaryRouteType != null) {
                    Icon(
                        imageVector = Icons.Rounded.Star,
                        contentDescription = null,
                        tint = Color(0xFFF59E0B),
                        modifier = Modifier.size(16.dp),
                    )
                }
            }
            card.nextDepartures.forEach { snippet ->
                SnippetRow(snippet)
            }
        }
    }
}

@Composable
internal fun NearbyStopCard(
    nearby: NearbyStopCardUiModel,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Card(
        modifier = modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = 48.dp)
            .clickable(role = Role.Button, onClick = onClick)
            .semantics(mergeDescendants = true) {},
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = spojCardSurfaceColor()),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    text = nearby.stop.stopName,
                    style = MaterialTheme.typography.titleSmall,
                    modifier = Modifier.weight(1f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Surface(
                    shape = RoundedCornerShape(50),
                    color = spojNestedSurfaceColor(),
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Navigation,
                            contentDescription = nearby.compassLabel,
                            modifier = Modifier
                                .size(14.dp)
                                .rotate(nearby.bearingDegrees),
                            tint = MaterialTheme.colorScheme.primary,
                        )
                        Text(
                            text = "${nearby.distanceMeters} m ${nearby.compassLabel}",
                            style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum"),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            softWrap = false,
                        )
                    }
                }
            }
            nearby.nextDepartures.forEach { snippet ->
                SnippetRow(snippet)
            }
        }
    }
}

@Composable
internal fun SnippetRow(snippet: HomeDepartureSnippet) {
    val dep = snippet.departure
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        LineBadge(
            routeShortName = dep.routeShortName,
            routeType = dep.routeType,
            routeColorHex = dep.routeColor,
            routeTextColorHex = dep.routeTextColor,
        )
        Text(
            text = dep.headsign,
            style = MaterialTheme.typography.bodyMedium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        DelayBadge(delaySeconds = snippet.delaySeconds, isRealtime = snippet.isRealtime)
        if (snippet.isRealtime && snippet.countdownMinutes < 1) {
            PulsingLiveDot(
                color = MaterialTheme.colorScheme.primary,
                size = 7.dp,
            )
        }
        Text(
            text = if (snippet.countdownMinutes < 1) "< 1 min" else "${snippet.countdownMinutes} min",
            style = MaterialTheme.typography.titleSmall.copy(fontFeatureSettings = "tnum"),
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onSurface,
        )
    }
}
