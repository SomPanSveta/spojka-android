package dev.spojka.transit.core.database.region

import dev.spojka.transit.core.model.Stop
import dev.spojka.transit.core.model.TextNormalizer
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.file.Files
import java.sql.Connection
import java.sql.DriverManager
import java.sql.ResultSet
import java.time.LocalDate

class StopDisambiguationAndBikeColumnTest {

    private class JdbcReadOnlyDb(private val conn: Connection) : ReadOnlySqlDatabase {
        override val isOpen: Boolean get() = !conn.isClosed

        override fun rawQuery(sql: String, selectionArgs: Array<String>): SqlRowCursor {
            val stmt = conn.prepareStatement(sql)
            selectionArgs.forEachIndexed { idx, arg -> stmt.setString(idx + 1, arg) }
            val rs = stmt.executeQuery()
            return object : SqlRowCursor {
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
        }

        override fun close() {
            if (!conn.isClosed) conn.close()
        }
    }

    @Test
    fun `findDuplicateNormalizedNames detects duplicate stop names across diacritics and case`() {
        val g1 = StopGroup(
            primaryStop = Stop("S1", "Námestie SNP", "namestie snp", 48.14, 17.11),
            platforms = listOf(Stop("S1", "Námestie SNP", "namestie snp", 48.14, 17.11)),
        )
        val g2 = StopGroup(
            primaryStop = Stop("S2", "Namestie SNP", "", 48.20, 17.20),
            platforms = listOf(Stop("S2", "Namestie SNP", "", 48.20, 17.20)),
        )
        val g3 = StopGroup(
            primaryStop = Stop("S3", "Hlavná stanica", "hlavna stanica", 48.15, 17.10),
            platforms = listOf(Stop("S3", "Hlavná stanica", "hlavna stanica", 48.15, 17.10)),
        )

        val dupes = StopDisambiguationFormatter.findDuplicateNormalizedNames(listOf(g1, g2, g3))
        assertEquals(setOf("namestie snp"), dupes)
    }

    @Test
    fun `formatGroupSubtitle formats platform and up to 2 headsigns concisely`() {
        val singlePlat = StopGroup(
            primaryStop = Stop("S1", "Hlavní nádraží", "hlavni nadrazi", 49.19, 16.61, platformCode = "2"),
            platforms = listOf(Stop("S1", "Hlavní nádraží", "hlavni nadrazi", 49.19, 16.61, platformCode = "2")),
            typicalHeadsigns = listOf("Centrum", "Stará osada", "Bystrc"),
        )
        assertEquals(
            "Nást. 2 · smer Centrum, Stará osada",
            StopDisambiguationFormatter.formatGroupSubtitle(
                group = singlePlat,
                isDuplicateName = false,
                platformPrefix = "Nást.",
                directionPrefix = "smer",
            ),
        )

        val duplicateMultiPlat = StopGroup(
            primaryStop = Stop("S_DUP", "Centrum", "centrum", 49.19, 16.61),
            platforms = listOf(
                Stop("S_DUP_A", "Centrum", "centrum", 49.19, 16.61, platformCode = "A"),
                Stop("S_DUP_B", "Centrum", "centrum", 49.19, 16.61, platformCode = "B"),
            ),
            typicalHeadsigns = listOf("Hlavní nádraží"),
        )
        assertEquals(
            "Nást. A, B · směr Hlavní nádraží",
            StopDisambiguationFormatter.formatGroupSubtitle(
                group = duplicateMultiPlat,
                isDuplicateName = true,
                platformPrefix = "Nást.",
                directionPrefix = "směr",
            ),
        )

        val noMetadata = StopGroup(
            primaryStop = Stop("S_PLAIN", "Lesná", "lesna", 49.22, 16.62),
            platforms = listOf(Stop("S_PLAIN", "Lesná", "lesna", 49.22, 16.62)),
        )
        assertNull(
            StopDisambiguationFormatter.formatGroupSubtitle(
                group = noMetadata,
                isDuplicateName = false,
                platformPrefix = "Nást.",
                directionPrefix = "smer",
            ),
        )
    }

    @Test
    fun `formatPlatformSubtitle combines platform code and directions`() {
        val plat = Stop("P1", "Česká", "ceska", 49.197, 16.605, platformCode = "A")
        assertEquals(
            "Nást. A · smer Centrum, Bystrc",
            StopDisambiguationFormatter.formatPlatformSubtitle(
                platform = plat,
                headsigns = listOf("Centrum", "Bystrc", "Modřice"),
                platformPrefix = "Nást.",
                directionPrefix = "smer",
            ),
        )
        assertEquals(
            "Nást. A",
            StopDisambiguationFormatter.formatPlatformSubtitle(
                platform = plat,
                headsigns = emptyList(),
                platformPrefix = "Nást.",
                directionPrefix = "smer",
            ),
        )
    }

    @Test
    fun `RegionDao enriches StopGroups with typical headsigns and handles legacy DB without bikes_allowed column`() = runTest {
        val tempDir = Files.createTempDirectory("spoj-legacy-db-test").toFile()
        try {
            val dbFile = File(tempDir, "legacy_region.db")
            DriverManager.getConnection("jdbc:sqlite:${dbFile.absolutePath}").use { conn ->
                conn.createStatement().use { st ->
                    // Legacy trips table intentionally omits `bikes_allowed`
                    st.execute(
                        """
                        CREATE TABLE stops (
                            stop_id TEXT PRIMARY KEY,
                            stop_name TEXT NOT NULL,
                            stop_name_ascii TEXT NOT NULL,
                            stop_lat REAL NOT NULL,
                            stop_lon REAL NOT NULL,
                            location_type INTEGER NOT NULL DEFAULT 0,
                            parent_station TEXT,
                            platform_code TEXT,
                            zone_id TEXT,
                            wheelchair_boarding INTEGER NOT NULL DEFAULT 0
                        )
                        """.trimIndent()
                    )
                    st.execute(
                        """
                        CREATE TABLE routes (
                            route_id TEXT PRIMARY KEY,
                            agency_id TEXT,
                            route_short_name TEXT NOT NULL,
                            route_long_name TEXT,
                            route_type INTEGER NOT NULL,
                            route_color TEXT,
                            route_text_color TEXT
                        )
                        """.trimIndent()
                    )
                    st.execute(
                        """
                        CREATE TABLE trips (
                            trip_id TEXT PRIMARY KEY,
                            route_id TEXT NOT NULL,
                            service_id TEXT NOT NULL,
                            trip_headsign TEXT,
                            direction_id INTEGER NOT NULL DEFAULT 0,
                            block_id TEXT,
                            shape_id TEXT,
                            wheelchair_accessible INTEGER NOT NULL DEFAULT 0
                        )
                        """.trimIndent()
                    )
                    st.execute(
                        """
                        CREATE TABLE stop_times (
                            trip_id TEXT NOT NULL,
                            stop_sequence INTEGER NOT NULL,
                            stop_id TEXT NOT NULL,
                            arrival_sec INTEGER NOT NULL,
                            departure_sec INTEGER NOT NULL,
                            pickup_type INTEGER NOT NULL DEFAULT 0,
                            drop_off_type INTEGER NOT NULL DEFAULT 0,
                            shape_dist_traveled REAL,
                            PRIMARY KEY (trip_id, stop_sequence)
                        ) WITHOUT ROWID
                        """.trimIndent()
                    )
                    st.execute(
                        """
                        CREATE TABLE calendar (
                            service_id TEXT PRIMARY KEY,
                            monday INTEGER NOT NULL,
                            tuesday INTEGER NOT NULL,
                            wednesday INTEGER NOT NULL,
                            thursday INTEGER NOT NULL,
                            friday INTEGER NOT NULL,
                            saturday INTEGER NOT NULL,
                            sunday INTEGER NOT NULL,
                            start_date INTEGER NOT NULL,
                            end_date INTEGER NOT NULL
                        )
                        """.trimIndent()
                    )
                    st.execute(
                        """
                        CREATE TABLE calendar_dates (
                            service_id TEXT NOT NULL,
                            date INTEGER NOT NULL,
                            exception_type INTEGER NOT NULL,
                            PRIMARY KEY (service_id, date)
                        )
                        """.trimIndent()
                    )
                    st.execute(
                        """
                        CREATE VIRTUAL TABLE stops_fts USING fts4(
                            stop_id,
                            stop_name,
                            stop_name_ascii,
                            notindexed=stop_id,
                            tokenize=unicode61
                        )
                        """.trimIndent()
                    )

                    val name = "Česká"
                    val ascii = TextNormalizer.toAsciiLowercase(name)
                    st.execute("INSERT INTO stops VALUES ('S_CESKA_A', '$name', '$ascii', 49.1976, 16.6056, 0, NULL, 'A', '100', 1)")
                    st.execute("INSERT INTO stops_fts VALUES ('S_CESKA_A', '$name', '$ascii')")
                    st.execute("INSERT INTO routes VALUES ('R1', '99', '1', 'Line 1', 0, 'E30613', 'FFFFFF')")
                    st.execute("INSERT INTO calendar VALUES ('ALL', 1, 1, 1, 1, 1, 1, 1, 20260101, 20271231)")
                    st.execute("INSERT INTO trips VALUES ('T1', 'R1', 'ALL', 'Hlavní nádraží', 0, NULL, NULL, 1)")
                    st.execute("INSERT INTO trips VALUES ('T2', 'R1', 'ALL', 'Stará osada', 1, NULL, NULL, 0)")
                    st.execute("INSERT INTO stop_times VALUES ('T1', 1, 'S_CESKA_A', 28800, 28800, 0, 0, NULL)")
                    st.execute("INSERT INTO stop_times VALUES ('T2', 1, 'S_CESKA_A', 29400, 29400, 0, 0, NULL)")
                }

                val dao = RegionDao(JdbcReadOnlyDb(conn))
                assertFalse("Legacy DB lacks bikes_allowed column", dao.hasBikesAllowedColumn)

                val departures = dao.getDepartures(
                    stopIds = listOf("S_CESKA_A"),
                    serviceDate = LocalDate.of(2026, 6, 1),
                    fromSec = 28_000,
                    limit = 5,
                )
                assertEquals(2, departures.size)
                assertFalse(departures.first().bikesAllowed)

                val groups = dao.searchStopsGrouped("ceska", limit = 5)
                assertEquals(1, groups.size)
                assertEquals(listOf("Hlavní nádraží", "Stará osada"), groups.first().typicalHeadsigns)
                assertEquals(
                    listOf("Hlavní nádraží", "Stará osada"),
                    groups.first().platformHeadsigns["S_CESKA_A"],
                )
            }
        } finally {
            tempDir.deleteRecursively()
        }
    }
}
