package dev.spojka.transit.data.gtfs

import dev.spojka.transit.core.database.region.ReadOnlySqlDatabase
import dev.spojka.transit.core.database.region.ReadOnlySqlOpener
import dev.spojka.transit.core.database.region.RegionDatabaseManager
import dev.spojka.transit.core.database.region.SqlRowCursor
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.io.FileOutputStream
import java.nio.charset.StandardCharsets
import java.nio.file.Files
import java.sql.Connection
import java.sql.DriverManager
import java.sql.PreparedStatement
import java.sql.ResultSet
import java.sql.Types
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class GtfsZipImporterTest {

    private class JdbcWritableOpener : WritableSqlOpener {
        override fun openOrCreate(dbFile: File): SqlWritableDatabase {
            dbFile.parentFile?.mkdirs()
            val conn = DriverManager.getConnection("jdbc:sqlite:${dbFile.absolutePath}")
            return JdbcWritableDb(conn)
        }
    }

    private class JdbcWritableDb(private val conn: Connection) : SqlWritableDatabase {
        override fun execSQL(sql: String) {
            conn.createStatement().use { it.execute(sql) }
        }

        override fun beginTransaction() {
            conn.autoCommit = false
        }

        override fun setTransactionSuccessful() {
            conn.commit()
        }

        override fun endTransaction() {
            if (!conn.autoCommit) {
                runCatching { conn.autoCommit = true }
            }
        }

        override fun compileInsert(sql: String): SqlPreparedInsert =
            JdbcPreparedInsert(conn.prepareStatement(sql))

        override fun close() {
            if (!conn.isClosed) conn.close()
        }
    }

    private class JdbcPreparedInsert(private val ps: PreparedStatement) : SqlPreparedInsert {
        override fun clearBindings() = ps.clearParameters()
        override fun bindString(index: Int, value: String) = ps.setString(index, value)
        override fun bindLong(index: Int, value: Long) = ps.setLong(index, value)
        override fun bindDouble(index: Int, value: Double) = ps.setDouble(index, value)
        override fun bindNull(index: Int) = ps.setNull(index, Types.NULL)
        override fun executeInsert() {
            ps.executeUpdate()
        }

        override fun close() = ps.close()
    }

    private class JdbcReadOnlyOpener : ReadOnlySqlOpener {
        override fun openReadOnly(dbFile: File): ReadOnlySqlDatabase {
            val conn = DriverManager.getConnection("jdbc:sqlite:${dbFile.absolutePath}")
            return object : ReadOnlySqlDatabase {
                override val isOpen: Boolean get() = !conn.isClosed
                override fun rawQuery(sql: String, selectionArgs: Array<String>): SqlRowCursor {
                    val ps = conn.prepareStatement(sql)
                    selectionArgs.forEachIndexed { idx, arg -> ps.setString(idx + 1, arg) }
                    val rs: ResultSet = ps.executeQuery()
                    return object : SqlRowCursor {
                        override fun moveToNext(): Boolean = rs.next()
                        override fun getString(index: Int): String? = rs.getString(index + 1)
                        override fun getInt(index: Int): Int = rs.getInt(index + 1)
                        override fun getLong(index: Int): Long = rs.getLong(index + 1)
                        override fun getDouble(index: Int): Double = rs.getDouble(index + 1)
                        override fun isNull(index: Int): Boolean = rs.getObject(index + 1) == null
                        override fun close() {
                            rs.close()
                            ps.close()
                        }
                    }
                }

                override fun close() {
                    if (!conn.isClosed) conn.close()
                }
            }
        }
    }

    @Test
    fun `GtfsZipImporter streams UTF-8 BOM GTFS ZIP into canonical schema_version 1 SQLite DB`() = runTest {
        val tempDir = Files.createTempDirectory("spoj-gtfs-import").toFile()
        try {
            val zipFile = File(tempDir, "trencin_fixture.zip")
            createSampleGtfsZip(zipFile)

            val stagingDb = File(tempDir, "region_sk_trencin_tsk_staging.db")
            val importer = GtfsZipImporter(JdbcWritableOpener())
            val summary = importer.importZipToStagingDb(
                zipFile = zipFile,
                stagingDbFile = stagingDb,
                regionId = "sk_trencin_tsk",
                defaultTimezone = "Europe/Bratislava",
            )

            assertEquals(2, summary.stopCount)
            assertEquals(1, summary.routeCount)
            assertEquals(1, summary.tripCount)
            assertEquals(2, summary.stopTimeCount)
            assertEquals(3, summary.shapePointCount)
            assertEquals(1, summary.transferCount)
            assertEquals(20260101, summary.validFrom)
            assertEquals(20271231, summary.validTo)

            val regionsDir = File(tempDir, "regions").apply { mkdirs() }
            val liveDb = File(regionsDir, "region_sk_trencin_tsk.db")
            stagingDb.copyTo(liveDb, overwrite = true)

            val dbManager = RegionDatabaseManager(regionsDir, JdbcReadOnlyOpener())
            dbManager.use { mgr ->
                val validation = mgr.validateRegionDatabaseFile(liveDb)
                assertTrue("Expected valid imported DB: ${validation.errorMessage}", validation.isValid)
                assertEquals(1, validation.schemaVersion)
                assertEquals("Europe/Bratislava", validation.feedMeta?.timezone)

                val hits = mgr.withRegionDao("sk_trencin_tsk") { dao -> dao.searchStops("trencin") }!!
                assertEquals(2, hits.size)

                val stopTimes = mgr.withRegionDao("sk_trencin_tsk") { dao -> dao.getTripStopTimes("TRIP_1") }!!
                assertEquals(2, stopTimes.size)
                assertEquals(90_900, stopTimes[1].arrivalSec) // 25:15:00

                val shapes = mgr.withRegionDao("sk_trencin_tsk") { dao -> dao.getShapePoints("SHP_1") }!!
                assertEquals(3, shapes.size)
            }
        } finally {
            tempDir.deleteRecursively()
        }
    }

    private fun createSampleGtfsZip(zipFile: File) {
        ZipOutputStream(FileOutputStream(zipFile)).use { zos ->
            fun addEntry(name: String, content: String) {
                zos.putNextEntry(ZipEntry(name))
                zos.write(content.toByteArray(StandardCharsets.UTF_8))
                zos.closeEntry()
            }

            addEntry(
                "agency.txt",
                "\uFEFFagency_id,agency_name,agency_url,agency_timezone\n" +
                    "SADTN,SAD Trenčín a.s.,https://sadtn.sk,Europe/Bratislava\n",
            )
            addEntry(
                "stops.txt",
                "\uFEFFstop_id,stop_name,stop_lat,stop_lon,platform_code\n" +
                    "ST1,\"Trenčín, AS\",48.895569,18.051300,1\n" +
                    "ST2,\"Trenčín, Hasičská\",48.896332,18.042120,2\n",
            )
            addEntry(
                "routes.txt",
                "\uFEFFroute_id,agency_id,route_short_name,route_long_name,route_type,route_color\n" +
                    "R1,SADTN,309418,Trenčín - Dubnica,3,0055AA\n",
            )
            addEntry(
                "calendar.txt",
                "service_id,monday,tuesday,wednesday,thursday,friday,saturday,sunday,start_date,end_date\n" +
                    "SVC1,1,1,1,1,1,1,1,20260101,20271231\n",
            )
            addEntry(
                "trips.txt",
                "route_id,service_id,trip_id,trip_headsign,direction_id,shape_id\n" +
                    "R1,SVC1,TRIP_1,Hasičská,0,SHP_1\n",
            )
            addEntry(
                "stop_times.txt",
                "trip_id,arrival_time,departure_time,stop_id,stop_sequence,shape_dist_traveled\n" +
                    "TRIP_1,25:05:00,25:05:00,ST1,1,0.0\n" +
                    "TRIP_1,25:15:00,25:15:00,ST2,2,1.2\n",
            )
            addEntry(
                "shapes.txt",
                "shape_id,shape_pt_lat,shape_pt_lon,shape_pt_sequence,shape_dist_traveled\n" +
                    "SHP_1,48.89557,18.05130,1,0.0\n" +
                    "SHP_1,48.89600,18.04700,2,0.6\n" +
                    "SHP_1,48.89633,18.04212,3,1.2\n",
            )
            addEntry(
                "transfers.txt",
                "from_stop_id,to_stop_id,transfer_type,min_transfer_time\n" +
                    "ST1,ST2,2,180\n",
            )
        }
    }
}
