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
 * Key for zoom-revealed floating delay pill badges (`+2`, `-1`) rendered at the top-right corner
 * of delayed/early live vehicle pills when the user zooms in close (`zoom >= 14.5`).
 */
data class DelayBadgeKey(
    val delayMinutes: Int,
) {
    val label: String
        get() = if (delayMinutes > 0) "+$delayMinutes" else delayMinutes.toString()

    val iconId: String
        get() = if (delayMinutes > 0) "spoj_delay_p$delayMinutes" else "spoj_delay_m${-delayMinutes}"

    companion object {
        fun from(vehicle: VehiclePosition): DelayBadgeKey? {
            if (vehicle.source != VehiclePositionSource.LIVE_GPS) return null
            val sec = vehicle.delaySeconds ?: return null
            val minutes = (sec / 60.0).roundToInt().coerceIn(-9, 99)
            if (minutes == 0) return null
            return DelayBadgeKey(minutes)
        }

        fun iconIdFor(vehicle: VehiclePosition): String? = from(vehicle)?.iconId
    }
}

/**
 * Renders crisp, high-contrast transit vehicle pill markers onto cached Android [Bitmap]s:
 * - Transport mode color from [TransportModeStyles]
 * - Crisp bold line short name
 * - Clear visual distinction between [VehiclePositionSource.LIVE_GPS] (solid high-contrast white
 *   border) and [VehiclePositionSource.SCHEDULE_ESTIMATED] (muted translucent fill + dashed border).
 * - Optional compact delay badge (`+2`, `-1`) via [getOrRenderDelayBadge] shown by MapLibre only
 *   at street-level zoom (`zoom >= 14.5`) so wide map views remain clutter-free.
 *
 * Directional bearing is rendered by a companion rotated arrow layer ([renderBearingArrow]) so
 * line numbers remain upright and readable at all compass headings.
 */
class VehicleMarkerRenderer(
    private val density: Float = 2f,
) {
    private val cache = object : LinkedHashMap<VehicleMarkerKey, Bitmap>(64, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<VehicleMarkerKey, Bitmap>?): Boolean =
            size > MAX_CACHE_ENTRIES
    }
    private val delayBadgeCache = LinkedHashMap<Int, Bitmap>(24, 0.75f, true)
    private var liveArrowBitmap: Bitmap? = null
    private var estimatedArrowBitmap: Bitmap? = null
    private var routeChevronBitmap: Bitmap? = null

    // Reusable drawing primitives to avoid allocating 9+ Paint/RectF objects per rendered badge
    private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        typeface = BOLD_TYPEFACE
        textAlign = Paint.Align.CENTER
    }
    private val haloPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        color = COLOR_SELECTED_HALO
    }
    private val shadowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
    }
    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
    }
    private val outerContourPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
    }
    private val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
    }
    private val dotOuterPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = 0xAA0F172A.toInt()
    }
    private val dotRingPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = 0xFFFFFFFF.toInt()
    }
    private val dotFillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
    }
    private val pillRect = RectF()
    private val haloRect = RectF()
    private val shadowRect = RectF()
    private val stdEstimatedDash = DashPathEffect(floatArrayOf(5.0f * density, 3.2f * density), 0f)
    private val selEstimatedDash = DashPathEffect(floatArrayOf(5.0f * density * 1.16f, 3.2f * density * 1.16f), 0f)

    @Synchronized
    fun getOrRender(key: VehicleMarkerKey): Bitmap {
        cache[key]?.takeIf { !it.isRecycled }?.let { return it }
        val bitmap = renderVehicleBadge(key)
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

    fun getOrRenderRouteChevron(): Bitmap {
        return routeChevronBitmap?.takeIf { !it.isRecycled } ?: renderRouteChevron().also {
            routeChevronBitmap = it
        }
    }

    @Synchronized
    fun getOrRenderDelayBadge(delayMinutes: Int): Bitmap {
        val clamped = delayMinutes.coerceIn(-9, 99)
        delayBadgeCache[clamped]?.takeIf { !it.isRecycled }?.let { return it }
        val bitmap = renderDelayBadge(clamped)
        delayBadgeCache[clamped] = bitmap
        return bitmap
    }

    @Synchronized
    fun clear() {
        cache.values.forEach { if (!it.isRecycled) it.recycle() }
        cache.clear()
        delayBadgeCache.values.forEach { if (!it.isRecycled) it.recycle() }
        delayBadgeCache.clear()
        liveArrowBitmap?.takeIf { !it.isRecycled }?.recycle()
        liveArrowBitmap = null
        estimatedArrowBitmap?.takeIf { !it.isRecycled }?.recycle()
        estimatedArrowBitmap = null
        routeChevronBitmap?.takeIf { !it.isRecycled }?.recycle()
        routeChevronBitmap = null
    }

    private fun renderVehicleBadge(key: VehicleMarkerKey): Bitmap {
        val style = TransportModeStyles.resolve(
            routeType = key.routeType,
            routeShortName = key.routeShortName,
        )
        val isLive = key.source == VehiclePositionSource.LIVE_GPS
        val label = key.routeShortName.take(6)

        val scale = if (key.isSelected) 1.16f else 1.0f
        val d = density * scale

        textPaint.color = style.onBadgeColor.toArgb()
        textPaint.textSize = 15.5f * d
        textPaint.alpha = if (isLive) 255 else 240

        val textWidth = textPaint.measureText(label)
        val minPillWidth = 42f * d
        val pillWidth = maxOf(minPillWidth, textWidth + 20f * d)
        val pillHeight = 30f * d
        val outerPad = (if (key.isSelected) 10f else 7f) * d

        val widthPx = (pillWidth + outerPad * 2f).roundToInt().coerceAtLeast(1)
        val heightPx = (pillHeight + outerPad * 2f).roundToInt().coerceAtLeast(1)

        val bitmap = Bitmap.createBitmap(widthPx, heightPx, Bitmap.Config.ARGB_8888).apply {
            density = (this@VehicleMarkerRenderer.density * 160f).roundToInt().coerceAtLeast(160)
        }
        val canvas = Canvas(bitmap)

        pillRect.set(outerPad, outerPad, outerPad + pillWidth, outerPad + pillHeight)
        val cornerRadius = pillHeight / 2f

        // Selected halo ring
        if (key.isSelected) {
            haloPaint.strokeWidth = 4.0f * d
            haloRect.set(pillRect)
            haloRect.inset(-3.2f * d, -3.2f * d)
            canvas.drawRoundRect(haloRect, cornerRadius + 3.2f * d, cornerRadius + 3.2f * d, haloPaint)
        }

        // High-contrast drop shadow for crisp visibility on light vector maps
        shadowPaint.color = if (isLive) 0x66000000 else 0x38000000
        shadowRect.set(pillRect)
        shadowRect.inset(-1.0f * d, -1.0f * d)
        shadowRect.offset(0f, 2.2f * d)
        canvas.drawRoundRect(shadowRect, cornerRadius + 1.0f * d, cornerRadius + 1.0f * d, shadowPaint)

        // Pill background fill: full vivid saturation for LIVE_GPS, distinct semi-opaque for SCHEDULE_ESTIMATED
        fillPaint.color = style.badgeColor.toArgb()
        fillPaint.alpha = if (isLive) 255 else 210
        canvas.drawRoundRect(pillRect, cornerRadius, cornerRadius, fillPaint)

        // Outer dark hairline contour so white border never vanishes against light streets/buildings
        outerContourPaint.strokeWidth = (if (isLive) 4.4f else 3.4f) * d
        outerContourPaint.color = if (isLive) 0xCC0F172A.toInt() else 0x88334155.toInt()
        canvas.drawRoundRect(pillRect, cornerRadius, cornerRadius, outerContourPaint)

        // Crisp thick white inner border (solid for LIVE_GPS, dashed for SCHEDULE_ESTIMATED)
        borderPaint.strokeWidth = (if (isLive) 2.8f else 2.2f) * d
        borderPaint.color = if (isLive) 0xFFFFFFFF.toInt() else 0xF0F1F5F9.toInt()
        borderPaint.pathEffect = when {
            isLive -> null
            key.isSelected -> selEstimatedDash
            else -> stdEstimatedDash
        }
        canvas.drawRoundRect(pillRect, cornerRadius, cornerRadius, borderPaint)

        // Centered crisp bold line number
        val fm = textPaint.fontMetrics
        val baseline = pillRect.centerY() - (fm.ascent + fm.descent) / 2f
        canvas.drawText(label, pillRect.centerX(), baseline, textPaint)

        return bitmap
    }

    /**
     * Renders a compact floating delay pill (`+2` in red or `-1` in blue) displayed at the
     * top-right corner of delayed/early live vehicles when zoomed in close (`zoom >= 14.5`).
     */
    private fun renderDelayBadge(delayMinutes: Int): Bitmap {
        val d = density
        val label = if (delayMinutes > 0) "+$delayMinutes" else delayMinutes.toString()
        val bgColor = if (delayMinutes > 0) COLOR_DELAYED_RED else COLOR_EARLY_BLUE

        textPaint.color = 0xFFFFFFFF.toInt()
        textPaint.alpha = 255
        textPaint.textSize = 11.0f * d

        val textWidth = textPaint.measureText(label)
        val pillWidth = maxOf(24f * d, textWidth + 10f * d)
        val pillHeight = 18f * d
        val pad = 3.5f * d

        val widthPx = (pillWidth + pad * 2f).roundToInt().coerceAtLeast(1)
        val heightPx = (pillHeight + pad * 2f).roundToInt().coerceAtLeast(1)
        val bitmap = Bitmap.createBitmap(widthPx, heightPx, Bitmap.Config.ARGB_8888).apply {
            density = (this@VehicleMarkerRenderer.density * 160f).roundToInt().coerceAtLeast(160)
        }
        val canvas = Canvas(bitmap)
        val radius = pillHeight / 2f
        pillRect.set(pad, pad, pad + pillWidth, pad + pillHeight)

        // Subtle dark outer halo + crisp white border so badge pops cleanly over the bus pill
        outerContourPaint.strokeWidth = 3.2f * d
        outerContourPaint.color = 0x990F172A.toInt()
        canvas.drawRoundRect(pillRect, radius, radius, outerContourPaint)

        fillPaint.color = bgColor
        fillPaint.alpha = 255
        canvas.drawRoundRect(pillRect, radius, radius, fillPaint)

        borderPaint.strokeWidth = 1.8f * d
        borderPaint.color = 0xFFFFFFFF.toInt()
        borderPaint.pathEffect = null
        canvas.drawRoundRect(pillRect, radius, radius, borderPaint)

        val fm = textPaint.fontMetrics
        val baseline = pillRect.centerY() - (fm.ascent + fm.descent) / 2f
        canvas.drawText(label, pillRect.centerX(), baseline, textPaint)

        return bitmap
    }

    /**
     * Renders a large, high-contrast upward-pointing directional pointer on a generous 96dp square
     * canvas so that when rotated by `bearing` around the vehicle center, the entire pointer sits
     * cleanly outside even 3-digit vehicle pills at all 360° headings (including East/West).
     */
    private fun renderBearingArrow(isLive: Boolean): Bitmap {
        val sizePx = (96f * density).roundToInt().coerceAtLeast(1)
        val bitmap = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888).apply {
            density = (this@VehicleMarkerRenderer.density * 160f).roundToInt().coerceAtLeast(160)
        }
        val canvas = Canvas(bitmap)

        val cx = sizePx / 2f
        val tipY = 2.5f * density
        val baseY = 21.5f * density
        val notchY = 17.5f * density
        val halfBase = 11.5f * density

        val arrowPath = Path().apply {
            moveTo(cx, tipY)
            lineTo(cx + halfBase, baseY)
            lineTo(cx, notchY)
            lineTo(cx - halfBase, baseY)
            close()
        }

        // Soft drop shadow for the arrow
        val shadowPath = Path(arrowPath).apply { offset(0f, 1.8f * density) }
        val shadowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.FILL
            color = if (isLive) 0x55000000 else 0x33000000
        }
        canvas.drawPath(shadowPath, shadowPaint)

        // Thick crisp white halo so the dark pointer stands out on every map surface
        val haloPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 4.2f * density
            strokeJoin = Paint.Join.ROUND
            color = 0xFFFFFFFF.toInt()
            alpha = if (isLive) 255 else 210
        }
        canvas.drawPath(arrowPath, haloPaint)

        // Bold high-contrast arrow body
        val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.FILL
            color = if (isLive) 0xFF0F172A.toInt() else 0xFF475569.toInt()
            alpha = if (isLive) 255 else 210
        }
        canvas.drawPath(arrowPath, fillPaint)

        // Bright inner chevron accent pointing to the tip for instant directional readability
        val innerChevron = Path().apply {
            moveTo(cx, tipY + 4.8f * density)
            lineTo(cx + halfBase * 0.48f, notchY - 1.5f * density)
            lineTo(cx, notchY - 3.6f * density)
            lineTo(cx - halfBase * 0.48f, notchY - 1.5f * density)
            close()
        }
        val accentPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.FILL
            color = if (isLive) 0xFF38BDF8.toInt() else 0xFFE2E8F0.toInt()
        }
        canvas.drawPath(innerChevron, accentPaint)

        return bitmap
    }

    /**
     * Renders a crisp right-pointing directional chevron (`›`) placed along MapLibre's
     * `SYMBOL_PLACEMENT_LINE` route layer so travel direction is clear along every turn.
     */
    private fun renderRouteChevron(): Bitmap {
        val w = (16f * density).roundToInt().coerceAtLeast(1)
        val h = (16f * density).roundToInt().coerceAtLeast(1)
        val bitmap = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888).apply {
            density = (this@VehicleMarkerRenderer.density * 160f).roundToInt().coerceAtLeast(160)
        }
        val canvas = Canvas(bitmap)

        val chevron = Path().apply {
            moveTo(5.0f * density, 3.2f * density)
            lineTo(11.5f * density, 8.0f * density)
            lineTo(5.0f * density, 12.8f * density)
        }
        val outlinePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 3.8f * density
            strokeCap = Paint.Cap.ROUND
            strokeJoin = Paint.Join.ROUND
            color = 0x660F172A
        }
        val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 2.2f * density
            strokeCap = Paint.Cap.ROUND
            strokeJoin = Paint.Join.ROUND
            color = 0xFFFFFFFF.toInt()
        }
        canvas.drawPath(chevron, outlinePaint)
        canvas.drawPath(chevron, fillPaint)
        return bitmap
    }

    companion object {
        private const val MAX_CACHE_ENTRIES = 320
        private const val COLOR_LIVE_GREEN = 0xFF2E7D32.toInt()
        private const val COLOR_DELAYED_RED = 0xFFD84315.toInt()
        private const val COLOR_EARLY_BLUE = 0xFF1565C0.toInt()
        private const val COLOR_SELECTED_HALO = 0xFF0B57D0.toInt()
        private val BOLD_TYPEFACE: Typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
    }
}
