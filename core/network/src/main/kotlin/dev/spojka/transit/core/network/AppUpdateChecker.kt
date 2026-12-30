package dev.spojka.transit.core.network

import dev.spojka.transit.core.model.AppReleaseInfo
import io.ktor.client.HttpClient
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.statement.bodyAsText
import io.ktor.client.statement.request
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.isSuccess
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

@Serializable
private data class GitHubReleaseDto(
    @SerialName("tag_name")
    val tagName: String,
    @SerialName("html_url")
    val htmlUrl: String,
    val body: String? = null,
    val assets: List<GitHubReleaseAssetDto> = emptyList(),
)

@Serializable
private data class GitHubReleaseAssetDto(
    val name: String = "",
    @SerialName("browser_download_url")
    val browserDownloadUrl: String = "",
)

/**
 * Checks GitHub Releases for newer versions of Spoj Android and locates the best matching APK asset.
 */
class AppUpdateChecker(
    private val httpClient: HttpClient,
    private val repoOwner: String = "SomPanSveta",
    private val repoName: String = "spojka-android",
    private val json: Json = SpojHttpClientFactory.defaultJson,
    private val cacheTtlMs: Long = DEFAULT_CACHE_TTL_MS,
) {
    private val latestReleaseApiUrl: String
        get() = "https://api.github.com/repos/$repoOwner/$repoName/releases/latest"

    private val latestReleaseWebUrl: String
        get() = "https://github.com/$repoOwner/$repoName/releases/latest"

    private val cacheMutex = Mutex()
    private var cachedRelease: AppReleaseInfo? = null
    private var cachedEtag: String? = null
    private var cachedAtEpochMs: Long = 0L

    /**
     * Fetches the latest GitHub release metadata.
     *
     * Protects against GitHub's 60 req/hr unauthenticated API rate limit (HTTP 403/429) via:
     * 1. Short in-memory cache (`cacheTtlMs`) so rapid repeated button taps don't spam the API.
     * 2. Conditional `If-None-Match` (`ETag`) requests (`304 Not Modified` does not consume quota).
     * 3. Automatic fallback to GitHub's web release redirect + `expanded_assets` page when the
     *    REST API returns HTTP 403 or 429.
     */
    suspend fun fetchLatestRelease(): Result<AppReleaseInfo> = cacheMutex.withLock {
        val now = System.currentTimeMillis()
        val existing = cachedRelease
        if (existing != null && cacheTtlMs > 0L && (now - cachedAtEpochMs) < cacheTtlMs) {
            return@withLock Result.success(existing)
        }

        runCatching {
            val response = httpClient.get(latestReleaseApiUrl) {
                header(HttpHeaders.Accept, "application/vnd.github+json")
                cachedEtag?.let { header(HttpHeaders.IfNoneMatch, it) }
            }

            if (response.status == HttpStatusCode.NotModified && existing != null) {
                cachedAtEpochMs = now
                return@runCatching existing
            }

            if (response.status == HttpStatusCode.TooManyRequests || response.status == HttpStatusCode.Forbidden) {
                val webFallback = fetchLatestReleaseViaWebFallback()
                if (webFallback != null) {
                    cachedRelease = webFallback
                    cachedAtEpochMs = now
                    return@runCatching webFallback
                }
            }

            check(response.status.isSuccess()) {
                "GitHub Releases API returned HTTP ${response.status.value}"
            }

            val rawBody = response.bodyAsText()
            val dto = json.decodeFromString(GitHubReleaseDto.serializer(), rawBody)
            val normalizedVersion = normalizeVersionTag(dto.tagName)
            val release = AppReleaseInfo(
                tagName = dto.tagName,
                versionName = normalizedVersion,
                htmlUrl = dto.htmlUrl,
                apkDownloadUrl = selectBestApkUrl(dto.assets),
                releaseNotes = dto.body?.takeIf { it.isNotBlank() },
            )
            cachedRelease = release
            cachedEtag = response.headers[HttpHeaders.ETag]
            cachedAtEpochMs = now
            release
        }
    }

    private suspend fun fetchLatestReleaseViaWebFallback(): AppReleaseInfo? = runCatching {
        val webResponse = httpClient.get(latestReleaseWebUrl) {
            header(HttpHeaders.Accept, "text/html, */*")
        }
        if (!webResponse.status.isSuccess()) return@runCatching null

        val finalUrl = webResponse.request.url.toString()
        val tagFromUrl = extractTagFromReleaseUrl(finalUrl)
            ?: extractTagFromHtml(webResponse.bodyAsText())
            ?: return@runCatching null

        val expandedUrl = "https://github.com/$repoOwner/$repoName/releases/expanded_assets/$tagFromUrl"
        val apkUrl = runCatching {
            val expResp = httpClient.get(expandedUrl) {
                header(HttpHeaders.Accept, "text/html, */*")
            }
            if (!expResp.status.isSuccess()) return@runCatching null
            val assets = extractApkAssetsFromHtml(expResp.bodyAsText())
            selectBestApkUrl(assets)
        }.getOrNull()

        AppReleaseInfo(
            tagName = tagFromUrl,
            versionName = normalizeVersionTag(tagFromUrl),
            htmlUrl = "https://github.com/$repoOwner/$repoName/releases/tag/$tagFromUrl",
            apkDownloadUrl = apkUrl,
            releaseNotes = null,
        )
    }.getOrNull()

    private fun extractTagFromReleaseUrl(url: String): String? {
        val marker = "/releases/tag/"
        val idx = url.indexOf(marker)
        if (idx < 0) return null
        return url.substring(idx + marker.length)
            .substringBefore('?')
            .substringBefore('#')
            .trim('/')
            .takeIf { it.isNotBlank() }
    }

    private fun extractTagFromHtml(html: String): String? {
        val regex = Regex("""/$repoOwner/$repoName/releases/tag/([^"'/?#<>\s]+)""")
        return regex.find(html)?.groupValues?.getOrNull(1)?.takeIf { it.isNotBlank() }
    }

    private fun extractApkAssetsFromHtml(html: String): List<GitHubReleaseAssetDto> {
        val regex = Regex("""href="(/$repoOwner/$repoName/releases/download/[^"]+\.apk)"""")
        return regex.findAll(html).map { match ->
            val path = match.groupValues[1]
            val name = path.substringAfterLast('/')
            GitHubReleaseAssetDto(
                name = name,
                browserDownloadUrl = "https://github.com$path",
            )
        }.toList()
    }

    /**
     * Returns [AppReleaseInfo] if the latest remote release is strictly newer than [currentVersion],
     * or `null` if the app is already up to date.
     */
    suspend fun checkForUpdate(currentVersion: String): Result<AppReleaseInfo?> =
        fetchLatestRelease().map { release ->
            if (isNewerVersion(release.tagName, currentVersion)) release else null
        }

    private fun selectBestApkUrl(assets: List<GitHubReleaseAssetDto>): String? {
        val apkAssets = assets.filter {
            it.name.endsWith(".apk", ignoreCase = true) && it.browserDownloadUrl.isNotBlank()
        }
        if (apkAssets.isEmpty()) return null

        return apkAssets.firstOrNull { it.name.contains("arm64-v8a", ignoreCase = true) }
            ?.browserDownloadUrl
            ?: apkAssets.firstOrNull { it.name.contains("release", ignoreCase = true) }
                ?.browserDownloadUrl
            ?: apkAssets.first().browserDownloadUrl
    }

    companion object {
        private const val DEFAULT_CACHE_TTL_MS = 30_000L

        private data class ParsedSemVer(
            val major: Int,
            val minor: Int,
            val patch: Int,
            val preRelease: List<String>,
        ) : Comparable<ParsedSemVer> {
            override fun compareTo(other: ParsedSemVer): Int {
                if (major != other.major) return major.compareTo(other.major)
                if (minor != other.minor) return minor.compareTo(other.minor)
                if (patch != other.patch) return patch.compareTo(other.patch)

                val thisIsPre = preRelease.isNotEmpty()
                val otherIsPre = other.preRelease.isNotEmpty()
                if (!thisIsPre && !otherIsPre) return 0
                if (!thisIsPre && otherIsPre) return 1
                if (thisIsPre && !otherIsPre) return -1

                val len = minOf(preRelease.size, other.preRelease.size)
                for (i in 0 until len) {
                    val a = preRelease[i]
                    val b = other.preRelease[i]
                    if (a == b) continue
                    val aNum = a.toIntOrNull()
                    val bNum = b.toIntOrNull()
                    return when {
                        aNum != null && bNum != null -> aNum.compareTo(bNum)
                        aNum != null -> -1 // Numeric identifiers always have lower precedence than non-numeric
                        bNum != null -> 1
                        else -> a.compareTo(b)
                    }
                }
                return preRelease.size.compareTo(other.preRelease.size)
            }
        }

        fun normalizeVersionTag(tag: String): String =
            tag.trim().removePrefix("v").removePrefix("V")

        /**
         * Pure SemVer 2.0.0 comparison returning true iff [remoteTag] is strictly newer than [currentVersion].
         * Handles optional `v`/`V` prefixes, build metadata (`+...`), and pre-release tags (`-beta`, `-rc.1`).
         */
        fun isNewerVersion(remoteTag: String, currentVersion: String): Boolean {
            val remote = parseSemVer(remoteTag) ?: return false
            val current = parseSemVer(currentVersion) ?: return false
            return remote > current
        }

        private fun parseSemVer(raw: String): ParsedSemVer? {
            val cleaned = normalizeVersionTag(raw).substringBefore('+').trim()
            if (cleaned.isEmpty()) return null

            val dashIdx = cleaned.indexOf('-')
            val corePart = if (dashIdx >= 0) cleaned.substring(0, dashIdx) else cleaned
            val prePart = if (dashIdx >= 0) cleaned.substring(dashIdx + 1) else ""

            val coreSegments = corePart.split('.')
            if (coreSegments.isEmpty() || coreSegments.size > 3) return null
            val numbers = coreSegments.map { it.toIntOrNull() ?: return null }
            if (numbers.any { it < 0 }) return null

            val preIdentifiers = if (prePart.isNotEmpty()) {
                prePart.split('.').filter { it.isNotEmpty() }
            } else {
                emptyList()
            }

            return ParsedSemVer(
                major = numbers[0],
                minor = numbers.getOrElse(1) { 0 },
                patch = numbers.getOrElse(2) { 0 },
                preRelease = preIdentifiers,
            )
        }
    }
}
