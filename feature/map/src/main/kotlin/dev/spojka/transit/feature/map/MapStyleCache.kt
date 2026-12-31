package dev.spojka.transit.feature.map

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.maplibre.android.MapLibre
import java.io.File
import java.net.HttpURLConnection
import java.net.URL

/**
 * Lightweight disk cache for the OpenFreeMap Liberty vector style JSON (`~250 KB`).
 *
 * Caching the style JSON locally lets MapLibre initialize via `Style.Builder().fromJson(...)`
 * in milliseconds instead of waiting for a remote HTTP round-trip on every cold map open.
 * The cache is silently refreshed in the background once every [STYLE_TTL_MS] (24 hours).
 */
object MapStyleCache {

    private const val CACHE_FILENAME = "openfreemap_liberty_style_v1.json"
    private const val CONNECT_TIMEOUT_MS = 6_000
    private const val READ_TIMEOUT_MS = 8_000
    internal const val STYLE_TTL_MS = 24L * 60L * 60L * 1_000L

    fun cacheFile(cacheDir: File): File = File(cacheDir, CACHE_FILENAME)

    fun readCachedStyleJson(cacheDir: File): String? {
        val file = cacheFile(cacheDir)
        if (!file.isFile || file.length() < 64L) return null
        val text = runCatching { file.readText(Charsets.UTF_8) }.getOrNull()?.trim() ?: return null
        return text.takeIf { it.startsWith("{") && it.endsWith("}") }
    }

    suspend fun readCachedStyleJson(context: Context): String? = withContext(Dispatchers.IO) {
        readCachedStyleJson(context.cacheDir)
    }

    fun isStale(cacheDir: File, nowMs: Long = System.currentTimeMillis()): Boolean {
        val file = cacheFile(cacheDir)
        if (!file.isFile || file.length() < 64L) return true
        return (nowMs - file.lastModified()) > STYLE_TTL_MS
    }

    fun writeCachedStyleJson(cacheDir: File, json: String): Boolean {
        val trimmed = json.trim()
        if (trimmed.length < 64 || !trimmed.startsWith("{") || !trimmed.endsWith("}")) {
            return false
        }
        return runCatching {
            if (!cacheDir.exists()) cacheDir.mkdirs()
            val target = cacheFile(cacheDir)
            val tmp = File(cacheDir, "$CACHE_FILENAME.tmp")
            tmp.writeText(trimmed, Charsets.UTF_8)
            if (target.exists()) target.delete()
            if (!tmp.renameTo(target)) {
                target.writeText(trimmed, Charsets.UTF_8)
                tmp.delete()
            }
            true
        }.getOrDefault(false)
    }

    /**
     * Pre-initializes MapLibre native singleton on the caller thread (safe to call from
     * `Application.onCreate()`).
     */
    fun warmUpMapLibre(context: Context) {
        runCatching { MapLibre.getInstance(context.applicationContext) }
    }

    /**
     * Silently downloads and caches the style JSON if missing or older than 24 hours.
     * Never throws; returns `true` if a fresh style JSON was saved.
     */
    suspend fun prefetchIfStale(
        context: Context,
        styleUrl: String = OpenFreeMapStyles.LIGHT_STYLE_URL,
    ): Boolean = withContext(Dispatchers.IO) {
        val dir = context.cacheDir
        if (!isStale(dir)) return@withContext false
        val downloaded = fetchStyleJson(styleUrl) ?: return@withContext false
        writeCachedStyleJson(dir, downloaded)
    }

    private fun fetchStyleJson(styleUrl: String): String? = runCatching {
        val conn = (URL(styleUrl).openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = CONNECT_TIMEOUT_MS
            readTimeout = READ_TIMEOUT_MS
            setRequestProperty("Accept", "application/json")
            setRequestProperty("User-Agent", "SpojkaAndroid/1.0")
        }
        try {
            if (conn.responseCode in 200..299) {
                conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
            } else {
                null
            }
        } finally {
            conn.disconnect()
        }
    }.getOrNull()
}
