package dev.spojka.transit.core.network

import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AppUpdateCheckerTest {

    @Test
    fun `isNewerVersion compares SemVer tags and pre-releases accurately`() {
        assertTrue(AppUpdateChecker.isNewerVersion("v0.2.0", "0.1.2"))
        assertTrue(AppUpdateChecker.isNewerVersion("0.2.0", "v0.1.9"))
        assertTrue(AppUpdateChecker.isNewerVersion("v1.0.0", "0.9.9"))
        assertTrue(AppUpdateChecker.isNewerVersion("v0.2.1", "0.2.0"))

        // Equal versions
        assertFalse(AppUpdateChecker.isNewerVersion("0.2.0", "v0.2.0"))
        assertFalse(AppUpdateChecker.isNewerVersion("v0.2.0", "0.2.0"))
        assertFalse(AppUpdateChecker.isNewerVersion("v0.2.0+build12", "0.2.0"))

        // Downgrades
        assertFalse(AppUpdateChecker.isNewerVersion("v0.1.2", "0.2.0"))
        assertFalse(AppUpdateChecker.isNewerVersion("0.1.0", "0.1.2"))

        // Pre-release handling
        assertTrue(AppUpdateChecker.isNewerVersion("0.2.0", "0.2.0-beta"))
        assertFalse(AppUpdateChecker.isNewerVersion("0.2.0-beta", "0.2.0"))
        assertTrue(AppUpdateChecker.isNewerVersion("v0.2.0-beta.2", "0.2.0-beta.1"))
        assertTrue(AppUpdateChecker.isNewerVersion("v0.2.0-rc.1", "0.2.0-beta.9"))
        assertTrue(AppUpdateChecker.isNewerVersion("v0.2.0-beta", "0.1.9"))
        assertFalse(AppUpdateChecker.isNewerVersion("v0.2.0-beta", "0.2.0-beta"))

        // Malformed inputs fail safely
        assertFalse(AppUpdateChecker.isNewerVersion("", "0.1.0"))
        assertFalse(AppUpdateChecker.isNewerVersion("nightly", "0.1.0"))
        assertFalse(AppUpdateChecker.isNewerVersion("0.2.0", "invalid"))
    }

    @Test
    fun `fetchLatestRelease parses GitHub release and prefers arm64-v8a APK`() = runTest {
        val mockEngine = MockEngine { request ->
            assertEquals("/repos/SomPanSveta/spojka-android/releases/latest", request.url.encodedPath)
            respond(
                content = """
                    {
                      "tag_name": "v0.2.0",
                      "html_url": "https://github.com/SomPanSveta/spojka-android/releases/tag/v0.2.0",
                      "body": "### What's new\n- Phase 2 regions\n- GTFS-RT support",
                      "assets": [
                        {
                          "name": "spoj-v0.2.0-universal-release.apk",
                          "browser_download_url": "https://github.com/SomPanSveta/spojka-android/releases/download/v0.2.0/spoj-v0.2.0-universal-release.apk"
                        },
                        {
                          "name": "spoj-v0.2.0-arm64-v8a-release.apk",
                          "browser_download_url": "https://github.com/SomPanSveta/spojka-android/releases/download/v0.2.0/spoj-v0.2.0-arm64-v8a-release.apk"
                        },
                        {
                          "name": "checksums.txt",
                          "browser_download_url": "https://github.com/SomPanSveta/spojka-android/releases/download/v0.2.0/checksums.txt"
                        }
                      ]
                    }
                """.trimIndent(),
                status = HttpStatusCode.OK,
                headers = headersOf(HttpHeaders.ContentType, "application/json"),
            )
        }

        val checker = AppUpdateChecker(SpojHttpClientFactory.create(engine = mockEngine))
        val release = checker.fetchLatestRelease().getOrThrow()

        assertEquals("v0.2.0", release.tagName)
        assertEquals("0.2.0", release.versionName)
        assertEquals("https://github.com/SomPanSveta/spojka-android/releases/tag/v0.2.0", release.htmlUrl)
        assertEquals(
            "https://github.com/SomPanSveta/spojka-android/releases/download/v0.2.0/spoj-v0.2.0-arm64-v8a-release.apk",
            release.apkDownloadUrl,
        )
        assertTrue(release.releaseNotes!!.contains("GTFS-RT"))

        // checkForUpdate returns release when newer, null when current
        assertEquals(release, checker.checkForUpdate("0.1.2").getOrThrow())
        assertNull(checker.checkForUpdate("0.2.0").getOrThrow())
    }

    @Test
    fun `fetchLatestRelease falls back to release APK and handles missing APK or HTTP error`() = runTest {
        val releaseApkEngine = MockEngine {
            respond(
                content = """
                    {
                      "tag_name": "v0.2.1",
                      "html_url": "https://github.com/SomPanSveta/spojka-android/releases/tag/v0.2.1",
                      "body": "",
                      "assets": [
                        {
                          "name": "spoj-debug.apk",
                          "browser_download_url": "https://example.com/spoj-debug.apk"
                        },
                        {
                          "name": "spoj-release.apk",
                          "browser_download_url": "https://example.com/spoj-release.apk"
                        }
                      ]
                    }
                """.trimIndent(),
                status = HttpStatusCode.OK,
                headers = headersOf(HttpHeaders.ContentType, "application/octet-stream"),
            )
        }
        val checker = AppUpdateChecker(SpojHttpClientFactory.create(engine = releaseApkEngine))
        val release = checker.fetchLatestRelease().getOrThrow()
        assertEquals("https://example.com/spoj-release.apk", release.apkDownloadUrl)
        assertNull(release.releaseNotes)

        val errorEngine = MockEngine {
            respond(
                content = """{"message":"API rate limit exceeded"}""",
                status = HttpStatusCode.Forbidden,
                headers = headersOf(HttpHeaders.ContentType, "application/json"),
            )
        }
        val failingChecker = AppUpdateChecker(SpojHttpClientFactory.create(engine = errorEngine), cacheTtlMs = 0L)
        assertTrue(failingChecker.fetchLatestRelease().isFailure)
    }

    @Test
    fun `fetchLatestRelease falls back to GitHub web release page on HTTP 429 rate limit`() = runTest {
        val rateLimitedEngine = MockEngine { request ->
            when {
                request.url.host == "api.github.com" -> respond(
                    content = """{"message":"API rate limit exceeded"}""",
                    status = HttpStatusCode.TooManyRequests,
                    headers = headersOf(HttpHeaders.ContentType, "application/json"),
                )
                request.url.encodedPath.endsWith("/releases/latest") -> respond(
                    content = """<a href="/SomPanSveta/spojka-android/releases/tag/v0.12.3">v0.12.3</a>""",
                    status = HttpStatusCode.OK,
                    headers = headersOf(HttpHeaders.ContentType, "text/html"),
                )
                request.url.encodedPath.endsWith("/releases/expanded_assets/v0.12.3") -> respond(
                    content = """<a href="/SomPanSveta/spojka-android/releases/download/v0.12.3/spojka-v0.12.3-arm64-v8a-release.apk">APK</a>""",
                    status = HttpStatusCode.OK,
                    headers = headersOf(HttpHeaders.ContentType, "text/html"),
                )
                else -> respond(content = "", status = HttpStatusCode.NotFound)
            }
        }
        val checker = AppUpdateChecker(SpojHttpClientFactory.create(engine = rateLimitedEngine), cacheTtlMs = 0L)
        val release = checker.fetchLatestRelease().getOrThrow()
        assertEquals("v0.12.3", release.tagName)
        assertEquals("0.12.3", release.versionName)
        assertEquals(
            "https://github.com/SomPanSveta/spojka-android/releases/download/v0.12.3/spojka-v0.12.3-arm64-v8a-release.apk",
            release.apkDownloadUrl,
        )
    }
}
