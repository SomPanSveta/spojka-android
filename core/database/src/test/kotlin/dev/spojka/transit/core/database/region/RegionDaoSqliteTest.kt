package dev.spojka.transit.core.database.region

import dev.spojka.transit.core.model.TextNormalizer
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.file.Files
import java.sql.Connection
import java.sql.DriverManager
import java.sql.ResultSet
import java.time.LocalDate

class RegionDaoSqliteTest {

    private class JdbcReadOnlyOpener : ReadOnlySqlOpener {
        override fun openReadOnly(dbFile: File): ReadOnlySqlDatabase {
            val conn = DriverManager.getConnection("jdbc:sqlite:${dbFile.absolutePath}")
            return JdbcReadOnlyDb(conn)
        }
    }

    private class JdbcReadOnlyDb(private val conn: Connection) : ReadOnlySqlDatabase {
        override val isOpen: Boolean get() = !conn.isClosed

        override fun rawQuery(sql: String, selectionArgs: Array<String>): SqlRowCursor {
            val stmt = conn.prepareStatement(sql)
            selectionArgs.forEachIndexed { idx, arg ->
                stmt.setString(idx + 1, arg)
            }
            val rs = stmt.executeQuery()
            return JdbcCursor(stmt, rs)
        }

        override fun close() {
            if (!conn.isClosed) conn.close()
        }
    }

    private class JdbcCursor(
        private val stmt: java.sql.PreparedStatement,
        private val rs: ResultSet,
    ) : SqlRowCursor {
        override fun moveToNext(): Boolean = rs.next()
        override fun getString(index: Int): String? = rs.getString(index + 1)
        override fun getInt(index: Int): Int = rs.getInt(index + 1)
        override fun getLong(index: Int): Long = rs.getLong(index + 1)
        override fun getDouble(index: Int): Double = rs.getDouble(index + 1)
        override fun isNull(index: Int): Boolean = rs.getObject(index + 1) == null
        override fun close() {
            rs.close()
            stmt.close()
        }
    }

    @Test
    fun `RegionDao supports FTS5 diacritics, sentinel coord filtering, and midnight spillover`() = runTest {
        val tempDir = Files.createTempDirectory("spoj-db-test").toFile()
        try {
            val dbFile = File(tempDir, RegionSchema.regionDbFileName("cz_brno_jmk"))
            populateSampleRegionDb(dbFile)

            val manager = RegionDatabaseManager(tempDir, JdbcReadOnlyOpener())
            manager.use {
                val validation = it.validateRegionDatabaseFile(dbFile)
                assertTrue("Expected valid DB: ${validation.errorMessage}", validation.isValid)
                assertEquals(1, validation.schemaVersion)
                assertEquals(3, validation.stopCount)
                assertEquals(20270501, validation.feedMeta?.validTo)

                // FTS5 diacritic-insensitive search + "hl. n." abbreviation expansion
                val hlMatches = it.withRegionDao("cz_brno_jmk") { dao -> dao.searchStops("hl. n.") }!!
                assertEquals(1, hlMatches.size)
                assertEquals("S1", hlMatches.first().stopId)

                val ceskaMatches = it.withRegionDao("cz_brno_jmk") { dao -> dao.searchStops("ceska") }!!
                assertEquals(1, ceskaMatches.size)
                assertEquals("Česká", ceskaMatches.first().stopName)

                // Sentinel stop (-1.0, -1.0) is still searchable by name...
                val sentinelSearch = it.withRegionDao("cz_brno_jmk") { dao -> dao.searchStops("Sentinel") }!!
                assertEquals(1, sentinelSearch.size)

                // ...but excluded from nearby geo queries!
                val nearby = it.withRegionDao("cz_brno_jmk") { dao ->
                    dao.getNearbyStops(lat = -1.0, lon = -1.0, radiusMeters = 5000.0)
                }!!
                assertTrue("Sentinel coords must be excluded from nearby stops", nearby.isEmpty())

                // Midnight spillover: at 00:10 on Saturday (2026-12-26), Friday's 24:15:00 trip must appear first!
                val departures = it.withRegionDao("cz_brno_jmk") { dao ->
                    dao.getDepartures(
                        stopIds = listOf("S1"),
                        serviceDate = LocalDate.of(2026, 12, 26),
                        fromSec = 600, // 00:10:00
                        limit = 10,
                    )
                }!!
                assertEquals(2, departures.size)
                assertEquals("N94", departures[0].routeShortName)
                assertEquals(87_300, departures[0].scheduledDepartureSec) // 24:15:00 on Friday
                assertEquals(900, departures[0].effectiveTimeSec)        // 00:15:00 today
                assertEquals("1", departures[1].routeShortName)
                assertEquals(18_000, departures[1].effectiveTimeSec)     // 05:00:00 today
            }

            // Corrupt file fails validation cleanly
            val corruptFile = File(tempDir, "corrupt.db")
            corruptFile.writeText("NOT A SQLITE DATABASE")
            val invalid = RegionDatabaseManager(tempDir, JdbcReadOnlyOpener())
                .use { it.validateRegionDatabaseFile(corruptFile) }
            assertFalse(invalid.isValid)
        } finally {
            tempDir.deleteRecursively()
        }
    }

    private fun populateSampleRegionDb(dbFile: File) {
        DriverManager.getConnection("jdbc:sqlite:${dbFile.absolutePath}").use { conn ->
            conn.createStatement().use { st ->
                st.execute(RegionSchema.PRAGMA_PAGE_SIZE)
                RegionSchema.TABLE_DDL.forEach { st.execute(it) }
                st.execute("INSERT INTO feed_meta VALUES ('schema_version', '1')")
                st.execute("INSERT INTO feed_meta VALUES ('region_id', 'cz_brno_jmk')")
                st.execute("INSERT INTO feed_meta VALUES ('valid_from', '20261223')")
                st.execute("INSERT INTO feed_meta VALUES ('valid_to', '20270501')")

                val stops = listOf(
                    Triple("S1", "Hlavní nádraží", 49.19035 to 16.61234),
                    Triple("S2", "Česká", 49.19762 to 16.60558),
                    Triple("S3", "Sentinel Stop", -1.0 to -1.0),
                )
                for ((id, name, coords) in stops) {
                    val ascii = TextNormalizer.toAsciiLowercase(name)
                    st.execute(
                        "INSERT INTO stops (stop_id, stop_name, stop_name_ascii, stop_lat, stop_lon) " +
                            "VALUES ('$id', '$name', '$ascii', ${coords.first}, ${coords.second})"
                    )
                    st.execute("INSERT INTO stops_fts (stop_id, stop_name, stop_name_ascii) VALUES ('$id', '$name', '$ascii')")
                }

                st.execute("INSERT INTO routes VALUES ('R1', '99', '1', 'Řečkovice - Bystrc', 0, 'E30613', 'FFFFFF')")
                st.execute("INSERT INTO routes VALUES ('RN94', '99', 'N94', 'Night line', 3, '000000', 'FFFFFF')")

                st.execute("INSERT INTO calendar VALUES ('FRI', 0, 0, 0, 0, 1, 0, 0, 20261201, 20270501)")
                st.execute("INSERT INTO calendar VALUES ('SAT', 0, 0, 0, 0, 0, 1, 0, 20261201, 20270501)")

                st.execute("INSERT INTO trips VALUES ('T_NIGHT', 'RN94', 'FRI', 'Modřice', 0, NULL, NULL, 1, 0)")
                st.execute("INSERT INTO trips VALUES ('T_MORN', 'R1', 'SAT', 'Bystrc', 0, NULL, NULL, 1, 0)")

                st.execute("INSERT INTO stop_times VALUES ('T_NIGHT', 1, 'S1', 87300, 87300, 0, 0, NULL)")
                st.execute("INSERT INTO stop_times VALUES ('T_MORN', 1, 'S1', 18000, 18000, 0, 0, NULL)")

                RegionSchema.INDEX_DDL.forEach { st.execute(it) }
                st.execute(RegionSchema.PRAGMA_USER_VERSION)
            }
        }
    }
}
