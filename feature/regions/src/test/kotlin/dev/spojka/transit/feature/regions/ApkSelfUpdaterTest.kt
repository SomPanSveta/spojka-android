package dev.spojka.transit.feature.regions

import dev.spojka.transit.core.network.ManifestClient
import dev.spojka.transit.core.network.SpojHttpClientFactory
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.file.Files

class ApkSelfUpdaterTest {

    @Test
    fun `computeDownloadPercent handles unknown, zero, partial, and complete lengths`() {
        assertEquals(0, ApkSelfUpdater.computeDownloadPercent(1024L, null))
        assertEquals(0, ApkSelfUpdater.computeDownloadPercent(1024L, 0L))
        assertEquals(0, ApkSelfUpdater.computeDownloadPercent(0L, 1000L))
        assertEquals(25, ApkSelfUpdater.computeDownloadPercent(250L, 1000L))
        assertEquals(100, ApkSelfUpdater.computeDownloadPercent(1000L, 1000L))
        assertEquals(100, ApkSelfUpdater.computeDownloadPercent(1500L, 1000L))
    }

    @Test
    fun `downloadApk streams bytes into updates spoj-update apk and transitions to ReadyToInstall`() = runTest {
        val tempRoot = Files.createTempDirectory("spoj-apk-updater-test").toFile()
        try {
            val payload = ByteArray(16_384) { idx -> (idx % 251).toByte() }
            val engine = MockEngine {
                respond(
                    content = payload,
                    status = HttpStatusCode.OK,
                    headers = headersOf(
                        HttpHeaders.ContentType to listOf("application/vnd.android.package-archive"),
                        HttpHeaders.ContentLength to listOf(payload.size.toString()),
                    ),
                )
            }
            val manifestClient = ManifestClient(SpojHttpClientFactory.create(engine = engine))
            val updatesDir = File(tempRoot, ApkSelfUpdater.UPDATES_DIR_NAME)
            val updater = ApkSelfUpdater(
                manifestClient = manifestClient,
                updatesDirProvider = { updatesDir },
            )

            assertEquals(ApkDownloadState.Idle, updater.state.value)

            val result = updater.downloadApk("https://example.com/spoj-v0.4.0.apk")
            assertTrue("Expected success, got $result", result.isSuccess)

            val state = updater.state.value
            assertTrue("Expected ReadyToInstall, got $state", state is ApkDownloadState.ReadyToInstall)
            val apkFile = (state as ApkDownloadState.ReadyToInstall).file
            assertEquals(File(updatesDir, ApkSelfUpdater.APK_FILE_NAME), apkFile)
            assertTrue(apkFile.exists())
            assertArrayEquals(payload, apkFile.readBytes())
            assertFalse(File(updatesDir, "${ApkSelfUpdater.APK_FILE_NAME}.part").exists())

            updater.reset()
            assertEquals(ApkDownloadState.Idle, updater.state.value)
        } finally {
            tempRoot.deleteRecursively()
        }
    }

    @Test
    fun `downloadApk transitions to Error on HTTP failure and cleans up partial file`() = runTest {
        val tempRoot = Files.createTempDirectory("spoj-apk-updater-err-test").toFile()
        try {
            val engine = MockEngine {
                respond(
                    content = "Not Found",
                    status = HttpStatusCode.NotFound,
                )
            }
            val manifestClient = ManifestClient(SpojHttpClientFactory.create(engine = engine))
            val updatesDir = File(tempRoot, ApkSelfUpdater.UPDATES_DIR_NAME)
            val updater = ApkSelfUpdater(
                manifestClient = manifestClient,
                updatesDirProvider = { updatesDir },
            )

            val result = updater.downloadApk("https://example.com/missing.apk")
            assertTrue(result.isFailure)

            val state = updater.state.value
            assertTrue("Expected Error state, got $state", state is ApkDownloadState.Error)
            assertTrue((state as ApkDownloadState.Error).message.contains("404"))
            assertFalse(File(updatesDir, "${ApkSelfUpdater.APK_FILE_NAME}.part").exists())
        } finally {
            tempRoot.deleteRecursively()
        }
    }
}
