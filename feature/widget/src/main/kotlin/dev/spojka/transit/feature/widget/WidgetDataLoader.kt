package dev.spojka.transit.feature.widget

import dev.spojka.transit.core.database.meta.InstalledRegionDao
import dev.spojka.transit.core.database.region.RegionDatabaseManager
import dev.spojka.transit.core.model.Departure
import dev.spojka.transit.core.model.GtfsDate
import dev.spojka.transit.core.model.GtfsTime
import dev.spojka.transit.core.model.RouteType
import dev.spojka.transit.core.model.Stop
import dev.spojka.transit.core.model.TextNormalizer
import dev.spojka.transit.core.model.VehiclePosition
import dev.spojka.transit.core.model.VehiclePositionSource
import dev.spojka.transit.data.gtfs.RegionRegistry
import dev.spojka.transit.data.realtime.RealtimeRegistry
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.withTimeoutOrNull
import java.time.Clock
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

enum class WidgetDelayStatus {
    ON_TIME,
    LATE,
    EARLY,
    SCHEDULED,
}

data class WidgetDepartureItem(
    val tripId: String,
    val routeId: String,
    val routeShortName: String,
    val routeType: RouteType,
    val routeColorHex: String?,
    val routeTextColorHex: String?,
    val headsign: String,
    val platformCode: String?,
    val countdownLabel: String,
    val exactTimeLabel: String,
    val delayLabel: String,
    val delayStatus: WidgetDelayStatus,
    val isRealtime: Boolean,
    val minutesUntilDeparture: Int,
)

sealed interface WidgetUiState {
    data object NoRegionInstalled : WidgetUiState
    data object NoStopSelected : WidgetUiState
    data class Ready(
        val regionId: String,
        val regionLabel: String,
        val stopId: String,
        val stopName: String,
        val platformLabel: String?,
        val departures: List<WidgetDepartureItem>,
        val lastRefreshedLabel: String,
        val isLiveData: Boolean,
    ) : WidgetUiState
}

data class WidgetStopInfo(
    val stop: Stop,
    val allStopIds: List<String>,
    val timezoneId: String,
    val regionLabel: String,
)

interface WidgetScheduleSource {
    suspend fun getInstalledRegionIds(): Set<String>
    suspend fun resolveStop(
        regionId: String,
        stopId: String,
        boundStopIds: List<String> = emptyList(),
        singlePlatformOnly: Boolean = false,
    ): WidgetStopInfo?
    suspend fun loadDepartures(
        regionId: String,
        stopIds: Collection<String>,
        serviceDate: LocalDate,
        nowSec: Int,
        limit: Int,
    ): List<Departure>
}

interface WidgetRealtimeSource {
    suspend fun getLiveVehicles(
        regionId: String,
        routeShortNames: Set<String>,
    ): List<VehiclePosition>
}

/**
 * Production [WidgetScheduleSource] backed by Room [InstalledRegionDao] + native SQLite [RegionDatabaseManager].
 */
class RegionDatabaseWidgetScheduleSource(
    private val installedRegionDao: InstalledRegionDao,
    private val regionDatabaseManager: RegionDatabaseManager,
    private val regionRegistry: RegionRegistry = RegionRegistry(),
    private val localeProvider: () -> Locale = { Locale.getDefault() },
) : WidgetScheduleSource {

    override suspend fun getInstalledRegionIds(): Set<String> {
        val metaRegions = installedRegionDao.getAll().map { it.regionId }
        return metaRegions
            .filter { regionDatabaseManager.isRegionInstalledOnDisk(it) }
            .toSet()
    }

    override suspend fun resolveStop(
        regionId: String,
        stopId: String,
        boundStopIds: List<String>,
        singlePlatformOnly: Boolean,
    ): WidgetStopInfo? {
        return regionDatabaseManager.withRegionDao(regionId) { dao ->
            val stop = dao.getStopById(stopId) ?: return@withRegionDao null
            val feedMeta = runCatching { dao.getFeedMeta() }.getOrNull()
            val expandedIds = linkedSetOf<String>()
            expandedIds.add(stop.stopId)
            boundStopIds.filter { it.isNotBlank() }.forEach { expandedIds.add(it) }

            if (!singlePlatformOnly) {
                when {
                    stop.locationType == 1 -> {
                        dao.getChildStops(stop.stopId).forEach { expandedIds.add(it.stopId) }
                    }
                    !stop.parentStation.isNullOrBlank() -> {
                        expandedIds.add(stop.parentStation!!)
                        dao.getChildStops(stop.parentStation!!).forEach { expandedIds.add(it.stopId) }
                    }
                    expandedIds.size == 1 -> {
                        // Resolve same-station sibling platforms (identical normalized name within 250m)
                        val matchingGroup = dao.searchStopsGrouped(stop.stopName, limit = 10)
                            .firstOrNull { group -> group.allStopIds.contains(stop.stopId) }
                        matchingGroup?.allStopIds?.forEach { expandedIds.add(it) }
                    }
                }
            }

            val allStopIds = expandedIds.toList()
            val provider = regionRegistry.getById(regionId)
            val regionLabel = provider?.definition?.name?.forLocale(localeProvider().language)
                ?: feedMeta?.feedPublisherName
                ?: regionId
            val timezoneId = feedMeta?.timezone?.takeIf { it.isNotBlank() }
                ?: provider?.definition?.timezone
                ?: DEFAULT_TIMEZONE

            WidgetStopInfo(
                stop = stop,
                allStopIds = allStopIds,
                timezoneId = timezoneId,
                regionLabel = regionLabel,
            )
        }
    }

    override suspend fun loadDepartures(
        regionId: String,
        stopIds: Collection<String>,
        serviceDate: LocalDate,
        nowSec: Int,
        limit: Int,
    ): List<Departure> {
        if (stopIds.isEmpty()) return emptyList()
        return regionDatabaseManager.withRegionDao(regionId) { dao ->
            val todayInt = GtfsDate.toInt(serviceDate)
            val prevInt = GtfsDate.toInt(serviceDate.minusDays(1))
            val inWindow = dao.getDeparturesForStopGroup(
                stopIds = stopIds,
                dateYyyymmdd = todayInt,
                prevDateYyyymmdd = prevInt,
                nowSec = nowSec,
                windowSec = DEPARTURE_WINDOW_SEC,
                limit = limit,
            )
            if (inWindow.isNotEmpty()) {
                inWindow
            } else {
                dao.getDepartures(
                    stopIds = stopIds,
                    serviceDate = serviceDate,
                    fromSec = nowSec,
                    limit = limit,
                )
            }
        }.orEmpty()
    }

    companion object {
        private const val DEFAULT_TIMEZONE = "Europe/Prague"
        private const val DEPARTURE_WINDOW_SEC = 12 * 3600
    }
}

/**
 * Production [WidgetRealtimeSource] backed by [RealtimeRegistry] (live GPS telemetry only).
 */
class RealtimeRegistryWidgetRealtimeSource(
    private val realtimeRegistry: RealtimeRegistry,
) : WidgetRealtimeSource {

    override suspend fun getLiveVehicles(
        regionId: String,
        routeShortNames: Set<String>,
    ): List<VehiclePosition> {
        if (!realtimeRegistry.hasLiveVehicles(regionId)) return emptyList()
        val result = realtimeRegistry.getVehicles(
            regionId = regionId,
            routeShortNames = routeShortNames.ifEmpty { null },
            allowEstimatedFallback = false,
        )
        return result.getOrThrow().filter { it.source == VehiclePositionSource.LIVE_GPS }
    }
}

/**
 * Loads the next 4 upcoming departures for a pinned widget stop from offline GTFS data,
 * overlays live GPS delays from [WidgetRealtimeSource] with a fast timeout, and falls back
 * safely to scheduled departures when offline or when realtime fails.
 */
class WidgetDataLoader(
    private val scheduleSource: WidgetScheduleSource,
    private val realtimeSource: WidgetRealtimeSource? = null,
    private val clock: Clock = Clock.systemDefaultZone(),
    private val realtimeTimeoutMs: Long = DEFAULT_REALTIME_TIMEOUT_MS,
    private val localeProvider: () -> Locale = { Locale.getDefault() },
) {

    suspend fun load(binding: WidgetStopBinding?): WidgetUiState {
        val installedRegionIds = runCatching { scheduleSource.getInstalledRegionIds() }
            .getOrDefault(emptySet())

        if (installedRegionIds.isEmpty()) {
            return WidgetUiState.NoRegionInstalled
        }

        if (binding == null) {
            return WidgetUiState.NoStopSelected
        }

        if (binding.regionId !in installedRegionIds) {
            return WidgetUiState.NoRegionInstalled
        }

        val singlePlatformOnly = !binding.platformCode.isNullOrBlank() && binding.stopIds.distinct().size <= 1
        val stopInfo = scheduleSource.resolveStop(
            regionId = binding.regionId,
            stopId = binding.stopId,
            boundStopIds = binding.stopIds,
            singlePlatformOnly = singlePlatformOnly,
        ) ?: return WidgetUiState.NoStopSelected

        val effectiveStopIds = (stopInfo.allStopIds + binding.stopIds)
            .filter { it.isNotBlank() }
            .distinct()

        val zoneId = runCatching { ZoneId.of(stopInfo.timezoneId) }
            .getOrDefault(ZoneId.of(DEFAULT_TIMEZONE))
        val zonedNow = clock.instant().atZone(zoneId)
        val serviceDate = zonedNow.toLocalDate()
        val nowSec = zonedNow.toLocalTime().toSecondOfDay()
        val refreshedLabel = zonedNow.toLocalTime().format(TIME_HH_MM_FORMATTER)
        val isCzech = localeProvider().language.equals("cs", ignoreCase = true)

        // Query slightly before now so delayed vehicles that were scheduled a few minutes ago still appear
        val queryFromSec = (nowSec - LATE_VEHICLE_LOOKBACK_SEC).coerceAtLeast(0)
        val rawDepartures = scheduleSource.loadDepartures(
            regionId = binding.regionId,
            stopIds = effectiveStopIds,
            serviceDate = serviceDate,
            nowSec = queryFromSec,
            limit = MAX_DEPARTURES * 4,
        )

        val liveVehicles = if (rawDepartures.isNotEmpty() && realtimeSource != null) {
            fetchLiveVehiclesSafely(
                regionId = binding.regionId,
                routeShortNames = rawDepartures.map { it.routeShortName }.toSet(),
            )
        } else {
            emptyList()
        }

        val enriched = rawDepartures.mapNotNull { departure ->
            val matchedVehicle = matchLiveVehicle(departure, liveVehicles)
            val delaySec = matchedVehicle?.delaySeconds ?: departure.delaySeconds
            val isRealtime = matchedVehicle != null || departure.isRealtime
            val adjustedEffectiveSec = departure.effectiveTimeSec + (if (isRealtime) delaySec ?: 0 else 0)
            val diffSec = adjustedEffectiveSec - nowSec

            // Filter out departures that already left more than 30 seconds ago
            if (diffSec < -DEPARTURE_GRACE_SEC) {
                return@mapNotNull null
            }

            val (delayLabel, delayStatus) = formatDelay(delaySec, isRealtime, isCzech = isCzech)
            val countdownLabel = formatCountdown(diffSec, isCzech = isCzech)
            val minutesUntil = if (diffSec < 60) 0 else diffSec / 60

            adjustedEffectiveSec to WidgetDepartureItem(
                tripId = departure.tripId,
                routeId = departure.routeId,
                routeShortName = departure.routeShortName,
                routeType = departure.routeType,
                routeColorHex = departure.routeColor,
                routeTextColorHex = departure.routeTextColor,
                headsign = departure.headsign.ifBlank { stopInfo.stop.stopName },
                platformCode = departure.platformCode,
                countdownLabel = countdownLabel,
                exactTimeLabel = GtfsTime.formatToDisplayTime(departure.scheduledDepartureSec),
                delayLabel = delayLabel,
                delayStatus = delayStatus,
                isRealtime = isRealtime,
                minutesUntilDeparture = minutesUntil,
            )
        }
            .sortedBy { it.first }
            .take(MAX_DEPARTURES)
            .map { it.second }

        val platformLabel = if (effectiveStopIds.size > 1) {
            null
        } else {
            (binding.platformCode ?: stopInfo.stop.platformCode)?.takeIf { it.isNotBlank() }
        }

        return WidgetUiState.Ready(
            regionId = binding.regionId,
            regionLabel = binding.regionLabel.ifBlank { stopInfo.regionLabel },
            stopId = stopInfo.stop.stopId,
            stopName = stopInfo.stop.stopName,
            platformLabel = platformLabel,
            departures = enriched,
            lastRefreshedLabel = refreshedLabel,
            isLiveData = enriched.any { it.isRealtime },
        )
    }

    private suspend fun fetchLiveVehiclesSafely(
        regionId: String,
        routeShortNames: Set<String>,
    ): List<VehiclePosition> {
        val source = realtimeSource ?: return emptyList()
        return try {
            withTimeoutOrNull(realtimeTimeoutMs) {
                source.getLiveVehicles(regionId, routeShortNames)
                    .filter { it.source == VehiclePositionSource.LIVE_GPS && it.delaySeconds != null }
            }.orEmpty()
        } catch (ce: CancellationException) {
            throw ce
        } catch (_: Throwable) {
            emptyList()
        }
    }

    private fun matchLiveVehicle(
        departure: Departure,
        liveVehicles: List<VehiclePosition>,
    ): VehiclePosition? {
        if (liveVehicles.isEmpty()) return null

        // 1. Exact tripId match
        liveVehicles.firstOrNull { !it.tripId.isNullOrBlank() && it.tripId == departure.tripId }
            ?.let { return it }

        // 2. Same route short name + matching normalized headsign
        val sameLine = liveVehicles.filter {
            it.routeShortName.equals(departure.routeShortName, ignoreCase = true)
        }
        if (sameLine.isEmpty()) return null

        val normalizedHeadsign = TextNormalizer.toAsciiLowercase(departure.headsign)
        if (normalizedHeadsign.isNotEmpty()) {
            sameLine.firstOrNull { v ->
                val vHeadsign = v.headsign?.let { TextNormalizer.toAsciiLowercase(it) }.orEmpty()
                vHeadsign.isNotEmpty() && (
                    vHeadsign == normalizedHeadsign ||
                        vHeadsign.contains(normalizedHeadsign) ||
                        normalizedHeadsign.contains(vHeadsign)
                    )
            }?.let { return it }
        }

        // 3. Most recently updated live vehicle on the same line
        return sameLine.maxByOrNull { it.timestampEpochMs }
    }

    companion object {
        const val MAX_DEPARTURES = 4
        const val DEFAULT_REALTIME_TIMEOUT_MS = 3_000L
        private const val DEFAULT_TIMEZONE = "Europe/Prague"
        private const val LATE_VEHICLE_LOOKBACK_SEC = 5 * 60
        private const val DEPARTURE_GRACE_SEC = 30
        private val TIME_HH_MM_FORMATTER: DateTimeFormatter = DateTimeFormatter.ofPattern("HH:mm")

        /**
         * Formats relative countdown in seconds into localized SK (`o X min`) or CS (`za X min`)
         * transit convention:
         * - `< 60s` -> `"< 1 min"`
         * - `1..59 min` -> `"o 5 min"` (SK) / `"za 5 min"` (CS)
         * - `>= 60 min` -> `"o 1 h 5 min"` (SK) / `"za 1 h 5 min"` (CS)
         */
        fun formatCountdown(
            secondsUntilDeparture: Int,
            isCzech: Boolean = false,
        ): String {
            if (secondsUntilDeparture < 60) {
                return "< 1 min"
            }
            val prefix = if (isCzech) "za" else "o"
            val totalMinutes = secondsUntilDeparture / 60
            return if (totalMinutes < 60) {
                "$prefix $totalMinutes min"
            } else {
                val hours = totalMinutes / 60
                val remMinutes = totalMinutes % 60
                if (remMinutes == 0) {
                    "$prefix $hours h"
                } else {
                    "$prefix $hours h $remMinutes min"
                }
            }
        }

        /**
         * Formats live delay in seconds into localized SK (`Načas` / `Plán`) or CS (`Včas` / `JŘ`)
         * transit badge text + status:
         * - Late: `"+4 min"` ([WidgetDelayStatus.LATE])
         * - Early: `"-1 min"` ([WidgetDelayStatus.EARLY])
         * - On time (rounds to 0 min): `"Načas"` (SK) / `"Včas"` (CS) ([WidgetDelayStatus.ON_TIME])
         * - Scheduled / offline: `"Plán"` (SK) / `"JŘ"` (CS) ([WidgetDelayStatus.SCHEDULED])
         */
        fun formatDelay(
            delaySeconds: Int?,
            isRealtime: Boolean,
            isCzech: Boolean = false,
        ): Pair<String, WidgetDelayStatus> {
            if (!isRealtime || delaySeconds == null) {
                return (if (isCzech) "JŘ" else "Plán") to WidgetDelayStatus.SCHEDULED
            }
            val delayMin = (delaySeconds / 60.0).roundToInt()
            return when {
                delayMin > 0 -> "+$delayMin min" to WidgetDelayStatus.LATE
                delayMin < 0 -> "-${abs(delayMin)} min" to WidgetDelayStatus.EARLY
                else -> (if (isCzech) "Včas" else "Načas") to WidgetDelayStatus.ON_TIME
            }
        }
    }
}
