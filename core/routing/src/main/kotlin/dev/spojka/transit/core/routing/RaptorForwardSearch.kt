package dev.spojka.transit.core.routing

import java.util.Arrays

// -------------------------------------------------------------------------
// Multi-Departure Window Sweep (Forward RAPTOR)
// -------------------------------------------------------------------------

private class ForwardRaptorScratch(
    stopCount: Int,
    patternCount: Int,
    val maxRounds: Int,
) {
    val tauTransitArr = Array(maxRounds + 1) { IntArray(stopCount) }
    val tauArr = Array(maxRounds + 1) { IntArray(stopCount) }
    val tauBoard = Array(maxRounds + 1) { IntArray(stopCount) }
    val bestArr = IntArray(stopCount)
    val bestBoard = IntArray(stopCount)
    val originAccessAtStop = arrayOfNulls<RaptorAccessStop>(stopCount)
    val transitParent = Array(maxRounds + 1) { arrayOfNulls<ForwardTransitParent>(stopCount) }
    val arrTransferParent = Array(maxRounds + 1) { arrayOfNulls<ForwardTransferParent>(stopCount) }
    val boardTransferParent = Array(maxRounds + 1) { arrayOfNulls<ForwardTransferParent>(stopCount) }
    var markedStops = IntArray(stopCount)
    val isMarked = BooleanArray(stopCount)
    val patternMinPos = IntArray(patternCount) { RaptorEngineConstants.INF }
    val touchedPatterns = IntArray(patternCount)
    val transitMarkedStops = IntArray(stopCount)
    val isTransitMarked = BooleanArray(stopCount)
    var nextMarkedStops = IntArray(stopCount)
    val isNextMarked = BooleanArray(stopCount)

    fun resetForSweep() {
        for (r in 0..maxRounds) {
            Arrays.fill(tauTransitArr[r], RaptorEngineConstants.INF)
            Arrays.fill(tauArr[r], RaptorEngineConstants.INF)
            Arrays.fill(tauBoard[r], RaptorEngineConstants.INF)
            Arrays.fill(transitParent[r], null)
            Arrays.fill(arrTransferParent[r], null)
            Arrays.fill(boardTransferParent[r], null)
        }
        Arrays.fill(bestArr, RaptorEngineConstants.INF)
        Arrays.fill(bestBoard, RaptorEngineConstants.INF)
        Arrays.fill(originAccessAtStop, null)
        Arrays.fill(isMarked, false)
        Arrays.fill(isTransitMarked, false)
        Arrays.fill(isNextMarked, false)
    }
}

internal fun planDepartAt(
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
    val destAccessAtStop = arrayOfNulls<RaptorAccessStop>(stopCount)
    val destStopIndices = IntArray(destStops.size)
    for (i in destStops.indices) {
        val d = destStops[i]
        destAccessAtStop[d.stopIdx] = d
        destStopIndices[i] = d.stopIdx
    }

    val scratch = ForwardRaptorScratch(stopCount, graph.patternCount, maxRounds)
    val collected = ArrayList<Itinerary>(maxResults * 3)
    val seenSignatures = HashSet<String>()
    val searchHorizonEnd = query.departureTimeSec + RaptorEngineConstants.MAX_DEPARTURE_WINDOW_SEC
    val maxSweeps = (maxResults * 2 + 4).coerceIn(8, 16)

    var currentDepSec = query.departureTimeSec
    var sweeps = 0
    var consecutiveEmptySweeps = 0

    while (sweeps < maxSweeps && currentDepSec <= searchHorizonEnd) {
        sweeps++
        val batch = runForwardRaptorOnce(
            graph = graph,
            query = query,
            prefs = prefs,
            originStops = originStops,
            destAccessAtStop = destAccessAtStop,
            destStopIndices = destStopIndices,
            departureTimeSec = currentDepSec,
            scratch = scratch,
            source = source,
        )
        if (batch.isEmpty()) break

        var earliestDepartureInBatch = Int.MAX_VALUE
        var earliestNewDeparture = Int.MAX_VALUE
        var addedInSweep = 0
        for (itinerary in batch) {
            if (itinerary.departureTimeSec < earliestDepartureInBatch) {
                earliestDepartureInBatch = itinerary.departureTimeSec
            }
            val sig = itinerarySignature(itinerary)
            if (seenSignatures.add(sig)) {
                collected.add(itinerary)
                addedInSweep++
                if (itinerary.departureTimeSec < earliestNewDeparture) {
                    earliestNewDeparture = itinerary.departureTimeSec
                }
            }
        }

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
        val anchorDep = if (earliestNewDeparture != Int.MAX_VALUE) earliestNewDeparture else earliestDepartureInBatch
        val nextDep = maxOf(currentDepSec + minStep, anchorDep + 1)
        if (nextDep <= currentDepSec) break
        currentDepSec = nextDep
    }

    return pruneParetoDominated(collected)
        .sortedWith(
            compareBy<Itinerary> { it.arrivalTimeSec }
                .thenByDescending { it.departureTimeSec }
                .thenBy { it.transferCount }
                .thenBy { it.totalWalkMeters }
        )
        .take(maxResults)
}

// -------------------------------------------------------------------------
// Single Forward RAPTOR Execution
// -------------------------------------------------------------------------

private class ForwardTransitParent(
    val patternIdx: Int,
    val tripIdx: Int,
    val boardPos: Int,
    val alightPos: Int,
    val boardTimeSec: Int,
    val alightTimeSec: Int,
    val boardStopIdx: Int,
    val viaTransferFromRoundPrev: ForwardTransferParent?,
)

private class ForwardTransferParent(
    val fromStopIdx: Int,
    val walkSec: Int,
    val distanceMeters: Int,
    val isSameStation: Boolean,
)

private fun runForwardRaptorOnce(
    graph: RaptorGraph,
    query: RouteQuery,
    prefs: RoutingPreferences,
    originStops: List<RaptorAccessStop>,
    destAccessAtStop: Array<RaptorAccessStop?>,
    destStopIndices: IntArray,
    departureTimeSec: Int,
    scratch: ForwardRaptorScratch,
    source: RoutingSource,
): List<Itinerary> {
    val maxRounds = scratch.maxRounds
    scratch.resetForSweep()

    val tauTransitArr = scratch.tauTransitArr
    val tauArr = scratch.tauArr
    val tauBoard = scratch.tauBoard
    val bestArr = scratch.bestArr
    val bestBoard = scratch.bestBoard
    val originAccessAtStop = scratch.originAccessAtStop
    val transitParent = scratch.transitParent
    val arrTransferParent = scratch.arrTransferParent
    val boardTransferParent = scratch.boardTransferParent

    var markedStops = scratch.markedStops
    var markedCount = 0
    val isMarked = scratch.isMarked

    // Round 0: seed initial origin stop set.
    for (o in originStops) {
        val arr = departureTimeSec + o.walkSec
        if (arr < tauArr[0][o.stopIdx]) {
            tauArr[0][o.stopIdx] = arr
            tauBoard[0][o.stopIdx] = arr
            bestArr[o.stopIdx] = arr
            bestBoard[o.stopIdx] = arr
            originAccessAtStop[o.stopIdx] = o
            if (!isMarked[o.stopIdx]) {
                isMarked[o.stopIdx] = true
                markedStops[markedCount++] = o.stopIdx
            }
        }
    }

    val patternMinPos = scratch.patternMinPos
    val touchedPatterns = scratch.touchedPatterns
    val transitMarkedStops = scratch.transitMarkedStops
    val isTransitMarked = scratch.isTransitMarked
    var nextMarkedStops = scratch.nextMarkedStops
    val isNextMarked = scratch.isNextMarked

    var bestDestArrival = RaptorEngineConstants.INF
    val roundItineraries = ArrayList<Itinerary>(maxRounds)

    val fwd = graph.forwardFootpaths

    for (k in 1..maxRounds) {
        if (markedCount == 0) break

        // 1. Accumulate patterns serving stops marked in round k - 1.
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
                if (pos < patternMinPos[p]) {
                    if (patternMinPos[p] == RaptorEngineConstants.INF) {
                        touchedPatterns[touchedCount++] = p
                    }
                    patternMinPos[p] = pos
                }
            }
        }

        // 2. Scan each touched pattern.
        var transitMarkedCount = 0
        val prevBoard = tauBoard[k - 1]
        val prevBoardTransfer = boardTransferParent[k - 1]
        val curTransitArr = tauTransitArr[k]
        val curArr = tauArr[k]
        val curBoard = tauBoard[k]
        val curTransitParent = transitParent[k]
        val curArrTransfer = arrTransferParent[k]
        val curBoardTransfer = boardTransferParent[k]

        for (ti in 0 until touchedCount) {
            val p = touchedPatterns[ti]
            val startPos = patternMinPos[p]
            patternMinPos[p] = RaptorEngineConstants.INF

            val pattern = graph.patterns[p]
            val seq = pattern.stopIndices
            val seqLen = seq.size

            var activeTrip = -1
            var boardPos = -1
            var boardStop = -1
            var boardTime = RaptorEngineConstants.INF
            var boardViaTransfer: ForwardTransferParent? = null

            for (pos in startPos until seqLen) {
                val s = seq[pos]

                // 2a. Can we alight from activeTrip at stop s?
                if (activeTrip != -1 && pattern.isDropOffAllowed(activeTrip, pos)) {
                    val arrTime = pattern.arrivalSec(activeTrip, pos)
                    if (arrTime < bestDestArrival) {
                        val sameStopMin = maxOf(
                            prefs.minTransferTimeSec,
                            graph.sameStopExplicitMinSec[s].coerceAtLeast(0),
                        )
                        val readyTime = arrTime + sameStopMin
                        val improvedArr = arrTime < bestArr[s]
                        val improvedBoard = readyTime < bestBoard[s]

                        if (improvedArr || improvedBoard) {
                            if (improvedArr) {
                                bestArr[s] = arrTime
                                curTransitArr[s] = arrTime
                                curArr[s] = arrTime
                                curArrTransfer[s] = null
                                curTransitParent[s] = ForwardTransitParent(
                                    patternIdx = p,
                                    tripIdx = activeTrip,
                                    boardPos = boardPos,
                                    alightPos = pos,
                                    boardTimeSec = boardTime,
                                    alightTimeSec = arrTime,
                                    boardStopIdx = boardStop,
                                    viaTransferFromRoundPrev = boardViaTransfer,
                                )
                            }
                            if (improvedBoard) {
                                bestBoard[s] = readyTime
                                curBoard[s] = readyTime
                                curBoardTransfer[s] = null
                                if (curTransitParent[s] == null) {
                                    curTransitArr[s] = arrTime
                                    curTransitParent[s] = ForwardTransitParent(
                                        patternIdx = p,
                                        tripIdx = activeTrip,
                                        boardPos = boardPos,
                                        alightPos = pos,
                                        boardTimeSec = boardTime,
                                        alightTimeSec = arrTime,
                                        boardStopIdx = boardStop,
                                        viaTransferFromRoundPrev = boardViaTransfer,
                                    )
                                }
                            }
                            if (!isTransitMarked[s]) {
                                isTransitMarked[s] = true
                                transitMarkedStops[transitMarkedCount++] = s
                            }

                            val dest = destAccessAtStop[s]
                            if (dest != null) {
                                val totalArr = arrTime + dest.walkSec
                                if (totalArr < bestDestArrival) {
                                    bestDestArrival = totalArr
                                }
                            }
                        }
                    }
                }

                // 2b. Can we board (or hop onto an earlier trip) at stop s from round k - 1?
                val prevReady = prevBoard[s]
                if (prevReady < RaptorEngineConstants.INF && pos < seqLen - 1) {
                    val canPotentiallyImprove = activeTrip == -1 ||
                        !pattern.isFifo ||
                        prevReady <= pattern.departureSec(activeTrip, pos)
                    if (canPotentiallyImprove) {
                        val upper = if (activeTrip != -1 && pattern.isFifo) activeTrip else pattern.tripCount
                        val candidate = pattern.findEarliestCatchableTrip(
                            stopPos = pos,
                            earliestBoardSec = prevReady,
                            wheelchairOnly = prefs.wheelchairOnly,
                            maxTripExclusive = upper,
                            bikesOnly = prefs.bikesOnly,
                            requireExplicitBikeAllowed = prefs.bikesOnly && graph.hasExplicitBikeAllowedTrips,
                        )
                        if (candidate != -1) {
                            val candDep = pattern.departureSec(candidate, pos)
                            val better = activeTrip == -1 ||
                                (pattern.isFifo && candidate < activeTrip) ||
                                candDep < pattern.departureSec(activeTrip, pos)
                            if (better) {
                                activeTrip = candidate
                                boardPos = pos
                                boardStop = s
                                boardTime = candDep
                                boardViaTransfer = prevBoardTransfer[s]
                            }
                        }
                    }
                }
            }
        }

        // 3. Expand footpaths / transfers from transit-marked stops.
        var nextMarkedCount = 0
        for (ti in 0 until transitMarkedCount) {
            val u = transitMarkedStops[ti]
            isTransitMarked[u] = false

            // u itself can be used for same-stop transfers in round k + 1.
            if (curBoard[u] < RaptorEngineConstants.INF && !isNextMarked[u]) {
                isNextMarked[u] = true
                nextMarkedStops[nextMarkedCount++] = u
            }

            val alightTime = curTransitArr[u]
            if (alightTime >= RaptorEngineConstants.INF) continue

            val eStart = fwd.offsets[u]
            val eEnd = fwd.offsets[u + 1]
            for (e in eStart until eEnd) {
                val v = fwd.neighborStops[e]
                val dist = fwd.distanceMeters[e]
                val sameStation = fwd.isSameStation(e)
                val explicit = fwd.isExplicitTransfer(e)
                if (!sameStation && !explicit && dist > prefs.maxWalkDistanceMeters) continue

                val walkSec = computeTransferWalkSec(
                    distMeters = dist,
                    sameStation = sameStation,
                    explicitMinSec = fwd.explicitMinTransferSec[e],
                    walkSpeedMps = prefs.walkSpeedMps,
                )
                val arrAtV = alightTime + walkSec
                if (arrAtV >= bestDestArrival) continue

                val explicitMin = fwd.explicitMinTransferSec[e].coerceAtLeast(0)
                val requiredTransferSec = maxOf(
                    prefs.minTransferTimeSec,
                    explicitMin,
                    walkSec + minOf(prefs.minTransferTimeSec, 60),
                )
                val boardReadyAtV = alightTime + requiredTransferSec

                val improvedArr = arrAtV < bestArr[v]
                val improvedBoard = boardReadyAtV < bestBoard[v]

                if (improvedArr || improvedBoard) {
                    val transferLabel = ForwardTransferParent(
                        fromStopIdx = u,
                        walkSec = walkSec,
                        distanceMeters = dist,
                        isSameStation = sameStation,
                    )
                    if (improvedArr) {
                        bestArr[v] = arrAtV
                        curArr[v] = arrAtV
                        curArrTransfer[v] = transferLabel
                        val dest = destAccessAtStop[v]
                        // Avoid chaining a footpath transfer with a second egress walk.
                        if (dest != null && !dest.needsWalkLeg) {
                            val totalArr = arrAtV + dest.walkSec
                            if (totalArr < bestDestArrival) {
                                bestDestArrival = totalArr
                            }
                        }
                    }
                    if (improvedBoard) {
                        bestBoard[v] = boardReadyAtV
                        curBoard[v] = boardReadyAtV
                        curBoardTransfer[v] = transferLabel
                        if (!isNextMarked[v]) {
                            isNextMarked[v] = true
                            nextMarkedStops[nextMarkedCount++] = v
                        }
                    }
                }
            }
        }

        // 4. Check best destination reached in round k.
        var bestDestStopIdx = -1
        var bestRoundArr = RaptorEngineConstants.INF
        var bestRoundViaTransfer = false

        for (di in destStopIndices.indices) {
            val dIdx = destStopIndices[di]
            val dest = destAccessAtStop[dIdx] ?: continue
            val directTransitArr = curTransitArr[dIdx]
            if (directTransitArr < RaptorEngineConstants.INF) {
                val totalArr = directTransitArr + dest.walkSec
                if (totalArr < bestRoundArr) {
                    bestRoundArr = totalArr
                    bestDestStopIdx = dIdx
                    bestRoundViaTransfer = false
                }
            }
            if (!dest.needsWalkLeg && curArrTransfer[dIdx] != null && curArr[dIdx] < RaptorEngineConstants.INF) {
                val totalArr = curArr[dIdx] + dest.walkSec
                if (totalArr < bestRoundArr) {
                    bestRoundArr = totalArr
                    bestDestStopIdx = dIdx
                    bestRoundViaTransfer = true
                }
            }
        }

        if (bestDestStopIdx != -1) {
            reconstructForwardItinerary(
                graph = graph,
                query = query,
                round = k,
                destStopIdx = bestDestStopIdx,
                destAccess = checkNotNull(destAccessAtStop[bestDestStopIdx]) { "best destination stop $bestDestStopIdx has no access leg" },
                destViaTransfer = bestRoundViaTransfer,
                originAccessAtStop = originAccessAtStop,
                transitParent = transitParent,
                arrTransferParent = arrTransferParent,
                source = source,
            )?.let { roundItineraries.add(it) }
        }

        // O(1) swap marked buffers for next round (zero copyOf() allocation!).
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

private fun reconstructForwardItinerary(
    graph: RaptorGraph,
    query: RouteQuery,
    round: Int,
    destStopIdx: Int,
    destAccess: RaptorAccessStop,
    destViaTransfer: Boolean,
    originAccessAtStop: Array<RaptorAccessStop?>,
    transitParent: Array<Array<ForwardTransitParent?>>,
    arrTransferParent: Array<Array<ForwardTransferParent?>>,
    source: RoutingSource,
): Itinerary? {
    val reversedLegs = ArrayList<ItineraryLeg>(round * 2 + 2)
    var curStop = destStopIdx
    var curRound = round

    // Optional trailing egress WalkLeg (for CoordinatePlace or walkable nearby stop).
    var finalTransitEndSec: Int? = null
    var trailingTransfer: ForwardTransferParent? = null

    if (destViaTransfer) {
        val tr = arrTransferParent[curRound][curStop] ?: return null
        trailingTransfer = tr
        curStop = tr.fromStopIdx
    }

    while (curRound >= 1) {
        val tParent = transitParent[curRound][curStop] ?: return null
        val leg = buildTransitLeg(
            graph = graph,
            patternIdx = tParent.patternIdx,
            tripIdx = tParent.tripIdx,
            boardPos = tParent.boardPos,
            alightPos = tParent.alightPos,
        )

        if (finalTransitEndSec == null) {
            finalTransitEndSec = leg.endTimeSec
            if (trailingTransfer != null) {
                val fromStop = graph.stops[trailingTransfer.fromStopIdx]
                val toStop = graph.stops[destStopIdx]
                val trEnd = leg.endTimeSec + trailingTransfer.walkSec
                if (destAccess.needsWalkLeg && destAccess.walkSec > 0) {
                    reversedLegs.add(
                        ItineraryLeg.WalkLeg(
                            fromName = toStop.stopName,
                            fromLat = toStop.lat,
                            fromLon = toStop.lon,
                            toName = destAccess.placeName,
                            toLat = destAccess.placeLat,
                            toLon = destAccess.placeLon,
                            distanceMeters = destAccess.walkMeters,
                            startTimeSec = trEnd,
                            endTimeSec = trEnd + destAccess.walkSec,
                        )
                    )
                }
                reversedLegs.add(
                    ItineraryLeg.TransferLeg(
                        fromStopId = fromStop.stopId,
                        toStopId = toStop.stopId,
                        distanceMeters = trailingTransfer.distanceMeters,
                        startTimeSec = leg.endTimeSec,
                        endTimeSec = trEnd,
                        fromStopName = fromStop.stopName,
                        toStopName = toStop.stopName,
                        fromLat = fromStop.lat,
                        fromLon = fromStop.lon,
                        toLat = toStop.lat,
                        toLon = toStop.lon,
                        waitDurationSec = 0,
                        isSameStation = trailingTransfer.isSameStation,
                    )
                )
            } else if (destAccess.needsWalkLeg && destAccess.walkSec > 0) {
                val alightStop = graph.stops[curStop]
                reversedLegs.add(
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

        reversedLegs.add(leg)

        if (curRound > 1) {
            val transfer = tParent.viaTransferFromRoundPrev
            if (transfer != null) {
                val prevTransit = transitParent[curRound - 1][transfer.fromStopIdx] ?: return null
                val fromStop = graph.stops[transfer.fromStopIdx]
                val toStop = graph.stops[tParent.boardStopIdx]
                val trStart = prevTransit.alightTimeSec
                val trEnd = trStart + transfer.walkSec
                val waitSec = (leg.startTimeSec - trEnd).coerceAtLeast(0)
                reversedLegs.add(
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
                        transferMarginSec = leg.startTimeSec - trEnd,
                        isSameStation = transfer.isSameStation,
                    )
                )
                curStop = transfer.fromStopIdx
            } else {
                curStop = tParent.boardStopIdx
            }
        } else {
            // Round 1 -> Round 0 origin access walk (right-shifted to end right at first boarding!).
            val originAccess = originAccessAtStop[tParent.boardStopIdx]
            if (originAccess != null && originAccess.needsWalkLeg && originAccess.walkSec > 0) {
                val boardStop = graph.stops[tParent.boardStopIdx]
                reversedLegs.add(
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
        curRound--
    }

    val orderedLegs = reversedLegs.asReversed()
    return finalizeItinerary(orderedLegs, graph, query, source)
}
