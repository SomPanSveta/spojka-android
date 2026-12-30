package dev.spojka.transit.feature.map

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.DashPathEffect
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Typeface
import androidx.compose.ui.graphics.toArgb
import dev.spojka.transit.core.model.RouteType
import dev.spojka.transit.core.model.VehiclePosition
import dev.spojka.transit.core.model.VehiclePositionSource
import dev.spojka.transit.core.ui.theme.TransportModeStyles
import kotlin.math.roundToInt

enum class DelayBucket {
    ON_TIME,
    DELAYED,
    EARLY,
    SCHEDULED;

    companion object {
        fun from(delaySeconds: Int?, source: VehiclePositionSource): DelayBucket {
            if (source == VehiclePositionSource.SCHEDULE_ESTIMATED || delaySeconds == null) {
                return SCHEDULED
            }
            val delayMinutes = (delaySeconds / 60.0).roundToInt()
            return when {
                delayMinutes > 0 -> DELAYED
                delayMinutes < 0 -> EARLY
                else -> ON_TIME
            }
        }
    }
}

/**
 * Cache key for pre-rendered vehicle Canvas bitmaps registered in MapLibre's style image atlas.
 */
data class VehicleMarkerKey(
    val routeShortName: String,
    val routeType: RouteType,
    val delayBucket: DelayBucket,
    val source: VehiclePositionSource,
    val isSelected: Boolean = false,
) {
    val iconId: String
        get() = buildString {
            append("spoj_veh_")
            append(routeType.name)
            append('_')
            append(source.name)
            append('_')
            append(delayBucket.name)
            append('_')
            append(if (isSelected) "sel" else "std")
            append('_')
            append(routeShortName.trim())
        }

    companion object {
        fun from(vehicle: VehiclePosition, isSelected: Boolean = false): VehicleMarkerKey =
            VehicleMarkerKey(
                routeShortName = vehicle.routeShortName.trim().ifEmpty { "?" },
                routeType = vehicle.routeType,
                delayBucket = DelayBucket.from(vehicle.delaySeconds, vehicle.source),
                source = vehicle.source,
                isSelected = isSelected,
            )
    }
}

/**
 * Renders crisp, high-contrast transit vehicle pill markers onto cached Android [Bitmap]s:
 * - Transport mode color from [TransportModeStyles]
 * - Crisp bold line short name
 * - Small delay status dot (green on-time / orange-red delayed / blue early)
 * - Clear visual distinction between [VehiclePositionSource.LIVE_GPS] (solid high-contrast border
 *   + live green indicator dot) and [VehiclePositionSource.SCHEDULE_ESTIMATED] (muted translucent
 *   fill + dashed border).
 *
 * Directional bearing is rendered by a companion rotated arrow layer ([renderBearingArrow]) so
 * line numbers remain upright and readable at all compass headings.
 */
class VehicleMarkerRenderer(
    private val density: Float = 2f,
) {
    private val cache = LinkedHashMap<VehicleMarkerKey, Bitmap>()
    private var liveArrowBitmap: Bitmap? = null
    private var estimatedArrowBitmap: Bitmap? = null

    fun getOrRender(key: VehicleMarkerKey): Bitmap {
        cache[key]?.takeIf { !it.isRecycled }?.let { return it }
        val bitmap = renderVehicleBadge(key)
        if (cache.size >= MAX_CACHE_ENTRIES) {
            val eldestKey = cache.entries.firstOrNull()?.key
            if (eldestKey != null) {
                cache.remove(eldestKey)
            }
        }
        cache[key] = bitmap
        return bitmap
    }

    fun getOrRenderBearingArrow(source: VehiclePositionSource): Bitmap {
        return if (source == VehiclePositionSource.LIVE_GPS) {
            liveArrowBitmap?.takeIf { !it.isRecycled } ?: renderBearingArrow(isLive = true).also {
                liveArrowBitmap = it
            }
        } else {
            estimatedArrowBitmap?.takeIf { !it.isRecycled } ?: renderBearingArrow(isLive = false).also {
                estimatedArrowBitmap = it
            }
        }
    }

    fun clear() {
        cache.values.forEach { if (!it.isRecycled) it.recycle() }
        cache.clear()
        liveArrowBitmap?.takeIf { !it.isRecycled }?.recycle()
        liveArrowBitmap = null
        estimatedArrowBitmap?.takeIf { !it.isRecycled }?.recycle()
        estimatedArrowBitmap = null
    }

    private fun renderVehicleBadge(key: VehicleMarkerKey): Bitmap {
        val style = TransportModeStyles.resolve(
            routeType = key.routeType,
            routeShortName = key.routeShortName,
        )
        val isLive = key.source == VehiclePositionSource.LIVE_GPS
        val label = key.routeShortName.take(6)

        val scale = if (key.isSelected) 1.15f else 1.0f
        val d = density * scale

        val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = style.onBadgeColor.toArgb()
            textSize = 12.5f * d
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            textAlign = Paint.Align.CENTER
            if (!isLive) {
                alpha = 230
            }
        }

        val textWidth = textPaint.measureText(label)
        val minPillWidth = 34f * d
        val pillWidth = maxOf(minPillWidth, textWidth + 16f * d)
        val pillHeight = 24f * d
        val outerPad = (if (key.isSelected) 8f else 6f) * d

        val widthPx = (pillWidth + outerPad * 2f).roundToInt().coerceAtLeast(1)
        val heightPx = (pillHeight + outerPad * 2f).roundToInt().coerceAtLeast(1)

        val bitmap = Bitmap.createBitmap(widthPx, heightPx, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)

        val rect = RectF(
            outerPad,
            outerPad,
            outerPad + pillWidth,
            outerPad + pillHeight,
        )
        val cornerRadius = pillHeight / 2f

        // Selected halo ring
        if (key.isSelected) {
            val haloPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                this.style = Paint.Style.STROKE
                strokeWidth = 3.5f * d
                color = COLOR_SELECTED_HALO
            }
            val haloRect = RectF(rect).apply { inset(-2.5f * d, -2.5f * d) }
            canvas.drawRoundRect(haloRect, cornerRadius + 2.5f * d, cornerRadius + 2.5f * d, haloPaint)
        }

        // Subtle drop shadow for map legibility
        val shadowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            this.style = Paint.Style.FILL
            color = if (isLive) 0x45000000 else 0x26000000
        }
        val shadowRect = RectF(rect).apply { offset(0f, 1.5f * d) }
        canvas.drawRoundRect(shadowRect, cornerRadius, cornerRadius, shadowPaint)

        // Pill background fill: solid for LIVE_GPS, muted translucent for SCHEDULE_ESTIMATED
        val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            this.style = Paint.Style.FILL
            color = style.badgeColor.toArgb()
            alpha = if (isLive) 255 else 172
        }
        canvas.drawRoundRect(rect, cornerRadius, cornerRadius, fillPaint)

        // Border: solid crisp high-contrast border for LIVE_GPS, dashed border for SCHEDULE_ESTIMATED
        val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            this.style = Paint.Style.STROKE
            strokeWidth = (if (isLive) 2.2f else 1.8f) * d
            color = if (isLive) 0xFFFFFFFF.toInt() else 0xE6ECEFF1.toInt()
            if (!isLive) {
                pathEffect = DashPathEffect(floatArrayOf(4.5f * d, 3.0f * d), 0f)
            }
        }
        canvas.drawRoundRect(rect, cornerRadius, cornerRadius, borderPaint)

        // Centered crisp line number
        val fm = textPaint.fontMetrics
        val baseline = rect.centerY() - (fm.ascent + fm.descent) / 2f
        canvas.drawText(label, rect.centerX(), baseline, textPaint)

        // Top-left live telemetry green dot for LIVE_GPS
        if (isLive) {
            val liveDotRadius = 3.6f * d
            val liveDotX = rect.left + 3.5f * d
            val liveDotY = rect.top + 3.5f * d
            drawStatusDot(canvas, liveDotX, liveDotY, liveDotRadius, COLOR_LIVE_GREEN, d)
        }

        // Top-right delay status dot when live delay is known
        val delayDotColor = when (key.delayBucket) {
            DelayBucket.ON_TIME -> COLOR_LIVE_GREEN
            DelayBucket.DELAYED -> COLOR_DELAYED_RED
            DelayBucket.EARLY -> COLOR_EARLY_BLUE
            DelayBucket.SCHEDULED -> null
        }
        if (delayDotColor != null) {
            val dotRadius = 3.8f * d
            val dotX = rect.right - 3.2f * d
            val dotY = rect.top + 3.2f * d
            drawStatusDot(canvas, dotX, dotY, dotRadius, delayDotColor, d)
        }

        return bitmap
    }

    private fun drawStatusDot(
        canvas: Canvas,
        cx: Float,
        cy: Float,
        radius: Float,
        fillColor: Int,
        scaleDensity: Float,
    ) {
        val ringPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.FILL
            color = 0xFFFFFFFF.toInt()
        }
        val dotPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.FILL
            color = fillColor
        }
        canvas.drawCircle(cx, cy, radius + 1.1f * scaleDensity, ringPaint)
        canvas.drawCircle(cx, cy, radius, dotPaint)
    }

    /**
     * Renders an upward-pointing directional pointer centered on a generous square canvas so that
     * when rotated by `bearing` around the vehicle center, its tip protrudes cleanly past the badge edge.
     */
    private fun renderBearingArrow(isLive: Boolean): Bitmap {
        val sizePx = (52f * density).roundToInt().coerceAtLeast(1)
        val bitmap = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)

        val cx = sizePx / 2f
        val tipY = 2.5f * density
        val baseY = 12.5f * density
        val halfBase = 6.5f * density

        val arrowPath = Path().apply {
            moveTo(cx, tipY)
            lineTo(cx + halfBase, baseY)
            lineTo(cx, baseY - 2.2f * density)
            lineTo(cx - halfBase, baseY)
            close()
        }

        val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 2.0f * density
            strokeJoin = Paint.Join.ROUND
            color = 0xFFFFFFFF.toInt()
            alpha = if (isLive) 255 else 185
        }
        val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.FILL
            color = if (isLive) 0xFF1A1C1E.toInt() else 0xFF607D8B.toInt()
            alpha = if (isLive) 240 else 175
        }

        canvas.drawPath(arrowPath, strokePaint)
        canvas.drawPath(arrowPath, fillPaint)
        return bitmap
    }

    companion object {
        private const val MAX_CACHE_ENTRIES = 320
        private const val COLOR_LIVE_GREEN = 0xFF2E7D32.toInt()
        private const val COLOR_DELAYED_RED = 0xFFD84315.toInt()
        private const val COLOR_EARLY_BLUE = 0xFF1565C0.toInt()
        private const val COLOR_SELECTED_HALO = 0xFF0B57D0.toInt()
    }
}
