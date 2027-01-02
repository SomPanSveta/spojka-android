package dev.spojka.transit.pass

import android.content.Context
import android.content.SharedPreferences
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import java.io.File
import java.io.FileOutputStream
import java.time.LocalDate
import java.util.UUID

interface TransitPassKeyValueStore {
    fun getString(key: String): String?
    fun putString(key: String, value: String)
    fun remove(key: String)
}

private class SharedPrefsTransitPassStore(
    private val prefs: SharedPreferences,
) : TransitPassKeyValueStore {
    override fun getString(key: String): String? = prefs.getString(key, null)

    override fun putString(key: String, value: String) {
        prefs.edit().putString(key, value).apply()
    }

    override fun remove(key: String) {
        prefs.edit().remove(key).apply()
    }
}

/**
 * Offline internal-storage cache for attached QR / ticket images so passes remain available
 * even when the original screenshot is deleted from the device gallery.
 */
object TransitPassMediaStore {
    const val MEDIA_DIR_NAME = "pass_media"

    fun mediaDir(context: Context): File =
        File(context.applicationContext.filesDir, MEDIA_DIR_NAME)

    fun targetFile(context: Context, passId: String): File =
        File(mediaDir(context), "${TransitPassLogic.sanitizeMediaFileId(passId)}.jpg")

    /**
     * Copies and safely downscales an image from [sourceUri] (max 2048px, JPEG quality 92)
     * into `File(context.filesDir, "pass_media/${passId}.jpg")`.
     */
    fun importFromUri(
        context: Context,
        passId: String,
        sourceUri: Uri,
    ): String? {
        val appContext = context.applicationContext
        val resolver = appContext.contentResolver
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        runCatching {
            resolver.openInputStream(sourceUri)?.use { input ->
                BitmapFactory.decodeStream(input, null, bounds)
            }
        }.onFailure { return null }

        val srcWidth = bounds.outWidth
        val srcHeight = bounds.outHeight
        if (srcWidth <= 0 || srcHeight <= 0) return null

        val decodeOptions = BitmapFactory.Options().apply {
            inSampleSize = TransitPassLogic.computeInSampleSize(srcWidth, srcHeight)
        }
        val decoded = runCatching {
            resolver.openInputStream(sourceUri)?.use { input ->
                BitmapFactory.decodeStream(input, null, decodeOptions)
            }
        }.getOrNull() ?: return null

        val (targetW, targetH) = TransitPassLogic.computeScaledDimensions(decoded.width, decoded.height)
        val finalBitmap = if (targetW != decoded.width || targetH != decoded.height) {
            Bitmap.createScaledBitmap(decoded, targetW, targetH, true).also {
                if (it !== decoded) decoded.recycle()
            }
        } else {
            decoded
        }

        val dir = mediaDir(appContext).apply { mkdirs() }
        val destination = targetFile(appContext, passId)
        val tempFile = File(dir, "${destination.name}.tmp")
        val saved = runCatching {
            FileOutputStream(tempFile).use { out ->
                finalBitmap.compress(Bitmap.CompressFormat.JPEG, TransitPassLogic.MEDIA_JPEG_QUALITY, out)
            }
            if (destination.exists()) {
                destination.delete()
            }
            if (!tempFile.renameTo(destination)) {
                tempFile.copyTo(destination, overwrite = true)
                tempFile.delete()
            }
            destination.absolutePath
        }.getOrElse {
            tempFile.delete()
            null
        }
        finalBitmap.recycle()
        return saved
    }

    fun deleteMediaFile(mediaPath: String?) {
        if (mediaPath.isNullOrBlank()) return
        runCatching {
            val file = File(mediaPath)
            if (file.exists()) {
                file.delete()
            }
        }
    }
}

/**
 * Self-contained SharedPreferences-backed persistence for local transit passes
 * and per-pass notification deduplication. 100% offline, no Room migration required.
 */
class TransitPassStorage(
    private val store: TransitPassKeyValueStore,
    private val onDeleteMedia: (String) -> Unit = { path -> TransitPassMediaStore.deleteMediaFile(path) },
) {
    constructor(context: Context) : this(
        store = SharedPrefsTransitPassStore(
            context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE),
        ),
    )

    fun getAll(): List<TransitPass> =
        TransitPassLogic.deserializePasses(store.getString(KEY_PASSES))

    fun upsert(pass: TransitPass): List<TransitPass> {
        val cleanName = pass.name.trim()
        if (cleanName.isEmpty()) return getAll()
        val cleanId = pass.id.trim().ifEmpty { UUID.randomUUID().toString() }
        val cleanMediaPath = pass.mediaPath?.trim()?.takeIf { it.isNotEmpty() }
        val normalized = pass.copy(
            id = cleanId,
            name = cleanName,
            mediaPath = cleanMediaPath,
        )

        val current = getAll()
        val previous = current.firstOrNull { it.id == cleanId }
        val updated = TransitPassLogic.sortByExpiry(
            current.filterNot { it.id == cleanId } + normalized,
        )
        store.putString(KEY_PASSES, TransitPassLogic.serializePasses(updated))

        // Delete previous cached media file when image was removed or replaced by a different path.
        val previousMedia = previous?.mediaPath
        if (!previousMedia.isNullOrBlank() && previousMedia != cleanMediaPath) {
            onDeleteMedia(previousMedia)
        }

        // If the pass was renewed / expiry date changed, allow future expiry notifications again.
        if (previous != null && previous.expiryDate != normalized.expiryDate) {
            store.remove(notifiedKey(cleanId))
        }
        return updated
    }

    fun delete(passId: String): List<TransitPass> {
        val current = getAll()
        val removed = current.firstOrNull { it.id == passId }
        val updated = TransitPassLogic.sortByExpiry(current.filterNot { it.id == passId })
        store.putString(KEY_PASSES, TransitPassLogic.serializePasses(updated))
        store.remove(notifiedKey(passId))
        removed?.mediaPath?.takeIf { it.isNotBlank() }?.let { onDeleteMedia(it) }
        return updated
    }

    fun getLastNotifiedDate(passId: String): LocalDate? =
        store.getString(notifiedKey(passId))?.let { raw ->
            runCatching { LocalDate.parse(raw) }.getOrNull()
        }

    fun markNotified(passId: String, date: LocalDate) {
        store.putString(notifiedKey(passId), date.toString())
    }

    fun passesDueForNotification(today: LocalDate = LocalDate.now()): List<TransitPass> =
        getAll().filter { pass ->
            TransitPassLogic.shouldNotify(
                pass = pass,
                today = today,
                lastNotifiedDate = getLastNotifiedDate(pass.id),
            )
        }

    private fun notifiedKey(passId: String): String = "${KEY_NOTIFIED_PREFIX}$passId"

    companion object {
        const val PREFS_NAME = "spojka_transit_passes"
        private const val KEY_PASSES = "passes_v1"
        private const val KEY_NOTIFIED_PREFIX = "notified_date_"
    }
}
