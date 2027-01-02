package dev.spojka.transit.core.routing

import java.util.Arrays

// -------------------------------------------------------------------------
// Multi-Arrival Window Sweep (Reverse-RAPTOR for isArriveBy = true)
// -------------------------------------------------------------------------

private class ReverseRaptorScratch(
    stopCount: Int,
    patternCount: Int,
    val maxRounds: Int,
) {
    val tauTransitDep = Array(maxRounds + 1) { IntArray(stopCount) }
    val tauDep = Array(maxRounds + 1) { IntArray(stopCount) }
    val tauAlightBy = Array(maxRounds + 1) { IntArray(stopCount) }
    val bestDep = IntArray(stopCount)
    val bestAlightBy = IntArray(stopCount)
    val destAccessAtStop = arrayOfNulls<RaptorAccessStop>(stopCount)
    val transitParent = Array(maxRounds + 1) { arrayOfNulls<BackwardTransitParent>(stopCount) }
    val depTransferParent = Array(maxRounds + 1) { arrayOfNulls<BackwardTransferParent>(stopCount) }
    val alightTransferParent = Array(maxRounds + 1) { arrayOfNulls<BackwardTransferParent>(stopCount) }
    var markedStops = IntArray(stopCount)
    val isMarked = BooleanArray(stopCount)
    val patternMaxPos = IntArray(patternCount) { -1 }
    val touchedPatterns = IntArray(patternCount)
    val transitMarkedStops = IntArray(stopCount)
    val isTransitMarked = BooleanArray(stopCount)
    var nextMarkedStops = IntArray(stopCount)
    val isNextMarked = BooleanArray(stopCount)

    fun resetForSweep() {
        for (r in 0..maxRounds) {
            Arrays.fill(tauTransitDep[r], RaptorEngineConstants.NEG_INF)
            Arrays.fill(tauDep[r], RaptorEngineConstants.NEG_INF)
            Arrays.fill(tauAlightBy[r], RaptorEngineConstants.NEG_INF)
            Arrays.fill(transitParent[r], null)
            Arrays.fill(depTransferParent[r], null)
            Arrays.fill(alightTransferParent[r], null)
        }
        Arrays.fill(bestDep, RaptorEngineConstants.NEG_INF)
        Arrays.fill(bestAlightBy, RaptorEngineConstants.NEG_INF)
        Arrays.fill(destAccessAtStop, null)
        Arrays.fill(isMarked, false)
        Arrays.fill(isTransitMarked, false)
        Arrays.fill(isNextMarked, false)
    }
}

internal fun planArriveBy(
    graph: RaptorGraph,
    query: RouteQuery,
    prefs: RoutingPreferences,
    originStops: List<RaptorAccessStop>,
    destStops: List<RaptorAccessStop>,
    maxResults: Int,
    source: RoutingSource,
): List<Itinerary> {
    val stopCount = graph.stopCount
    val maxRounds = prefs.maxTransfers.coerceIn(0, 8) + 1
    val originAccessAtStop = arrayOfNulls<RaptorAccessStop>(stopCount)
    val originStopIndices = IntArray(originStops.size)
    for (i in originStops.indices) {
        val o = originStops[i]
        originAccessAtStop[o.stopIdx] = o
        originStopIndices[i] = o.stopIdx
    }

    val scratch = ReverseRaptorScratch(stopCount, graph.patternCount, maxRounds)
    val collected = ArrayList<Itinerary>(maxResults * 3)
    val seenSignatures = HashSet<String>()
    val earliestTargetHorizon = (query.departureTimeSec - RaptorEngineConstants.MAX_DEPARTURE_WINDOW_SEC)
        .coerceAtLeast(-RaptorEngineConstants.GTFS_DAY_SEC)
    val maxSweeps = (maxResults * 2 + 4).coerceIn(8, 16)

    var currentTargetArrSec = query.departureTimeSec
    var sweeps = 0
    var consecutiveEmptySweeps = 0

    while (sweeps < maxSweeps && currentTargetArrSec >= earliestTargetHorizon) {
        sweeps++
        val batch = runReverseRaptorOnce(
            graph = graph,
            query = query,
            prefs = prefs,
            originAccessAtStop = originAccessAtStop,
            originStopIndices = originStopIndices,
            destStops = destStops,
            targetArrivalSec = currentTargetArrSec,
            scratch = scratch,
            source = source,
        )
        if (batch.isEmpty()) break

        var latestArrivalInBatch = RaptorEngineConstants.NEG_INF
        var latestNewArrival = RaptorEngineConstants.NEG_INF
        var addedInSweep = 0
        for (itinerary in batch) {
            if (itinerary.arrivalTimeSec <= query.departureTimeSec) {
                if (itinerary.arrivalTimeSec > latestArrivalInBatch) {
                    latestArrivalInBatch = itinerary.arrivalTimeSec
                }
                val sig = itinerarySignature(itinerary)
                if (seenSignatures.add(sig)) {
                    collected.add(itinerary)
                    addedInSweep++
                    if (itinerary.arrivalTimeSec > latestNewArrival) {
                        latestNewArrival = itinerary.arrivalTimeSec
                    }
                }
            }
        }
        if (latestArrivalInBatch == RaptorEngineConstants.NEG_INF) break

        if (addedInSweep == 0) {
            consecutiveEmptySweeps++
        } else {
            consecutiveEmptySweeps = 0
        }

        val paretoNow = pruneParetoDominated(collected)
        if (paretoNow.size >= maxResults && (sweeps >= maxResults || consecutiveEmptySweeps >= 2)) {
            break
        }

        val minStep = if (addedInSweep == 0) 60 else 1
        val anchorArr = if (latestNewArrival != RaptorEngineConstants.NEG_INF) latestNewArrival else latestArrivalInBatch
        val nextTarget = minOf(currentTargetArrSec - minStep, anchorArr - 1)
        if (nextTarget >= currentTargetArrSec) break
        currentTargetArrSec = nextTarget
    }

    return pruneParetoDominated(collected)
        .sortedWith(
            compareByDescending<Itinerary> { it.departureTimeSec }
                .thenBy { it.arrivalTimeSec }
                .thenBy { it.transferCount }
                .thenBy { it.totalWalkMeters }
        )
        .take(maxResults)
}

// -------------------------------------------------------------------------
// Single Reverse-RAPTOR Execution (Arrive-By)
// -------------------------------------------------------------------------

private class BackwardTransitParent(
    val patternIdx: Int,
    val tripIdx: Int,
    val boardPos: Int,
    val alightPos: Int,
    val boardTimeSec: Int,
    val alightTimeSec: Int,
    val alightStopIdx: Int,
    val viaTransferToRoundPrev: BackwardTransferParent?,
)

private class BackwardTransferParent(
    val toStopIdx: Int,
    val walkSec: Int,
    val distanceMeters: Int,
    val isSameStation: Boolean,
)

private fun runReverseRaptorOnce(
    graph: RaptorGraph,
    query: RouteQuery,
    prefs: RoutingPreferences,
    originAccessAtStop: Array<RaptorAccessStop?>,
    originStopIndices: IntArray,
    destStops: List<RaptorAccessStop>,
    targetArrivalSec: Int,
    scratch: ReverseRaptorScratch,
    source: RoutingSource,
): List<Itinerary> {
    val maxRounds = scratch.maxRounds
    scratch.resetForSweep()

    val tauTransitDep = scratch.tauTransitDep
    val tauDep = scratch.tauDep
    val tauAlightBy = scratch.tauAlightBy
    val bestDep = scratch.bestDep
    val bestAlightBy = scratch.bestAlightBy
    val destAccessAtStop = scratch.destAccessAtStop
    val transitParent = scratch.transitParent
    val depTransferParent = scratch.depTransferParent
    val alightTransferParent = scratch.alightTransferParent

    var markedStops = scratch.markedStops
    var markedCount = 0
    val isMarked = scratch.isMarked

    // Round 0: seed destination stop set backwards from targetArrivalSec.
    for (d in destStops) {
        val latest = targetArrivalSec - d.walkSec
        if (latest > tauDep[0][d.stopIdx]) {
            tauDep[0][d.stopIdx] = latest
            tauAlightBy[0][d.stopIdx] = latest
            bestDep[d.stopIdx] = latest
            bestAlightBy[d.stopIdx] = latest
            destAccessAtStop[d.stopIdx] = d
            if (!isMarked[d.stopIdx]) {
                isMarked[d.stopIdx] = true
                markedStops[markedCount++] = d.stopIdx
            }
        }
    }

    val patternMaxPos = scratch.patternMaxPos
    val touchedPatterns = scratch.touchedPatterns
    val transitMarkedStops = scratch.transitMarkedStops
    val isTransitMarked = scratch.isTransitMarked
    var nextMarkedStops = scratch.nextMarkedStops
    val isNextMarked = scratch.isNextMarked

    var bestOriginDeparture = RaptorEngineConstants.NEG_INF
    val roundItineraries = ArrayList<Itinerary>(maxRounds)
    val rev = graph.reverseFootpaths

    for (k in 1..maxRounds) {
        if (markedCount == 0) break

        // 1. Accumulate patterns serving marked stops, tracking maximum stop position per pattern.
        var touchedCount = 0
        for (mi in 0 until markedCount) {
            val s = markedStops[mi]
            isMarked[s] = false
            val start = graph.stopToPatternOffsets[s]
            val end = graph.stopToPatternOffsets[s + 1]
            for (idx in start until end) {
                val p = graph.stopToPatternIds[idx]
                val pos = graph.stopToPatternPos[idx]
                if (!prefs.isRouteTypeAllowed(graph.patterns[p].route.routeType)) continue
                if (pos > patternMaxPos[p]) {
                    if (patternMaxPos[p] == -1) {
                        touchedPatterns[touchedCount++] = p
                    }
                    patternMaxPos[p] = pos
                }
            }
        }

        // 2. Scan each touched pattern backwards from maxPos down to 0.
        var transitMarkedCount = 0
        val prevAlightBy = tauAlightBy[k - 1]
        val prevAlightTransfer = alightTransferParent[k - 1]
        val curTransitDep = tauTransitDep[k]
        val curDep = tauDep[k]
        val curAlightBy = tauAlightBy[k]
        val curTransitParent = transitParent[k]
        val curDepTransfer = depTransferParent[k]
        val curAlightTransfer = alightTransferParent[k]

        for (ti in 0 until touchedCount) {
            val p = touchedPatterns[ti]
            val startPos = patternMaxPos[p]
            patternMaxPos[p] = -1

            val pattern = graph.patterns[p]
            val seq = pattern.stopIndices

            var activeTrip = -1
            var alightPos = -1
            var alightStop = -1
            var alightTime = RaptorEngineConstants.NEG_INF
            var alightViaTransfer: BackwardTransferParent? = null

            for (pos in startPos downTo 0) {
                val s = seq[pos]

                // 2a. Can we board activeTrip at stop s?
                if (activeTrip != -1 && pattern.isPickupAllowed(activeTrip, pos)) {
                    val depTime = pattern.departureSec(activeTrip, pos)
                    if (depTime > bestOriginDeparture) {
                        val sameStopMin = maxOf(
                            prefs.minTransferTimeSec,
                            graph.sameStopExplicitMinSec[s].coerceAtLeast(0),
                        )
                        val prevMustAlightBy = depTime - sameStopMin
                        val improvedDep = depTime > bestDep[s]
                        val improvedAlight = prevMustAlightBy > bestAlightBy[s]

                        if (improvedDep || improvedAlight) {
                            if (improvedDep) {
                                bestDep[s] = depTime
                                curTransitDep[s] = depTime
                                curDep[s] = depTime
                                curDepTransfer[s] = null
                                curTransitParent[s] = BackwardTransitParent(
                                    patternIdx = p,
                                    tripIdx = activeTrip,
                                    boardPos = pos,
                                    alightPos = alightPos,
                                    boardTimeSec = depTime,
                                    alightTimeSec = alightTime,
                                    alightStopIdx = alightStop,
                                    viaTransferToRoundPrev = alightViaTransfer,
                                )
                            }
                            if (improvedAlight) {
                                bestAlightBy[s] = prevMustAlightBy
                                curAlightBy[s] = prevMustAlightBy
                                curAlightTransfer[s] = null
                                if (curTransitParent[s] == null) {
                                    curTransitDep[s] = depTime
                                    curTransitParent[s] = BackwardTransitParent(
                                        patternIdx = p,
                                        tripIdx = activeTrip,
                                        boardPos = pos,
                                        alightPos = alightPos,
                                        boardTimeSec = depTime,
                                        alightTimeSec = alightTime,
                                        alightStopIdx = alightStop,
                                        viaTransferToRoundPrev = alightViaTransfer,
                                    )
                                }
                            }
                            if (!isTransitMarked[s]) {
                                isTransitMarked[s] = true
                                transitMarkedStops[transitMarkedCount++] = s
                            }

                            val orig = originAccessAtStop[s]
                            if (orig != null) {
                                val totalDep = depTime - orig.walkSec
                                if (totalDep > bestOriginDeparture) {
                                    bestOriginDeparture = totalDep
                                }
                            }
                        }
                    }
                }

                // 2b. Can we switch to a later trip alighting at stop s <= prevAlightBy[s]?
                val latestAllowed = prevAlightBy[s]
                if (latestAllowed > RaptorEngineConstants.NEG_INF && pos > 0) {
                    val canPotentiallyImprove = activeTrip == -1 ||
                        !pattern.isFifo ||
                        latestAllowed >= pattern.arrivalSec(activeTrip, pos)
                    if (canPotentiallyImprove) {
                        val lowerExcl = if (activeTrip != -1 && pattern.isFifo) activeTrip else -1
                        val candidate = pattern.findLatestCatchableTrip(
                            stopPos = pos,
                            latestAlightSec = latestAllowed,
                            wheelchairOnly = prefs.wheelchairOnly,
                            minTripExclusive = lowerExcl,
                            bikesOnly = prefs.bikesOnly,
                            requireExplicitBikeAllowed = prefs.bikesOnly && graph.hasExplicitBikeAllowedTrips,
                        )
                        if (candidate != -1) {
                            val candArr = pattern.arrivalSec(candidate, pos)
                            val better = activeTrip == -1 ||
                                (pattern.isFifo && candidate > activeTrip) ||
                                candArr > pattern.arrivalSec(activeTrip, pos)
                            if (better) {
                                activeTrip = candidate
                                alightPos = pos
                                alightStop = s
                                alightTime = candArr
                                alightViaTransfer = prevAlightTransfer[s]
                            }
                        }
                    }
                }
            }
        }

        // 3. Expand reverse footpaths (u -> v where v was boarded in round k).
        var nextMarkedCount = 0
        for (ti in 0 until transitMarkedCount) {
            val v = transitMarkedStops[ti]
            isTransitMarked[v] = false

            if (curAlightBy[v] > RaptorEngineConstants.NEG_INF && !isNextMarked[v]) {
                isNextMarked[v] = true
                nextMarkedStops[nextMarkedCount++] = v
            }

            val boardTime = curTransitDep[v]
            if (boardTime <= RaptorEngineConstants.NEG_INF) continue

            val eStart = rev.offsets[v]
            val eEnd = rev.offsets[v + 1]
            for (e in eStart until eEnd) {
                val u = rev.neighborStops[e]
                val dist = rev.distanceMeters[e]
                val sameStation = rev.isSameStation(e)
                val explicit = rev.isExplicitTransfer(e)
                if (!sameStation && !explicit && dist > prefs.maxWalkDistanceMeters) continue

                val walkSec = computeTransferWalkSec(
                    distMeters = dist,
                    sameStation = sameStation,
                    explicitMinSec = rev.explicitMinTransferSec[e],
                    walkSpeedMps = prefs.walkSpeedMps,
                )
                val depFromU = boardTime - walkSec
                if (depFromU <= bestOriginDeparture) continue

                val explicitMin = rev.explicitMinTransferSec[e].coerceAtLeast(0)
                val requiredTransferSec = maxOf(
                    prefs.minTransferTimeSec,
                    explicitMin,
                    walkSec + minOf(prefs.minTransferTimeSec, 60),
                )
                val mustAlightAtUBy = boardTime - requiredTransferSec

                val improvedDep = depFromU > bestDep[u]
                val improvedAlight = mustAlightAtUBy > bestAlightBy[u]

                if (improvedDep || improvedAlight) {
                    val trLabel = BackwardTransferParent(
                        toStopIdx = v,
                        walkSec = walkSec,
                        distanceMeters = dist,
                        isSameStation = sameStation,
                    )
                    if (improvedDep) {
                        bestDep[u] = depFromU
                        curDep[u] = depFromU
                        curDepTransfer[u] = trLabel
                        val orig = originAccessAtStop[u]
                        if (orig != null && !orig.needsWalkLeg) {
                            val totalDep = depFromU - orig.walkSec
                            if (totalDep > bestOriginDeparture) {
                                bestOriginDeparture = totalDep
                            }
                        }
                    }
                    if (improvedAlight) {
                        bestAlightBy[u] = mustAlightAtUBy
                        curAlightBy[u] = mustAlightAtUBy
                        curAlightTransfer[u] = trLabel
                        if (!isNextMarked[u]) {
                            isNextMarked[u] = true
                            nextMarkedStops[nextMarkedCount++] = u
                        }
                    }
                }
            }
        }

        // 4. Find latest-departing origin stop reached in round k.
        var bestOrigStopIdx = -1
        var bestRoundDep = RaptorEngineConstants.NEG_INF
        var bestRoundViaTransfer = false

        for (oi in originStopIndices.indices) {
            val oIdx = originStopIndices[oi]
            val orig = originAccessAtStop[oIdx] ?: continue
            val directDep = curTransitDep[oIdx]
            if (directDep > RaptorEngineConstants.NEG_INF) {
                val totalDep = directDep - orig.walkSec
                if (totalDep > bestRoundDep) {
                    bestRoundDep = totalDep
                    bestOrigStopIdx = oIdx
                    bestRoundViaTransfer = false
                }
            }
            if (!orig.needsWalkLeg && curDepTransfer[oIdx] != null && curDep[oIdx] > RaptorEngineConstants.NEG_INF) {
                val totalDep = curDep[oIdx] - orig.walkSec
                if (totalDep > bestRoundDep) {
                    bestRoundDep = totalDep
                    bestOrigStopIdx = oIdx
                    bestRoundViaTransfer = true
                }
            }
        }

        if (bestOrigStopIdx != -1) {
            reconstructBackwardItinerary(
                graph = graph,
                query = query,
                round = k,
                originStopIdx = bestOrigStopIdx,
                originAccess = checkNotNull(originAccessAtStop[bestOrigStopIdx]) { "best origin stop $bestOrigStopIdx has no access leg" },
                originViaTransfer = bestRoundViaTransfer,
                destAccessAtStop = destAccessAtStop,
                transitParent = transitParent,
                depTransferParent = depTransferParent,
                source = source,
            )?.let { roundItineraries.add(it) }
        }

        val tmp = markedStops
        markedStops = nextMarkedStops
        nextMarkedStops = tmp
        markedCount = nextMarkedCount
        for (i in 0 until nextMarkedCount) {
            val s = markedStops[i]
            isNextMarked[s] = false
            isMarked[s] = true
        }
    }
    scratch.markedStops = markedStops
    scratch.nextMarkedStops = nextMarkedStops

    return roundItineraries
}

private fun reconstructBackwardItinerary(
    graph: RaptorGraph,
    query: RouteQuery,
    round: Int,
    originStopIdx: Int,
    originAccess: RaptorAccessStop,
    originViaTransfer: Boolean,
    destAccessAtStop: Array<RaptorAccessStop?>,
    transitParent: Array<Array<BackwardTransitParent?>>,
    depTransferParent: Array<Array<BackwardTransferParent?>>,
    source: RoutingSource,
): Itinerary? {
    val legs = ArrayList<ItineraryLeg>(round * 2 + 2)
    var curStop = originStopIdx
    var curRound = round
    var leadingTransfer: BackwardTransferParent? = null

    if (originViaTransfer) {
        val tr = depTransferParent[curRound][curStop] ?: return null
        leadingTransfer = tr
        curStop = tr.toStopIdx
    }

    var isFirstTransit = true
    while (curRound >= 1) {
        val tParent = transitParent[curRound][curStop] ?: return null
        val leg = buildTransitLeg(
            graph = graph,
            patternIdx = tParent.patternIdx,
            tripIdx = tParent.tripIdx,
            boardPos = tParent.boardPos,
            alightPos = tParent.alightPos,
        )

        if (isFirstTransit) {
            isFirstTransit = false
            if (leadingTransfer != null) {
                val fromStop = graph.stops[originStopIdx]
                val toStop = graph.stops[leadingTransfer.toStopIdx]
                val trEnd = leg.startTimeSec
                val trStart = trEnd - leadingTransfer.walkSec
                if (originAccess.needsWalkLeg && originAccess.walkSec > 0) {
                    legs.add(
                        ItineraryLeg.WalkLeg(
                            fromName = originAccess.placeName,
                            fromLat = originAccess.placeLat,
                            fromLon = originAccess.placeLon,
                            toName = fromStop.stopName,
                            toLat = fromStop.lat,
                            toLon = fromStop.lon,
                            distanceMeters = originAccess.walkMeters,
                            startTimeSec = trStart - originAccess.walkSec,
                            endTimeSec = trStart,
                        )
                    )
                }
                legs.add(
                    ItineraryLeg.TransferLeg(
                        fromStopId = fromStop.stopId,
                        toStopId = toStop.stopId,
                        distanceMeters = leadingTransfer.distanceMeters,
                        startTimeSec = trStart,
                        endTimeSec = trEnd,
                        fromStopName = fromStop.stopName,
                        toStopName = toStop.stopName,
                        fromLat = fromStop.lat,
                        fromLon = fromStop.lon,
                        toLat = toStop.lat,
                        toLon = toStop.lon,
                        waitDurationSec = 0,
                        isSameStation = leadingTransfer.isSameStation,
                    )
                )
            } else if (originAccess.needsWalkLeg && originAccess.walkSec > 0) {
                val boardStop = graph.stops[curStop]
                legs.add(
                    ItineraryLeg.WalkLeg(
                        fromName = originAccess.placeName,
                        fromLat = originAccess.placeLat,
                        fromLon = originAccess.placeLon,
                        toName = boardStop.stopName,
                        toLat = boardStop.lat,
                        toLon = boardStop.lon,
                        distanceMeters = originAccess.walkMeters,
                        startTimeSec = leg.startTimeSec - originAccess.walkSec,
                        endTimeSec = leg.startTimeSec,
                    )
                )
            }
        }

        legs.add(leg)

        if (curRound > 1) {
            val transfer = tParent.viaTransferToRoundPrev
            if (transfer != null) {
                val nextTransit = transitParent[curRound - 1][transfer.toStopIdx] ?: return null
                val fromStop = graph.stops[tParent.alightStopIdx]
                val toStop = graph.stops[transfer.toStopIdx]
                val trStart = leg.endTimeSec
                val trEnd = trStart + transfer.walkSec
                val waitSec = (nextTransit.boardTimeSec - trEnd).coerceAtLeast(0)
                legs.add(
                    ItineraryLeg.TransferLeg(
                        fromStopId = fromStop.stopId,
                        toStopId = toStop.stopId,
                        distanceMeters = transfer.distanceMeters,
                        startTimeSec = trStart,
                        endTimeSec = trEnd,
                        fromStopName = fromStop.stopName,
                        toStopName = toStop.stopName,
                        fromLat = fromStop.lat,
                        fromLon = fromStop.lon,
                        toLat = toStop.lat,
                        toLon = toStop.lon,
                        waitDurationSec = waitSec,
                        transferMarginSec = nextTransit.boardTimeSec - trEnd,
                        isSameStation = transfer.isSameStation,
                    )
                )
                curStop = transfer.toStopIdx
            } else {
                curStop = tParent.alightStopIdx
            }
        } else {
            val destAccess = destAccessAtStop[tParent.alightStopIdx]
            if (destAccess != null && destAccess.needsWalkLeg && destAccess.walkSec > 0) {
                val alightStop = graph.stops[tParent.alightStopIdx]
                legs.add(
                    ItineraryLeg.WalkLeg(
                        fromName = alightStop.stopName,
                        fromLat = alightStop.lat,
                        fromLon = alightStop.lon,
                        toName = destAccess.placeName,
                        toLat = destAccess.placeLat,
                        toLon = destAccess.placeLon,
                        distanceMeters = destAccess.walkMeters,
                        startTimeSec = leg.endTimeSec,
                        endTimeSec = leg.endTimeSec + destAccess.walkSec,
                    )
                )
            }
        }
        curRound--
    }

    return finalizeItinerary(legs, graph, query, source)
}
