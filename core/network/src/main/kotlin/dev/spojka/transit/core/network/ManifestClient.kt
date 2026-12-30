package dev.spojka.transit.core.network

import dev.spojka.transit.core.model.RegionManifest
import io.ktor.client.HttpClient
import io.ktor.client.call.body
import io.ktor.client.request.get
import io.ktor.client.request.head
import io.ktor.client.request.prepareGet
import io.ktor.client.statement.bodyAsText
import io.ktor.http.HttpHeaders
import io.ktor.http.contentLength
import io.ktor.http.isSuccess
import io.ktor.utils.io.ByteReadChannel
import io.ktor.utils.io.readAvailable
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import java.io.File
import java.io.FileOutputStream
import java.security.MessageDigest

data class HeadMetadata(
    val statusCode: Int,
    val etag: String?,
    val lastModified: String?,
    val contentLength: Long?,
)

data class DownloadResult(
    val file: File,
    val bytesWritten: Long,
    val sha256Hex: String,
    val etag: String?,
    val lastModified: String?,
    val contentLength: Long?,
)

/**
 * Evaluates HTTP HEAD metadata against previously recorded local headers to skip unchanged feeds.
 */
object RemoteChangeDetector {
    fun hasRemoteChanged(
        localEtag: String?,
        localLastModified: String?,
        localContentLength: Long?,
        remote: HeadMetadata,
    ): Boolean {
        if (!remote.etag.isNullOrBlank() && !localEtag.isNullOrBlank()) {
            return normalizeEtag(remote.etag) != normalizeEtag(localEtag)
        }
        if (!remote.lastModified.isNullOrBlank() && !localLastModified.isNullOrBlank()) {
            val dateChanged = remote.lastModified.trim() != localLastModified.trim()
            if (dateChanged) return true
            if (remote.contentLength != null && localContentLength != null) {
                return remote.contentLength != localContentLength
            }
            return false
        }
        if (remote.contentLength != null && localContentLength != null) {
            return remote.contentLength != localContentLength
        }
        return true
    }

    private fun normalizeEtag(etag: String): String =
        etag.trim().removePrefix("W/").trim('"')
}

/**
 * Downloads `manifest.json`, checks HTTP HEAD headers, and streams large binary feeds
 * (`.db.gz` or GTFS `.zip`) directly to disk while computing SHA-256 on the fly.
 */
class ManifestClient(
    private val httpClient: HttpClient,
    private val json: Json = SpojHttpClientFactory.defaultJson,
) {
    suspend fun fetchManifest(manifestUrl: String): RegionManifest {
        val response = httpClient.get(manifestUrl)
        check(response.status.isSuccess()) {
            "Failed to fetch manifest from $manifestUrl: HTTP ${response.status.value}"
        }
        // GitHub Releases CDN serves manifest.json with Content-Type: application/octet-stream,
        // so decode from raw UTF-8 text instead of relying on Content-Type negotiation.
        val rawBody = response.bodyAsText()
        return json.decodeFromString(RegionManifest.serializer(), rawBody)
    }

    suspend fun fetchHead(url: String): HeadMetadata {
        val response = httpClient.head(url)
        return HeadMetadata(
            statusCode = response.status.value,
            etag = response.headers[HttpHeaders.ETag],
            lastModified = response.headers[HttpHeaders.LastModified],
            contentLength = response.contentLength(),
        )
    }

    suspend fun downloadToFile(
        url: String,
        targetFile: File,
        onProgress: (bytesRead: Long, totalBytes: Long?) -> Unit = { _, _ -> },
    ): DownloadResult = withContext(Dispatchers.IO) {
        targetFile.parentFile?.mkdirs()
        val digest = MessageDigest.getInstance("SHA-256")
        var totalWritten = 0L
        var etag: String? = null
        var lastModified: String? = null
        var expectedLength: Long? = null

        httpClient.prepareGet(url).execute { response ->
            check(response.status.isSuccess()) {
                "Failed to download $url: HTTP ${response.status.value}"
            }
            etag = response.headers[HttpHeaders.ETag]
            lastModified = response.headers[HttpHeaders.LastModified]
            expectedLength = response.contentLength()

            val channel: ByteReadChannel = response.body()
            val buffer = ByteArray(DEFAULT_BUFFER_SIZE * 4)

            FileOutputStream(targetFile).use { fos ->
                while (!channel.isClosedForRead) {
                    val read = channel.readAvailable(buffer, 0, buffer.size)
                    if (read <= 0) break
                    fos.write(buffer, 0, read)
                    digest.update(buffer, 0, read)
                    totalWritten += read
                    onProgress(totalWritten, expectedLength)
                }
                fos.fd.sync()
            }
        }

        DownloadResult(
            file = targetFile,
            bytesWritten = totalWritten,
            sha256Hex = digest.digest().toHexString(),
            etag = etag,
            lastModified = lastModified,
            contentLength = expectedLength ?: totalWritten,
        )
    }

    private fun ByteArray.toHexString(): String =
        joinToString(separator = "") { "%02x".format(it) }
}
