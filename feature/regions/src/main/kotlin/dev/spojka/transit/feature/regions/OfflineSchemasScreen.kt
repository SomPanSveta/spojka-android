package dev.spojka.transit.feature.regions

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color as AndroidColor
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.CenterFocusStrong
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.CloudDownload
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.util.Locale
import kotlin.math.roundToInt

private sealed interface PdfSchemaUiState {
    data object Loading : PdfSchemaUiState
    data class Ready(
        val bitmap: Bitmap,
        val imageBitmap: ImageBitmap,
        val pageCount: Int,
        val currentPage: Int,
        val fileSizeBytes: Long,
    ) : PdfSchemaUiState
    data class Error(val message: String) : PdfSchemaUiState
    data object Deleted : PdfSchemaUiState
}

/**
 * Interactive Offline Official PDF Schematic Viewer.
 *
 * Downloads official carrier PDF maps (DPMB, IDS JMK, PID, DPB) on first open, caches them
 * permanently in app storage (`filesDir/offline_schemas/`), and renders high-resolution bitmaps
 * natively via Android [PdfRenderer] with smooth pinch-to-zoom (1×–8×), panning, and double-tap zoom.
 */
@Composable
fun OfflineSchemasScreen(
    activeRegionId: String? = null,
    languageTag: String = Locale.getDefault().language,
    onBack: () -> Unit = {},
    showBackButton: Boolean = true,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()
    val localeTag = languageTag.ifBlank { Locale.getDefault().language }
    val schemas = remember(activeRegionId) { TransitSchemasCatalog.orderedForRegion(activeRegionId) }
    var selectedSchemaId by rememberSaveable(activeRegionId) {
        mutableStateOf(TransitSchemasCatalog.defaultSchemaForRegion(activeRegionId).id)
    }
    val selectedSchema = remember(selectedSchemaId, schemas) {
        TransitSchemasCatalog.findById(selectedSchemaId) ?: schemas.first()
    }

    var cacheVersion by remember { mutableIntStateOf(0) }
    var cachedIds by remember(cacheVersion) {
        mutableStateOf(
            schemas.mapNotNull { schema ->
                schema.id.takeIf { schemaCacheFile(context, schema.id).length() > 1_024L }
            }.toSet()
        )
    }

    var currentPage by remember(selectedSchema.id) { mutableIntStateOf(0) }
    var reloadNonce by remember(selectedSchema.id) { mutableIntStateOf(0) }
    var forceRedownload by remember(selectedSchema.id) { mutableStateOf(false) }
    var uiState by remember(selectedSchema.id) { mutableStateOf<PdfSchemaUiState>(PdfSchemaUiState.Loading) }

    var zoom by remember(selectedSchema.id, currentPage) { mutableFloatStateOf(1f) }
    var panOffset by remember(selectedSchema.id, currentPage) { mutableStateOf(Offset.Zero) }
    var viewportSize by remember { mutableStateOf(IntSize.Zero) }

    // Recycle previous rendered bitmap cleanly when replaced or when leaving the screen
    DisposableEffect(uiState) {
        val bitmapToRecycle = (uiState as? PdfSchemaUiState.Ready)?.bitmap
        onDispose {
            if (bitmapToRecycle != null && !bitmapToRecycle.isRecycled) {
                bitmapToRecycle.recycle()
            }
        }
    }

    LaunchedEffect(selectedSchema.id, currentPage, reloadNonce) {
        uiState = PdfSchemaUiState.Loading
        val shouldDownload = forceRedownload
        forceRedownload = false
        val targetFile = schemaCacheFile(context, selectedSchema.id)

        val result = withContext(Dispatchers.IO) {
            runCatching {
                if (shouldDownload || !isValidCachedPdf(targetFile)) {
                    downloadOfficialPdf(selectedSchema.pdfUrl, targetFile)
                }
                renderPdfPageHighRes(
                    pdfFile = targetFile,
                    pageIndex = currentPage,
                    maxDimensionPx = MAX_PDF_RENDER_PX,
                )
            }
        }

        result.fold(
            onSuccess = { rendered ->
                cacheVersion++
                uiState = PdfSchemaUiState.Ready(
                    bitmap = rendered.bitmap,
                    imageBitmap = rendered.bitmap.asImageBitmap(),
                    pageCount = rendered.pageCount,
                    currentPage = rendered.pageIndex,
                    fileSizeBytes = targetFile.length(),
                )
            },
            onFailure = { err ->
                uiState = PdfSchemaUiState.Error(
                    err.message?.takeIf { it.isNotBlank() }
                        ?: context.getString(R.string.schemas_download_error_fallback),
                )
            },
        )
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
    ) {
        // Top Header Bar
        Surface(
            tonalElevation = 2.dp,
            color = MaterialTheme.colorScheme.surface,
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 8.dp),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(
                            start = if (showBackButton) 8.dp else 16.dp,
                            end = 8.dp,
                            top = 6.dp,
                            bottom = 6.dp,
                        ),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (showBackButton) {
                        IconButton(onClick = onBack) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                                contentDescription = stringResource(R.string.schemas_back),
                            )
                        }
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = stringResource(R.string.schemas_screen_title),
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.semantics { heading() },
                        )
                        val isCached = selectedSchema.id in cachedIds
                        Text(
                            text = if (isCached) {
                                stringResource(
                                    R.string.schemas_cached_subtitle,
                                    selectedSchema.carrierAttribution,
                                )
                            } else {
                                stringResource(
                                    R.string.schemas_official_subtitle,
                                    selectedSchema.carrierAttribution,
                                    selectedSchema.approximateSizeLabel,
                                )
                            },
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.primary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    IconButton(
                        onClick = {
                            forceRedownload = true
                            reloadNonce++
                        },
                        enabled = uiState !is PdfSchemaUiState.Loading,
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Refresh,
                            contentDescription = stringResource(R.string.schemas_refresh_pdf),
                        )
                    }
                    if (selectedSchema.id in cachedIds) {
                        IconButton(
                            onClick = {
                                coroutineScope.launch {
                                    withContext(Dispatchers.IO) {
                                        schemaCacheFile(context, selectedSchema.id).delete()
                                    }
                                    cacheVersion++
                                    forceRedownload = false
                                    uiState = PdfSchemaUiState.Deleted
                                }
                            },
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.DeleteOutline,
                                contentDescription = stringResource(R.string.schemas_delete_pdf),
                            )
                        }
                    }
                }

                // Official Schema Selector Chips
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState())
                        .padding(horizontal = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    schemas.forEach { schema ->
                        val isSelected = schema.id == selectedSchema.id
                        val isOfflineReady = schema.id in cachedIds
                        FilterChip(
                            selected = isSelected,
                            onClick = {
                                if (selectedSchemaId != schema.id) {
                                    selectedSchemaId = schema.id
                                    currentPage = 0
                                }
                            },
                            label = {
                                Text(
                                    text = schema.shortTitle.forLocale(localeTag),
                                    maxLines = 1,
                                    softWrap = false,
                                )
                            },
                            leadingIcon = if (isOfflineReady) {
                                {
                                    Icon(
                                        imageVector = Icons.Rounded.CheckCircle,
                                        contentDescription = null,
                                        modifier = Modifier.size(16.dp),
                                    )
                                }
                            } else {
                                null
                            },
                        )
                    }
                }
            }
        }

        // Compact Official Info Strip (auto-collapses while zoomed in for maximum map area)
        AnimatedVisibility(
            visible = zoom <= 1.05f,
            enter = expandVertically() + fadeIn(),
            exit = shrinkVertically() + fadeOut(),
        ) {
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                shape = RoundedCornerShape(12.dp),
                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            ) {
                Column(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    Text(
                        text = selectedSchema.title.forLocale(localeTag),
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = selectedSchema.subtitle.forLocale(localeTag),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }

        val floatingPillBottomClearance =
            108.dp + WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()

        // Interactive Full-Screen High-Res PDF Viewport
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
                .padding(horizontal = 12.dp)
                .padding(bottom = floatingPillBottomClearance),
            shape = RoundedCornerShape(18.dp),
            color = Color.White,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            shadowElevation = 2.dp,
        ) {
            val canvasDesc = stringResource(
                R.string.schemas_canvas_description,
                selectedSchema.title.forLocale(localeTag),
            )
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .clipToBounds()
                    .onSizeChanged { viewportSize = it }
                    .semantics { contentDescription = canvasDesc },
            ) {
                when (val state = uiState) {
                    is PdfSchemaUiState.Loading -> {
                        Column(
                            modifier = Modifier
                                .align(Alignment.Center)
                                .padding(24.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            CircularProgressIndicator()
                            Text(
                                text = stringResource(
                                    R.string.schemas_downloading,
                                    selectedSchema.shortTitle.forLocale(localeTag),
                                    selectedSchema.approximateSizeLabel,
                                ),
                                style = MaterialTheme.typography.bodyMedium,
                                color = Color(0xFF1F2937),
                                textAlign = TextAlign.Center,
                            )
                        }
                    }

                    is PdfSchemaUiState.Deleted -> {
                        Column(
                            modifier = Modifier
                                .align(Alignment.Center)
                                .padding(24.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.CloudDownload,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(44.dp),
                            )
                            Text(
                                text = stringResource(R.string.schemas_deleted_title),
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                                color = Color(0xFF111827),
                                textAlign = TextAlign.Center,
                            )
                            Text(
                                text = stringResource(R.string.schemas_deleted_subtitle),
                                style = MaterialTheme.typography.bodySmall,
                                color = Color(0xFF4B5563),
                                textAlign = TextAlign.Center,
                            )
                            Button(
                                onClick = {
                                    forceRedownload = true
                                    reloadNonce++
                                },
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.CloudDownload,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp),
                                )
                                Spacer(Modifier.width(6.dp))
                                Text(stringResource(R.string.schemas_download_button, selectedSchema.approximateSizeLabel))
                            }
                        }
                    }

                    is PdfSchemaUiState.Error -> {
                        Column(
                            modifier = Modifier
                                .align(Alignment.Center)
                                .padding(24.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.CloudDownload,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(44.dp),
                            )
                            Text(
                                text = stringResource(R.string.schemas_download_error_title),
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                                color = Color(0xFF111827),
                                textAlign = TextAlign.Center,
                            )
                            Text(
                                text = state.message,
                                style = MaterialTheme.typography.bodySmall,
                                color = Color(0xFF4B5563),
                                textAlign = TextAlign.Center,
                            )
                            Button(
                                onClick = {
                                    forceRedownload = true
                                    reloadNonce++
                                },
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.CloudDownload,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp),
                                )
                                Spacer(Modifier.width(6.dp))
                                Text(stringResource(R.string.schemas_download_button, selectedSchema.approximateSizeLabel))
                            }
                        }
                    }

                    is PdfSchemaUiState.Ready -> {
                        Image(
                            bitmap = state.imageBitmap,
                            contentDescription = canvasDesc,
                            contentScale = ContentScale.Fit,
                            modifier = Modifier
                                .fillMaxSize()
                                .pointerInput(selectedSchema.id, currentPage) {
                                    detectTapGestures(
                                        onDoubleTap = {
                                            if (zoom > 1.2f) {
                                                zoom = 1f
                                                panOffset = Offset.Zero
                                            } else {
                                                zoom = 2.8f
                                            }
                                        },
                                    )
                                }
                                .pointerInput(selectedSchema.id, currentPage, viewportSize) {
                                    detectTransformGestures { _, pan, gestureZoom, _ ->
                                        val newZoom = (zoom * gestureZoom).coerceIn(MIN_ZOOM, MAX_ZOOM)
                                        zoom = newZoom
                                        panOffset = clampPan(
                                            offset = panOffset + pan,
                                            zoom = newZoom,
                                            viewport = viewportSize,
                                        )
                                    }
                                }
                                .graphicsLayer {
                                    scaleX = zoom
                                    scaleY = zoom
                                    translationX = panOffset.x
                                    translationY = panOffset.y
                                },
                        )

                        // Floating Zoom & Reset Controls
                        Column(
                            modifier = Modifier
                                .align(Alignment.BottomEnd)
                                .padding(10.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            SchemaZoomButton(
                                icon = Icons.Rounded.Add,
                                contentDescription = stringResource(R.string.schemas_zoom_in),
                                onClick = {
                                    val next = (zoom * 1.45f).coerceIn(MIN_ZOOM, MAX_ZOOM)
                                    zoom = next
                                    panOffset = clampPan(panOffset, next, viewportSize)
                                },
                            )
                            SchemaZoomButton(
                                icon = Icons.Rounded.Remove,
                                contentDescription = stringResource(R.string.schemas_zoom_out),
                                onClick = {
                                    val next = (zoom / 1.45f).coerceIn(MIN_ZOOM, MAX_ZOOM)
                                    zoom = next
                                    panOffset = clampPan(panOffset, next, viewportSize)
                                },
                            )
                            SchemaZoomButton(
                                icon = Icons.Rounded.CenterFocusStrong,
                                contentDescription = stringResource(R.string.schemas_zoom_reset),
                                onClick = {
                                    zoom = 1f
                                    panOffset = Offset.Zero
                                },
                            )
                        }

                        // Zoom + Page Badge
                        Surface(
                            modifier = Modifier
                                .align(Alignment.TopStart)
                                .padding(10.dp),
                            shape = RoundedCornerShape(999.dp),
                            color = Color(0xD9111827),
                        ) {
                            val badgeText = if (state.pageCount > 1) {
                                "${(zoom * 100).roundToInt()} % · ${state.currentPage + 1}/${state.pageCount}"
                            } else {
                                stringResource(R.string.schemas_zoom_percent, (zoom * 100).roundToInt())
                            }
                            Text(
                                text = badgeText,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                                style = MaterialTheme.typography.labelSmall,
                                color = Color.White,
                                fontWeight = FontWeight.SemiBold,
                            )
                        }

                        // Multi-page selector pills (if official PDF contains >1 page)
                        if (state.pageCount > 1) {
                            Row(
                                modifier = Modifier
                                    .align(Alignment.BottomStart)
                                    .padding(10.dp),
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                for (pageIdx in 0 until state.pageCount) {
                                    FilterChip(
                                        selected = pageIdx == state.currentPage,
                                        onClick = { currentPage = pageIdx },
                                        label = { Text("${pageIdx + 1}") },
                                    )
                                }
                            }
                        } else {
                            // Subtle gesture hint pill
                            Surface(
                                modifier = Modifier
                                    .align(Alignment.BottomStart)
                                    .padding(10.dp),
                                shape = RoundedCornerShape(999.dp),
                                color = Color(0xCC111827),
                            ) {
                                Text(
                                    text = stringResource(R.string.schemas_gesture_hint),
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = Color.White,
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SchemaZoomButton(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    contentDescription: String,
    onClick: () -> Unit,
) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(10.dp),
        color = Color(0xE6111827),
        border = BorderStroke(1.dp, Color(0x33FFFFFF)),
        shadowElevation = 3.dp,
    ) {
        Box(
            modifier = Modifier.size(40.dp),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = icon,
                contentDescription = contentDescription,
                tint = Color.White,
                modifier = Modifier.size(20.dp),
            )
        }
    }
}

private data class RenderedPdfPage(
    val bitmap: Bitmap,
    val pageCount: Int,
    val pageIndex: Int,
)

private fun schemaCacheFile(context: Context, schemaId: String): File {
    val dir = File(context.filesDir, "offline_schemas").apply { mkdirs() }
    return File(dir, "$schemaId.pdf")
}

private fun isValidCachedPdf(file: File): Boolean {
    if (!file.exists() || file.length() < 1_024L) return false
    return runCatching {
        file.inputStream().use { input ->
            val header = ByteArray(5)
            val read = input.read(header)
            read == 5 && header.decodeToString() == "%PDF-"
        }
    }.getOrDefault(false)
}

private fun downloadOfficialPdf(urlString: String, targetFile: File) {
    targetFile.parentFile?.mkdirs()
    val tmpFile = File(targetFile.parentFile, "${targetFile.name}.tmp")
    try {
        val connection = (URL(urlString).openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            instanceFollowRedirects = true
            connectTimeout = 15_000
            readTimeout = 30_000
            setRequestProperty("User-Agent", "SpojkaTransitAndroid/1.0")
            setRequestProperty("Accept", "application/pdf, */*")
        }
        try {
            val code = connection.responseCode
            check(code in 200..299) { "HTTP $code" }
            connection.inputStream.use { input ->
                tmpFile.outputStream().use { output ->
                    input.copyTo(output, bufferSize = 16_384)
                }
            }
        } finally {
            connection.disconnect()
        }
        check(isValidCachedPdf(tmpFile)) { "Invalid PDF file received" }
        if (targetFile.exists()) targetFile.delete()
        if (!tmpFile.renameTo(targetFile)) {
            tmpFile.copyTo(targetFile, overwrite = true)
            tmpFile.delete()
        }
    } catch (t: Throwable) {
        tmpFile.delete()
        throw t
    }
}

private fun renderPdfPageHighRes(
    pdfFile: File,
    pageIndex: Int,
    maxDimensionPx: Int,
): RenderedPdfPage {
    ParcelFileDescriptor.open(pdfFile, ParcelFileDescriptor.MODE_READ_ONLY).use { pfd ->
        PdfRenderer(pfd).use { renderer ->
            val totalPages = renderer.pageCount
            check(totalPages > 0) { "Empty PDF document" }
            val safeIndex = pageIndex.coerceIn(0, totalPages - 1)
            renderer.openPage(safeIndex).use { page ->
                val rawW = page.width.coerceAtLeast(1)
                val rawH = page.height.coerceAtLeast(1)
                val scale = maxDimensionPx.toFloat() / maxOf(rawW, rawH).toFloat()
                val bmpW = (rawW * scale).roundToInt().coerceAtLeast(1)
                val bmpH = (rawH * scale).roundToInt().coerceAtLeast(1)
                val bitmap = Bitmap.createBitmap(bmpW, bmpH, Bitmap.Config.ARGB_8888)
                Canvas(bitmap).drawColor(AndroidColor.WHITE)
                page.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                return RenderedPdfPage(
                    bitmap = bitmap,
                    pageCount = totalPages,
                    pageIndex = safeIndex,
                )
            }
        }
    }
}

private fun clampPan(
    offset: Offset,
    zoom: Float,
    viewport: IntSize,
): Offset {
    if (zoom <= 1f || viewport.width <= 0 || viewport.height <= 0) return Offset.Zero
    val maxX = viewport.width * (zoom - 1f) * 0.52f
    val maxY = viewport.height * (zoom - 1f) * 0.52f
    return Offset(
        x = offset.x.coerceIn(-maxX, maxX),
        y = offset.y.coerceIn(-maxY, maxY),
    )
}

private const val MIN_ZOOM = 1f
private const val MAX_ZOOM = 8f
private const val MAX_PDF_RENDER_PX = 2_800
