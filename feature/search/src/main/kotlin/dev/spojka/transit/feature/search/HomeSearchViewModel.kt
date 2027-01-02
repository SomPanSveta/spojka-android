package dev.spojka.transit.feature.search

import androidx.compose.runtime.Immutable
import dev.spojka.transit.core.model.associateByTripId
import dev.spojka.transit.core.model.liveGpsDelaysByTripId
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dev.spojka.transit.core.database.meta.CommuteWatchEntity
import dev.spojka.transit.core.model.CarrierAppLink
import dev.spojka.transit.core.model.Departure
import dev.spojka.transit.core.model.FavoriteStop
import dev.spojka.transit.core.model.GeoCoordinates
import dev.spojka.transit.core.model.InstalledRegionInfo
import dev.spojka.transit.core.model.PinnedRoute
import dev.spojka.transit.core.model.PinnedShortcut
import dev.spojka.transit.core.model.RegionDefinition
import dev.spojka.transit.core.model.RouteType
import dev.spojka.transit.core.model.SearchHistoryEntry
import dev.spojka.transit.core.model.ShortcutType
import dev.spojka.transit.core.model.SmsTicketOption
import dev.spojka.transit.core.model.Stop
import dev.spojka.transit.core.model.VehiclePositionSource
import dev.spojka.transit.core.routing.RealtimeItineraryOverlay
import dev.spojka.transit.core.routing.RealtimeTripStatus
import dev.spojka.transit.core.routing.RoutePlace
import dev.spojka.transit.core.routing.RouteQuery
import dev.spojka.transit.core.routing.RoutingPreferences
import dev.spojka.transit.core.routing.RoutingResult
import dev.spojka.transit.data.gtfs.RegionExpiryAssessment
import dev.spojka.transit.data.gtfs.RegionExpiryHelper
import dev.spojka.transit.data.realtime.GeoMath
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.time.Clock
import java.time.LocalDate
import java.time.ZoneId
import java.util.Locale
import kotlin.math.roundToInt

@Immutable
data class HomeDepartureSnippet(
    val departure: Departure,
    val liveEffectiveTimeSec: Int,
    val delaySeconds: Int?,
    val isRealtime: Boolean,
    val countdownMinutes: Int,
)

@Immutable
data class FavoriteStopCardUiModel(
    val favorite: FavoriteStop,
    val nextDepartures: List<HomeDepartureSnippet>,
)

@Immutable
data class NearbyStopCardUiModel(
    val stop: Stop,
    val distanceMeters: Int,
    val bearingDegrees: Float,
    val compassLabel: String,
    val nextDepartures: List<HomeDepartureSnippet>,
    val siblingStopIds: List<String> = listOf(stop.stopId),
)

@Immutable
data class ShortcutLivePreviewUiModel(
    val departInMinutes: Int,
    val firstRouteShortName: String,
    val firstRouteType: RouteType,
    val firstRouteColor: String? = null,
    val totalDurationMinutes: Int,
    val transferCount: Int = 0,
    val isRealtime: Boolean = false,
)

enum class PlacePickerTarget {
    ORIGIN,
    DESTINATION,
    SHORTCUT_HOME,
    SHORTCUT_WORK,
}

@Immutable
data class HomeSearchUiState(
    val activeRegion: InstalledRegionInfo? = null,
    val expiryAssessment: RegionExpiryAssessment? = null,
    val origin: RoutePlace? = null,
    val destination: RoutePlace? = null,
    val useMyLocationAsOrigin: Boolean = false,
    val currentLocation: LocationSnapshot? = null,
    val timeSelection: SearchTimeSelection,
    val preferences: RoutingPreferences = RoutingPreferences(),
    val showParametersSheet: Boolean = false,
    val activePickerTarget: PlacePickerTarget? = null,
    val homeShortcut: PinnedShortcut? = null,
    val workShortcut: PinnedShortcut? = null,
    val homeShortcutPreview: ShortcutLivePreviewUiModel? = null,
    val workShortcutPreview: ShortcutLivePreviewUiModel? = null,
    val currentHourOfDay: Int = 12,
    val pinnedRoutes: List<PinnedRoute> = emptyList(),
    val commuteWatchesByRouteId: Map<Long, CommuteWatchEntity> = emptyMap(),
    val favoriteCards: List<FavoriteStopCardUiModel> = emptyList(),
    val nearbyStops: List<NearbyStopCardUiModel> = emptyList(),
    val isLoadingNearby: Boolean = false,
    val searchHistory: List<SearchHistoryEntry> = emptyList(),
    val activeRouteQuery: RouteQuery? = null,
    val autoSwitchedRegionId: String? = null,
    val autoSwitchedRegionBanner: String? = null,
    val suggestedUninstalledRegionId: String? = null,
    val suggestedUninstalledRegionName: String? = null,
) {
    val canSearch: Boolean
        get() = activeRegion != null && (origin != null || (useMyLocationAsOrigin && currentLocation != null)) && destination != null

    val bikesOnly: Boolean
        get() = preferences.bikesOnly
}

class HomeSearchViewModel(
    private val repository: SearchRepository,
    private val locationProvider: UserLocationProvider,
    private val clock: Clock = Clock.systemDefaultZone(),
    private val defaultZoneId: ZoneId = ZoneId.of("Europe/Prague"),
    private val onSyncCommuteWatchSchedule: ((Boolean) -> Unit)? = null,
) : ViewModel() {

    private val _uiState = MutableStateFlow(
        HomeSearchUiState(
            timeSelection = SearchTimeSelection.now(clock.instant().atZone(defaultZoneId)),
            currentHourOfDay = clock.instant().atZone(defaultZoneId).hour,
        )
    )
    val uiState: StateFlow<HomeSearchUiState> = _uiState.asStateFlow()

    private var favoritesJob: Job? = null
    private var historyJob: Job? = null
    private var pinnedRoutesJob: Job? = null
    private var commuteWatchesJob: Job? = null
    private var preloadGraphJob: Job? = null
    private var shortcutPreviewsJob: Job? = null
    private var nearbyRefreshJob: Job? = null
    private var userClearedOrigin: Boolean = false

    private var installedRegionIds: Set<String> = emptySet()
    private var currentAppLanguage: String = "SYSTEM"
    private var lastObservedActiveRegionId: String? = null
    private var pendingAutoSwitchRegionId: String? = null
    private var lastGpsBestInstalledRegionId: String? = null
    private var suppressedAutoSwitchTargetId: String? = null
    private var dismissedSuggestedRegionId: String? = null
    private var latestPushedLocation: LocationSnapshot? = null

    init {
        viewModelScope.launch {
            repository.observeSettings().collectLatest { settings ->
                currentAppLanguage = settings.appLanguage
                val walkChanged = _uiState.value.preferences.includeWalkingTime != settings.includeWalkingTime
                _uiState.update { current ->
                    val allDefs = if (current.autoSwitchedRegionId != null || current.suggestedUninstalledRegionId != null) {
                        repository.getAllRegionDefinitions()
                    } else {
                        emptyList()
                    }
                    val updatedAutoBanner = current.autoSwitchedRegionId?.let { id ->
                        allDefs.firstOrNull { it.id == id }?.let(::localizeRegionName) ?: current.autoSwitchedRegionBanner
                    }
                    val updatedSuggestedName = current.suggestedUninstalledRegionId?.let { id ->
                        allDefs.firstOrNull { it.id == id }?.let(::localizeRegionName) ?: current.suggestedUninstalledRegionName
                    }
                    current.copy(
                        autoSwitchedRegionBanner = updatedAutoBanner,
                        suggestedUninstalledRegionName = updatedSuggestedName,
                        preferences = current.preferences.copy(
                            maxTransfers = settings.maxTransfers,
                            minTransferTimeSec = settings.minTransferTimeSec,
                            walkSpeedMps = settings.walkingSpeedMps,
                            wheelchairOnly = settings.wheelchairAccessibleOnly,
                            bikesOnly = settings.bikesOnly,
                            includeWalkingTime = settings.includeWalkingTime,
                        ),
                    )
                }
                if (walkChanged) {
                    refreshShortcutPreviews()
                }
            }
        }

        viewModelScope.launch {
            repository.observePinnedShortcuts().collectLatest { shortcuts ->
                _uiState.update { current ->
                    current.copy(
                        homeShortcut = shortcuts.firstOrNull { it.type == ShortcutType.HOME },
                        workShortcut = shortcuts.firstOrNull { it.type == ShortcutType.WORK },
                    )
                }
                refreshShortcutPreviews()
            }
        }

        viewModelScope.launch {
            repository.observeInstalledRegionIds().collectLatest { ids ->
                installedRegionIds = ids
                val loc = _uiState.value.currentLocation
                if (loc != null) {
                    evaluateAndApplyGpsRegion(loc.lat, loc.lon)
                }
            }
        }

        viewModelScope.launch {
            repository.observeActiveRegion().collectLatest { region ->
                val prevRegionId = lastObservedActiveRegionId
                val newRegionId = region?.regionId
                val wasAutoSwitch = newRegionId != null && newRegionId == pendingAutoSwitchRegionId
                if (wasAutoSwitch) {
                    pendingAutoSwitchRegionId = null
                } else if (prevRegionId != null && newRegionId != null && newRegionId != prevRegionId) {
                    // Respect manual region changes so we do not immediately auto-switch back
                    // while the user remains in the same GPS region.
                    suppressedAutoSwitchTargetId = lastGpsBestInstalledRegionId
                    _uiState.update {
                        it.copy(
                            autoSwitchedRegionId = null,
                            autoSwitchedRegionBanner = null,
                        )
                    }
                }
                lastObservedActiveRegionId = newRegionId

                val zone = region?.let { ZoneId.of(repository.getRegionTimezone(it.regionId)) } ?: defaultZoneId
                val zonedNow = clock.instant().atZone(zone)
                val today = zonedNow.toLocalDate()
                val expiry = RegionExpiryHelper.assess(region, today = today)

                _uiState.update {
                    it.copy(
                        activeRegion = region,
                        expiryAssessment = expiry,
                        currentHourOfDay = zonedNow.hour,
                        homeShortcutPreview = null,
                        workShortcutPreview = null,
                    )
                }

                if (region != null) {
                    observeFavoritesAndHistory(region.regionId, zone)
                    refreshLocationAndNearby(region.regionId, zone)
                    // Eagerly warm the offline RAPTOR timetable graph in the background so
                    // A->B searches feel instant once the user picks origin & destination.
                    preloadGraphJob?.cancel()
                    preloadGraphJob = viewModelScope.launch {
                        runCatching { repository.preloadRoutingGraph(region.regionId, today) }
                    }
                } else {
                    favoritesJob?.cancel()
                    historyJob?.cancel()
                    pinnedRoutesJob?.cancel()
                    commuteWatchesJob?.cancel()
                    preloadGraphJob?.cancel()
                    nearbyRefreshJob?.cancel()
                    _uiState.update {
                        it.copy(
                            pinnedRoutes = emptyList(),
                            commuteWatchesByRouteId = emptyMap(),
                            favoriteCards = emptyList(),
                            nearbyStops = emptyList(),
                            searchHistory = emptyList(),
                        )
                    }
                    // Even with no active region yet, check GPS once so an installed or uninstalled
                    // region matching the user's location can be selected or suggested.
                    viewModelScope.launch {
                        val loc = latestPushedLocation ?: locationProvider.getLastKnownLocation()
                        if (loc != null && GeoCoordinates.isValid(loc.lat, loc.lon)) {
                            _uiState.update { it.copy(currentLocation = loc) }
                            evaluateAndApplyGpsRegion(loc.lat, loc.lon)
                        }
                    }
                }
            }
        }
    }

    fun swapOriginAndDestination() {
        _uiState.update { current ->
            current.copy(
                origin = current.destination,
                destination = current.origin,
                useMyLocationAsOrigin = false,
            )
        }
    }

    fun prefillOrigin(place: RoutePlace) {
        userClearedOrigin = false
        _uiState.update {
            it.copy(
                origin = place,
                useMyLocationAsOrigin = false,
                activeRouteQuery = null,
            )
        }
    }

    fun selectOriginAndSearchIfReady(place: RoutePlace): RouteQuery? {
        userClearedOrigin = false
        _uiState.update {
            it.copy(
                origin = place,
                useMyLocationAsOrigin = false,
            )
        }
        return if (_uiState.value.destination != null) launchSearch() else null
    }

    fun clearOrigin() {
        userClearedOrigin = true
        _uiState.update {
            it.copy(
                origin = null,
                useMyLocationAsOrigin = false,
            )
        }
    }

    fun prefillDestination(place: RoutePlace) {
        _uiState.update {
            it.copy(
                destination = place,
                activeRouteQuery = null,
            )
        }
    }

    fun selectDestinationAndSearch(place: RoutePlace): RouteQuery? {
        _uiState.update { it.copy(destination = place) }
        return if (_uiState.value.canSearch) launchSearch() else null
    }

    fun clearDestination() {
        _uiState.update {
            it.copy(destination = null)
        }
    }

    fun toggleMyLocationAsOrigin() {
        viewModelScope.launch {
            val current = _uiState.value
            if (current.useMyLocationAsOrigin) {
                _uiState.update { it.copy(useMyLocationAsOrigin = false, origin = null) }
                return@launch
            }
            val loc = locationProvider.getLastKnownLocation() ?: current.currentLocation
            if (loc != null) {
                _uiState.update {
                    it.copy(
                        currentLocation = loc,
                        useMyLocationAsOrigin = true,
                        origin = RoutePlace.CoordinatePlace(loc.lat, loc.lon, label = null),
                    )
                }
            }
        }
    }

    fun openPlacePicker(target: PlacePickerTarget) {
        _uiState.update { it.copy(activePickerTarget = target) }
    }

    fun dismissPlacePicker() {
        _uiState.update { it.copy(activePickerTarget = null) }
    }

    fun clearPinnedShortcut(type: ShortcutType) {
        _uiState.update { it.copy(activePickerTarget = null) }
        viewModelScope.launch {
            repository.deletePinnedShortcut(type)
        }
    }

    fun selectCrossRegionPlace(target: PlacePickerTarget, targetRegionId: String, place: RoutePlace) {
        viewModelScope.launch {
            val targetDef = repository.getAllRegionDefinitions().firstOrNull { it.id == targetRegionId }
            val targetBbox = targetDef?.bbox ?: repository.getRegionBoundingBox(targetRegionId)

            if (target == PlacePickerTarget.SHORTCUT_HOME || target == PlacePickerTarget.SHORTCUT_WORK) {
                if (_uiState.value.activeRegion?.regionId != targetRegionId) {
                    repository.setActiveRegion(targetRegionId)
                }
                _uiState.update { it.copy(activePickerTarget = null) }
                val type = if (target == PlacePickerTarget.SHORTCUT_WORK) ShortcutType.WORK else ShortcutType.HOME
                val label = if (target == PlacePickerTarget.SHORTCUT_WORK) "Práca" else "Domov"
                saveShortcut(type, label, targetRegionId, place)
                return@launch
            }

            suspend fun adaptOtherEndpoint(other: RoutePlace?): RoutePlace? {
                if (other == null) return null
                val (lat, lon) = when (other) {
                    is RoutePlace.StopPlace -> other.lat to other.lon
                    is RoutePlace.StationGroupPlace -> other.lat to other.lon
                    is RoutePlace.CoordinatePlace -> other.lat to other.lon
                }
                if (targetBbox != null && (!GeoCoordinates.isValid(lat, lon) || !targetBbox.contains(lat, lon))) {
                    return null
                }
                val snapRadius = if (targetDef != null && GpsRegionMatcher.isNationalPack(targetDef)) {
                    8_000.0
                } else {
                    1_500.0
                }
                val snapped = runCatching {
                    repository.loadNearbyStops(targetRegionId, lat, lon, radiusMeters = snapRadius, limit = 1)
                }.getOrDefault(emptyList()).firstOrNull()?.stop
                return when {
                    snapped != null -> RoutePlace.StopPlace(snapped.stopId, snapped.stopName, snapped.lat, snapped.lon)
                    other is RoutePlace.CoordinatePlace -> other
                    else -> RoutePlace.CoordinatePlace(lat, lon, label = other.displayLabel())
                }
            }

            val current = _uiState.value
            val existingOther = if (target == PlacePickerTarget.ORIGIN) {
                current.destination
            } else {
                current.origin ?: current.currentLocation?.takeIf { current.useMyLocationAsOrigin }?.let {
                    RoutePlace.CoordinatePlace(it.lat, it.lon, label = null)
                }
            }
            val adaptedOther = adaptOtherEndpoint(existingOther)
            val newOrigin = if (target == PlacePickerTarget.ORIGIN) place else adaptedOther
            val newDestination = if (target == PlacePickerTarget.DESTINATION) place else adaptedOther

            if (current.activeRegion?.regionId != targetRegionId) {
                repository.setActiveRegion(targetRegionId)
            }
            userClearedOrigin = (newOrigin == null)
            _uiState.update {
                it.copy(
                    origin = newOrigin,
                    destination = newDestination,
                    useMyLocationAsOrigin = newOrigin is RoutePlace.CoordinatePlace && newOrigin.label == null,
                    activePickerTarget = null,
                    activeRouteQuery = null,
                )
            }
            if (newOrigin != null && newDestination != null) {
                launchSearchForRegion(targetRegionId)
            }
        }
    }

    fun onPlaceSelected(place: RoutePlace) {
        val target = _uiState.value.activePickerTarget ?: return
        val regionId = _uiState.value.activeRegion?.regionId

        when (target) {
            PlacePickerTarget.ORIGIN -> {
                _uiState.update {
                    it.copy(
                        origin = place,
                        useMyLocationAsOrigin = place is RoutePlace.CoordinatePlace && place.label == null,
                        activePickerTarget = null,
                    )
                }
            }
            PlacePickerTarget.DESTINATION -> {
                _uiState.update { it.copy(destination = place, activePickerTarget = null) }
            }
            PlacePickerTarget.SHORTCUT_HOME -> {
                _uiState.update { it.copy(activePickerTarget = null) }
                if (regionId != null) {
                    saveShortcut(ShortcutType.HOME, "Domov", regionId, place)
                }
            }
            PlacePickerTarget.SHORTCUT_WORK -> {
                _uiState.update { it.copy(activePickerTarget = null) }
                if (regionId != null) {
                    saveShortcut(ShortcutType.WORK, "Práca", regionId, place)
                }
            }
        }
    }

    fun setTimeMode(mode: SearchTimeMode) {
        val zone = activeZone()
        val nowZdt = clock.instant().atZone(zone)
        _uiState.update { current ->
            val updated = if (mode == SearchTimeMode.NOW) {
                SearchTimeSelection.now(nowZdt)
            } else {
                current.timeSelection.copy(mode = mode)
            }
            current.copy(timeSelection = updated)
        }
    }

    fun applyQuickTimePlusMinutes(minutes: Int) {
        val zone = activeZone()
        val base = if (_uiState.value.timeSelection.mode == SearchTimeMode.NOW) {
            SearchTimeSelection.now(clock.instant().atZone(zone))
        } else {
            _uiState.value.timeSelection
        }
        _uiState.update { it.copy(timeSelection = base.plusMinutes(minutes)) }
    }

    fun applyTomorrowMorning() {
        val zone = activeZone()
        _uiState.update {
            it.copy(timeSelection = SearchTimeSelection.tomorrowMorning(clock.instant().atZone(zone)))
        }
    }

    /**
     * Night-rescue preset: configures an ARRIVE_BY search for 23:59 today so reverse RAPTOR
     * finds the last departing connection(s) of the day.
     */
    fun applyLastConnectionToday() {
        val zone = activeZone()
        val today = clock.instant().atZone(zone).toLocalDate()
        _uiState.update {
            it.copy(
                timeSelection = SearchTimeSelection(
                    mode = SearchTimeMode.ARRIVE_BY,
                    serviceDate = today,
                    timeSec = 23 * 3600 + 59 * 60,
                ),
            )
        }
    }

    fun setCustomTime(hour: Int, minute: Int) {
        val sec = hour.coerceIn(0, 23) * 3600 + minute.coerceIn(0, 59) * 60
        _uiState.update { current ->
            val mode = if (current.timeSelection.mode == SearchTimeMode.NOW) {
                SearchTimeMode.DEPART_AT
            } else {
                current.timeSelection.mode
            }
            current.copy(timeSelection = current.timeSelection.copy(mode = mode, timeSec = sec))
        }
    }

    fun setCustomDateTime(
        mode: SearchTimeMode,
        serviceDate: LocalDate,
        timeSec: Int,
    ) {
        val effectiveMode = if (mode == SearchTimeMode.NOW) SearchTimeMode.DEPART_AT else mode
        val clampedTimeSec = timeSec.coerceIn(0, 86_399)
        _uiState.update { current ->
            current.copy(
                timeSelection = SearchTimeSelection(
                    mode = effectiveMode,
                    serviceDate = serviceDate,
                    timeSec = clampedTimeSec,
                ),
            )
        }
    }

    fun setShowParametersSheet(show: Boolean) {
        _uiState.update { it.copy(showParametersSheet = show) }
    }

    fun updatePreferences(transform: (RoutingPreferences) -> RoutingPreferences) {
        _uiState.update { it.copy(preferences = transform(it.preferences)) }
    }

    fun toggleDirectOnly(directOnly: Boolean) {
        updatePreferences { it.copy(maxTransfers = if (directOnly) 0 else 3) }
    }

    fun toggleWheelchairOnly() {
        updatePreferences { it.copy(wheelchairOnly = !it.wheelchairOnly) }
    }

    fun toggleBikesOnly() {
        updatePreferences { it.copy(bikesOnly = !it.bikesOnly) }
    }

    fun toggleLessWalking() {
        updatePreferences { it.copy(lessWalking = !it.lessWalking) }
    }

    fun getCarrierApps(regionId: String): List<CarrierAppLink> =
        repository.getCarrierApps(regionId)

    fun getSmsTickets(regionId: String): List<SmsTicketOption> =
        repository.getSmsTickets(regionId)

    fun getTicketPaymentHint(regionId: String): dev.spojka.transit.core.model.LocalizedName? =
        repository.getTicketPaymentHint(regionId)

    fun toggleRouteType(routeType: RouteType) {
        updatePreferences { prefs ->
            val effective = if (prefs.allowedRouteTypes.isEmpty()) {
                SELECTABLE_ROUTE_TYPES
            } else {
                prefs.allowedRouteTypes
            }
            val toggled = if (routeType in effective) {
                // Keep at least one mode enabled
                val reduced = effective - routeType
                if (reduced.isEmpty()) effective else reduced
            } else {
                effective + routeType
            }
            val normalized = if (toggled.containsAll(SELECTABLE_ROUTE_TYPES)) emptySet() else toggled
            prefs.copy(allowedRouteTypes = normalized)
        }
    }

    /**
     * 1-tap Home/Work pinned shortcut: immediately triggers an A->B search from GPS/origin to the pinned stop,
     * or opens the place picker to assign it if not yet configured.
     */
    fun triggerPinnedShortcut(type: ShortcutType): RouteQuery? {
        val state = _uiState.value
        val shortcut = when (type) {
            ShortcutType.HOME -> state.homeShortcut
            ShortcutType.WORK -> state.workShortcut
            ShortcutType.CUSTOM -> null
        }

        if (shortcut == null) {
            openPlacePicker(
                if (type == ShortcutType.WORK) PlacePickerTarget.SHORTCUT_WORK else PlacePickerTarget.SHORTCUT_HOME
            )
            return null
        }

        val dest: RoutePlace = if (shortcut.stopId.startsWith("coord_")) {
            RoutePlace.CoordinatePlace(
                lat = shortcut.lat,
                lon = shortcut.lon,
                label = shortcut.stopName,
            )
        } else {
            RoutePlace.StopPlace(
                stopId = shortcut.stopId,
                stopName = shortcut.stopName,
                lat = shortcut.lat,
                lon = shortcut.lon,
            )
        }
        val origin = state.currentLocation?.let {
            RoutePlace.CoordinatePlace(it.lat, it.lon, label = null)
        } ?: state.origin
            ?: state.nearbyStops.firstOrNull()?.stop?.let {
                RoutePlace.StopPlace(it.stopId, it.stopName, it.lat, it.lon)
            }
            ?: state.favoriteCards.firstOrNull()?.favorite?.let {
                RoutePlace.StopPlace(it.stopId, it.stopName, it.lat, it.lon)
            }

        _uiState.update { it.copy(origin = origin ?: it.origin, destination = dest) }
        return if (origin != null) launchSearch() else null
    }

    /**
     * 1-tap "Domov odtiaľto" action (e.g. from a stop tapped on the Map): sets [origin] and
     * immediately runs a route search to the user's saved Home shortcut.
     */
    fun launchSearchToHomeFrom(origin: RoutePlace): RouteQuery? {
        val shortcut = _uiState.value.homeShortcut ?: return null
        val dest: RoutePlace = if (shortcut.stopId.startsWith("coord_")) {
            RoutePlace.CoordinatePlace(
                lat = shortcut.lat,
                lon = shortcut.lon,
                label = shortcut.stopName,
            )
        } else {
            RoutePlace.StopPlace(
                stopId = shortcut.stopId,
                stopName = shortcut.stopName,
                lat = shortcut.lat,
                lon = shortcut.lon,
            )
        }
        userClearedOrigin = false
        _uiState.update {
            it.copy(
                origin = origin,
                destination = dest,
                useMyLocationAsOrigin = false,
            )
        }
        return launchSearch()
    }

    fun launchPinnedRoute(route: PinnedRoute): RouteQuery? {
        val origin = PinnedRouteMapper.toOriginPlace(route)
        val destination = PinnedRouteMapper.toDestinationPlace(route)
        userClearedOrigin = false
        _uiState.update {
            it.copy(
                origin = origin,
                destination = destination,
                useMyLocationAsOrigin = false,
            )
        }
        return launchSearch()
    }

    fun unpinRoute(route: PinnedRoute) {
        viewModelScope.launch {
            if (route.id > 0L) {
                repository.unpinRouteById(route.id)
                syncCommuteWatchSchedule()
            } else {
                repository.unpinRoute(route.regionId, route.originId, route.destId)
            }
        }
    }

    fun saveCommuteWatch(
        route: PinnedRoute,
        enabled: Boolean,
        departureMinutesOfDay: Int,
        daysOfWeekMask: Int,
        delayThresholdMinutes: Int,
        leadMinutes: Int = 20,
    ) {
        if (route.id <= 0L) return
        viewModelScope.launch {
            val existing = _uiState.value.commuteWatchesByRouteId[route.id]
            val keepLastNotified = existing != null &&
                existing.enabled == enabled &&
                existing.departureMinutesOfDay == departureMinutesOfDay &&
                existing.daysOfWeekMask == daysOfWeekMask
            val entity = CommuteWatchEntity(
                pinnedRouteId = route.id,
                regionId = route.regionId,
                label = "${route.originLabel} → ${route.destLabel}",
                departureMinutesOfDay = departureMinutesOfDay.coerceIn(0, 1439),
                daysOfWeekMask = daysOfWeekMask,
                leadMinutes = leadMinutes.coerceAtLeast(5),
                delayThresholdMinutes = delayThresholdMinutes.coerceAtLeast(1),
                enabled = enabled,
                lastNotifiedDateIso = if (keepLastNotified) existing?.lastNotifiedDateIso else null,
            )
            repository.upsertCommuteWatch(entity)
            syncCommuteWatchSchedule()
        }
    }

    fun deleteCommuteWatch(pinnedRouteId: Long) {
        viewModelScope.launch {
            repository.deleteCommuteWatch(pinnedRouteId)
            syncCommuteWatchSchedule()
        }
    }

    fun launchPinnedRouteById(pinnedRouteId: Long): RouteQuery? {
        val route = _uiState.value.pinnedRoutes.firstOrNull { it.id == pinnedRouteId } ?: return null
        return launchPinnedRoute(route)
    }

    private suspend fun syncCommuteWatchSchedule() {
        val hasEnabled = repository.getAllEnabledCommuteWatches().isNotEmpty()
        onSyncCommuteWatchSchedule?.invoke(hasEnabled)
    }

    fun launchSearch(): RouteQuery? {
        val regionId = _uiState.value.activeRegion?.regionId ?: return null
        return launchSearchForRegion(regionId)
    }

    private fun launchSearchForRegion(regionId: String): RouteQuery? {
        val state = _uiState.value
        val origin = state.origin
            ?: state.currentLocation?.takeIf { state.useMyLocationAsOrigin }?.let {
                RoutePlace.CoordinatePlace(it.lat, it.lon, label = null)
            }
            ?: return null
        val destination = state.destination ?: return null

        val tz = repository.getRegionTimezone(regionId)
        val zone = ZoneId.of(tz)
        val effectiveTime = if (state.timeSelection.mode == SearchTimeMode.NOW) {
            SearchTimeSelection.now(clock.instant().atZone(zone))
        } else {
            state.timeSelection
        }

        val query = RouteQuery(
            regionId = regionId,
            origin = origin,
            destination = destination,
            serviceDate = effectiveTime.serviceDate,
            departureTimeSec = effectiveTime.timeSec,
            isArriveBy = effectiveTime.mode == SearchTimeMode.ARRIVE_BY,
            preferences = state.preferences,
            timezone = tz,
        )

        _uiState.update { it.copy(activeRouteQuery = query) }

        viewModelScope.launch {
            val destStopId = (destination as? RoutePlace.StopPlace)?.stopId
                ?: (destination as? RoutePlace.StationGroupPlace)?.stopIds?.firstOrNull()
            repository.recordSearchHistory(
                regionId = regionId,
                queryLabel = "${origin.displayLabel()} → ${destination.displayLabel()}",
                destStopId = destStopId,
                destStopName = destination.displayLabel(),
            )
        }

        return query
    }

    fun clearActiveRouteQuery() {
        _uiState.update { it.copy(activeRouteQuery = null) }
    }

    fun repeatHistoryEntry(entry: SearchHistoryEntry) {
        val stopId = entry.stopId ?: return
        val stopName = entry.stopName ?: entry.query
        _uiState.update {
            it.copy(
                destination = RoutePlace.StopPlace(stopId, stopName, 0.0, 0.0),
            )
        }
        if (_uiState.value.origin != null) {
            launchSearch()
        }
    }

    fun deleteHistoryEntry(entry: SearchHistoryEntry) {
        viewModelScope.launch {
            repository.deleteSearchHistoryEntry(entry.id)
        }
    }

    fun clearSearchHistory() {
        val regionId = _uiState.value.activeRegion?.regionId ?: return
        viewModelScope.launch {
            repository.clearSearchHistory(regionId)
        }
    }

    fun refreshNearbyAndFavorites() {
        latestPushedLocation = null
        val regionId = _uiState.value.activeRegion?.regionId
        if (regionId == null) {
            viewModelScope.launch {
                val loc = locationProvider.getLastKnownLocation()
                if (loc != null && GeoCoordinates.isValid(loc.lat, loc.lon)) {
                    _uiState.update { it.copy(currentLocation = loc) }
                    evaluateAndApplyGpsRegion(loc.lat, loc.lon)
                }
            }
            return
        }
        val zone = ZoneId.of(repository.getRegionTimezone(regionId))
        refreshLocationAndNearby(regionId, zone)
    }

    /**
     * Handles live GPS location updates while `HomeSearchScreen` is visible, automatically
     * switching to another installed region (or suggesting an uninstalled region) when the user
     * leaves the active region's bounding box.
     */
    fun onUserLocationUpdated(lat: Double, lon: Double) {
        if (!GeoCoordinates.isValid(lat, lon)) return
        val prev = _uiState.value.currentLocation
        val movedMeters = if (prev != null) {
            GeoCoordinates.haversineMeters(prev.lat, prev.lon, lat, lon)
        } else {
            Double.MAX_VALUE
        }
        val snapshot = LocationSnapshot(lat, lon)
        latestPushedLocation = snapshot

        _uiState.update { current ->
            val shouldSyncGpsOrigin = (current.origin == null && !userClearedOrigin) || current.useMyLocationAsOrigin
            current.copy(
                currentLocation = snapshot,
                origin = if (shouldSyncGpsOrigin) {
                    RoutePlace.CoordinatePlace(lat, lon, label = null)
                } else {
                    current.origin
                },
                useMyLocationAsOrigin = if (shouldSyncGpsOrigin) true else current.useMyLocationAsOrigin,
            )
        }

        viewModelScope.launch {
            val switched = evaluateAndApplyGpsRegion(lat, lon)
            if (!switched && movedMeters >= 45.0) {
                val activeId = _uiState.value.activeRegion?.regionId
                if (activeId != null) {
                    val zone = ZoneId.of(repository.getRegionTimezone(activeId))
                    refreshLocationAndNearby(activeId, zone)
                }
            }
        }
    }

    fun dismissAutoSwitchedRegionBanner() {
        _uiState.update {
            it.copy(
                autoSwitchedRegionId = null,
                autoSwitchedRegionBanner = null,
            )
        }
    }

    fun dismissSuggestedUninstalledRegion() {
        dismissedSuggestedRegionId = _uiState.value.suggestedUninstalledRegionId
        _uiState.update {
            it.copy(
                suggestedUninstalledRegionId = null,
                suggestedUninstalledRegionName = null,
            )
        }
    }

    private fun localizeRegionName(region: RegionDefinition): String {
        val isCzech = currentAppLanguage.equals("cs", ignoreCase = true) ||
            currentAppLanguage.equals("cz", ignoreCase = true) ||
            (
                !currentAppLanguage.equals("sk", ignoreCase = true) &&
                    Locale.getDefault().language.startsWith("cs", ignoreCase = true)
                )
        return region.name.forLocale(if (isCzech) "cs" else "sk")
    }

    private suspend fun evaluateAndApplyGpsRegion(lat: Double, lon: Double): Boolean {
        if (!GeoCoordinates.isValid(lat, lon)) return false
        val allDefs = repository.getAllRegionDefinitions()
        if (allDefs.isEmpty()) return false

        val activeId = _uiState.value.activeRegion?.regionId
        val effectiveInstalled = if (activeId != null) installedRegionIds + activeId else installedRegionIds

        val matchingAll = GpsRegionMatcher.rankMatchingRegions(lat, lon, allDefs)
        val bestInstalledForGps = matchingAll.firstOrNull { it.id in effectiveInstalled }?.id
        if (bestInstalledForGps != null && bestInstalledForGps != suppressedAutoSwitchTargetId) {
            suppressedAutoSwitchTargetId = null
        }
        lastGpsBestInstalledRegionId = bestInstalledForGps

        return when (
            val decision = GpsRegionMatcher.evaluate(
                lat = lat,
                lon = lon,
                allRegions = allDefs,
                installedRegionIds = effectiveInstalled,
                activeRegionId = activeId,
            )
        ) {
            GpsRegionMatchDecision.KeepActive,
            GpsRegionMatchDecision.OutsideAllRegions -> {
                _uiState.update { current ->
                    if (current.suggestedUninstalledRegionId != null) {
                        current.copy(
                            suggestedUninstalledRegionId = null,
                            suggestedUninstalledRegionName = null,
                        )
                    } else {
                        current
                    }
                }
                false
            }

            is GpsRegionMatchDecision.AutoSwitchToInstalled -> {
                val target = decision.targetRegion
                if (target.id == suppressedAutoSwitchTargetId || target.id == pendingAutoSwitchRegionId) {
                    return false
                }
                pendingAutoSwitchRegionId = target.id
                dismissedSuggestedRegionId = null
                userClearedOrigin = false
                val displayName = localizeRegionName(target)
                _uiState.update { current ->
                    current.copy(
                        currentLocation = LocationSnapshot(lat, lon),
                        origin = RoutePlace.CoordinatePlace(lat, lon, label = null),
                        useMyLocationAsOrigin = true,
                        destination = current.destination.takeIf { it is RoutePlace.CoordinatePlace },
                        autoSwitchedRegionId = target.id,
                        autoSwitchedRegionBanner = displayName,
                        suggestedUninstalledRegionId = null,
                        suggestedUninstalledRegionName = null,
                    )
                }
                repository.setActiveRegion(target.id)
                true
            }

            is GpsRegionMatchDecision.SuggestUninstalled -> {
                val suggested = decision.suggestedRegion
                if (suggested.id != dismissedSuggestedRegionId) {
                    val displayName = localizeRegionName(suggested)
                    _uiState.update { current ->
                        current.copy(
                            suggestedUninstalledRegionId = suggested.id,
                            suggestedUninstalledRegionName = displayName,
                        )
                    }
                }
                false
            }
        }
    }

    private fun observeFavoritesAndHistory(regionId: String, zone: ZoneId) {
        favoritesJob?.cancel()
        favoritesJob = viewModelScope.launch {
            repository.observeFavorites(regionId).collectLatest { favs ->
                val zoned = clock.instant().atZone(zone)
                val today = zoned.toLocalDate()
                val nowSec = zoned.toLocalTime().toSecondOfDay()

                // Phase 1: Render local offline SQLite departures immediately without blocking on HTTP
                val scheduledByStop = favs.map { fav ->
                    fav to repository.loadDeparturesForStop(regionId, fav.stopId, today, nowSec, limit = 3)
                }
                val offlineCards = scheduledByStop.map { (fav, deps) ->
                    FavoriteStopCardUiModel(
                        favorite = fav,
                        nextDepartures = toSnippets(deps, emptyList(), nowSec),
                    )
                }
                _uiState.update { it.copy(favoriteCards = offlineCards) }

                // Phase 2: Overlay live vehicle delays asynchronously when available
                if (scheduledByStop.isNotEmpty()) {
                    val vehicles = repository.loadRealtimeVehicles(regionId).getOrDefault(emptyList())
                    if (vehicles.isNotEmpty()) {
                        val liveCards = scheduledByStop.map { (fav, deps) ->
                            FavoriteStopCardUiModel(
                                favorite = fav,
                                nextDepartures = toSnippets(deps, vehicles, nowSec),
                            )
                        }
                        _uiState.update { it.copy(favoriteCards = liveCards) }
                    }
                }
            }
        }

        historyJob?.cancel()
        historyJob = viewModelScope.launch {
            repository.observeSearchHistory(regionId).collectLatest { history ->
                _uiState.update { it.copy(searchHistory = history) }
            }
        }

        pinnedRoutesJob?.cancel()
        pinnedRoutesJob = viewModelScope.launch {
            repository.observePinnedRoutes(regionId).collectLatest { routes ->
                _uiState.update { it.copy(pinnedRoutes = routes) }
            }
        }

        commuteWatchesJob?.cancel()
        commuteWatchesJob = viewModelScope.launch {
            repository.observeCommuteWatches(regionId).collectLatest { watches ->
                _uiState.update { current ->
                    current.copy(commuteWatchesByRouteId = watches.associateBy { it.pinnedRouteId })
                }
            }
        }
    }

    private fun refreshLocationAndNearby(regionId: String, zone: ZoneId) {
        nearbyRefreshJob?.cancel()
        nearbyRefreshJob = viewModelScope.launch {
            _uiState.update { it.copy(isLoadingNearby = true) }
            val loc = latestPushedLocation ?: locationProvider.getLastKnownLocation()
            if (loc == null) {
                _uiState.update { it.copy(currentLocation = null, nearbyStops = emptyList(), isLoadingNearby = false) }
                return@launch
            }

            // Evaluate automatic GPS region switch before running region-scoped SQLite queries
            val initiatedSwitch = evaluateAndApplyGpsRegion(loc.lat, loc.lon)
            if (initiatedSwitch && _uiState.value.activeRegion?.regionId != regionId) {
                return@launch
            }

            val rawNearby = repository.loadNearbyStops(regionId, loc.lat, loc.lon, radiusMeters = 800.0, limit = 24)
            // Group sibling platforms & overlapping MHD/regional stops of the same physical place
            // (e.g. "Trenčín, Hasičská", "Trenčín,, Hasičská", "Hasičská") into one clean card.
            val groupedNearby = rawNearby
                .groupBy { ns ->
                    dev.spojka.transit.core.model.StopNameSanitizer.nearbyStopKey(ns.stop.stopName)
                        .ifEmpty {
                            QuickSuggestionsBuilder.stationDedupeKey(ns.stop.stopName, ns.stop.parentStation)
                        }
                        .ifEmpty { ns.stop.stopId }
                }
                .values
                .map { group ->
                    val closest = group.minBy { it.distanceMeters }
                    val siblingIds = group.map { it.stop.stopId }.distinct()
                    closest to siblingIds
                }
                .sortedBy { it.first.distanceMeters }
                .take(6)

            val zoned = clock.instant().atZone(zone)
            val today = zoned.toLocalDate()
            val nowSec = zoned.toLocalTime().toSecondOfDay()

            // Phase 1: Render nearby stops & local offline departures immediately without waiting on network
            val scheduledEntries = groupedNearby.map { (ns, siblingIds) ->
                val bearing = CompassHelper.bearingDegrees(loc.lat, loc.lon, ns.stop.lat, ns.stop.lon)
                val deps = repository.loadDeparturesForStop(regionId, ns.stop.stopId, today, nowSec, limit = 2)
                Triple(ns to siblingIds, bearing, deps)
            }

            fun buildNearbyCards(vehicles: List<dev.spojka.transit.core.model.VehiclePosition>): List<NearbyStopCardUiModel> =
                scheduledEntries.map { (pair, bearing, deps) ->
                    val (ns, siblingIds) = pair
                    NearbyStopCardUiModel(
                        stop = ns.stop,
                        distanceMeters = ns.distanceMeters.roundToInt(),
                        bearingDegrees = bearing,
                        compassLabel = CompassHelper.cardinalLabel(bearing),
                        nextDepartures = toSnippets(deps, vehicles, nowSec),
                        siblingStopIds = siblingIds,
                    )
                }

            val offlineCards = buildNearbyCards(emptyList())
            _uiState.update { current ->
                val shouldSyncGpsOrigin = (current.origin == null && !userClearedOrigin) || current.useMyLocationAsOrigin
                current.copy(
                    currentLocation = loc,
                    nearbyStops = offlineCards,
                    isLoadingNearby = false,
                    currentHourOfDay = zoned.hour,
                    origin = if (shouldSyncGpsOrigin) {
                        RoutePlace.CoordinatePlace(loc.lat, loc.lon, label = null)
                    } else {
                        current.origin
                    },
                    useMyLocationAsOrigin = if (shouldSyncGpsOrigin) true else current.useMyLocationAsOrigin,
                )
            }
            refreshShortcutPreviews()

            // Phase 2: Smoothly overlay realtime delays once HTTP/cached feed resolves
            if (scheduledEntries.isNotEmpty()) {
                val vehicles = repository.loadRealtimeVehicles(regionId).getOrDefault(emptyList())
                if (vehicles.isNotEmpty()) {
                    val liveCards = buildNearbyCards(vehicles)
                    _uiState.update { current ->
                        if (current.activeRegion?.regionId == regionId) {
                            current.copy(nearbyStops = liveCards)
                        } else {
                            current
                        }
                    }
                }
            }
        }
    }

    private fun toSnippets(
        departures: List<Departure>,
        vehicles: List<dev.spojka.transit.core.model.VehiclePosition>,
        nowSec: Int,
    ): List<HomeDepartureSnippet> {
        val byTrip = vehicles.associateByTripId()
        return departures.map { dep ->
            val v = byTrip[dep.tripId]
            val liveGps = v?.source == VehiclePositionSource.LIVE_GPS
            val delay = if (liveGps) v?.delaySeconds else dep.delaySeconds
            val liveSec = dep.effectiveTimeSec + (delay ?: 0)
            val mins = ((liveSec - nowSec).coerceAtLeast(0)) / 60
            HomeDepartureSnippet(
                departure = dep,
                liveEffectiveTimeSec = liveSec,
                delaySeconds = delay,
                isRealtime = liveGps && delay != null,
                countdownMinutes = mins,
            )
        }
    }

    private fun saveShortcut(type: ShortcutType, label: String, regionId: String, place: RoutePlace) {
        viewModelScope.launch {
            val (stopId, stopName, lat, lon) = when (place) {
                is RoutePlace.StopPlace -> Quad(place.stopId, place.stopName, place.lat, place.lon)
                is RoutePlace.StationGroupPlace -> Quad(
                    place.parentStationId ?: place.stopIds.firstOrNull().orEmpty(),
                    place.stationName,
                    place.lat,
                    place.lon,
                )
                is RoutePlace.CoordinatePlace -> Quad("coord_${place.lat}_${place.lon}", place.displayLabel(), place.lat, place.lon)
            }
            repository.savePinnedShortcut(type, label, regionId, stopId, stopName, lat, lon)
        }
    }

    private fun refreshShortcutPreviews() {
        shortcutPreviewsJob?.cancel()
        val state = _uiState.value
        val region = state.activeRegion ?: return
        val home = state.homeShortcut?.takeIf { it.regionId == region.regionId }
        val work = state.workShortcut?.takeIf { it.regionId == region.regionId }
        if (home == null && work == null) {
            _uiState.update { it.copy(homeShortcutPreview = null, workShortcutPreview = null) }
            return
        }

        val origin: RoutePlace = state.currentLocation?.let {
            RoutePlace.CoordinatePlace(it.lat, it.lon, label = null)
        } ?: state.nearbyStops.firstOrNull()?.stop?.let {
            RoutePlace.StopPlace(it.stopId, it.stopName, it.lat, it.lon)
        } ?: state.origin ?: return

        shortcutPreviewsJob = viewModelScope.launch {
            val tz = repository.getRegionTimezone(region.regionId)
            val zone = ZoneId.of(tz)
            val zonedNow = clock.instant().atZone(zone)
            val today = zonedNow.toLocalDate()
            val nowSec = zonedNow.toLocalTime().toSecondOfDay()
            val vehicles = repository.loadRealtimeVehicles(region.regionId).getOrDefault(emptyList())
            val delaysByTripId = vehicles.liveGpsDelaysByTripId()

            suspend fun computePreview(shortcut: PinnedShortcut?): ShortcutLivePreviewUiModel? {
                if (shortcut == null) return null
                // Skip preview if user is already right at the shortcut destination (< 140m or same stopId)
                val originStopId = (origin as? RoutePlace.StopPlace)?.stopId
                if (originStopId != null && originStopId == shortcut.stopId) return null
                val originCoords = when (origin) {
                    is RoutePlace.CoordinatePlace -> origin.lat to origin.lon
                    is RoutePlace.StopPlace -> origin.lat to origin.lon
                    is RoutePlace.StationGroupPlace -> origin.lat to origin.lon
                }
                if (originCoords.first > 1.0 && shortcut.lat > 1.0) {
                    val dist = GeoMath.haversineMeters(originCoords.first, originCoords.second, shortcut.lat, shortcut.lon)
                    if (dist < 140.0) return null
                }

                val dest: RoutePlace = if (shortcut.stopId.startsWith("coord_")) {
                    RoutePlace.CoordinatePlace(shortcut.lat, shortcut.lon, label = shortcut.stopName)
                } else {
                    RoutePlace.StopPlace(shortcut.stopId, shortcut.stopName, shortcut.lat, shortcut.lon)
                }
                val query = RouteQuery(
                    regionId = region.regionId,
                    origin = origin,
                    destination = dest,
                    serviceDate = today,
                    departureTimeSec = nowSec,
                    isArriveBy = false,
                    preferences = state.preferences,
                    timezone = tz,
                )
                val result = runCatching { repository.planRoute(query) }.getOrNull()
                if (result !is RoutingResult.Success || result.itineraries.isEmpty()) return null
                val overlaid = if (delaysByTripId.isNotEmpty()) {
                    RealtimeItineraryOverlay.applyDelays(
                        itineraries = result.itineraries,
                        delaysByTripId = delaysByTripId,
                        minTransferTimeSec = state.preferences.minTransferTimeSec,
                    )
                } else {
                    result.itineraries
                }
                val next = overlaid
                    .filter { it.departureTimeSec >= nowSec - 45 }
                    .minByOrNull { it.departureTimeSec }
                    ?: overlaid.firstOrNull()
                    ?: return null
                val firstTransit = next.transitLegs.firstOrNull() ?: return null
                val departInMin = (((next.departureTimeSec - nowSec).coerceAtLeast(0)) + 30) / 60
                val totalMin = ((next.totalDurationSec + 30) / 60).coerceAtLeast(1)
                return ShortcutLivePreviewUiModel(
                    departInMinutes = departInMin,
                    firstRouteShortName = firstTransit.routeShortName,
                    firstRouteType = firstTransit.routeType,
                    firstRouteColor = firstTransit.routeColor,
                    totalDurationMinutes = totalMin,
                    transferCount = next.transferCount,
                    isRealtime = firstTransit.realtimeStatus == RealtimeTripStatus.LIVE,
                )
            }

            val homePreview = computePreview(home)
            val workPreview = computePreview(work)
            _uiState.update { current ->
                if (current.activeRegion?.regionId == region.regionId) {
                    current.copy(
                        homeShortcutPreview = homePreview,
                        workShortcutPreview = workPreview,
                    )
                } else {
                    current
                }
            }
        }
    }

    private fun activeZone(): ZoneId {
        val regionId = _uiState.value.activeRegion?.regionId ?: return defaultZoneId
        return ZoneId.of(repository.getRegionTimezone(regionId))
    }

    private data class Quad(val id: String, val name: String, val lat: Double, val lon: Double)

    companion object {
        val SELECTABLE_ROUTE_TYPES: Set<RouteType> = setOf(
            RouteType.TRAM,
            RouteType.TROLLEYBUS,
            RouteType.BUS,
            RouteType.SUBWAY,
            RouteType.RAIL,
        )
    }
}
