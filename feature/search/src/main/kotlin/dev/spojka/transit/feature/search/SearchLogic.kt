package dev.spojka.transit.feature.search

import dev.spojka.transit.core.model.ElevatorOutage
import dev.spojka.transit.core.model.GeoCoordinates
import dev.spojka.transit.core.model.GtfsStopIdNormalizer
import dev.spojka.transit.core.model.PinnedRoute
import dev.spojka.transit.core.model.PinnedShortcut
import dev.spojka.transit.core.model.SearchHistoryEntry
import dev.spojka.transit.core.model.TextNormalizer
import dev.spojka.transit.core.routing.Itinerary
import dev.spojka.transit.core.routing.ItineraryLeg
import dev.spojka.transit.core.routing.RoutePlace
import dev.spojka.transit.core.routing.TransferRisk
import dev.spojka.transit.data.realtime.ElevatorOutageProvider
import dev.spojka.transit.data.realtime.GeoMath
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.net.URLEncoder
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZonedDateTime
import java.util.Locale
import kotlin.math.max
import kotlin.math.roundToInt

enum class SearchTimeMode {
    NOW,
    DEPART_AT,
    ARRIVE_BY,
}

data class SearchTimeSelection(
    val mode: SearchTimeMode = SearchTimeMode.NOW,
    val serviceDate: LocalDate,
    val timeSec: Int,
) {
    fun plusMinutes(minutes: Int): SearchTimeSelection {
        val total = timeSec + minutes * 60
        return if (total >= 86_400) {
            copy(
                mode = if (mode == SearchTimeMode.NOW) SearchTimeMode.DEPART_AT else mode,
                serviceDate = serviceDate.plusDays(1),
                timeSec = total - 86_400,
            )
        } else {
            copy(
                mode = if (mode == SearchTimeMode.NOW) SearchTimeMode.DEPART_AT else mode,
                timeSec = total,
            )
        }
    }

    companion object {
        fun now(zonedNow: ZonedDateTime): SearchTimeSelection = SearchTimeSelection(
            mode = SearchTimeMode.NOW,
            serviceDate = zonedNow.toLocalDate(),
            timeSec = zonedNow.toLocalTime().toSecondOfDay(),
        )

        fun tomorrowMorning(zonedNow: ZonedDateTime, hour: Int = 7, minute: Int = 30): SearchTimeSelection =
            SearchTimeSelection(
                mode = SearchTimeMode.DEPART_AT,
                serviceDate = zonedNow.toLocalDate().plusDays(1),
                timeSec = LocalTime.of(hour, minute).toSecondOfDay(),
            )
    }
}

/**
 * Pure Kotlin compass helper producing Czech/Slovak 8-point cardinal labels (`S`, `SV`, `V`, `JV`, `J`, `JZ`, `Z`, `SZ`).
 */
object CompassHelper {
    fun bearingDegrees(fromLat: Double, fromLon: Double, toLat: Double, toLon: Double): Float =
        GeoCoordinates.bearingDegrees(fromLat, fromLon, toLat, toLon)

    fun cardinalLabel(bearingDegrees: Float): String =
        GeoCoordinates.cardinalLabel(bearingDegrees)
}

fun RoutePlace.displayLabel(myLocationLabel: String = "Moja poloha"): String = when (this) {
    is RoutePlace.StopPlace -> stopName
    is RoutePlace.StationGroupPlace -> stationName
    is RoutePlace.CoordinatePlace -> label?.takeIf { it.isNotBlank() } ?: myLocationLabel
}

data class TripCompanionSnapshot(
    val itinerary: Itinerary,
    val activeTransitLegIndex: Int,
    val routeShortName: String,
    val headsign: String,
    val targetStopName: String,
    val isTransferTarget: Boolean,
    val remainingStopsCount: Int,
    val minutesToTarget: Int,
    val isApproachingTarget: Boolean,
    val isCompleted: Boolean = false,
    val totalStopsCount: Int = 1,
    val completedStopsCount: Int = 0,
)

/**
 * Pure Kotlin engine tracking active itinerary progress for the "Idem týmto spojom" Trip Companion.
 */
object TripCompanionTracker {

    const val APPROACHING_DISTANCE_METERS = 250.0
    const val APPROACHING_MINUTES_THRESHOLD = 2

    fun evaluateProgress(
        itinerary: Itinerary,
        nowSec: Int,
        currentLat: Double? = null,
        currentLon: Double? = null,
    ): TripCompanionSnapshot? {
        val transitLegs = itinerary.transitLegs
        if (transitLegs.isEmpty()) return null

        val activeIndex = transitLegs.indexOfFirst { nowSec <= it.endTimeSec }
        if (activeIndex < 0) {
            val last = transitLegs.last()
            val lastTotalStops = (last.intermediateStops.size + 1).coerceAtLeast(1)
            return TripCompanionSnapshot(
                itinerary = itinerary,
                activeTransitLegIndex = transitLegs.lastIndex,
                routeShortName = last.routeShortName,
                headsign = last.headsign,
                targetStopName = last.toStopName,
                isTransferTarget = false,
                remainingStopsCount = 0,
                minutesToTarget = 0,
                isApproachingTarget = false,
                isCompleted = true,
                totalStopsCount = lastTotalStops,
                completedStopsCount = lastTotalStops,
            )
        }

        val leg = transitLegs[activeIndex]
        val isTransfer = activeIndex < transitLegs.lastIndex

        // Total stops to pass on this leg = intermediate stops + final alighting/transfer stop
        val totalStops = (leg.intermediateStops.size + 1).coerceAtLeast(1)
        // Count intermediate stops still ahead + the target alighting stop itself
        val remainingIntermediates = leg.intermediateStops.count { it.arrivalSec > nowSec }
        val remainingStops = remainingIntermediates + 1
        val completedStops = (totalStops - remainingStops).coerceIn(0, totalStops)

        val remainingSec = max(0, leg.endTimeSec - nowSec)
        val minutesToTarget = (remainingSec / 60.0).roundToInt()

        val nearByGps = if (
            currentLat != null &&
            currentLon != null &&
            leg.toLat > 1.0 &&
            leg.toLon > 1.0
        ) {
            GeoMath.haversineMeters(currentLat, currentLon, leg.toLat, leg.toLon) <= APPROACHING_DISTANCE_METERS
        } else {
            false
        }

        val isApproaching = remainingStops <= 1 ||
            minutesToTarget <= APPROACHING_MINUTES_THRESHOLD ||
            nearByGps

        return TripCompanionSnapshot(
            itinerary = itinerary,
            activeTransitLegIndex = activeIndex,
            routeShortName = leg.routeShortName,
            headsign = leg.headsign,
            targetStopName = leg.toStopName,
            isTransferTarget = isTransfer,
            remainingStopsCount = remainingStops,
            minutesToTarget = minutesToTarget,
            isApproachingTarget = isApproaching,
            isCompleted = false,
            totalStopsCount = totalStops,
            completedStopsCount = completedStops,
        )
    }
}

/**
 * Deduplicating one-shot trigger gate for approaching-alight/transfer alerts & haptic feedback.
 * Guarantees at most one trigger per transit leg so repeated ticks never spam vibrations.
 */
class TripCompanionAlertGate {
    private val alertedLegIndices = mutableSetOf<Int>()

    fun shouldTriggerAlightAlert(snapshot: TripCompanionSnapshot): Boolean {
        if (snapshot.isCompleted) return false
        if (!snapshot.isApproachingTarget) return false
        return alertedLegIndices.add(snapshot.activeTransitLegIndex)
    }

    fun reset() {
        alertedLegIndices.clear()
    }
}

/**
 * Shared in-process state holder allowing [TripCompanionService] and Compose UI to stay in sync.
 */
object TripCompanionStateHolder {
    private val _activeTrip = MutableStateFlow<TripCompanionSnapshot?>(null)
    val activeTrip: StateFlow<TripCompanionSnapshot?> = _activeTrip.asStateFlow()

    fun update(snapshot: TripCompanionSnapshot?) {
        _activeTrip.value = snapshot
    }

    fun clear() {
        _activeTrip.value = null
    }
}

/**
 * Normalizes zero-padded KORDIS stop IDs (`U01664Z01` -> `U1664Z1`) so live vehicle
 * `lastStopId` telemetry resolves accurately against static GTFS `stops` rows.
 */
object StopIdNormalizer {
    fun normalize(rawStopId: String): String =
        GtfsStopIdNormalizer.normalize(rawStopId)

    fun candidateIds(rawStopId: String): List<String> =
        GtfsStopIdNormalizer.candidateIds(rawStopId)
}

/**
 * Live vehicle current-stop snapshot displayed on active transit leg cards in [ConnectionDetailScreen].
 */
data class LiveVehicleStopInfo(
    val tripId: String,
    val stopName: String,
    val delaySeconds: Int?,
    val isLiveGps: Boolean = true,
) {
    val delayMinutes: Int?
        get() = delaySeconds?.let { (it / 60.0).roundToInt() }
}

/**
 * Pure Kotlin `geo:` URI formatter for 1-tap external maps navigation (Mapy.cz, OsmAnd, Google Maps).
 */
object ExternalMapsUriBuilder {
    fun buildStopGeoUriString(lat: Double, lon: Double, stopName: String): String? {
        if (!lat.isFinite() || !lon.isFinite()) return null
        if (lat <= 1.0 || lon <= 1.0) return null
        val latStr = String.format(Locale.US, "%.6f", lat)
        val lonStr = String.format(Locale.US, "%.6f", lon)
        val encodedLabel = URLEncoder.encode(stopName.trim(), Charsets.UTF_8.name()).replace("+", "%20")
        return "geo:$latStr,$lonStr?q=$latStr,$lonStr($encodedLabel)"
    }
}

/**
 * Deterministic bidirectional mapper between [RoutePlace] pairs and persisted [PinnedRoute] records.
 */
object PinnedRouteMapper {
    const val TYPE_STOP = "STOP"
    const val TYPE_STATION_GROUP = "STATION_GROUP"
    const val TYPE_COORD = "COORD"

    data class PlaceKeySpec(
        val type: String,
        val id: String,
        val label: String,
        val lat: Double,
        val lon: Double,
    )

    fun toPlaceSpec(place: RoutePlace, fallbackLocationLabel: String = "Moja poloha"): PlaceKeySpec =
        when (place) {
            is RoutePlace.StopPlace -> PlaceKeySpec(
                type = TYPE_STOP,
                id = place.stopId,
                label = place.stopName,
                lat = place.lat,
                lon = place.lon,
            )
            is RoutePlace.StationGroupPlace -> PlaceKeySpec(
                type = TYPE_STATION_GROUP,
                id = place.parentStationId?.takeIf { it.isNotBlank() }
                    ?: place.stopIds.joinToString("|"),
                label = place.stationName,
                lat = place.lat,
                lon = place.lon,
            )
            is RoutePlace.CoordinatePlace -> PlaceKeySpec(
                type = TYPE_COORD,
                id = String.format(Locale.US, "coord_%.5f_%.5f", place.lat, place.lon),
                label = place.displayLabel(fallbackLocationLabel),
                lat = place.lat,
                lon = place.lon,
            )
        }

    fun toPinnedRoute(
        regionId: String,
        origin: RoutePlace,
        destination: RoutePlace,
        createdAtEpochMs: Long = System.currentTimeMillis(),
        fallbackLocationLabel: String = "Moja poloha",
    ): PinnedRoute {
        val o = toPlaceSpec(origin, fallbackLocationLabel)
        val d = toPlaceSpec(destination, fallbackLocationLabel)
        return PinnedRoute(
            id = 0L,
            regionId = regionId,
            originType = o.type,
            originId = o.id,
            originLabel = o.label,
            originLat = o.lat,
            originLon = o.lon,
            destType = d.type,
            destId = d.id,
            destLabel = d.label,
            destLat = d.lat,
            destLon = d.lon,
            createdAtEpochMs = createdAtEpochMs,
        )
    }

    fun toOriginPlace(route: PinnedRoute): RoutePlace =
        fromSpec(route.originType, route.originId, route.originLabel, route.originLat, route.originLon)

    fun toDestinationPlace(route: PinnedRoute): RoutePlace =
        fromSpec(route.destType, route.destId, route.destLabel, route.destLat, route.destLon)

    private fun fromSpec(
        type: String,
        id: String,
        label: String,
        lat: Double,
        lon: Double,
    ): RoutePlace = when (type) {
        TYPE_STATION_GROUP -> {
            if (id.contains('|')) {
                val ids = id.split('|').filter { it.isNotBlank() }
                RoutePlace.StationGroupPlace(
                    stationName = label,
                    stopIds = ids,
                    parentStationId = null,
                    lat = lat,
                    lon = lon,
                )
            } else {
                RoutePlace.StationGroupPlace(
                    stationName = label,
                    stopIds = listOf(id),
                    parentStationId = id,
                    lat = lat,
                    lon = lon,
                )
            }
        }
        TYPE_COORD -> RoutePlace.CoordinatePlace(
            lat = lat,
            lon = lon,
            label = label.takeIf { it.isNotBlank() },
        )
        else -> RoutePlace.StopPlace(
            stopId = id,
            stopName = label,
            lat = lat,
            lon = lon,
        )
    }
}

/**
 * Compact transfer summary rendered directly on connection search result cards so users see
 * transfer stops, times, walking distance, platform, and risk immediately without opening detail.
 */
data class ResultTransferSummary(
    val fromStopName: String,
    val toStopName: String?,
    val arrivalTimeSec: Int,
    val departureTimeSec: Int,
    val waitMinutes: Int,
    val walkMeters: Int,
    val nextPlatformCode: String?,
    val nextRouteShortName: String,
    val risk: TransferRisk,
) {
    val isDifferentStop: Boolean
        get() = !toStopName.isNullOrBlank() && !toStopName.equals(fromStopName, ignoreCase = true)
}

object ResultTransferExtractor {
    fun extract(itinerary: Itinerary): List<ResultTransferSummary> {
        val legs = itinerary.legs
        val transitIndices = legs.indices.filter { legs[it] is ItineraryLeg.TransitLeg }
        if (transitIndices.size < 2) return emptyList()

        return buildList {
            for (k in 0 until transitIndices.lastIndex) {
                val prevIdx = transitIndices[k]
                val nextIdx = transitIndices[k + 1]
                val prev = legs[prevIdx] as ItineraryLeg.TransitLeg
                val next = legs[nextIdx] as ItineraryLeg.TransitLeg

                val between = legs.subList(prevIdx + 1, nextIdx)
                val transferLeg = between.filterIsInstance<ItineraryLeg.TransferLeg>().firstOrNull()
                val walkMeters = between.sumOf { leg ->
                    when (leg) {
                        is ItineraryLeg.TransferLeg -> leg.distanceMeters
                        is ItineraryLeg.WalkLeg -> leg.distanceMeters
                        else -> 0
                    }
                }

                val gapSec = next.startTimeSec - prev.endTimeSec
                val waitMinutes = if (gapSec >= 0) {
                    (gapSec + 30) / 60
                } else {
                    (gapSec - 30) / 60
                }

                val worstRisk = listOfNotNull(
                    transferLeg?.transferRisk,
                    prev.transferRisk,
                    next.transferRisk,
                    if (gapSec < 0) TransferRisk.MISSED else null,
                ).maxOrNull() ?: TransferRisk.SAFE

                val fromName = prev.toStopName.ifBlank { transferLeg?.fromStopName.orEmpty() }
                val toName = next.fromStopName.ifBlank { transferLeg?.toStopName.orEmpty() }
                    .takeIf { it.isNotBlank() && !it.equals(fromName, ignoreCase = true) }

                add(
                    ResultTransferSummary(
                        fromStopName = fromName,
                        toStopName = toName,
                        arrivalTimeSec = prev.endTimeSec,
                        departureTimeSec = next.startTimeSec,
                        waitMinutes = waitMinutes,
                        walkMeters = walkMeters,
                        nextPlatformCode = next.fromPlatformCode?.takeIf { it.isNotBlank() },
                        nextRouteShortName = next.routeShortName,
                        risk = worstRisk,
                    )
                )
            }
        }
    }
}

enum class QuickSuggestionKind {
    SHORTCUT_HOME,
    SHORTCUT_WORK,
    FREQUENT_HISTORY,
    FAVORITE,
    NEARBY,
}

data class QuickSuggestionItem(
    val label: String,
    val place: RoutePlace,
    val kind: QuickSuggestionKind,
)

/**
 * Formats user-to-stop straight-line distance cleanly for autocomplete rows (`240 m`, `1,4 km`).
 */
object StopDistanceFormatter {
    fun formatDistance(
        userLat: Double,
        userLon: Double,
        stopLat: Double,
        stopLon: Double,
    ): String? {
        if (!userLat.isFinite() || !userLon.isFinite() || !stopLat.isFinite() || !stopLon.isFinite()) return null
        if (stopLat <= 1.0 || stopLon <= 1.0) return null
        val meters = GeoMath.haversineMeters(userLat, userLon, stopLat, stopLon)
        if (!meters.isFinite() || meters < 0.0 || meters > 250_000.0) return null
        return if (meters < 1_000.0) {
            val rounded = (((meters / 10.0).roundToInt()) * 10).coerceAtLeast(10)
            "$rounded m"
        } else {
            val km = meters / 1_000.0
            String.format(Locale.getDefault(), "%.1f km", km)
        }
    }
}

/**
 * Deduplicates favorite, nearby, time-of-day shortcuts, and frequent recent destinations into
 * clean, unique 1-tap quick-pick chips.
 * Prevents duplicate station chips when a stop has multiple platform IDs (e.g., `U1664Z1`..`U1664Z4`)
 * or appears in both Favorites and Nearby stops.
 */
object QuickSuggestionsBuilder {

    fun stationDedupeKey(stopName: String, parentStation: String? = null): String {
        val normalizedName = TextNormalizer.toAsciiLowercase(stopName)
        if (normalizedName.isNotEmpty()) return "name:$normalizedName"
        val parent = parentStation?.trim().orEmpty()
        if (parent.isNotEmpty()) return "parent:$parent"
        return ""
    }

    fun build(
        favoriteCards: List<FavoriteStopCardUiModel>,
        nearbyStops: List<NearbyStopCardUiModel>,
        maxItems: Int = 6,
    ): List<Pair<String, RoutePlace>> =
        buildContextual(
            isDestinationField = false,
            hourOfDay = 12,
            activeRegionId = null,
            homeShortcut = null,
            workShortcut = null,
            homeLabel = "Domov",
            workLabel = "Práca",
            searchHistory = emptyList(),
            favoriteCards = favoriteCards,
            nearbyStops = nearbyStops,
            excludePlace = null,
            maxItems = maxItems,
        ).map { it.label to it.place }

    /**
     * Builds context-aware 1-tap suggestion chips:
     * - For the **Kam (Destination)** field: prioritizes *Práca* in the morning (`05:00–11:59`) and
     *   *Domov* in the afternoon/evening (`12:00–04:59`), followed by the top 3 most frequently
     *   searched destinations from [searchHistory], then favorites and nearby stops.
     * - For the **Odkiaľ (Origin)** field: prioritizes favorite and nearby stops.
     */
    fun buildContextual(
        isDestinationField: Boolean,
        hourOfDay: Int,
        activeRegionId: String?,
        homeShortcut: PinnedShortcut?,
        workShortcut: PinnedShortcut?,
        homeLabel: String = "Domov",
        workLabel: String = "Práca",
        searchHistory: List<SearchHistoryEntry> = emptyList(),
        favoriteCards: List<FavoriteStopCardUiModel>,
        nearbyStops: List<NearbyStopCardUiModel>,
        excludePlace: RoutePlace? = null,
        maxItems: Int = 6,
    ): List<QuickSuggestionItem> {
        val result = mutableListOf<QuickSuggestionItem>()
        val seenStopIds = mutableSetOf<String>()
        val seenStationKeys = mutableSetOf<String>()

        when (excludePlace) {
            is RoutePlace.StopPlace -> {
                seenStopIds.add(excludePlace.stopId)
                stationDedupeKey(excludePlace.stopName).takeIf { it.isNotEmpty() }?.let(seenStationKeys::add)
            }
            is RoutePlace.StationGroupPlace -> {
                seenStopIds.addAll(excludePlace.stopIds)
                stationDedupeKey(excludePlace.stationName, excludePlace.parentStationId)
                    .takeIf { it.isNotEmpty() }
                    ?.let(seenStationKeys::add)
            }
            else -> Unit
        }

        fun tryAdd(
            chipLabel: String,
            dedupeStopName: String,
            stopIds: List<String>,
            parentStation: String?,
            place: RoutePlace,
            kind: QuickSuggestionKind,
        ): Boolean {
            if (result.size >= maxItems) return false
            val trimmedChip = chipLabel.trim()
            if (trimmedChip.isEmpty()) return false
            val stationKey = stationDedupeKey(dedupeStopName, parentStation)
            if (stopIds.isNotEmpty() && stopIds.any { it in seenStopIds }) return false
            if (stationKey.isNotEmpty() && stationKey in seenStationKeys) return false

            seenStopIds.addAll(stopIds)
            if (stationKey.isNotEmpty()) seenStationKeys.add(stationKey)
            result.add(QuickSuggestionItem(label = trimmedChip, place = place, kind = kind))
            return true
        }

        fun tryAddShortcut(shortcut: PinnedShortcut?, title: String, kind: QuickSuggestionKind) {
            if (shortcut == null) return
            if (activeRegionId != null && shortcut.regionId != activeRegionId) return
            val place: RoutePlace = if (shortcut.stopId.startsWith("coord_")) {
                RoutePlace.CoordinatePlace(shortcut.lat, shortcut.lon, label = shortcut.stopName)
            } else {
                RoutePlace.StopPlace(shortcut.stopId, shortcut.stopName, shortcut.lat, shortcut.lon)
            }
            tryAdd(
                chipLabel = title,
                dedupeStopName = shortcut.stopName,
                stopIds = if (shortcut.stopId.startsWith("coord_")) emptyList() else listOf(shortcut.stopId),
                parentStation = null,
                place = place,
                kind = kind,
            )
        }

        if (isDestinationField) {
            val isMorning = hourOfDay in 5..11
            if (isMorning) {
                tryAddShortcut(workShortcut, workLabel, QuickSuggestionKind.SHORTCUT_WORK)
                tryAddShortcut(homeShortcut, homeLabel, QuickSuggestionKind.SHORTCUT_HOME)
            } else {
                tryAddShortcut(homeShortcut, homeLabel, QuickSuggestionKind.SHORTCUT_HOME)
                tryAddShortcut(workShortcut, workLabel, QuickSuggestionKind.SHORTCUT_WORK)
            }

            // Top 3 most frequent & recent destinations from search history
            data class HistoryBucket(
                val stopId: String,
                val stopName: String,
                var count: Int,
                var latestTs: Long,
            )
            val buckets = LinkedHashMap<String, HistoryBucket>()
            for (entry in searchHistory) {
                val sid = entry.stopId?.trim()?.takeIf { it.isNotEmpty() } ?: continue
                val rawName = entry.stopName?.trim()?.takeIf { it.isNotEmpty() }
                    ?: entry.query.substringAfter("→", "").trim().takeIf { it.isNotEmpty() }
                    ?: continue
                val key = stationDedupeKey(rawName).ifEmpty { "id:$sid" }
                val existing = buckets[key]
                if (existing == null) {
                    buckets[key] = HistoryBucket(sid, rawName, 1, entry.searchedAtEpochMs)
                } else {
                    existing.count += 1
                    if (entry.searchedAtEpochMs > existing.latestTs) {
                        existing.latestTs = entry.searchedAtEpochMs
                    }
                }
            }
            var addedHistoryCount = 0
            for (b in buckets.values.sortedWith(
                compareByDescending<HistoryBucket> { it.count }.thenByDescending { it.latestTs }
            )) {
                if (addedHistoryCount >= 3) break
                val added = tryAdd(
                    chipLabel = b.stopName,
                    dedupeStopName = b.stopName,
                    stopIds = listOf(b.stopId),
                    parentStation = null,
                    place = RoutePlace.StopPlace(b.stopId, b.stopName, 0.0, 0.0),
                    kind = QuickSuggestionKind.FREQUENT_HISTORY,
                )
                if (added) addedHistoryCount++
            }
        }

        favoriteCards.forEach { fav ->
            val f = fav.favorite
            tryAdd(
                chipLabel = f.stopName,
                dedupeStopName = f.stopName,
                stopIds = listOf(f.stopId),
                parentStation = null,
                place = RoutePlace.StopPlace(
                    stopId = f.stopId,
                    stopName = f.stopName,
                    lat = f.lat,
                    lon = f.lon,
                ),
                kind = QuickSuggestionKind.FAVORITE,
            )
        }

        nearbyStops.forEach { nb ->
            val s = nb.stop
            val allStopIds = nb.siblingStopIds.ifEmpty { listOf(s.stopId) }
            val place = if (allStopIds.size > 1) {
                RoutePlace.StationGroupPlace(
                    stationName = s.stopName,
                    stopIds = allStopIds,
                    parentStationId = s.parentStation?.takeIf { it.isNotBlank() },
                    lat = s.lat,
                    lon = s.lon,
                )
            } else {
                RoutePlace.StopPlace(
                    stopId = s.stopId,
                    stopName = s.stopName,
                    lat = s.lat,
                    lon = s.lon,
                )
            }
            tryAdd(
                chipLabel = s.stopName,
                dedupeStopName = s.stopName,
                stopIds = allStopIds,
                parentStation = s.parentStation,
                place = place,
                kind = QuickSuggestionKind.NEARBY,
            )
        }

        return result
    }
}

/**
 * Pure-Kotlin status produced by [LeaveNowCalculator] for the "Kedy vyraziť" banner
 * on [ConnectionDetailScreen].
 */
sealed interface LeaveNowStatus {
    data class LeaveIn(
        val minutes: Int,
        val walkMinutes: Int,
        val delayMinutes: Int = 0,
    ) : LeaveNowStatus

    data class LeaveNow(
        val walkMinutes: Int,
        val delayMinutes: Int = 0,
    ) : LeaveNowStatus

    data object MissedDeparture : LeaveNowStatus
    data object AlreadyBoarded : LeaveNowStatus
}

/**
 * Computes when a commuter should leave for the first transit leg of an [Itinerary],
 * accounting for live delay (already shifted into `TransitLeg.startTimeSec`), leading walking
 * legs, and a configurable safety buffer (default 120s).
 */
object LeaveNowCalculator {

    const val DEFAULT_SAFETY_BUFFER_SEC = 120

    fun evaluate(
        itinerary: Itinerary,
        nowSec: Int,
        safetyBufferSec: Int = DEFAULT_SAFETY_BUFFER_SEC,
        isBoarded: Boolean = false,
    ): LeaveNowStatus? {
        val firstTransitIdx = itinerary.legs.indexOfFirst { it is ItineraryLeg.TransitLeg }
        if (firstTransitIdx < 0) return null

        val firstTransit = itinerary.legs[firstTransitIdx] as ItineraryLeg.TransitLeg
        val effectiveDepartureSec = firstTransit.startTimeSec
        val leadingWalkSec = itinerary.legs
            .subList(0, firstTransitIdx)
            .filterIsInstance<ItineraryLeg.WalkLeg>()
            .sumOf { it.durationSec }
            .coerceAtLeast(0)

        val walkMinutes = if (leadingWalkSec > 0) {
            ((leadingWalkSec + 30) / 60).coerceAtLeast(1)
        } else {
            0
        }
        val delayMinutes = firstTransit.delaySeconds?.let { (it / 60.0).roundToInt() } ?: 0
        val safeBuffer = safetyBufferSec.coerceAtLeast(0)

        if (nowSec > itinerary.arrivalTimeSec) {
            return LeaveNowStatus.MissedDeparture
        }

        if (nowSec >= effectiveDepartureSec) {
            return if (isBoarded) {
                LeaveNowStatus.AlreadyBoarded
            } else {
                LeaveNowStatus.MissedDeparture
            }
        }

        val leaveAtSec = effectiveDepartureSec - leadingWalkSec - safeBuffer
        val secondsUntilLeave = leaveAtSec - nowSec

        return if (secondsUntilLeave >= 60) {
            LeaveNowStatus.LeaveIn(
                minutes = ((secondsUntilLeave + 30) / 60).coerceAtLeast(1),
                walkMinutes = walkMinutes,
                delayMinutes = delayMinutes,
            )
        } else {
            LeaveNowStatus.LeaveNow(
                walkMinutes = walkMinutes,
                delayMinutes = delayMinutes,
            )
        }
    }
}

/**
 * Matches region-level [ElevatorOutage]s against all boarding, transfer, and alighting stops
 * referenced by an [Itinerary], deduplicated by outage ID.
 */
object ItineraryElevatorOutageMatcher {

    fun matchForItinerary(
        itinerary: Itinerary,
        outages: List<ElevatorOutage>,
    ): List<ElevatorOutage> {
        if (outages.isEmpty() || itinerary.legs.isEmpty()) return emptyList()

        val stopNames = linkedSetOf<String>()
        for (leg in itinerary.legs) {
            when (leg) {
                is ItineraryLeg.TransitLeg -> {
                    if (leg.fromStopName.isNotBlank()) stopNames.add(leg.fromStopName)
                    if (leg.toStopName.isNotBlank()) stopNames.add(leg.toStopName)
                }
                is ItineraryLeg.TransferLeg -> {
                    if (leg.fromStopName.isNotBlank()) stopNames.add(leg.fromStopName)
                    if (leg.toStopName.isNotBlank()) stopNames.add(leg.toStopName)
                }
                is ItineraryLeg.WalkLeg -> Unit
            }
        }

        val matched = LinkedHashMap<String, ElevatorOutage>()
        for (stopName in stopNames) {
            for (outage in ElevatorOutageProvider.forStationName(outages, stopName)) {
                matched.putIfAbsent(outage.id, outage)
            }
        }
        return matched.values.toList()
    }
}
