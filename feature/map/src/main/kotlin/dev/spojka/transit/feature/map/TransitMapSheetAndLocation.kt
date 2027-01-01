package dev.spojka.transit.feature.map

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.location.LocationListener
import android.location.LocationManager
import android.os.Looper
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.offset
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

internal fun hasLocationPermission(context: Context): Boolean {
    val hasFine = ContextCompat.checkSelfPermission(
        context,
        Manifest.permission.ACCESS_FINE_LOCATION,
    ) == PackageManager.PERMISSION_GRANTED
    val hasCoarse = ContextCompat.checkSelfPermission(
        context,
        Manifest.permission.ACCESS_COARSE_LOCATION,
    ) == PackageManager.PERMISSION_GRANTED
    return hasFine || hasCoarse
}

@SuppressLint("MissingPermission")
internal fun registerLiveLocationUpdates(
    manager: LocationManager,
    listener: LocationListener,
) {
    val providers = listOf(LocationManager.GPS_PROVIDER, LocationManager.NETWORK_PROVIDER)
    providers.forEach { provider ->
        runCatching {
            if (manager.isProviderEnabled(provider)) {
                manager.requestLocationUpdates(
                    provider,
                    5_000L,
                    5f,
                    listener,
                    Looper.getMainLooper(),
                )
            }
        }
    }
}

@SuppressLint("MissingPermission")
internal fun readBestLastKnownLocation(context: Context): GeoPoint? {
    if (!hasLocationPermission(context)) return null

    val manager = context.getSystemService(Context.LOCATION_SERVICE) as? LocationManager ?: return null
    val providers = runCatching { manager.getProviders(true) }.getOrDefault(emptyList())
    val best = providers
        .mapNotNull { provider -> runCatching { manager.getLastKnownLocation(provider) }.getOrNull() }
        .minByOrNull { it.accuracy }
        ?: return null

    return if (MapGeoJsonBuilder.isValidCoordinate(best.latitude, best.longitude)) {
        GeoPoint(best.latitude, best.longitude)
    } else {
        null
    }
}

/**
 * Non-modal 3-state bottom sheet wrapper (`Half` <-> `Full Screen`, and `Half` -> `Dismissed`):
 * - Drag UP from half-screen (or tap the handle) to expand to full screen.
 * - Drag DOWN from full screen to collapse back to half-screen (or drag far down to dismiss).
 * - Drag DOWN from half-screen to smoothly dismiss.
 * Keeps the interactive map above fully touchable in half-screen mode and cooperates seamlessly
 * with inner `LazyColumn` scrolling via [NestedScrollConnection].
 */
@Composable
internal fun ExpandableDismissibleSheetContainer(
    sheetKey: String?,
    canExpand: Boolean,
    isExpanded: Boolean,
    onExpandedChange: (Boolean) -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    val density = LocalDensity.current
    val expandDistancePx = with(density) { 56.dp.toPx() }
    val collapseDistancePx = with(density) { 72.dp.toPx() }
    val dismissDistancePx = with(density) { 88.dp.toPx() }
    val expandVelocityPx = with(density) { 700.dp.toPx() }
    val dismissVelocityPx = with(density) { 850.dp.toPx() }
    val coroutineScope = rememberCoroutineScope()
    val offsetY = remember { Animatable(0f) }
    var sheetHeightPx by remember { mutableIntStateOf(0) }
    var dismissed by remember { mutableStateOf(false) }

    // Only reset drag offset when a NEW non-null sheet opens; when dismissing (sheetKey -> null),
    // keep offsetY at its off-screen target so AnimatedVisibility never flickers the sheet back up.
    LaunchedEffect(sheetKey) {
        if (sheetKey != null) {
            dismissed = false
            if (offsetY.value != 0f) {
                offsetY.snapTo(0f)
            }
        }
    }

    fun settleOrTransition(velocityY: Float) {
        if (dismissed) return
        if (!isExpanded) {
            // Dragged UP from half-screen -> expand to full screen
            if (canExpand && (offsetY.value < -expandDistancePx || velocityY < -expandVelocityPx)) {
                coroutineScope.launch {
                    onExpandedChange(true)
                    offsetY.snapTo(0f)
                }
                return
            }
            // Dragged DOWN from half-screen -> dismiss
            val dynamicThreshold = if (sheetHeightPx > 0) {
                minOf(dismissDistancePx, sheetHeightPx * 0.28f)
            } else {
                dismissDistancePx
            }
            val shouldDismiss = offsetY.value > dynamicThreshold || velocityY > dismissVelocityPx
            coroutineScope.launch {
                if (shouldDismiss) {
                    dismissed = true
                    val targetY = (sheetHeightPx.takeIf { it > 0 } ?: 1000).toFloat()
                    offsetY.animateTo(
                        targetValue = targetY,
                        animationSpec = tween(durationMillis = 150),
                    )
                    onDismiss()
                } else {
                    offsetY.animateTo(
                        targetValue = 0f,
                        animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
                    )
                }
            }
        } else {
            // Dragged DOWN from full-screen -> dismiss directly if pulled very far, else collapse to half
            val directDismissThreshold = if (sheetHeightPx > 0) sheetHeightPx * 0.48f else dismissDistancePx * 3f
            val shouldDirectDismiss = offsetY.value > directDismissThreshold
            val shouldCollapse = offsetY.value > collapseDistancePx || velocityY > expandVelocityPx
            coroutineScope.launch {
                when {
                    shouldDirectDismiss -> {
                        dismissed = true
                        val targetY = (sheetHeightPx.takeIf { it > 0 } ?: 1200).toFloat()
                        offsetY.animateTo(
                            targetValue = targetY,
                            animationSpec = tween(durationMillis = 150),
                        )
                        onDismiss()
                    }
                    shouldCollapse -> {
                        onExpandedChange(false)
                        offsetY.snapTo(0f)
                    }
                    else -> {
                        offsetY.animateTo(
                            targetValue = 0f,
                            animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
                        )
                    }
                }
            }
        }
    }

    val nestedScrollConnection = remember(isExpanded, canExpand, expandDistancePx, dismissDistancePx) {
        object : NestedScrollConnection {
            override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
                if (available.y < 0f && offsetY.value > 0f) {
                    val newOffset = (offsetY.value + available.y).coerceAtLeast(0f)
                    val consumedY = newOffset - offsetY.value
                    coroutineScope.launch { offsetY.snapTo(newOffset) }
                    return Offset(0f, consumedY)
                }
                return Offset.Zero
            }

            override fun onPostScroll(
                consumed: Offset,
                available: Offset,
                source: NestedScrollSource,
            ): Offset {
                if (source != NestedScrollSource.UserInput) return Offset.Zero
                if (available.y > 0f) {
                    val newOffset = (offsetY.value + available.y).coerceAtLeast(0f)
                    coroutineScope.launch { offsetY.snapTo(newOffset) }
                    return Offset(0f, available.y)
                }
                return Offset.Zero
            }

            override suspend fun onPreFling(available: Velocity): Velocity {
                if (offsetY.value != 0f) {
                    settleOrTransition(available.y)
                    return available
                }
                return Velocity.Zero
            }

            override suspend fun onPostFling(consumed: Velocity, available: Velocity): Velocity {
                if (offsetY.value != 0f) {
                    settleOrTransition(available.y)
                    return available
                }
                return Velocity.Zero
            }
        }
    }

    val minOffset = if (!isExpanded && canExpand) -expandDistancePx * 2.2f else 0f
    val draggableState = rememberDraggableState { delta ->
        if (dismissed) return@rememberDraggableState
        val next = (offsetY.value + delta).coerceAtLeast(minOffset)
        coroutineScope.launch { offsetY.snapTo(next) }
    }

    Box(
        modifier = modifier
            .onGloballyPositioned { coords -> sheetHeightPx = coords.size.height }
            .offset { IntOffset(0, offsetY.value.roundToInt()) }
            .nestedScroll(nestedScrollConnection)
            .draggable(
                state = draggableState,
                orientation = Orientation.Vertical,
                onDragStopped = { velocity -> settleOrTransition(velocity) },
            ),
    ) {
        content()
    }
}
