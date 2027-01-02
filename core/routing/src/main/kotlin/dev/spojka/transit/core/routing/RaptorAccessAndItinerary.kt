package dev.spojka.transit.core.routing

import java.text.Normalizer
import kotlin.math.roundToInt

internal object RaptorEngineConstants {
    const val INF = Int.MAX_VALUE / 4
    const val NEG_INF = Int.MIN_VALUE / 4
    const val GTFS_DAY_SEC = 86_400
    const val MAX_DEPARTURE_WINDOW_SEC = 6 * 3600
    const val CO_LOCATED_EQUIVALENT_STOP_RADIUS_M = 250.0
    const val MAX_COORDINATE_ACCESS_STOPS = 24
    val DIACRITICS_REGEX = Regex("\\p{InCombiningDiacriticalMarks}+")
    val NON_ALNUM_REGEX = Regex("[^a-z0-9]+")
}

// -------------------------------------------------------------------------
// Origin / Destination Resolution (Round 0 & Target Set)
// -------------------------------------------------------------------------

private fun equivalentStopNameKeys(rawName: String): Set<String> {
    val trimmed = rawName.trim()
    if (trimmed.isEmpty()) return emptySet()
    val decomposed = Normalizer.normalize(trimmed, Normalizer.Form.NFD)
        .replace(RaptorEngineConstants.DIACRITICS_REGEX, "")
        .lowercase()
    val full = RaptorEngineConstants.NON_ALNUM_REGEX.replace(decomposed, " ").trim()
    if (full.isEmpty()) return emptySet()
    val keys = LinkedHashSet<String>(2)
    keys.add(full)
    val commaIdx = decomposed.indexOf(',')
    if (commaIdx > 0 && commaIdx + 1 < decomposed.length) {
        val afterComma = RaptorEngineConstants.NON_ALNUM_REGEX.replace(decomposed.substring(commaIdx + 1), " ").trim()
        if (afterComma.length >= 3) {
            keys.add(afterComma)
        }
    }
    return keys
}

internal data class RaptorAccessStop(
    val stopIdx: Int,
    val walkSec: Int,
    val walkMeters: Int,
    val isSameStation: Boolean,
    val needsWalkLeg: Boolean,
    val placeName: String,
    val placeLat: Double,
    val placeLon: Double,
)

internal fun resolvePlaceStops(
    graph: RaptorGraph,
    place: RoutePlace,
    prefs: RoutingPreferences,
    isOrigin: Boolean,
): List<RaptorAccessStop> {
    val bestByStop = LinkedHashMap<Int, RaptorAccessStop>()

    fun offer(candidate: RaptorAccessStop) {
        val existing = bestByStop[candidate.stopIdx]
        if (existing == null ||
            candidate.walkSec < existing.walkSec ||
            (candidate.walkSec == existing.walkSec && !candidate.needsWalkLeg && existing.needsWalkLeg)
        ) {
            bestByStop[candidate.stopIdx] = candidate
        }
    }

    when (place) {
        is RoutePlace.StopPlace -> {
            val primaryIdx = graph.stopIdToIndex[place.stopId]
            if (primaryIdx != null) {
                val primaryStop = graph.stops[primaryIdx]
                val placeLat = if (GeoUtils.isValidCoordinate(primaryStop.lat, primaryStop.lon)) primaryStop.lat else place.lat
                val placeLon = if (GeoUtils.isValidCoordinate(primaryStop.lat, primaryStop.lon)) primaryStop.lon else place.lon

                offer(
                    RaptorAccessStop(
                        stopIdx = primaryIdx,
                        walkSec = 0,
                        walkMeters = 0,
                        isSameStation = true,
                        needsWalkLeg = false,
                        placeName = primaryStop.stopName,
                        placeLat = placeLat,
                        placeLon = placeLon,
                    )
                )

                // If this stop is a parent station, include all child platforms at 0s walk.
                val children = graph.parentToChildIndices[primaryStop.stopId]
                if (children != null) {
                    for (childIdx in children) {
                        offer(
                            RaptorAccessStop(
                                stopIdx = childIdx,
                                walkSec = 0,
                                walkMeters = 0,
                                isSameStation = true,
                                needsWalkLeg = false,
                                placeName = primaryStop.stopName,
                                placeLat = placeLat,
                                placeLon = placeLon,
                            )
                        )
                    }
                }

                // If this stop belongs to a parent station, include sibling platforms with 0–60s transfer.
                val parentId = primaryStop.parentStation
                if (!parentId.isNullOrBlank()) {
                    val siblings = graph.parentToChildIndices[parentId]
                    if (siblings != null) {
                        val primaryValid = GeoUtils.isValidCoordinate(primaryStop.lat, primaryStop.lon)
                        for (sibIdx in siblings) {
                            if (sibIdx == primaryIdx) continue
                            val sib = graph.stops[sibIdx]
                            val (distMeters, walkSec) = if (
                                primaryValid && GeoUtils.isValidCoordinate(sib.lat, sib.lon)
                            ) {
                                val d = GeoUtils.haversineMeters(primaryStop.lat, primaryStop.lon, sib.lat, sib.lon)
                                val sec = GeoUtils.walkDurationSec(d, prefs.walkSpeedMps).coerceIn(0, 60)
                                d.roundToInt() to sec
                            } else {
                                0 to 30
                            }
                            offer(
                                RaptorAccessStop(
                                    stopIdx = sibIdx,
                                    walkSec = walkSec,
                                    walkMeters = distMeters,
                                    isSameStation = true,
                                    needsWalkLeg = false,
                                    placeName = primaryStop.stopName,
                                    placeLat = placeLat,
                                    placeLon = placeLon,
                                )
                            )
                        }
                    }
                }

                // Always bridge co-located cross-feed equivalent stops (e.g. regional
                // "Trenčín, Legionárska" <-> municipal "Legionárska") within 250 m at 0s walk.
                if (GeoUtils.isValidCoordinate(placeLat, placeLon)) {
                    val primaryKeys = equivalentStopNameKeys(primaryStop.stopName)
                    if (primaryKeys.isNotEmpty()) {
                        for ((nearIdx, _) in graph.findNearbyStops(placeLat, placeLon, RaptorEngineConstants.CO_LOCATED_EQUIVALENT_STOP_RADIUS_M)) {
                            if (nearIdx in bestByStop) continue
                            val nearStop = graph.stops[nearIdx]
                            if (equivalentStopNameKeys(nearStop.stopName).any { it in primaryKeys }) {
                                offer(
                                    RaptorAccessStop(
                                        stopIdx = nearIdx,
                                        walkSec = 0,
                                        walkMeters = 0,
                                        isSameStation = true,
                                        needsWalkLeg = false,
                                        placeName = primaryStop.stopName,
                                        placeLat = placeLat,
                                        placeLon = placeLon,
                                    )
                                )
                            }
                        }
                    }
                }

                // Also include walkable nearby stops up to maxWalkDistanceMeters when walking time is enabled.
                if (prefs.includeWalkingTime && prefs.maxWalkDistanceMeters > 0 && GeoUtils.isValidCoordinate(placeLat, placeLon)) {
                    for ((nearIdx, dist) in graph.findNearbyStops(placeLat, placeLon, prefs.maxWalkDistanceMeters.toDouble())) {
                        if (nearIdx in bestByStop) continue
                        val walkSec = GeoUtils.walkDurationSec(dist, prefs.walkSpeedMps)
                        offer(
                            RaptorAccessStop(
                                stopIdx = nearIdx,
                                walkSec = walkSec,
                                walkMeters = dist.roundToInt(),
                                isSameStation = false,
                                needsWalkLeg = dist >= 15.0,
                                placeName = primaryStop.stopName,
                                placeLat = placeLat,
                                placeLon = placeLon,
                            )
                        )
                    }
                }
            } else if (GeoUtils.isValidCoordinate(place.lat, place.lon) && prefs.maxWalkDistanceMeters > 0) {
                // Fallback to coordinates if stopId wasn't found.
                val nearby = graph.findNearbyStops(place.lat, place.lon, prefs.maxWalkDistanceMeters.toDouble())
                val minRawWalkSec = nearby.firstOrNull()?.let { GeoUtils.walkDurationSec(it.second, prefs.walkSpeedMps) } ?: 0
                for ((nearIdx, dist) in nearby) {
                    val rawWalkSec = GeoUtils.walkDurationSec(dist, prefs.walkSpeedMps)
                    val walkSec = if (prefs.includeWalkingTime) rawWalkSec else (rawWalkSec - minRawWalkSec).coerceAtLeast(0)
                    offer(
                        RaptorAccessStop(
                            stopIdx = nearIdx,
                            walkSec = walkSec,
                            walkMeters = if (prefs.includeWalkingTime) dist.roundToInt() else 0,
                            isSameStation = false,
                            needsWalkLeg = prefs.includeWalkingTime && dist >= 15.0,
                            placeName = place.stopName,
                            placeLat = place.lat,
                            placeLon = place.lon,
                        )
                    )
                }
            }
        }

        is RoutePlace.StationGroupPlace -> {
            val seedIds = LinkedHashSet<String>(place.stopIds)
            if (!place.parentStationId.isNullOrBlank()) {
                seedIds.add(place.parentStationId)
                graph.parentToChildIndices[place.parentStationId]?.forEach { childIdx ->
                    seedIds.add(graph.stops[childIdx].stopId)
                }
            }
            for (id in seedIds) {
                val idx = graph.stopIdToIndex[id] ?: continue
                val stop = graph.stops[idx]
                offer(
                    RaptorAccessStop(
                        stopIdx = idx,
                        walkSec = 0,
                        walkMeters = 0,
                        isSameStation = true,
                        needsWalkLeg = false,
                        placeName = place.stationName,
                        placeLat = if (GeoUtils.isValidCoordinate(place.lat, place.lon)) place.lat else stop.lat,
                        placeLon = if (GeoUtils.isValidCoordinate(place.lat, place.lon)) place.lon else stop.lon,
                    )
                )
                // Also expand children if any seedId is a parent station.
                graph.parentToChildIndices[id]?.forEach { childIdx ->
                    offer(
                        RaptorAccessStop(
                            stopIdx = childIdx,
                            walkSec = 0,
                            walkMeters = 0,
                            isSameStation = true,
                            needsWalkLeg = false,
                            placeName = place.stationName,
                            placeLat = place.lat,
                            placeLon = place.lon,
                        )
                    )
                }
            }

            // Bridge co-located cross-feed equivalent stops (e.g. "Trenčín, Legionárska" <-> "Legionárska")
            if (GeoUtils.isValidCoordinate(place.lat, place.lon)) {
                val groupKeys = LinkedHashSet<String>()
                groupKeys.addAll(equivalentStopNameKeys(place.stationName))
                for (idx in bestByStop.keys) {
                    groupKeys.addAll(equivalentStopNameKeys(graph.stops[idx].stopName))
                }
                if (groupKeys.isNotEmpty()) {
                    for ((nearIdx, _) in graph.findNearbyStops(place.lat, place.lon, RaptorEngineConstants.CO_LOCATED_EQUIVALENT_STOP_RADIUS_M)) {
                        if (nearIdx in bestByStop) continue
                        val nearStop = graph.stops[nearIdx]
                        if (equivalentStopNameKeys(nearStop.stopName).any { it in groupKeys }) {
                            offer(
                                RaptorAccessStop(
                                    stopIdx = nearIdx,
                                    walkSec = 0,
                                    walkMeters = 0,
                                    isSameStation = true,
                                    needsWalkLeg = false,
                                    placeName = place.stationName,
                                    placeLat = place.lat,
                                    placeLon = place.lon,
                                )
                            )
                        }
                    }
                }
            }

            if (prefs.includeWalkingTime && prefs.maxWalkDistanceMeters > 0 && GeoUtils.isValidCoordinate(place.lat, place.lon)) {
                for ((nearIdx, dist) in graph.findNearbyStops(place.lat, place.lon, prefs.maxWalkDistanceMeters.toDouble())) {
                    if (nearIdx in bestByStop) continue
                    val walkSec = GeoUtils.walkDurationSec(dist, prefs.walkSpeedMps)
                    offer(
                        RaptorAccessStop(
                            stopIdx = nearIdx,
                            walkSec = walkSec,
                            walkMeters = dist.roundToInt(),
                            isSameStation = false,
                            needsWalkLeg = dist >= 15.0,
                            placeName = place.stationName,
                            placeLat = place.lat,
                            placeLon = place.lon,
                        )
                    )
                }
            }
        }

        is RoutePlace.CoordinatePlace -> {
            if (!GeoUtils.isValidCoordinate(place.lat, place.lon)) {
                return emptyList()
            }
            val radius = prefs.maxWalkDistanceMeters.coerceAtLeast(100).toDouble()
            val label = place.label?.takeIf { it.isNotBlank() }
                ?: if (isOrigin) "Štart" else "Cieľ"
            fun hasActiveService(stopIdx: Int): Boolean =
                graph.stopToPatternOffsets[stopIdx + 1] > graph.stopToPatternOffsets[stopIdx]
            var nearby = graph.findNearbyStops(place.lat, place.lon, radius)
                .filter { (nearIdx, _) -> hasActiveService(nearIdx) }
            if (nearby.isEmpty() && radius < 950.0) {
                // Fallback expansion when closer stops have 0 active trips today (e.g. suburban/regional feeds)
                nearby = graph.findNearbyStops(place.lat, place.lon, 950.0)
                    .filter { (nearIdx, _) -> hasActiveService(nearIdx) }
            }
            val limit = minOf(nearby.size, RaptorEngineConstants.MAX_COORDINATE_ACCESS_STOPS)
            val minRawWalkSec = nearby.firstOrNull()?.let { GeoUtils.walkDurationSec(it.second, prefs.walkSpeedMps) } ?: 0
            for (i in 0 until limit) {
                val (nearIdx, dist) = nearby[i]
                val rawWalkSec = GeoUtils.walkDurationSec(dist, prefs.walkSpeedMps)
                val walkSec = if (prefs.includeWalkingTime) rawWalkSec else (rawWalkSec - minRawWalkSec).coerceAtLeast(0)
                offer(
                    RaptorAccessStop(
                        stopIdx = nearIdx,
                        walkSec = walkSec,
                        walkMeters = if (prefs.includeWalkingTime) dist.roundToInt() else 0,
                        isSameStation = false,
                        needsWalkLeg = prefs.includeWalkingTime,
                        placeName = label,
                        placeLat = place.lat,
                        placeLon = place.lon,
                    )
                )
            }
        }
    }

    return bestByStop.values.toList()
}

// -------------------------------------------------------------------------
// Itinerary Enrichment & Pareto Pruning
// -------------------------------------------------------------------------

internal fun buildTransitLeg(
    graph: RaptorGraph,
    patternIdx: Int,
    tripIdx: Int,
    boardPos: Int,
    alightPos: Int,
): ItineraryLeg.TransitLeg {
    val pattern = graph.patterns[patternIdx]
    val meta = pattern.trips[tripIdx]
    val route = pattern.route
    val fromStop = graph.stops[pattern.stopIndices[boardPos]]
    val toStop = graph.stops[pattern.stopIndices[alightPos]]
    val startSec = pattern.departureSec(tripIdx, boardPos)
    val endSec = pattern.arrivalSec(tripIdx, alightPos)

    val intermediateCount = (alightPos - boardPos - 1).coerceAtLeast(0)
    val intermediates = if (intermediateCount > 0) {
        ArrayList<IntermediateStop>(intermediateCount).apply {
            for (pos in (boardPos + 1) until alightPos) {
                val s = graph.stops[pattern.stopIndices[pos]]
                add(
                    IntermediateStop(
                        stopId = s.stopId,
                        stopName = s.stopName,
                        lat = s.lat,
                        lon = s.lon,
                        arrivalSec = pattern.arrivalSec(tripIdx, pos),
                        departureSec = pattern.departureSec(tripIdx, pos),
                        platformCode = s.platformCode,
                        zoneId = s.zoneId,
                    )
                )
            }
        }
    } else {
        emptyList()
    }

    val polyline = ArrayList<GeoPoint>(intermediateCount + 2)
    if (GeoUtils.isValidCoordinate(fromStop.lat, fromStop.lon)) {
        polyline.add(GeoPoint(fromStop.lat, fromStop.lon))
    }
    for (mid in intermediates) {
        if (GeoUtils.isValidCoordinate(mid.lat, mid.lon)) {
            polyline.add(GeoPoint(mid.lat, mid.lon))
        }
    }
    if (GeoUtils.isValidCoordinate(toStop.lat, toStop.lon)) {
        polyline.add(GeoPoint(toStop.lat, toStop.lon))
    }

    return ItineraryLeg.TransitLeg(
        tripId = meta.tripId,
        routeId = route.routeId,
        routeShortName = route.shortName,
        routeType = route.routeType,
        routeColor = route.color,
        routeTextColor = route.textColor,
        headsign = meta.headsign,
        fromStopId = fromStop.stopId,
        fromStopName = fromStop.stopName,
        fromPlatformCode = fromStop.platformCode,
        toStopId = toStop.stopId,
        toStopName = toStop.stopName,
        toPlatformCode = toStop.platformCode,
        intermediateStopCount = intermediateCount,
        shapeId = meta.shapeId,
        startTimeSec = startSec,
        endTimeSec = endSec,
        fromLat = fromStop.lat,
        fromLon = fromStop.lon,
        toLat = toStop.lat,
        toLon = toStop.lon,
        fromZoneId = fromStop.zoneId,
        toZoneId = toStop.zoneId,
        intermediateStops = intermediates,
        wheelchairAccessible = meta.wheelchairAccessible,
        bikesAllowed = meta.bikesAllowed,
        bikesAllowedCode = meta.bikesAllowedCode,
        scheduledStartTimeSec = startSec,
        scheduledEndTimeSec = endSec,
        delaySeconds = null,
        realtimeStatus = RealtimeTripStatus.SCHEDULED,
        transferRisk = TransferRisk.SAFE,
        transferMarginSec = null,
        polylineCoordinates = polyline,
    )
}

internal fun finalizeItinerary(
    rawLegs: List<ItineraryLeg>,
    graph: RaptorGraph,
    query: RouteQuery,
    source: RoutingSource,
): Itinerary? {
    if (rawLegs.isEmpty()) return null

    // Populate transferMarginSec on receiving TransitLegs for same-stop and walked transfers.
    val legs = rawLegs.toMutableList()
    val transitIndices = legs.indices.filter { legs[it] is ItineraryLeg.TransitLeg }
    if (transitIndices.isEmpty()) return null

    for (tPos in 0 until transitIndices.size - 1) {
        val prevIdx = transitIndices[tPos]
        val nextIdx = transitIndices[tPos + 1]
        val prevLeg = legs[prevIdx] as ItineraryLeg.TransitLeg
        val nextLeg = legs[nextIdx] as ItineraryLeg.TransitLeg
        val transferIdx = ((prevIdx + 1) until nextIdx).firstOrNull { legs[it] is ItineraryLeg.TransferLeg }
        val walkSec = if (transferIdx != null) legs[transferIdx].durationSec else 0
        val margin = (nextLeg.startTimeSec - prevLeg.endTimeSec) - walkSec
        legs[nextIdx] = nextLeg.copy(
            transferMarginSec = margin,
            transferRisk = TransferRisk.SAFE,
        )
        if (transferIdx != null) {
            val tr = legs[transferIdx] as ItineraryLeg.TransferLeg
            legs[transferIdx] = tr.copy(
                waitDurationSec = margin.coerceAtLeast(0),
                transferMarginSec = margin,
                transferRisk = TransferRisk.SAFE,
            )
        }
    }

    val departureSec = legs.first().startTimeSec
    val arrivalSec = legs.last().endTimeSec
    val transferCount = (transitIndices.size - 1).coerceAtLeast(0)

    var totalWalkMeters = 0
    val zones = LinkedHashSet<String>()
    for (leg in legs) {
        when (leg) {
            is ItineraryLeg.WalkLeg -> totalWalkMeters += leg.distanceMeters
            is ItineraryLeg.TransferLeg -> totalWalkMeters += leg.distanceMeters
            is ItineraryLeg.TransitLeg -> {
                leg.fromZoneId?.takeIf { it.isNotBlank() }?.let { zones.add(it) }
                for (mid in leg.intermediateStops) {
                    mid.zoneId?.takeIf { it.isNotBlank() }?.let { zones.add(it) }
                }
                leg.toZoneId?.takeIf { it.isNotBlank() }?.let { zones.add(it) }
            }
        }
    }

    val (durations, segments, polyline) = computeTimelineSummary(legs, departureSec, arrivalSec)

    return Itinerary(
        legs = legs,
        departureTimeSec = departureSec,
        arrivalTimeSec = arrivalSec,
        totalWalkMeters = totalWalkMeters,
        transferCount = transferCount,
        source = source,
        serviceDateIso = query.serviceDate.toString(),
        timezone = graph.timezone.ifBlank { query.timezone },
        zoneIds = zones.toList(),
        totalWalkSec = durations[0],
        totalTransitSec = durations[1],
        totalWaitSec = durations[2],
        timelineSegments = segments,
        hasAtRiskTransfer = false,
        hasCanceledLeg = false,
        polylineCoordinates = polyline,
    )
}

internal fun computeTransferWalkSec(
    distMeters: Int,
    sameStation: Boolean,
    explicitMinSec: Int,
    walkSpeedMps: Double,
): Int = when {
    sameStation -> {
        if (distMeters > 0) {
            GeoUtils.walkDurationSec(distMeters.toDouble(), walkSpeedMps).coerceIn(0, 60)
        } else {
            30
        }
    }
    distMeters > 0 -> GeoUtils.walkDurationSec(distMeters.toDouble(), walkSpeedMps)
    explicitMinSec >= 0 -> explicitMinSec.coerceAtMost(60)
    else -> 60
}

internal fun itinerarySignature(itinerary: Itinerary): String = buildString {
    for (leg in itinerary.legs) {
        if (leg is ItineraryLeg.TransitLeg) {
            append(leg.tripId)
            append(':')
            append(leg.fromStopId)
            append("->")
            append(leg.toStopId)
            append('|')
        }
    }
}

/**
 * Retains only Pareto-optimal itineraries on `(departureTimeSec DESC, arrivalTimeSec ASC, transferCount ASC, totalWalkMeters ASC)`.
 * An itinerary `a` dominates `b` iff `a` leaves no earlier, arrives no later, uses no more transfers,
 * and is strictly better on at least one criterion (or equal on all three with strictly less walking).
 */
internal fun pruneParetoDominated(candidates: List<Itinerary>): List<Itinerary> {
    if (candidates.size <= 1) return candidates
    val result = ArrayList<Itinerary>(candidates.size)
    for (i in candidates.indices) {
        val b = candidates[i]
        var dominated = false
        for (j in candidates.indices) {
            if (i == j) continue
            val a = candidates[j]
            if (a.departureTimeSec >= b.departureTimeSec &&
                a.arrivalTimeSec <= b.arrivalTimeSec &&
                a.transferCount <= b.transferCount
            ) {
                val strictlyBetter = a.departureTimeSec > b.departureTimeSec ||
                    a.arrivalTimeSec < b.arrivalTimeSec ||
                    a.transferCount < b.transferCount ||
                    (a.totalWalkMeters < b.totalWalkMeters) ||
                    (a.totalWalkMeters == b.totalWalkMeters && j < i)
                if (strictlyBetter) {
                    dominated = true
                    break
                }
            }
        }
        if (!dominated) {
            result.add(b)
        }
    }
    return result
}

internal const val LESS_WALKING_MAX_METERS: Int = 250

internal fun RoutingPreferences.sanitized(): RoutingPreferences {
    val baseWalk = maxWalkDistanceMeters.coerceAtLeast(0)
    val effectiveWalk = if (lessWalking) minOf(baseWalk, LESS_WALKING_MAX_METERS) else baseWalk
    return copy(
        maxTransfers = maxTransfers.coerceIn(0, 8),
        minTransferTimeSec = minTransferTimeSec.coerceAtLeast(0),
        maxWalkDistanceMeters = effectiveWalk,
        walkSpeedMps = walkSpeedMps.coerceIn(0.3, 3.0),
    )
}
