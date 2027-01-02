package dev.spojka.transit.feature.search

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.TransferWithinAStation
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.lerp
import dev.spojka.transit.core.routing.ItineraryLeg
import dev.spojka.transit.core.routing.TransferRisk
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch
import kotlin.math.absoluteValue

@Composable
internal fun TransitLegCarousel(
    activeLeg: ItineraryLeg.TransitLeg,
    carouselLegs: List<ItineraryLeg.TransitLeg>,
    liveVehicleStops: Map<String, LiveVehicleStopInfo>,
    currentEffectiveNowSec: Int? = null,
    expanded: Boolean,
    isShifting: Boolean,
    showSwipeHint: Boolean,
    showSameStopTransferBanner: Boolean,
    isSynchronizedNightHub: Boolean = false,
    showBoardingCompass: Boolean = false,
    shiftNotice: LegShiftNotice?,
    onSelectCarouselLeg: (ItineraryLeg.TransitLeg) -> Unit,
    onFallbackShiftEarlier: () -> Unit,
    onFallbackShiftLater: () -> Unit,
    onToggleExpanded: () -> Unit,
    onNavigateToStop: (lat: Double, lon: Double, stopName: String) -> Unit,
    onTrackVehicleClick: ((tripId: String) -> Unit)? = null,
    isLegStarred: (ItineraryLeg.TransitLeg) -> Boolean = { false },
    onToggleStarLeg: ((ItineraryLeg.TransitLeg) -> Unit)? = null,
) {
    val haptic = LocalHapticFeedback.current
    val coroutineScope = rememberCoroutineScope()

    val activeKey = ConnectionResultsViewModel.legIdentityKey(activeLeg)
    val options = remember(carouselLegs, activeLeg, activeKey) {
        val hasActive = carouselLegs.any { ConnectionResultsViewModel.legIdentityKey(it) == activeKey }
        if (hasActive) {
            carouselLegs.map { opt ->
                if (ConnectionResultsViewModel.legIdentityKey(opt) == activeKey) activeLeg else opt
            }
        } else {
            (carouselLegs + activeLeg).sortedWith(
                compareBy<ItineraryLeg.TransitLeg> { it.scheduledStartTimeSec }
                    .thenBy { it.scheduledEndTimeSec }
                    .thenBy { it.tripId }
            )
        }
    }
    val selectedIndex = remember(options, activeKey) {
        options.indexOfFirst { ConnectionResultsViewModel.legIdentityKey(it) == activeKey }
            .coerceAtLeast(0)
    }

    val pagerState = rememberPagerState(
        initialPage = selectedIndex,
        pageCount = { options.size },
    )

    val latestOptions by rememberUpdatedState(options)
    val latestActiveKey by rememberUpdatedState(activeKey)
    val latestOnSelectCarouselLeg by rememberUpdatedState(onSelectCarouselLeg)

    // Keep pager aligned seamlessly when earlier/later options are prepended/appended around the active leg
    LaunchedEffect(selectedIndex, options.size, activeKey) {
        if (!pagerState.isScrollInProgress && pagerState.currentPage != selectedIndex) {
            pagerState.scrollToPage(selectedIndex)
        }
    }

    // Commit selection only after an actual user swipe or animated button scroll settles
    LaunchedEffect(pagerState) {
        var didScroll = false
        snapshotFlow { pagerState.currentPage to pagerState.isScrollInProgress }
            .distinctUntilChanged()
            .collect { (page, scrolling) ->
                if (scrolling) {
                    didScroll = true
                    return@collect
                }
                if (!didScroll) return@collect
                didScroll = false
                val target = latestOptions.getOrNull(page) ?: return@collect
                val targetKey = ConnectionResultsViewModel.legIdentityKey(target)
                if (targetKey != latestActiveKey) {
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    latestOnSelectCarouselLeg(target)
                }
            }
    }

    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        if (showSameStopTransferBanner) {
            SameStopTransferConnectorRow(
                activeLeg = activeLeg,
                isSynchronizedNightHub = isSynchronizedNightHub,
                modifier = Modifier.padding(horizontal = 16.dp),
            )
        }

        val hasCarouselNeighbors = options.size > 1
        HorizontalPager(
            state = pagerState,
            contentPadding = PaddingValues(horizontal = if (hasCarouselNeighbors) 22.dp else 16.dp),
            pageSpacing = 10.dp,
            beyondViewportPageCount = 1,
            verticalAlignment = Alignment.Top,
            key = { pageIdx ->
                val item = options[pageIdx]
                ConnectionResultsViewModel.legIdentityKey(item)
            },
            modifier = Modifier.fillMaxWidth(),
        ) { page ->
            val cardLeg = options[page]
            val isCurrentCard = page == pagerState.currentPage
            val pageOffset = (
                (pagerState.currentPage - page) + pagerState.currentPageOffsetFraction
            ).absoluteValue.coerceIn(0f, 1f)
            val cardScale = lerp(1f, 0.93f, pageOffset)
            val cardAlpha = lerp(1f, 0.56f, pageOffset)

            val canGoEarlier = page > 0
            val canGoLater = page < options.lastIndex

            val cardContainerColor = if (isCurrentCard) {
                MaterialTheme.colorScheme.surfaceContainerLow
            } else {
                MaterialTheme.colorScheme.surfaceContainerLowest
            }

            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .graphicsLayer {
                        scaleX = cardScale
                        scaleY = cardScale
                        alpha = cardAlpha
                    }
                    .then(
                        if (!isCurrentCard) {
                            Modifier.clickable {
                                coroutineScope.launch {
                                    pagerState.animateScrollToPage(page)
                                }
                            }
                        } else {
                            Modifier
                        }
                    ),
                shape = RoundedCornerShape(20.dp),
                colors = CardDefaults.cardColors(
                    containerColor = cardContainerColor,
                ),
            ) {
                TransitLegCardBody(
                    leg = cardLeg,
                    cardContainerColor = cardContainerColor,
                    isCurrentCard = isCurrentCard,
                    liveVehicleStop = if (isCurrentCard) liveVehicleStops[cardLeg.tripId] else null,
                    currentEffectiveNowSec = if (isCurrentCard) currentEffectiveNowSec else null,
                    expanded = expanded && isCurrentCard,
                    isShifting = isShifting && isCurrentCard,
                    showSwipeHint = showSwipeHint,
                    showBoardingCompass = showBoardingCompass && isCurrentCard,
                    shiftNotice = if (isCurrentCard) shiftNotice else null,
                    currentIndex = page,
                    totalCount = options.size,
                    canGoEarlier = canGoEarlier || !hasCarouselNeighbors,
                    canGoLater = canGoLater || !hasCarouselNeighbors,
                    onPrevClick = {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        if (canGoEarlier) {
                            coroutineScope.launch { pagerState.animateScrollToPage(page - 1) }
                        } else if (!hasCarouselNeighbors) {
                            onFallbackShiftEarlier()
                        }
                    },
                    onNextClick = {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        if (canGoLater) {
                            coroutineScope.launch { pagerState.animateScrollToPage(page + 1) }
                        } else if (!hasCarouselNeighbors) {
                            onFallbackShiftLater()
                        }
                    },
                    onToggleExpanded = onToggleExpanded,
                    onNavigateToStop = onNavigateToStop,
                    onTrackVehicleClick = onTrackVehicleClick,
                    isStarred = isLegStarred(cardLeg),
                    onToggleStar = onToggleStarLeg?.let { toggle -> { toggle(cardLeg) } },
                )
            }
        }
    }
}

@Composable
private fun SameStopTransferConnectorRow(
    activeLeg: ItineraryLeg.TransitLeg,
    isSynchronizedNightHub: Boolean = false,
    modifier: Modifier = Modifier,
) {
    val marginSec = activeLeg.transferMarginSec ?: 0
    val marginMin = if (marginSec >= 0) (marginSec + 30) / 60 else (marginSec - 30) / 60
    val effectiveRisk = if (marginSec < 0) TransferRisk.MISSED else activeLeg.transferRisk
    val nodeStyle = resolveTransferNodeVisualStyle(effectiveRisk)

    TimelineConnectorNodeRow(
        leftLabel = stringResource(R.string.results_transfer_wait_min, marginMin),
        leftLabelColor = nodeStyle.accentTextColor,
        badgeContainerColor = nodeStyle.badgeContainerColor,
        badgeContentColor = nodeStyle.badgeContentColor,
        badgeIcon = if (effectiveRisk == TransferRisk.MISSED) {
            Icons.Rounded.WarningAmber
        } else {
            Icons.Rounded.TransferWithinAStation
        },
        dashedLineColor = nodeStyle.dashedLineColor,
        modifier = modifier.semantics(mergeDescendants = true) {
            liveRegion = LiveRegionMode.Polite
        },
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(
                text = if (effectiveRisk == TransferRisk.MISSED) {
                    stringResource(R.string.detail_same_stop_transfer_missed, marginMin)
                } else {
                    stringResource(R.string.detail_same_stop_transfer, marginMin)
                },
                style = MaterialTheme.typography.titleSmall,
                fontWeight = if (effectiveRisk != TransferRisk.SAFE) FontWeight.Bold else FontWeight.SemiBold,
                color = if (effectiveRisk != TransferRisk.SAFE) {
                    nodeStyle.accentTextColor
                } else {
                    MaterialTheme.colorScheme.onSurface
                },
            )
            if (isSynchronizedNightHub && effectiveRisk != TransferRisk.MISSED) {
                BrnoNightHubPill()
            }
            if (effectiveRisk != TransferRisk.SAFE) {
                TransferRiskMicroPill(
                    risk = effectiveRisk,
                    containerColor = nodeStyle.pillContainerColor,
                    contentColor = nodeStyle.pillContentColor,
                )
            }
        }
    }
}
