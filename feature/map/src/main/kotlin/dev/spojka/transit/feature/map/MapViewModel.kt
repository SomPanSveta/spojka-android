package dev.spojka.transit.feature.map

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dev.spojka.transit.core.database.region.StopGroup
import dev.spojka.transit.core.database.region.TripTimelineStop
import dev.spojka.transit.core.model.BoundingBox
import dev.spojka.transit.core.model.Departure
import dev.spojka.transit.core.model.GeoCoordinates
import dev.spojka.transit.core.model.GtfsStopIdNormalizer
import dev.spojka.transit.core.model.OccupancyStatus
import dev.spojka.transit.core.model.ServiceAlert
import dev.spojka.transit.core.model.Stop
import dev.spojka.transit.core.model.TextNormalizer
import dev.spojka.transit.core.model.TransitRegionProvider
import dev.spojka.transit.core.model.VehiclePosition
import dev.spojka.transit.core.model.VehiclePositionSource
import dev.spojka.transit.data.gtfs.RegionRegistry
import dev.spojka.transit.data.realtime.ElevatorOutageProvider
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.time.ZoneId
import java.time.ZonedDateTime
import java.util.Locale
import java.util.concurrent.atomic.AtomicLong

class MapViewModel(
    private val regionRegistry: RegionRegistry,
    private val repository: MapDataRepository,
    private val clock: () -> Long = { System.currentTimeMillis() },
    private val zonedDateTimeProvider: (ZoneId) -> ZonedDateTime = { ZonedDateTime.now(it) },
    private val pollIntervalMs: Long = VEHICLE_POLL_INTERVAL_MS,
    private val viewportDebounceMs: Long = VIEWPORT_DEBOUNCE_MS,
) : ViewModel() {

    private val cameraRequestCounter = AtomicLong(1L)

    private val _uiState = MutableStateFlow(buildInitialState())
    val uiState: StateFlow<MapUiState> = _uiState.asStateFlow()

    private var currentViewportBbox: BoundingBox? = null
    private var favoriteRouteShortNames: Set<String> = emptySet()
    private var pendingTrackTripId: String? = null
    private var externalHighlightPolyline: List<GeoPoint> = emptyList()
    private var selectedVehicleTimeline: List<TripTimelineStop> = emptyList()
    private var installedRegionIds: Set<String> = emptySet()
    private var lastObservedStoredRegionId: String? = null
    private var hasLoadedInitialActiveRegion: Boolean = false
    private var hasExplicitRegionOverride: Boolean = false
    private var lastAutoSwitchedRegionId: String? = null

    private var pollingJob: Job? = null
    private var viewportJob: Job? = null
    private var favoritesJob: Job? = null
    private var stopSelectionJob: Job? = null
    private var vehicleSelectionJob: Job? = null
    private var bikeshareJob: Job? = null
    private var mapSearchJob: Job? = null
    private var updateProgressJob: Job? = null
    private var updateTriggerJob: Job? = null
    private val checkedManifestRegions = mutableSetOf<String>()
    private val dismissedUpdateBannerRegions = mutableSetOf<String>()

    init {
        observeInstalledAndActiveRegions()
        observeFavoritesForRegion(_uiState.value.activeRegionId)
        observeRegionUpdateProgress(_uiState.value.activeRegionId)
    }

    private fun buildInitialState(): MapUiState {
        val enabled = regionRegistry.enabledRegions()
        val defaultProvider = enabled.firstOrNull()
        val regionId = defaultProvider?.id ?: RegionRegistry.REGION_BRNO_JMK
        val languageTag = Locale.getDefault().language
        val regionName = defaultProvider?.definition?.name?.forLocale(languageTag) ?: regionId
        val options = enabled.map { provider ->
            MapRegionOption(
                regionId = provider.id,
                displayName = provider.definition.name.forLocale(languageTag),
                bbox = provider.definition.bbox,
                isInstalled = false,
            )
        }
        val initialTarget = defaultProvider?.definition?.let { def ->
            createCameraTarget(
                lat = def.defaultCenterLat,
                lon = def.defaultCenterLon,
                zoom = DEFAULT_REGION_ZOOM,
                animate = false,
            )
        }
        return MapUiState(
            activeRegionId = regionId,
            activeRegionName = regionName,
            availableRegions = options,
            hasBikeshareInRegion = regionHasBikeshare(regionId),
            cameraTarget = initialTarget,
        )
    }

    private fun regionHasBikeshare(regionId: String): Boolean =
        regionRegistry.getById(regionId)
            ?.definition
            ?.realtimeSource
            ?.gbfsDiscoveryUrls
            ?.isNotEmpty() == true

    private fun observeInstalledAndActiveRegions() {
        viewModelScope.launch {
            repository.observeInstalledRegionIds().collectLatest { installedIds ->
                installedRegionIds = installedIds
                val languageTag = Locale.getDefault().language
                _uiState.update { state ->
                    val options = regionRegistry.enabledRegions().map { provider ->
                        MapRegionOption(
                            regionId = provider.id,
                            displayName = provider.definition.name.forLocale(languageTag),
                            bbox = provider.definition.bbox,
                            isInstalled = provider.id in installedIds,
                        )
                    }
                    state.copy(
                        availableRegions = options,
                        isRegionInstalled = state.activeRegionId in installedIds,
                    )
                }
                _uiState.value.userLocation?.let { loc ->
                    maybeAutoSwitchRegionForLocation(loc.lat, loc.lon)
                }
            }
        }

        viewModelScope.launch {
            repository.observeActiveRegionId().collectLatest { storedRegionId ->
                val isFirstEmission = !hasLoadedInitialActiveRegion
                val changedGlobally = !isFirstEmission && storedRegionId != lastObservedStoredRegionId
                lastObservedStoredRegionId = storedRegionId
                hasLoadedInitialActiveRegion = true
                val shouldApply = if (isFirstEmission) !hasExplicitRegionOverride else changedGlobally
                if (shouldApply &&
                    !storedRegionId.isNullOrBlank() &&
                    storedRegionId != _uiState.value.activeRegionId &&
                    regionRegistry.getById(storedRegionId) != null
                ) {
                    hasExplicitRegionOverride = false
                    // Keep the camera on the user's GPS position if already known on initial launch
                    val shouldMoveToRegionCenter = !isFirstEmission || _uiState.value.userLocation == null
                    switchToRegionInternal(storedRegionId, moveCamera = shouldMoveToRegionCenter)
                }
                if (isFirstEmission) {
                    _uiState.value.userLocation?.let { loc ->
                        maybeAutoSwitchRegionForLocation(loc.lat, loc.lon)
                    }
                }
            }
        }
    }

    private fun observeFavoritesForRegion(regionId: String) {
        favoritesJob?.cancel()
        favoritesJob = viewModelScope.launch {
            repository.observeFavoriteStopIds(regionId).collectLatest { favIds ->
                val (date, nowSec) = currentServiceDateTime(regionId)
                favoriteRouteShortNames = repository.getFavoriteRouteShortNames(
                    regionId = regionId,
                    favoriteStopIds = favIds,
                    serviceDate = date,
                    nowSec = nowSec,
                )
                _uiState.update { state ->
                    val updatedSelectedStop = state.selectedStop?.let { sel ->
                        sel.copy(isFavorite = sel.stop.stopId in favIds)
                    }
                    val filtered = MapVehicleFilter.filter(
                        vehicles = state.allVehicles,
                        filterState = state.filter,
                        favoriteRouteShortNames = favoriteRouteShortNames,
                        favoriteStopIds = favIds,
                    )
                    state.copy(
                        favoriteStopIds = favIds,
                        selectedStop = updatedSelectedStop,
                        filteredVehicles = filtered,
                        liveVehicleCount = filtered.count { it.source == VehiclePositionSource.LIVE_GPS },
                        estimatedVehicleCount = filtered.count { it.source == VehiclePositionSource.SCHEDULE_ESTIMATED },
                    )
                }
            }
        }
    }

    /**
     * Applies incoming navigation arguments (active region, focus stop, tracked trip,
     * single-line filter, or highlighted route polyline from search/departures).
     */
    fun applyNavArgs(args: MapNavArgs) {
        val targetRegion = args.regionId?.takeIf { regionRegistry.getById(it) != null }
        if (targetRegion != null) {
            if (!hasLoadedInitialActiveRegion || targetRegion != lastObservedStoredRegionId) {
                hasExplicitRegionOverride = true
            }
            if (targetRegion != _uiState.value.activeRegionId) {
                switchToRegionInternal(
                    targetRegion,
                    moveCamera = args.focusStopId == null &&
                        args.trackTripId.isNullOrBlank() &&
                        args.highlightRoutePolyline.isEmpty(),
                )
            }
        }

        if (!args.filterRouteShortName.isNullOrBlank()) {
            onSelectRouteFilter(args.filterRouteShortName)
        }

        val validPolyline = args.highlightRoutePolyline.filter {
            MapGeoJsonBuilder.isValidCoordinate(it.lat, it.lon)
        }
        if (validPolyline.size >= 2) {
            externalHighlightPolyline = validPolyline
            val mid = validPolyline[validPolyline.size / 2]
            _uiState.update { state ->
                state.copy(
                    highlightedPolyline = validPolyline,
                    highlightedPolylineColorHex = null,
                    cameraTarget = createCameraTarget(mid.lat, mid.lon, zoom = 13.5, animate = true),
                )
            }
        }

        if (!args.focusStopId.isNullOrBlank()) {
            onStopClicked(args.focusStopId, focusCamera = true)
        }

        if (!args.trackTripId.isNullOrBlank()) {
            pendingTrackTripId = args.trackTripId
            val existing = _uiState.value.allVehicles.firstOrNull {
                it.tripId == args.trackTripId || it.vehicleId == args.trackTripId
            }
            if (existing != null) {
                pendingTrackTripId = null
                onVehicleClicked(existing.vehicleId, focusCamera = true)
            } else {
                refreshVehiclesOnce()
            }
        }
    }

    /**
     * Starts or pauses the 6-second live vehicle polling loop in lockstep with screen lifecycle.
     */
    fun setMapActive(active: Boolean) {
        if (active) {
            if (pollingJob?.isActive == true) return
            pollingJob = viewModelScope.launch {
                launch { loadAlertsForActiveRegion() }
                launch { loadElevatorOutagesForActiveRegion() }
                if (_uiState.value.showBikeshareLayer && _uiState.value.hasBikeshareInRegion) {
                    launch { loadBikeshareStationsForActiveRegion() }
                }
                while (isActive) {
                    pollVehiclesInternal()
                    delay(pollIntervalMs)
                }
            }
        } else {
            pollingJob?.cancel()
            pollingJob = null
            _uiState.update { it.copy(isPollingVehicles = false) }
        }
    }

    /**
     * Triggers an immediate single vehicle + alert poll (useful on every Map tab click,
     * manual refresh, and tests). When [forceFresh] is `true`, clears any short in-memory
     * realtime cache first so newly fetched GPS positions and delays are guaranteed fresh.
     */
    fun refreshVehiclesOnce(forceFresh: Boolean = false) {
        viewModelScope.launch {
            val regionId = _uiState.value.activeRegionId
            if (forceFresh) {
                repository.clearRealtimeCache(regionId)
            }
            launch { loadAlertsForActiveRegion() }
            launch { loadElevatorOutagesForActiveRegion() }
            if (_uiState.value.showBikeshareLayer && _uiState.value.hasBikeshareInRegion) {
                launch { loadBikeshareStationsForActiveRegion() }
            }
            pollVehiclesInternal()
            _uiState.value.selectedStop?.stop?.stopId?.let { openStopId ->
                onStopClicked(openStopId)
            }
        }
    }

    /**
     * Called when the map camera becomes idle after pan/zoom. Debounces SQLite viewport queries.
     */
    fun onViewportChanged(bbox: BoundingBox, zoom: Double) {
        currentViewportBbox = bbox
        viewportJob?.cancel()
        viewportJob = viewModelScope.launch {
            if (viewportDebounceMs > 0L) {
                delay(viewportDebounceMs)
            }
            val regionId = _uiState.value.activeRegionId
            val limit = if (zoom >= 13.5) 2500 else 1200
            val rawStops = repository.getStopsInBounds(regionId, bbox, limit = limit)
                .filter { MapGeoJsonBuilder.isValidCoordinate(it.lat, it.lon) }
            // When zoomed out, prefer station nodes & standalone stops to reduce visual clutter
            // while keeping every stop in the viewport tappable.
            val stops = if (zoom < 14.2 && rawStops.size > 400) {
                val stationLevel = rawStops.filter { it.locationType == 1 || it.parentStation.isNullOrBlank() }
                if (stationLevel.size >= 40) stationLevel else rawStops
            } else {
                rawStops
            }
            _uiState.update { state ->
                state.copy(visibleStops = stops)
            }
            if (_uiState.value.showBikeshareLayer && _uiState.value.hasBikeshareInRegion) {
                loadBikeshareStationsForActiveRegion()
            }
        }
    }

    /**
     * Handles a map tap at `(lat, lon)` when no vehicle or rendered stop symbol was directly hit
     * (for instance, tapping OpenFreeMap's own transit stop icon/label or tapping near a stop dot).
     * Snaps to the nearest GTFS stop within a zoom-appropriate radius, or dismisses open sheets.
     */
    fun onMapCoordinateClicked(lat: Double, lon: Double, zoom: Double) {
        if (!MapGeoJsonBuilder.isValidCoordinate(lat, lon)) {
            onDismissBottomSheet()
            return
        }
        val snapRadiusMeters = snapRadiusForZoom(zoom)
        if (snapRadiusMeters <= 0.0) {
            onDismissBottomSheet()
            return
        }

        val regionId = _uiState.value.activeRegionId
        stopSelectionJob?.cancel()
        stopSelectionJob = viewModelScope.launch {
            val nearest = repository.findNearestStop(regionId, lat, lon, snapRadiusMeters)
                ?: findNearestInMemory(_uiState.value.visibleStops, lat, lon, snapRadiusMeters)
            if (nearest != null) {
                onStopClicked(nearest.stopId, focusCamera = false)
            } else {
                onDismissBottomSheet()
            }
        }
    }

    fun onStopClicked(stopId: String, focusCamera: Boolean = false) {
        stopSelectionJob?.cancel()
        vehicleSelectionJob?.cancel()
        val regionId = _uiState.value.activeRegionId
        val cachedStop = _uiState.value.visibleStops.firstOrNull { it.stopId == stopId }

        if (cachedStop != null) {
            val cachedOutages = ElevatorOutageProvider.forStationName(
                _uiState.value.elevatorOutages,
                cachedStop.stopName,
            )
            _uiState.update { state ->
                state.copy(
                    selectedVehicle = null,
                    selectedBikeshareStation = null,
                    highlightedPolyline = externalHighlightPolyline,
                    highlightedPolylineColorHex = null,
                    selectedStop = SelectedStopDetail(
                        stop = cachedStop,
                        platforms = listOf(cachedStop),
                        isFavorite = cachedStop.stopId in state.favoriteStopIds,
                        departures = emptyList(),
                        alerts = emptyList(),
                        elevatorOutages = cachedOutages,
                        isLoading = true,
                    ),
                    cameraTarget = if (focusCamera && MapGeoJsonBuilder.isValidCoordinate(cachedStop.lat, cachedStop.lon)) {
                        createCameraTarget(cachedStop.lat, cachedStop.lon, zoom = STOP_FOCUS_ZOOM, animate = true)
                    } else {
                        state.cameraTarget
                    },
                )
            }
        }

        stopSelectionJob = viewModelScope.launch {
            val stop = cachedStop ?: repository.getStopById(regionId, stopId) ?: return@launch
            val platforms = repository.getStopPlatforms(regionId, stop)
            val allStopIds = (listOf(stop.stopId) + platforms.map { it.stopId }).distinct()
            val (serviceDate, nowSec) = currentServiceDateTime(regionId)
            val scheduledDepartures = repository.getStopDepartures(
                regionId = regionId,
                stopIds = allStopIds,
                serviceDate = serviceDate,
                nowSec = nowSec,
                limit = 20,
            )

            val liveDepartures = overlayLiveDelays(scheduledDepartures, _uiState.value.allVehicles)
            val stopRoutes = liveDepartures.map { it.routeShortName.lowercase() }.toSet()
            val contextualAlerts = filterAlertsForStop(
                alerts = _uiState.value.activeAlerts,
                stopIds = allStopIds.toSet(),
                routeShortNames = stopRoutes,
            )
            val activeRegionOutages = _uiState.value.elevatorOutages.ifEmpty {
                val fetched = runCatching { repository.getElevatorOutages(regionId) }
                    .getOrNull()
                    ?.getOrDefault(emptyList())
                    .orEmpty()
                if (fetched.isNotEmpty()) {
                    _uiState.update { s ->
                        if (s.activeRegionId == regionId) s.copy(elevatorOutages = fetched) else s
                    }
                }
                fetched
            }
            val matchingElevatorOutages = ElevatorOutageProvider.forStationName(
                activeRegionOutages,
                stop.stopName,
            )

            _uiState.update { state ->
                state.copy(
                    selectedVehicle = null,
                    selectedBikeshareStation = null,
                    highlightedPolyline = externalHighlightPolyline,
                    highlightedPolylineColorHex = null,
                    selectedStop = SelectedStopDetail(
                        stop = stop,
                        platforms = platforms,
                        isFavorite = stop.stopId in state.favoriteStopIds,
                        departures = liveDepartures,
                        alerts = contextualAlerts,
                        elevatorOutages = matchingElevatorOutages,
                        currentTimeSec = nowSec,
                        isLoading = false,
                    ),
                    cameraTarget = if (focusCamera && MapGeoJsonBuilder.isValidCoordinate(stop.lat, stop.lon)) {
                        createCameraTarget(stop.lat, stop.lon, zoom = STOP_FOCUS_ZOOM, animate = true)
                    } else {
                        state.cameraTarget
                    },
                )
            }
        }
    }

    fun onVehicleClicked(vehicleId: String, focusCamera: Boolean = false) {
        vehicleSelectionJob?.cancel()
        stopSelectionJob?.cancel()
        val vehicle = _uiState.value.allVehicles.firstOrNull { it.vehicleId == vehicleId } ?: return
        val regionId = _uiState.value.activeRegionId

        val routeAlerts = _uiState.value.activeAlerts.filter { alert ->
            alert.affectedRouteShortNames.any { it.equals(vehicle.routeShortName, ignoreCase = true) }
        }

        _uiState.update { state ->
            val isVisibleUnderFilter = MapVehicleFilter.filter(
                vehicles = listOf(vehicle),
                filterState = state.filter,
                favoriteRouteShortNames = favoriteRouteShortNames,
                favoriteStopIds = state.favoriteStopIds,
            ).isNotEmpty()
            val baseState = if (!isVisibleUnderFilter) {
                applyFilterToState(state, MapFilterState())
            } else {
                state
            }
            baseState.copy(
                selectedStop = null,
                selectedBikeshareStation = null,
                selectedVehicle = SelectedVehicleDetail(
                    vehicle = vehicle,
                    routePolyline = emptyList(),
                    stops = emptyList(),
                    alerts = routeAlerts,
                    hasAirConditioning = dev.spojka.transit.core.model.BrnoFleetClassifier.classify(vehicle)?.hasAirConditioning == true,
                    isLoading = true,
                ),
                cameraTarget = if (focusCamera && MapGeoJsonBuilder.isValidCoordinate(vehicle.lat, vehicle.lon)) {
                    createCameraTarget(vehicle.lat, vehicle.lon, zoom = VEHICLE_FOCUS_ZOOM, animate = true)
                } else {
                    baseState.cameraTarget
                },
            )
        }

        vehicleSelectionJob = viewModelScope.launch {
            val (serviceDate, nowSec) = currentServiceDateTime(regionId)
            val context = repository.getVehicleRouteContext(
                regionId = regionId,
                vehicle = vehicle,
                serviceDate = serviceDate,
                nowSec = nowSec,
            )
            selectedVehicleTimeline = context.timelineStops
            val stopEtas = buildVehicleStopEtas(
                timeline = context.timelineStops,
                vehicle = vehicle,
                nowSec = nowSec,
            )

            _uiState.update { state ->
                val currentVehicle = state.allVehicles.firstOrNull { it.vehicleId == vehicle.vehicleId } ?: vehicle
                state.copy(
                    selectedVehicle = SelectedVehicleDetail(
                        vehicle = currentVehicle,
                        routePolyline = context.polyline,
                        routeColorHex = context.routeColorHex,
                        stops = stopEtas,
                        alerts = routeAlerts,
                        hasAirConditioning = dev.spojka.transit.core.model.BrnoFleetClassifier.classify(currentVehicle)?.hasAirConditioning == true,
                        isLoading = false,
                    ),
                    highlightedPolyline = context.polyline,
                    highlightedPolylineColorHex = context.routeColorHex,
                    highlightedVehicleId = currentVehicle.vehicleId,
                    highlightedRouteStops = stopEtas,
                    highlightedRouteType = currentVehicle.routeType,
                    highlightedRouteShortName = currentVehicle.routeShortName,
                    highlightedRouteHeadsign = currentVehicle.headsign,
                )
            }

            // When GTFS shapes.txt is missing (e.g. Brno IDS JMK), upgrade stop-to-stop straight lines
            // to real street-following road geometry in the background without blocking initial display.
            if (!context.isFromShape && context.polyline.size >= 2) {
                val snapped = repository.snapRouteToRoad(context.polyline, vehicle.routeType)
                if (snapped != null && snapped.size >= 2) {
                    _uiState.update { state ->
                        val activeSel = state.selectedVehicle
                        when {
                            activeSel?.vehicle?.vehicleId == vehicle.vehicleId -> state.copy(
                                selectedVehicle = activeSel.copy(routePolyline = snapped),
                                highlightedPolyline = snapped,
                            )
                            activeSel == null && state.highlightedPolyline == context.polyline -> state.copy(
                                highlightedPolyline = snapped,
                            )
                            else -> state
                        }
                    }
                }
            }
        }
    }

    fun onToggleFavoriteStop(stop: Stop) {
        val regionId = _uiState.value.activeRegionId
        val currentlyFavorite = stop.stopId in _uiState.value.favoriteStopIds
        viewModelScope.launch {
            repository.toggleFavoriteStop(regionId, stop, currentlyFavorite)
        }
    }

    fun onSelectFilterCategory(category: MapFilterCategory) {
        _uiState.update { state ->
            val nextFilter = state.filter.copy(category = category)
            applyFilterToState(state, nextFilter)
        }
    }

    fun onSelectRouteFilter(routeShortName: String?) {
        val cleaned = routeShortName?.trim()?.takeIf { it.isNotEmpty() }
        _uiState.update { state ->
            val nextFilter = state.filter.copy(routeShortName = cleaned)
            applyFilterToState(state, nextFilter)
        }
    }

    fun onClearRouteFilter() {
        onSelectRouteFilter(null)
    }

    fun onSwitchRegion(regionId: String) {
        if (regionRegistry.getById(regionId) == null) return
        hasExplicitRegionOverride = true
        viewModelScope.launch {
            repository.setActiveRegion(regionId)
        }
        switchToRegionInternal(regionId, moveCamera = true)
    }

    fun onClearPolyline() {
        externalHighlightPolyline = emptyList()
        _uiState.update { state ->
            state.copy(
                selectedVehicle = null,
                highlightedPolyline = emptyList(),
                highlightedPolylineColorHex = null,
                highlightedVehicleId = null,
                highlightedRouteStops = emptyList(),
                highlightedRouteType = null,
                highlightedRouteShortName = null,
                highlightedRouteHeadsign = null,
            )
        }
    }

    fun onReopenHighlightedVehicle() {
        val state = _uiState.value
        val vid = state.highlightedVehicleId
        if (!vid.isNullOrBlank() && state.allVehicles.any { it.vehicleId == vid }) {
            onVehicleClicked(vid, focusCamera = false)
        } else if (!state.highlightedRouteShortName.isNullOrBlank()) {
            onSelectRouteFilter(state.highlightedRouteShortName)
        }
    }

    fun onOpenMapSearch() {
        mapSearchJob?.cancel()
        _uiState.update { state ->
            state.copy(
                isMapSearchOpen = true,
                mapSearchQuery = "",
                mapSearchRouteMatches = computeMapRouteMatches(state.allVehicles, ""),
                mapSearchStopMatches = emptyList(),
            )
        }
    }

    fun onCloseMapSearch() {
        mapSearchJob?.cancel()
        _uiState.update { state ->
            state.copy(
                isMapSearchOpen = false,
                mapSearchQuery = "",
                mapSearchRouteMatches = emptyList(),
                mapSearchStopMatches = emptyList(),
            )
        }
    }

    fun onMapSearchQueryChanged(query: String) {
        mapSearchJob?.cancel()
        val regionId = _uiState.value.activeRegionId
        _uiState.update { state ->
            state.copy(
                mapSearchQuery = query,
                mapSearchRouteMatches = computeMapRouteMatches(state.allVehicles, query),
                mapSearchStopMatches = if (query.trim().length < 2) emptyList() else state.mapSearchStopMatches,
            )
        }
        val trimmed = query.trim()
        if (trimmed.length >= 2) {
            mapSearchJob = viewModelScope.launch {
                delay(120L)
                val stops = runCatching { repository.searchStopsGrouped(regionId, trimmed, limit = 8) }
                    .getOrDefault(emptyList())
                _uiState.update { state ->
                    if (state.activeRegionId == regionId && state.isMapSearchOpen) {
                        state.copy(mapSearchStopMatches = stops)
                    } else {
                        state
                    }
                }
            }
        }
    }

    fun onMapSearchSelectRoute(routeShortName: String) {
        onCloseMapSearch()
        onSelectRouteFilter(routeShortName)
    }

    fun onMapSearchSelectStop(group: StopGroup) {
        onCloseMapSearch()
        onStopClicked(group.primaryStop.stopId, focusCamera = true)
    }

    fun onDismissScheduleUpdateBanner() {
        val regionId = _uiState.value.activeRegionId
        dismissedUpdateBannerRegions.add(regionId)
        _uiState.update { it.copy(hasScheduleUpdateBanner = false) }
    }

    fun onTriggerScheduleUpdateFromMap() {
        if (updateTriggerJob?.isActive == true) return
        val regionId = _uiState.value.activeRegionId
        updateTriggerJob = viewModelScope.launch {
            _uiState.update { it.copy(scheduleUpdateProgressPct = 5) }
            val updated = runCatching { repository.updateRegionNow(regionId) }.getOrDefault(false)
            _uiState.update { state ->
                state.copy(
                    hasScheduleUpdateBanner = if (updated) false else state.hasScheduleUpdateBanner,
                    scheduleUpdateProgressPct = null,
                )
            }
            if (updated) {
                pollVehiclesInternal()
            }
        }
    }

    private fun observeRegionUpdateProgress(regionId: String) {
        updateProgressJob?.cancel()
        updateProgressJob = viewModelScope.launch {
            repository.observeRegionUpdateProgressPct(regionId).collectLatest { pct ->
                _uiState.update { state ->
                    if (state.activeRegionId == regionId) {
                        state.copy(scheduleUpdateProgressPct = pct)
                    } else {
                        state
                    }
                }
            }
        }
    }

    fun onToggleStopsLayer() {
        _uiState.update { state ->
            state.copy(showStopsLayer = !state.showStopsLayer)
        }
    }

    fun onToggleBikeshareLayer() {
        val nextEnabled = !_uiState.value.showBikeshareLayer
        bikeshareJob?.cancel()
        _uiState.update { state ->
            state.copy(
                showBikeshareLayer = nextEnabled,
                selectedBikeshareStation = if (nextEnabled) state.selectedBikeshareStation else null,
            )
        }
        if (nextEnabled && _uiState.value.hasBikeshareInRegion) {
            bikeshareJob = viewModelScope.launch {
                loadBikeshareStationsForActiveRegion()
            }
        }
    }

    fun onBikeshareStationClicked(stationId: String) {
        val station = _uiState.value.bikeshareStations.firstOrNull { it.stationId == stationId }
            ?: return
        stopSelectionJob?.cancel()
        vehicleSelectionJob?.cancel()
        _uiState.update { state ->
            state.copy(
                selectedStop = null,
                selectedVehicle = null,
                selectedBikeshareStation = station,
                highlightedPolyline = externalHighlightPolyline,
                highlightedPolylineColorHex = null,
            )
        }
    }

    fun onDismissBottomSheet() {
        stopSelectionJob?.cancel()
        vehicleSelectionJob?.cancel()
        selectedVehicleTimeline = emptyList()
        _uiState.update { state ->
            state.copy(
                selectedStop = null,
                selectedVehicle = null,
                selectedBikeshareStation = null,
            )
        }
    }

    fun onRecenterToUserLocation(lat: Double, lon: Double, animate: Boolean = true) {
        hasExplicitRegionOverride = false
        lastAutoSwitchedRegionId = null
        onUserLocationUpdated(lat = lat, lon = lon, moveCamera = true, animate = animate)
    }

    fun onUserLocationUpdated(
        lat: Double,
        lon: Double,
        moveCamera: Boolean = false,
        animate: Boolean = true,
    ) {
        if (!MapGeoJsonBuilder.isValidCoordinate(lat, lon)) return
        _uiState.update { state ->
            state.copy(
                userLocation = GeoPoint(lat, lon),
                cameraTarget = if (moveCamera) {
                    createCameraTarget(lat, lon, zoom = USER_LOCATION_ZOOM, animate = animate)
                } else {
                    state.cameraTarget
                },
            )
        }
        maybeAutoSwitchRegionForLocation(lat, lon)
    }

    private fun maybeAutoSwitchRegionForLocation(lat: Double, lon: Double) {
        if (!MapGeoJsonBuilder.isValidCoordinate(lat, lon)) return
        if (hasExplicitRegionOverride || !hasLoadedInitialActiveRegion || installedRegionIds.isEmpty()) return

        val currentActiveId = _uiState.value.activeRegionId
        val currentProvider = regionRegistry.getById(currentActiveId)
        if (currentProvider?.definition?.bbox?.contains(lat, lon) == true) {
            lastAutoSwitchedRegionId = currentActiveId
            return
        }

        val matchedId = findBestInstalledRegionAt(
            lat = lat,
            lon = lon,
            regionRegistry = regionRegistry,
            installedIds = installedRegionIds,
            excludeRegionId = currentActiveId,
        ) ?: return

        if (matchedId == lastAutoSwitchedRegionId) return
        lastAutoSwitchedRegionId = matchedId

        switchToRegionInternal(matchedId, moveCamera = false)
        viewModelScope.launch {
            repository.setActiveRegion(matchedId)
        }
    }

    fun onRecenterToActiveRegion() {
        val def = regionRegistry.getById(_uiState.value.activeRegionId)?.definition ?: return
        _uiState.update { state ->
            state.copy(
                cameraTarget = createCameraTarget(
                    lat = def.defaultCenterLat,
                    lon = def.defaultCenterLon,
                    zoom = DEFAULT_REGION_ZOOM,
                    animate = true,
                )
            )
        }
    }

    private fun switchToRegionInternal(regionId: String, moveCamera: Boolean) {
        val provider = regionRegistry.getById(regionId) ?: return
        val languageTag = Locale.getDefault().language
        val def = provider.definition
        val bbox = def.bbox
        val hasBikeshare = regionHasBikeshare(regionId)
        externalHighlightPolyline = emptyList()
        currentViewportBbox = bbox
        bikeshareJob?.cancel()

        _uiState.update { state ->
            val installedOption = state.availableRegions.firstOrNull { it.regionId == regionId }
            state.copy(
                activeRegionId = regionId,
                activeRegionName = provider.definition.name.forLocale(languageTag),
                isRegionInstalled = installedOption?.isInstalled ?: false,
                visibleStops = emptyList(),
                allVehicles = emptyList(),
                filteredVehicles = emptyList(),
                liveVehicleCount = 0,
                estimatedVehicleCount = 0,
                selectedStop = null,
                selectedVehicle = null,
                selectedBikeshareStation = null,
                bikeshareStations = emptyList(),
                hasBikeshareInRegion = hasBikeshare,
                elevatorOutages = emptyList(),
                highlightedPolyline = emptyList(),
                highlightedPolylineColorHex = null,
                highlightedVehicleId = null,
                highlightedRouteStops = emptyList(),
                highlightedRouteType = null,
                highlightedRouteShortName = null,
                highlightedRouteHeadsign = null,
                isMapSearchOpen = false,
                mapSearchQuery = "",
                mapSearchRouteMatches = emptyList(),
                mapSearchStopMatches = emptyList(),
                hasScheduleUpdateBanner = false,
                scheduleUpdateSizeBytes = null,
                scheduleUpdateProgressPct = null,
                activeAlerts = emptyList(),
                cameraTarget = if (moveCamera) {
                    createCameraTarget(
                        lat = def.defaultCenterLat,
                        lon = def.defaultCenterLon,
                        zoom = DEFAULT_REGION_ZOOM,
                        animate = true,
                    )
                } else {
                    state.cameraTarget
                },
            )
        }

        observeFavoritesForRegion(regionId)
        observeRegionUpdateProgress(regionId)
        viewModelScope.launch {
            loadAlertsForActiveRegion()
            loadElevatorOutagesForActiveRegion()
            if (_uiState.value.showBikeshareLayer && hasBikeshare) {
                loadBikeshareStationsForActiveRegion()
            }
            pollVehiclesInternal()
        }
    }

    private suspend fun loadAlertsForActiveRegion() {
        val regionId = _uiState.value.activeRegionId
        val alerts = runCatching { repository.getAlerts(regionId) }.getOrDefault(emptyList())
        _uiState.update { it.copy(activeAlerts = alerts) }
    }

    private suspend fun loadElevatorOutagesForActiveRegion() {
        val regionId = _uiState.value.activeRegionId
        val outages = runCatching { repository.getElevatorOutages(regionId) }
            .getOrNull()
            ?.getOrDefault(emptyList())
            .orEmpty()
        _uiState.update { state ->
            if (state.activeRegionId != regionId) return@update state
            val updatedStop = state.selectedStop?.let { sel ->
                sel.copy(
                    elevatorOutages = ElevatorOutageProvider.forStationName(outages, sel.stop.stopName),
                )
            }
            state.copy(
                elevatorOutages = outages,
                selectedStop = updatedStop,
            )
        }
    }

    private suspend fun loadBikeshareStationsForActiveRegion() {
        val regionId = _uiState.value.activeRegionId
        val stations = runCatching {
            repository.getBikeshareStations(regionId, currentViewportBbox)
        }
            .getOrNull()
            ?.getOrDefault(emptyList())
            .orEmpty()
            .filter { MapGeoJsonBuilder.isValidCoordinate(it.lat, it.lon) }

        _uiState.update { state ->
            if (state.activeRegionId != regionId || !state.showBikeshareLayer) {
                return@update state
            }
            val updatedSelection = state.selectedBikeshareStation?.let { selected ->
                stations.firstOrNull { it.stationId == selected.stationId } ?: selected
            }
            state.copy(
                bikeshareStations = stations,
                selectedBikeshareStation = updatedSelection,
            )
        }
    }

    private suspend fun pollVehiclesInternal() {
        val regionId = _uiState.value.activeRegionId
        _uiState.update { it.copy(isPollingVehicles = true) }

        // Always fetch the full active region (bbox = null) rather than clipping to the current
        // viewport. Realtime feeds (GTFS-RT / ArcGIS) already download the full region payload
        // regardless of bbox, and keeping all regional vehicles in memory prevents bus markers
        // from disappearing whenever the user pans or zooms out across the map.
        val result = repository.getVehicles(
            regionId = regionId,
            bbox = null,
            routeShortNames = null,
        )

        result.fold(
            onSuccess = { fetched ->
                // Deduplicate physical vehicles for the map across all KORDIS duplication patterns:
                // 1. Dual GPS trackers on the same bus (e.g. DPMB 4-digit "7675" + KORDIS 5-digit
                //    "21077" reporting the exact same `tripId` 2-5s / ~50m apart).
                // 2. Split-calendar FeedEntities for one bus ("20150".."20153" sharing `vehicleLabel`).
                // 3. Identical coordinate fallback for feeds omitting both.
                val validVehicles = fetched
                    .asSequence()
                    .filter { MapGeoJsonBuilder.isValidCoordinate(it.lat, it.lon) }
                    .sortedWith(
                        compareByDescending<VehiclePosition> { it.delaySeconds != null }
                            .thenByDescending { it.timestampEpochMs }
                            .thenBy { it.vehicleId }
                    )
                    .distinctBy { v ->
                        val tid = v.tripId?.trim()?.takeIf { it.isNotEmpty() }
                        if (tid != null) "${v.regionId}|trip|$tid" else v.vehicleId
                    }
                    .distinctBy { v ->
                        val fleetLabel = v.vehicleLabel?.trim()?.takeIf { it.isNotEmpty() }
                        if (fleetLabel != null) {
                            "${v.regionId}|fleet|$fleetLabel"
                        } else {
                            v.vehicleId
                        }
                    }
                    .distinctBy { v ->
                        val latBucket = kotlin.math.round(v.lat * 10_000.0).toLong()
                        val lonBucket = kotlin.math.round(v.lon * 10_000.0).toLong()
                        "${v.regionId}|${v.routeShortName}|${v.headsign.orEmpty()}|$latBucket|$lonBucket"
                    }
                    .toList()
                val now = clock()
                var autoSelectVehicleId: String? = null

                _uiState.update { state ->
                    if (state.activeRegionId != regionId) return@update state
                    val filtered = MapVehicleFilter.filter(
                        vehicles = validVehicles,
                        filterState = state.filter,
                        favoriteRouteShortNames = favoriteRouteShortNames,
                        favoriteStopIds = state.favoriteStopIds,
                    )
                    val (_, refreshedNowSec) = currentServiceDateTime(regionId)
                    val updatedSelectedVehicle = state.selectedVehicle?.let { sel ->
                        val refreshed = validVehicles.firstOrNull { it.vehicleId == sel.vehicle.vehicleId }
                        if (refreshed != null) {
                            val updatedStops = if (selectedVehicleTimeline.isNotEmpty()) {
                                buildVehicleStopEtas(selectedVehicleTimeline, refreshed, refreshedNowSec)
                            } else {
                                sel.stops
                            }
                            sel.copy(vehicle = refreshed, stops = updatedStops)
                        } else {
                            sel
                        }
                    }
                    val updatedSelectedStop = state.selectedStop?.let { sel ->
                        if (sel.isLoading || sel.departures.isEmpty()) {
                            sel
                        } else {
                            sel.copy(
                                departures = overlayLiveDelays(sel.departures, validVehicles),
                                currentTimeSec = refreshedNowSec,
                            )
                        }
                    }

                    val tracked = pendingTrackTripId
                    if (tracked != null) {
                        val match = validVehicles.firstOrNull {
                            it.tripId == tracked || it.vehicleId == tracked
                        }
                        if (match != null) {
                            autoSelectVehicleId = match.vehicleId
                            pendingTrackTripId = null
                        }
                    }

                    state.copy(
                        allVehicles = validVehicles,
                        filteredVehicles = filtered,
                        liveVehicleCount = filtered.count { it.source == VehiclePositionSource.LIVE_GPS },
                        estimatedVehicleCount = filtered.count { it.source == VehiclePositionSource.SCHEDULE_ESTIMATED },
                        selectedStop = updatedSelectedStop,
                        selectedVehicle = updatedSelectedVehicle,
                        mapSearchRouteMatches = if (state.isMapSearchOpen) {
                            computeMapRouteMatches(validVehicles, state.mapSearchQuery)
                        } else {
                            state.mapSearchRouteMatches
                        },
                        lastVehicleUpdateEpochMs = now,
                        isPollingVehicles = false,
                        errorMessage = null,
                    )
                }

                checkScheduleMismatchOrUpdateBanner(regionId)
                autoSelectVehicleId?.let { onVehicleClicked(it, focusCamera = true) }
            },
            onFailure = { err ->
                _uiState.update { state ->
                    state.copy(
                        isPollingVehicles = false,
                        errorMessage = err.message,
                    )
                }
            },
        )
    }

    private suspend fun checkScheduleMismatchOrUpdateBanner(regionId: String) {
        if (regionId in dismissedUpdateBannerRegions) return
        val mismatch = repository.hasLiveScheduleMismatch(regionId)
        val shouldCheckManifest = mismatch || checkedManifestRegions.add(regionId)
        if (!shouldCheckManifest) return

        val sizeBytes = runCatching { repository.checkRegionUpdateSizeBytes(regionId) }.getOrNull()
        val showBanner = mismatch || sizeBytes != null
        _uiState.update { state ->
            if (state.activeRegionId == regionId) {
                state.copy(
                    hasScheduleUpdateBanner = showBanner,
                    scheduleUpdateSizeBytes = sizeBytes ?: state.scheduleUpdateSizeBytes,
                )
            } else {
                state
            }
        }
    }

    private fun applyFilterToState(state: MapUiState, nextFilter: MapFilterState): MapUiState {
        val filtered = MapVehicleFilter.filter(
            vehicles = state.allVehicles,
            filterState = nextFilter,
            favoriteRouteShortNames = favoriteRouteShortNames,
            favoriteStopIds = state.favoriteStopIds,
        )
        return state.copy(
            filter = nextFilter,
            filteredVehicles = filtered,
            liveVehicleCount = filtered.count { it.source == VehiclePositionSource.LIVE_GPS },
            estimatedVehicleCount = filtered.count { it.source == VehiclePositionSource.SCHEDULE_ESTIMATED },
        )
    }

    private fun currentServiceDateTime(regionId: String): Pair<java.time.LocalDate, Int> {
        val tz = regionRegistry.getById(regionId)?.definition?.timezone ?: "Europe/Prague"
        val now = zonedDateTimeProvider(ZoneId.of(tz))
        val secondsOfDay = now.hour * 3600 + now.minute * 60 + now.second
        return now.toLocalDate() to secondsOfDay
    }

    private fun createCameraTarget(
        lat: Double,
        lon: Double,
        zoom: Double,
        animate: Boolean,
    ): MapCameraTarget = MapCameraTarget(
        lat = lat,
        lon = lon,
        zoom = zoom,
        animate = animate,
        requestId = cameraRequestCounter.incrementAndGet(),
    )

    companion object {
        const val VEHICLE_POLL_INTERVAL_MS = 6_000L
        const val VIEWPORT_DEBOUNCE_MS = 250L
        const val DEFAULT_REGION_ZOOM = 12.2
        const val STOP_FOCUS_ZOOM = 16.0
        const val VEHICLE_FOCUS_ZOOM = 15.0
        const val USER_LOCATION_ZOOM = 15.5

        internal fun findBestInstalledRegionAt(
            lat: Double,
            lon: Double,
            regionRegistry: RegionRegistry,
            installedIds: Set<String>,
            excludeRegionId: String? = null,
        ): String? {
            if (!MapGeoJsonBuilder.isValidCoordinate(lat, lon) || installedIds.isEmpty()) return null
            return regionRegistry.enabledRegions()
                .filter { provider ->
                    provider.id in installedIds &&
                        provider.id != excludeRegionId &&
                        provider.definition.bbox.contains(lat, lon)
                }
                .minWithOrNull(
                    compareBy<TransitRegionProvider>(
                        { provider -> provider.id.contains("national", ignoreCase = true) },
                        { provider ->
                            GeoCoordinates.haversineMeters(
                                lat,
                                lon,
                                provider.definition.defaultCenterLat,
                                provider.definition.defaultCenterLon,
                            )
                        },
                        { provider ->
                            val b = provider.definition.bbox
                            (b.maxLat - b.minLat) * (b.maxLon - b.minLon)
                        },
                    )
                )
                ?.id
        }

        internal fun snapRadiusForZoom(zoom: Double): Double = when {
            zoom >= 16.0 -> 50.0
            zoom >= 14.5 -> 75.0
            zoom >= 13.0 -> 115.0
            zoom >= 11.8 -> 170.0
            else -> 0.0
        }

        internal fun computeMapRouteMatches(
            vehicles: List<VehiclePosition>,
            query: String,
            limit: Int = 10,
        ): List<MapRouteSearchMatch> {
            if (vehicles.isEmpty()) return emptyList()
            val normQuery = TextNormalizer.toAsciiLowercase(query.trim())
            val grouped = vehicles.groupBy { it.routeShortName.trim() }
                .filterKeys { it.isNotEmpty() }

            return grouped.entries
                .mapNotNull { (shortName, list) ->
                    val shortNorm = TextNormalizer.toAsciiLowercase(shortName)
                    val headsign = list.firstNotNullOfOrNull { it.headsign?.takeIf(String::isNotBlank) }
                    val headsignNorm = headsign?.let(TextNormalizer::toAsciiLowercase).orEmpty()
                    val matches = normQuery.isEmpty() ||
                        shortNorm.startsWith(normQuery) ||
                        (normQuery.length >= 2 && headsignNorm.contains(normQuery))
                    if (!matches) return@mapNotNull null

                    MapRouteSearchMatch(
                        routeShortName = shortName,
                        routeType = list.first().routeType,
                        activeVehicleCount = list.size,
                        sampleHeadsign = headsign,
                    )
                }
                .sortedWith(
                    compareByDescending<MapRouteSearchMatch> {
                        normQuery.isNotEmpty() && TextNormalizer.toAsciiLowercase(it.routeShortName) == normQuery
                    }
                        .thenByDescending {
                            normQuery.isNotEmpty() && TextNormalizer.toAsciiLowercase(it.routeShortName).startsWith(normQuery)
                        }
                        .thenByDescending { it.activeVehicleCount }
                        .thenBy { it.routeShortName.length }
                        .thenBy { it.routeShortName }
                )
                .take(limit)
        }

        private fun findNearestInMemory(
            stops: List<Stop>,
            lat: Double,
            lon: Double,
            radiusMeters: Double,
        ): Stop? {
            if (stops.isEmpty()) return null
            val cosLat = kotlin.math.cos(Math.toRadians(lat)).coerceAtLeast(0.1)
            val mPerDegLat = 111_320.0
            val mPerDegLon = mPerDegLat * cosLat
            val maxSq = radiusMeters * radiusMeters
            var best: Stop? = null
            var bestSq = Double.MAX_VALUE
            for (stop in stops) {
                val dy = (stop.lat - lat) * mPerDegLat
                val dx = (stop.lon - lon) * mPerDegLon
                val dSq = dx * dx + dy * dy
                if (dSq <= maxSq && dSq < bestSq) {
                    bestSq = dSq
                    best = stop
                }
            }
            return best
        }

        internal fun overlayLiveDelays(
            departures: List<Departure>,
            vehicles: List<VehiclePosition>,
        ): List<Departure> {
            val liveVehicles = vehicles.filter {
                it.source == VehiclePositionSource.LIVE_GPS &&
                    (it.delaySeconds != null || it.occupancyStatus != OccupancyStatus.UNKNOWN)
            }
            if (liveVehicles.isEmpty()) return departures

            val byTripId = liveVehicles.mapNotNull { v ->
                v.tripId?.let { it to v }
            }.toMap()
            val byRoute = liveVehicles.groupBy { it.routeShortName.lowercase() }

            return departures.map { dep ->
                val matched = byTripId[dep.tripId]
                    ?: byRoute[dep.routeShortName.lowercase()]?.firstOrNull { v ->
                        v.headsign.isNullOrBlank() ||
                            dep.headsign.contains(v.headsign.orEmpty(), ignoreCase = true) ||
                            v.headsign.orEmpty().contains(dep.headsign, ignoreCase = true)
                    }
                    ?: byRoute[dep.routeShortName.lowercase()]?.firstOrNull()

                if (matched != null && (matched.delaySeconds != null || matched.occupancyStatus != OccupancyStatus.UNKNOWN)) {
                    val resolvedOccupancy = matched.occupancyStatus
                        .takeIf { it != OccupancyStatus.UNKNOWN }
                        ?: dep.occupancyStatus
                    dep.copy(
                        delaySeconds = matched.delaySeconds ?: dep.delaySeconds,
                        isRealtime = (matched.delaySeconds != null) || dep.isRealtime,
                        occupancyStatus = resolvedOccupancy,
                    )
                } else {
                    dep
                }
            }
        }

        internal fun filterAlertsForStop(
            alerts: List<ServiceAlert>,
            stopIds: Set<String>,
            routeShortNames: Set<String>,
        ): List<ServiceAlert> {
            if (alerts.isEmpty()) return emptyList()
            return alerts.filter { alert ->
                val matchesStop = alert.affectedStopIds.any { it in stopIds }
                val matchesRoute = alert.affectedRouteShortNames.any {
                    it.lowercase() in routeShortNames
                }
                matchesStop || matchesRoute
            }
        }

        internal fun normalizeStopId(raw: String?): String =
            GtfsStopIdNormalizer.normalize(raw).uppercase(Locale.ROOT)

        internal fun buildVehicleStopEtas(
            timeline: List<TripTimelineStop>,
            vehicle: VehiclePosition,
            nowSec: Int,
        ): List<VehicleStopEta> {
            if (timeline.isEmpty()) return emptyList()
            val delaySec = if (vehicle.source == VehiclePositionSource.LIVE_GPS) {
                vehicle.delaySeconds ?: 0
            } else {
                0
            }

            val effectiveNowSec = if (
                timeline.first().departureSec >= dev.spojka.transit.core.model.GtfsTime.SECONDS_PER_DAY &&
                nowSec < 6 * dev.spojka.transit.core.model.GtfsTime.SECONDS_PER_HOUR
            ) {
                nowSec + dev.spojka.transit.core.model.GtfsTime.SECONDS_PER_DAY
            } else {
                nowSec
            }

            val normNextStopId = normalizeStopId(vehicle.nextStopId)
            val normLastStopId = normalizeStopId(vehicle.lastStopId)

            var nextStopIdx = timeline.indexOfFirst { stop ->
                (normNextStopId.isNotEmpty() && normalizeStopId(stop.stopId) == normNextStopId) ||
                    (!vehicle.nextStopName.isNullOrBlank() && stop.stopName.equals(vehicle.nextStopName, ignoreCase = true))
            }
            if (nextStopIdx < 0 && normLastStopId.isNotEmpty()) {
                val lastIdx = timeline.indexOfFirst { stop ->
                    normalizeStopId(stop.stopId) == normLastStopId
                }
                if (lastIdx >= 0) {
                    nextStopIdx = if (vehicle.isAtStop) {
                        lastIdx
                    } else {
                        (lastIdx + 1).coerceAtMost(timeline.lastIndex)
                    }
                }
            }
            if (nextStopIdx < 0) {
                nextStopIdx = timeline.indexOfFirst { stop ->
                    stop.departureSec + delaySec >= effectiveNowSec
                }.let { if (it < 0) timeline.lastIndex else it }
            }

            return timeline.mapIndexed { idx, stop ->
                val etaSec = (stop.departureSec + delaySec).coerceAtLeast(0)
                VehicleStopEta(
                    stopSequence = stop.stopSequence,
                    stopId = stop.stopId,
                    stopName = stop.stopName,
                    platformCode = stop.platformCode,
                    scheduledDepartureSec = stop.departureSec,
                    estimatedDepartureSec = etaSec,
                    isPassed = idx < nextStopIdx,
                    isNextStop = idx == nextStopIdx,
                    wheelchairAccessible = stop.wheelchairBoarding == 1,
                    lat = stop.lat,
                    lon = stop.lon,
                )
            }
        }
    }
}
