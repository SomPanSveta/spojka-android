package dev.spojka.transit.feature.regions

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.CenterFocusStrong
import androidx.compose.material.icons.rounded.Map
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.spojka.transit.core.ui.theme.ContrastUtils
import java.util.Locale
import kotlin.math.hypot
import kotlin.math.roundToInt

private const val MIN_SCHEMA_ZOOM = 1f
private const val MAX_SCHEMA_ZOOM = 3.5f
private const val ZOOM_STEP = 0.5f

/**
 * Interactive 100% offline vector transit network schemas screen.
 * Auto-selects the schema matching [activeRegionId], supports smooth pinch-to-zoom (`1f..3.5f`),
 * pan, double-tap reset, 48dp accessible zoom controls, and a WCAG 2.1 AA high-contrast legend.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun OfflineSchemasScreen(
    activeRegionId: String? = null,
    languageTag: String = Locale.getDefault().language,
    onBack: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    val schemas = TransitSchemasCatalog.allSchemas
    var selectedSchemaId by rememberSaveable(activeRegionId) {
        mutableStateOf(TransitSchemasCatalog.defaultSchemaForRegion(activeRegionId).id)
    }
    val activeSchema = remember(selectedSchemaId) {
        TransitSchemasCatalog.findById(selectedSchemaId) ?: schemas.first()
    }

    var scale by remember(activeSchema.id) { mutableFloatStateOf(MIN_SCHEMA_ZOOM) }
    var panOffset by remember(activeSchema.id) { mutableStateOf(Offset.Zero) }
    var canvasSize by remember { mutableStateOf(IntSize.Zero) }

    fun clampOffset(candidate: Offset, targetScale: Float, size: IntSize): Offset {
        if (targetScale <= MIN_SCHEMA_ZOOM || size.width <= 0 || size.height <= 0) {
            return Offset.Zero
        }
        val maxX = ((size.width * (targetScale - 1f)) / 2f).coerceAtLeast(0f)
        val maxY = ((size.height * (targetScale - 1f)) / 2f).coerceAtLeast(0f)
        return Offset(
            x = candidate.x.coerceIn(-maxX, maxX),
            y = candidate.y.coerceIn(-maxY, maxY),
        )
    }

    fun updateZoom(newScale: Float) {
        val clamped = newScale.coerceIn(MIN_SCHEMA_ZOOM, MAX_SCHEMA_ZOOM)
        scale = clamped
        panOffset = clampOffset(panOffset, clamped, canvasSize)
    }

    fun resetViewport() {
        scale = MIN_SCHEMA_ZOOM
        panOffset = Offset.Zero
    }

    LaunchedEffect(activeSchema.id) {
        resetViewport()
    }

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        // Header row
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                if (onBack != null) {
                    IconButton(
                        onClick = onBack,
                        modifier = Modifier.size(48.dp),
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = stringResource(R.string.schemas_back),
                        )
                    }
                } else {
                    Icon(
                        imageVector = Icons.Rounded.Map,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(26.dp),
                    )
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = stringResource(R.string.schemas_screen_title),
                        style = MaterialTheme.typography.headlineSmall,
                        modifier = Modifier.semantics { heading() },
                    )
                    Text(
                        text = stringResource(R.string.schemas_offline_badge),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary,
                    )
                }
            }
        }

        // Horizontal Material 3 selector chips for all 5 networks
        item {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                schemas.forEach { schema ->
                    FilterChip(
                        selected = schema.id == activeSchema.id,
                        onClick = { selectedSchemaId = schema.id },
                        label = {
                            Text(
                                text = schema.shortTitle.forLocale(languageTag),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        },
                    )
                }
            }
        }

        // Active schema title & subtitle
        item {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    text = activeSchema.title.forLocale(languageTag),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.semantics { heading() },
                )
                Text(
                    text = activeSchema.subtitle.forLocale(languageTag),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }

        // Interactive vector schematic Canvas card
        item {
            val canvasA11y = stringResource(
                R.string.schemas_canvas_description,
                activeSchema.title.forLocale(languageTag),
            )
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(18.dp),
                colors = CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.surface,
                ),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 340.dp, max = 440.dp)
                        .height(380.dp)
                        .clipToBounds()
                        .background(MaterialTheme.colorScheme.surface)
                        .onSizeChanged { newSize ->
                            canvasSize = newSize
                            panOffset = clampOffset(panOffset, scale, newSize)
                        }
                        .semantics { contentDescription = canvasA11y },
                ) {
                    TransitSchemaCanvas(
                        schema = activeSchema,
                        languageTag = languageTag,
                        scale = scale,
                        panOffset = panOffset,
                        onGestureTransform = { panDelta, zoomFactor ->
                            val nextScale = (scale * zoomFactor).coerceIn(MIN_SCHEMA_ZOOM, MAX_SCHEMA_ZOOM)
                            val nextOffset = clampOffset(
                                candidate = panOffset + panDelta,
                                targetScale = nextScale,
                                size = canvasSize,
                            )
                            scale = nextScale
                            panOffset = nextOffset
                        },
                        onDoubleTapReset = { resetViewport() },
                        modifier = Modifier.fillMaxSize(),
                    )

                    // Top-start zoom level & double-tap hint pill
                    Surface(
                        modifier = Modifier
                            .align(Alignment.TopStart)
                            .padding(10.dp),
                        shape = RoundedCornerShape(10.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.92f),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    ) {
                        val zoomPct = (scale * 100f).roundToInt()
                        Text(
                            text = if (scale > MIN_SCHEMA_ZOOM + 0.02f) {
                                stringResource(R.string.schemas_zoom_percent, zoomPct)
                            } else {
                                stringResource(R.string.schemas_gesture_hint)
                            },
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                        )
                    }

                    // Bottom-end accessible 48dp zoom +/- & reset controls
                    Surface(
                        modifier = Modifier
                            .align(Alignment.BottomEnd)
                            .padding(10.dp),
                        shape = RoundedCornerShape(14.dp),
                        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.94f),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                        shadowElevation = 2.dp,
                    ) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            IconButton(
                                onClick = { updateZoom(scale + ZOOM_STEP) },
                                enabled = scale < MAX_SCHEMA_ZOOM - 0.01f,
                                modifier = Modifier.size(48.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Add,
                                    contentDescription = stringResource(R.string.schemas_zoom_in),
                                )
                            }
                            IconButton(
                                onClick = { updateZoom(scale - ZOOM_STEP) },
                                enabled = scale > MIN_SCHEMA_ZOOM + 0.01f,
                                modifier = Modifier.size(48.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Remove,
                                    contentDescription = stringResource(R.string.schemas_zoom_out),
                                )
                            }
                            IconButton(
                                onClick = { resetViewport() },
                                enabled = scale > MIN_SCHEMA_ZOOM + 0.01f || panOffset != Offset.Zero,
                                modifier = Modifier.size(48.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.CenterFocusStrong,
                                    contentDescription = stringResource(R.string.schemas_zoom_reset),
                                )
                            }
                        }
                    }
                }
            }
        }

        // Info note card (airport connections, night hub timing, etc.)
        item {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(12.dp),
                color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.55f),
            ) {
                Text(
                    text = activeSchema.footerNote.forLocale(languageTag),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSecondaryContainer,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                )
            }
        }

        // Legend heading
        item {
            Text(
                text = stringResource(R.string.schemas_legend_title),
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.semantics { heading() },
            )
        }

        // Crisp high-contrast line legend entries
        items(activeSchema.lines, key = { "${activeSchema.id}_${it.id}" }) { line ->
            SchemaLineLegendRow(
                line = line,
                languageTag = languageTag,
            )
        }

        // Notable hub notes (e.g. Airport transfers / Night hub)
        val annotatedStations = activeSchema.stations.filter { it.note != null }
        if (annotatedStations.isNotEmpty()) {
            item {
                Spacer(Modifier.height(4.dp))
                Text(
                    text = stringResource(R.string.schemas_key_hubs_title),
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.semantics { heading() },
                )
                Spacer(Modifier.height(6.dp))
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    annotatedStations.forEach { station ->
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = MaterialTheme.colorScheme.surfaceVariant,
                        ) {
                            Text(
                                text = "${station.name}: ${station.note?.forLocale(languageTag).orEmpty()}",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SchemaLineLegendRow(
    line: SchemaLine,
    languageTag: String,
) {
    val badgeBg = Color(line.colorHex)
    val badgeFg = ContrastUtils.accessibleOnColor(background = badgeBg)

    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Surface(
                shape = RoundedCornerShape(8.dp),
                color = badgeBg,
            ) {
                Text(
                    text = line.code,
                    color = badgeFg,
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                )
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = line.description.forLocale(languageTag),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                line.intervalNote?.let { interval ->
                    Text(
                        text = stringResource(
                            R.string.schemas_line_interval,
                            interval.forLocale(languageTag),
                        ),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}

@Composable
private fun TransitSchemaCanvas(
    schema: TransitSchemaDefinition,
    languageTag: String,
    scale: Float,
    panOffset: Offset,
    onGestureTransform: (pan: Offset, zoom: Float) -> Unit,
    onDoubleTapReset: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val textMeasurer = rememberTextMeasurer()
    val surfaceColor = MaterialTheme.colorScheme.surface
    val onSurfaceColor = MaterialTheme.colorScheme.onSurface
    val gridColor = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.28f)
    val hubFillColor = MaterialTheme.colorScheme.surface
    val hubRingColor = MaterialTheme.colorScheme.onSurface
    val stationMap = remember(schema) { schema.stations.associateBy { it.id } }
    val lineMap = remember(schema) { schema.lines.associateBy { it.id } }

    Canvas(
        modifier = modifier
            .pointerInput(schema.id) {
                detectTransformGestures { _, pan, zoom, _ ->
                    onGestureTransform(pan, zoom)
                }
            }
            .pointerInput(schema.id) {
                detectTapGestures(
                    onDoubleTap = { onDoubleTapReset() },
                )
            },
    ) {
        val w = size.width
        val h = size.height
        if (w <= 0f || h <= 0f) return@Canvas

        val center = Offset(w / 2f, h / 2f)

        fun mapPoint(nx: Float, ny: Float): Offset {
            val base = Offset(nx * w, ny * h)
            return Offset(
                x = (base.x - center.x) * scale + center.x + panOffset.x,
                y = (base.y - center.y) * scale + center.y + panOffset.y,
            )
        }

        // Subtle schematic grid
        val gridSteps = 6
        for (i in 1 until gridSteps) {
            val t = i.toFloat() / gridSteps
            val vStart = mapPoint(t, 0f)
            val vEnd = mapPoint(t, 1f)
            drawLine(gridColor, vStart, vEnd, strokeWidth = 1.dp.toPx())
            val hStart = mapPoint(0f, t)
            val hEnd = mapPoint(1f, t)
            drawLine(gridColor, hStart, hEnd, strokeWidth = 1.dp.toPx())
        }

        val strokeWidthPx = (4.2f * (0.75f + 0.25f * scale)).dp.toPx()
        val parallelGapPx = (4.6f * (0.75f + 0.25f * scale)).dp.toPx()

        // 1. Draw transit line segments with crisp round caps & parallel corridor offsets
        schema.segments.forEach { segment ->
            val from = stationMap[segment.fromStationId] ?: return@forEach
            val to = stationMap[segment.toStationId] ?: return@forEach
            val line = lineMap[segment.lineId] ?: return@forEach

            val rawPoints = buildList {
                add(mapPoint(from.x, from.y))
                segment.viaPoints.forEach { (vx, vy) -> add(mapPoint(vx, vy)) }
                add(mapPoint(to.x, to.y))
            }

            val shiftedPoints = if (segment.offsetIndex != 0 && rawPoints.size >= 2) {
                val start = rawPoints.first()
                val end = rawPoints.last()
                val dx = end.x - start.x
                val dy = end.y - start.y
                val len = hypot(dx, dy).coerceAtLeast(1f)
                val perpX = -dy / len
                val perpY = dx / len
                val shift = segment.offsetIndex * parallelGapPx
                rawPoints.map { pt -> Offset(pt.x + perpX * shift, pt.y + perpY * shift) }
            } else {
                rawPoints
            }

            val path = Path().apply {
                moveTo(shiftedPoints.first().x, shiftedPoints.first().y)
                for (i in 1 until shiftedPoints.size) {
                    lineTo(shiftedPoints[i].x, shiftedPoints[i].y)
                }
            }

            drawPath(
                path = path,
                color = Color(line.colorHex),
                style = Stroke(
                    width = strokeWidthPx,
                    cap = StrokeCap.Round,
                    join = StrokeJoin.Round,
                    pathEffect = if (line.dashed) {
                        PathEffect.dashPathEffect(floatArrayOf(12f, 8f), 0f)
                    } else {
                        null
                    },
                ),
            )
        }

        // 2. Draw station nodes (ringed transfer hubs, bold termini, standard stops)
        val hubRadius = (7.2f * (0.8f + 0.2f * scale)).dp.toPx()
        val terminusRadius = (5.8f * (0.8f + 0.2f * scale)).dp.toPx()
        val stopRadius = (4.2f * (0.8f + 0.2f * scale)).dp.toPx()

        schema.stations.forEach { station ->
            val pos = mapPoint(station.x, station.y)
            val primaryLineColor = station.lineCodes.firstOrNull()?.let { code ->
                schema.lines.firstOrNull { it.code == code }?.colorHex?.let { Color(it) }
            } ?: hubRingColor

            when {
                station.isHub -> {
                    drawCircle(
                        color = hubRingColor,
                        radius = hubRadius + 1.5.dp.toPx(),
                        center = pos,
                    )
                    drawCircle(
                        color = hubFillColor,
                        radius = hubRadius - 1.2.dp.toPx(),
                        center = pos,
                    )
                    drawCircle(
                        color = primaryLineColor,
                        radius = (hubRadius * 0.36f).coerceAtLeast(2.dp.toPx()),
                        center = pos,
                    )
                }
                station.isTerminus -> {
                    drawCircle(
                        color = surfaceColor,
                        radius = terminusRadius + 2.dp.toPx(),
                        center = pos,
                    )
                    drawCircle(
                        color = primaryLineColor,
                        radius = terminusRadius,
                        center = pos,
                    )
                }
                else -> {
                    drawCircle(
                        color = primaryLineColor,
                        radius = stopRadius + 1.dp.toPx(),
                        center = pos,
                    )
                    drawCircle(
                        color = surfaceColor,
                        radius = stopRadius - 1.2.dp.toPx(),
                        center = pos,
                    )
                }
            }
        }

        // 3. Draw crisp vector labels with WCAG-safe surface halo pills
        val baseFontSp = (9.5f + (scale - 1f) * 1.4f).coerceIn(9.5f, 13f)
        schema.stations.forEach { station ->
            val pos = mapPoint(station.x, station.y)
            val labelText = if (station.isTerminus && station.lineCodes.size == 1 && schema.id == TransitSchemasCatalog.SCHEMA_BRNO_NIGHT) {
                "${station.lineCodes.first()} ${station.name}"
            } else {
                station.name
            }
            val labelStyle = TextStyle(
                color = onSurfaceColor,
                fontSize = baseFontSp.sp,
                fontWeight = if (station.isHub || station.isTerminus) FontWeight.Bold else FontWeight.Medium,
            )
            drawStationLabel(
                textMeasurer = textMeasurer,
                text = labelText,
                style = labelStyle,
                anchor = pos,
                alignment = station.labelAlignment,
                nodeRadius = if (station.isHub) hubRadius else terminusRadius,
                haloColor = surfaceColor.copy(alpha = 0.90f),
            )
        }
    }
}

private fun DrawScope.drawStationLabel(
    textMeasurer: TextMeasurer,
    text: String,
    style: TextStyle,
    anchor: Offset,
    alignment: SchemaLabelAlignment,
    nodeRadius: Float,
    haloColor: Color,
) {
    val layout = textMeasurer.measure(text = text, style = style)
    val tw = layout.size.width.toFloat()
    val th = layout.size.height.toFloat()
    val gap = nodeRadius + 4.dp.toPx()
    val padX = 3.dp.toPx()
    val padY = 1.5.dp.toPx()

    val rawTopLeft = when (alignment) {
        SchemaLabelAlignment.TOP -> Offset(anchor.x - tw / 2f, anchor.y - gap - th)
        SchemaLabelAlignment.BOTTOM -> Offset(anchor.x - tw / 2f, anchor.y + gap)
        SchemaLabelAlignment.LEFT -> Offset(anchor.x - gap - tw, anchor.y - th / 2f)
        SchemaLabelAlignment.RIGHT -> Offset(anchor.x + gap, anchor.y - th / 2f)
        SchemaLabelAlignment.TOP_LEFT -> Offset(anchor.x - gap * 0.7f - tw, anchor.y - gap * 0.7f - th)
        SchemaLabelAlignment.TOP_RIGHT -> Offset(anchor.x + gap * 0.7f, anchor.y - gap * 0.7f - th)
        SchemaLabelAlignment.BOTTOM_LEFT -> Offset(anchor.x - gap * 0.7f - tw, anchor.y + gap * 0.7f)
        SchemaLabelAlignment.BOTTOM_RIGHT -> Offset(anchor.x + gap * 0.7f, anchor.y + gap * 0.7f)
    }

    val clampedX = rawTopLeft.x.coerceIn(padX, (size.width - tw - padX).coerceAtLeast(padX))
    val clampedY = rawTopLeft.y.coerceIn(padY, (size.height - th - padY).coerceAtLeast(padY))
    val topLeft = Offset(clampedX, clampedY)

    drawRoundRect(
        color = haloColor,
        topLeft = Offset(topLeft.x - padX, topLeft.y - padY),
        size = Size(tw + padX * 2f, th + padY * 2f),
        cornerRadius = CornerRadius(4.dp.toPx(), 4.dp.toPx()),
    )

    drawText(
        textLayoutResult = layout,
        topLeft = topLeft,
    )
}
