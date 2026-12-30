package dev.spojka.transit.core.database.meta

import androidx.sqlite.db.SupportSQLiteDatabase
import dev.spojka.transit.core.model.PinnedRoute
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.lang.reflect.Proxy
import java.sql.Connection
import java.sql.DriverManager

class AppMetaMigrationTest {

    @Test
    fun `MIGRATION_1_2 creates pinned_routes table and unique index while preserving existing v1 data`() {
        DriverManager.getConnection("jdbc:sqlite::memory:").use { conn ->
            createV1Schema(conn)
            seedV1UserData(conn)

            assertEquals(1, AppMetaDatabase.MIGRATION_1_2.startVersion)
            assertEquals(2, AppMetaDatabase.MIGRATION_1_2.endVersion)

            val proxyDb = createExecSqlProxy(conn)
            AppMetaDatabase.MIGRATION_1_2.migrate(proxyDb)

            // Verify existing v1 data was NOT destroyed
            conn.createStatement().use { st ->
                st.executeQuery("SELECT COUNT(*) FROM installed_regions").use { rs ->
                    assertTrue(rs.next())
                    assertEquals(1, rs.getInt(1))
                }
                st.executeQuery("SELECT stop_name FROM favorite_stops WHERE region_id = 'cz_brno_jmk' AND stop_id = 'HL_1'").use { rs ->
                    assertTrue(rs.next())
                    assertEquals("Hlavní nádraží", rs.getString(1))
                }
                st.executeQuery("SELECT active_region_id FROM user_preferences WHERE id = 1").use { rs ->
                    assertTrue(rs.next())
                    assertEquals("cz_brno_jmk", rs.getString(1))
                }
            }

            // Verify pinned_routes columns match PinnedRouteEntity
            val columns = mutableSetOf<String>()
            conn.createStatement().use { st ->
                st.executeQuery("PRAGMA table_info(`pinned_routes`)").use { rs ->
                    while (rs.next()) {
                        columns.add(rs.getString("name"))
                    }
                }
            }
            assertEquals(
                setOf(
                    "id",
                    "region_id",
                    "origin_type",
                    "origin_id",
                    "origin_label",
                    "origin_lat",
                    "origin_lon",
                    "dest_type",
                    "dest_id",
                    "dest_label",
                    "dest_lat",
                    "dest_lon",
                    "created_at_epoch_ms",
                ),
                columns,
            )

            // Verify unique index exists and prevents duplicate (region_id, origin_id, dest_id)
            val indices = mutableListOf<Pair<String, Int>>()
            conn.createStatement().use { st ->
                st.executeQuery("PRAGMA index_list(`pinned_routes`)").use { rs ->
                    while (rs.next()) {
                        indices.add(rs.getString("name") to rs.getInt("unique"))
                    }
                }
            }
            assertTrue(
                "Expected unique index index_pinned_routes_region_origin_dest, got $indices",
                indices.any { it.first == "index_pinned_routes_region_origin_dest" && it.second == 1 },
            )

            // Insert and replace same (region_id, origin_id, dest_id) -> still 1 row
            conn.createStatement().use { st ->
                st.execute(
                    """
                    INSERT OR REPLACE INTO pinned_routes (
                        region_id, origin_type, origin_id, origin_label, origin_lat, origin_lon,
                        dest_type, dest_id, dest_label, dest_lat, dest_lon, created_at_epoch_ms
                    ) VALUES (
                        'cz_brno_jmk', 'STOP', 'S1', 'Česká', 49.197, 16.606,
                        'STOP', 'S2', 'Hlavní nádraží', 49.190, 16.612, 1000
                    )
                    """.trimIndent()
                )
                st.execute(
                    """
                    INSERT OR REPLACE INTO pinned_routes (
                        region_id, origin_type, origin_id, origin_label, origin_lat, origin_lon,
                        dest_type, dest_id, dest_label, dest_lat, dest_lon, created_at_epoch_ms
                    ) VALUES (
                        'cz_brno_jmk', 'STOP', 'S1', 'Česká', 49.197, 16.606,
                        'STOP', 'S2', 'Hlavní nádraží', 49.190, 16.612, 2000
                    )
                    """.trimIndent()
                )
                st.executeQuery("SELECT COUNT(*), MAX(created_at_epoch_ms) FROM pinned_routes").use { rs ->
                    assertTrue(rs.next())
                    assertEquals(1, rs.getInt(1))
                    assertEquals(2000L, rs.getLong(2))
                }
            }
        }
    }

    @Test
    fun `PinnedRouteEntity maps cleanly to and from PinnedRoute model`() {
        val model = PinnedRoute(
            id = 42L,
            regionId = "sk_trencin_tsk",
            originType = "STOP",
            originId = "TN_ZST",
            originLabel = "Železničná stanica",
            originLat = 48.8945,
            originLon = 18.0444,
            destType = "ADDRESS",
            destId = "ADDR_1",
            destLabel = "Mierové námestie",
            destLat = 48.8941,
            destLon = 18.0402,
            createdAtEpochMs = 1_767_100_000_000L,
        )

        val entity = PinnedRouteEntity.fromModel(model)
        assertEquals(model, entity.toModel())
    }

    private fun createV1Schema(conn: Connection) {
        conn.createStatement().use { st ->
            st.execute(
                "CREATE TABLE IF NOT EXISTS `installed_regions` (`region_id` TEXT NOT NULL, `version` TEXT NOT NULL, `db_path` TEXT NOT NULL, `schema_version` INTEGER NOT NULL, `valid_from` INTEGER NOT NULL, `valid_to` INTEGER NOT NULL, `installed_at_epoch_ms` INTEGER NOT NULL, `source_etag` TEXT, `source_last_modified` TEXT, `source_content_length` INTEGER, `db_sha256` TEXT, `size_bytes` INTEGER NOT NULL, `is_active` INTEGER NOT NULL, PRIMARY KEY(`region_id`))"
            )
            st.execute(
                "CREATE TABLE IF NOT EXISTS `favorite_stops` (`region_id` TEXT NOT NULL, `stop_id` TEXT NOT NULL, `stop_name` TEXT NOT NULL, `lat` REAL NOT NULL, `lon` REAL NOT NULL, `sort_order` INTEGER NOT NULL, `added_at_epoch_ms` INTEGER NOT NULL, PRIMARY KEY(`region_id`, `stop_id`))"
            )
            st.execute(
                "CREATE TABLE IF NOT EXISTS `pinned_shortcuts` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `shortcut_type` TEXT NOT NULL, `label` TEXT NOT NULL, `region_id` TEXT NOT NULL, `stop_id` TEXT NOT NULL, `stop_name` TEXT NOT NULL, `lat` REAL NOT NULL, `lon` REAL NOT NULL)"
            )
            st.execute(
                "CREATE TABLE IF NOT EXISTS `search_history` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `region_id` TEXT NOT NULL, `query` TEXT NOT NULL, `stop_id` TEXT, `stop_name` TEXT, `searched_at_epoch_ms` INTEGER NOT NULL)"
            )
            st.execute(
                "CREATE TABLE IF NOT EXISTS `user_preferences` (`id` INTEGER NOT NULL, `active_region_id` TEXT, `wifi_only_updates` INTEGER NOT NULL, `auto_update_enabled` INTEGER NOT NULL, `show_estimated_vehicles` INTEGER NOT NULL, `wheelchair_accessible_only` INTEGER NOT NULL, `expiry_warning_days` INTEGER NOT NULL, `theme_mode` TEXT NOT NULL, `dynamic_color` INTEGER NOT NULL, `app_language` TEXT NOT NULL, `max_transfers` INTEGER NOT NULL, `min_transfer_time_sec` INTEGER NOT NULL, `walking_speed_mps` REAL NOT NULL, PRIMARY KEY(`id`))"
            )
        }
    }

    private fun seedV1UserData(conn: Connection) {
        conn.createStatement().use { st ->
            st.execute(
                "INSERT INTO installed_regions VALUES ('cz_brno_jmk', '20261230', '/tmp/brno.db', 1, 20261201, 20270501, 1700000000, NULL, NULL, 1000, 'abc', 2000, 1)"
            )
            st.execute(
                "INSERT INTO favorite_stops VALUES ('cz_brno_jmk', 'HL_1', 'Hlavní nádraží', 49.190, 16.612, 0, 1700000000)"
            )
            st.execute(
                "INSERT INTO user_preferences VALUES (1, 'cz_brno_jmk', 1, 1, 1, 0, 3, 'SYSTEM', 1, 'SYSTEM', 3, 180, 1.35)"
            )
        }
    }

    private fun createExecSqlProxy(conn: Connection): SupportSQLiteDatabase =
        Proxy.newProxyInstance(
            SupportSQLiteDatabase::class.java.classLoader,
            arrayOf(SupportSQLiteDatabase::class.java),
        ) { _, method, args ->
            when (method.name) {
                "execSQL" -> {
                    val sql = args[0] as String
                    conn.createStatement().use { it.execute(sql) }
                    null
                }
                else -> throw UnsupportedOperationException("Unexpected call: ${method.name}")
            }
        } as SupportSQLiteDatabase
}
