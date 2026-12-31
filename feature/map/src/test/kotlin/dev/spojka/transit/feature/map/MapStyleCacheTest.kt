package dev.spojka.transit.feature.map

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class MapStyleCacheTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun `writes and reads valid style json atomically and rejects invalid payloads`() {
        val dir = tempFolder.newFolder("style_cache")
        assertNull(MapStyleCache.readCachedStyleJson(dir))
        assertTrue(MapStyleCache.isStale(dir))

        assertFalse(MapStyleCache.writeCachedStyleJson(dir, "<html>error</html>"))
        assertFalse(MapStyleCache.writeCachedStyleJson(dir, "{}"))
        assertNull(MapStyleCache.readCachedStyleJson(dir))

        val validStyle = """{"version":8,"name":"Liberty","sources":{"openmaptiles":{"type":"vector"}},"layers":[]}"""
        assertTrue(MapStyleCache.writeCachedStyleJson(dir, validStyle))
        assertEquals(validStyle, MapStyleCache.readCachedStyleJson(dir))
        assertFalse(MapStyleCache.isStale(dir))

        // Older than 24h is considered stale
        val file = MapStyleCache.cacheFile(dir)
        val now = System.currentTimeMillis()
        file.setLastModified(now - MapStyleCache.STYLE_TTL_MS - 60_000L)
        assertTrue(MapStyleCache.isStale(dir, nowMs = now))
    }
}
