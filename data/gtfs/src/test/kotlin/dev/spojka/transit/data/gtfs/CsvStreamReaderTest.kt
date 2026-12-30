package dev.spojka.transit.data.gtfs

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.io.ByteArrayInputStream
import java.nio.charset.StandardCharsets

class CsvStreamReaderTest {

    @Test
    fun `parses UTF-8 BOM, quoted commas, escaped quotes, and CRLF cleanly`() {
        val rawCsv = "\uFEFFstop_id,stop_name,stop_lat,stop_lon\r\n" +
            "S1,\"Trenčín, \"\"Autobusová\"\" stanica\",48.89557,18.05130\r\n" +
            "S2,Česká,49.19762,16.60558\n"

        val rows = mutableListOf<Triple<String?, String?, Double?>>()
        CsvStreamReader.fromStream(ByteArrayInputStream(rawCsv.toByteArray(StandardCharsets.UTF_8))).use { csv ->
            assertEquals(listOf("stop_id", "stop_name", "stop_lat", "stop_lon"), csv.headers)
            csv.forEachRow { row ->
                rows.add(Triple(row["stop_id"], row["stop_name"], row.getDoubleOrNull("stop_lat")))
            }
        }

        assertEquals(2, rows.size)
        assertEquals("S1", rows[0].first)
        assertEquals("Trenčín, \"Autobusová\" stanica", rows[0].second)
        assertEquals(48.89557, rows[0].third!!, 1e-6)
        assertEquals("S2", rows[1].first)
        assertEquals("Česká", rows[1].second)
    }

    @Test
    fun `missing or empty columns return null`() {
        val rawCsv = "stop_id,platform_code\nS1,\n"
        CsvStreamReader.fromStream(ByteArrayInputStream(rawCsv.toByteArray(StandardCharsets.UTF_8))).use { csv ->
            csv.forEachRow { row ->
                assertEquals("S1", row["stop_id"])
                assertNull(row["platform_code"])
                assertNull(row["nonexistent"])
            }
        }
    }
}
