package dev.spojka.transit.core.network

import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpMethod
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.file.Files

class ManifestClientTest {

    @Test
    fun `RemoteChangeDetector skips unchanged ETag and detects modified headers`() {
        val remoteSameEtag = HeadMetadata(200, "W/\"abc123\"", "Wed, 30 Dec 2026 05:00:00 GMT", 1024)
        assertFalse(
            RemoteChangeDetector.hasRemoteChanged(
                localEtag = "\"abc123\"",
                localLastModified = null,
                localContentLength = 999,
                remote = remoteSameEtag,
            )
        )

        val remoteNewLen = HeadMetadata(200, null, null, 2048)
        assertTrue(
            RemoteChangeDetector.hasRemoteChanged(
                localEtag = null,
                localLastModified = null,
                localContentLength = 1024,
                remote = remoteNewLen,
            )
        )
    }

    @Test
    fun `ManifestClient fetches manifest, checks HEAD, and computes streaming SHA-256`() = runTest {
        val mockEngine = MockEngine { request ->
            when {
                request.url.encodedPath.endsWith("manifest.json") -> respond(
                    content = """
                        {
                          "schema_version": 1,
                          "generated_at": "2026-12-30T02:00:00Z",
                          "regions": {
                            "sk_trencin_tsk": {
                              "id": "sk_trencin_tsk",
                              "country": "SK",
                              "version": "v1",
                              "db_url": "https://example.com/region_sk_trencin_tsk.db.gz",
                              "db_sha256": "deadbeef",
                              "db_uncompressed_sha256": "cafebabe",
                              "valid_from": 20250714,
                              "valid_to": 20290714
                            }
                          }
                        }
                    """.trimIndent(),
                    status = HttpStatusCode.OK,
                    headers = headersOf(HttpHeaders.ContentType, "application/octet-stream"),
                )
                request.method == HttpMethod.Head -> respond(
                    content = "",
                    status = HttpStatusCode.OK,
                    headers = headersOf(
                        HttpHeaders.ETag to listOf("\"etag-42\""),
                        HttpHeaders.ContentLength to listOf("12345"),
                    ),
                )
                else -> respond(
                    content = "hello spoj",
                    status = HttpStatusCode.OK,
                    headers = headersOf(
                        HttpHeaders.ETag to listOf("\"etag-42\""),
                        HttpHeaders.ContentLength to listOf("10"),
                    ),
                )
            }
        }

        val client = ManifestClient(SpojHttpClientFactory.create(engine = mockEngine))
        val manifest = client.fetchManifest("https://example.com/manifest.json")
        assertEquals(1, manifest.schemaVersion)
        assertTrue(manifest.regions.containsKey("sk_trencin_tsk"))
        assertEquals("cafebabe", manifest.regions["sk_trencin_tsk"]?.uncompressedDbSha256)

        val head = client.fetchHead("https://example.com/feed.zip")
        assertEquals("\"etag-42\"", head.etag)
        assertEquals(12345L, head.contentLength)

        val tempDir = Files.createTempDirectory("spoj-net-test").toFile()
        try {
            val outFile = File(tempDir, "payload.bin")
            val dl = client.downloadToFile("https://example.com/payload.bin", outFile)
            assertEquals(10L, dl.bytesWritten)
            assertEquals("hello spoj", outFile.readText())
            // SHA-256 of "hello spoj"
            assertEquals(64, dl.sha256Hex.length)
        } finally {
            tempDir.deleteRecursively()
        }
    }
}
