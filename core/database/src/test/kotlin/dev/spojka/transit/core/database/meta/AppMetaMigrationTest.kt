package dev.spojka.transit.core.database.meta

import androidx.sqlite.db.SupportSQLiteDatabase
import dev.spojka.transit.core.model.PinnedRoute
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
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

    @Test
    fun `v1 to v2 to v3 migration preserves all user tables and creates commute_watches schema with CRUD`() {
        DriverManager.getConnection("jdbc:sqlite::memory:").use { conn ->
            createV1Schema(conn)
            seedV1UserData(conn)

            val proxyDb = createExecSqlProxy(conn)

            // Step 1: v1 -> v2
            AppMetaDatabase.MIGRATION_1_2.migrate(proxyDb)

            // Seed v2 pinned_routes row before migrating to v3
            conn.createStatement().use { st ->
                st.execute(
                    """
                    INSERT INTO pinned_routes (
                        id, region_id, origin_type, origin_id, origin_label, origin_lat, origin_lon,
                        dest_type, dest_id, dest_label, dest_lat, dest_lon, created_at_epoch_ms
                    ) VALUES (
                        10, 'cz_brno_jmk', 'STOP', 'S1', 'Česká', 49.197, 16.606,
                        'STOP', 'S2', 'Hlavní nádraží', 49.190, 16.612, 1700000500
                    )
                    """.trimIndent()
                )
            }

            // Step 2: v2 -> v3
            assertEquals(2, AppMetaDatabase.MIGRATION_2_3.startVersion)
            assertEquals(3, AppMetaDatabase.MIGRATION_2_3.endVersion)
            AppMetaDatabase.MIGRATION_2_3.migrate(proxyDb)

            // Verify all existing v1 & v2 tables and rows are preserved intact
            conn.createStatement().use { st ->
                st.executeQuery("SELECT COUNT(*) FROM installed_regions").use { rs ->
                    assertTrue(rs.next())
                    assertEquals(1, rs.getInt(1))
                }
                st.executeQuery("SELECT stop_name FROM favorite_stops WHERE region_id = 'cz_brno_jmk' AND stop_id = 'HL_1'").use { rs ->
                    assertTrue(rs.next())
                    assertEquals("Hlavní nádraží", rs.getString(1))
                }
                st.executeQuery("SELECT label FROM pinned_shortcuts WHERE shortcut_type = 'HOME'").use { rs ->
                    assertTrue(rs.next())
                    assertEquals("Domov", rs.getString(1))
                }
                st.executeQuery("SELECT query FROM search_history WHERE region_id = 'cz_brno_jmk'").use { rs ->
                    assertTrue(rs.next())
                    assertEquals("Česká", rs.getString(1))
                }
                st.executeQuery("SELECT active_region_id FROM user_preferences WHERE id = 1").use { rs ->
                    assertTrue(rs.next())
                    assertEquals("cz_brno_jmk", rs.getString(1))
                }
                st.executeQuery("SELECT origin_label, dest_label FROM pinned_routes WHERE id = 10").use { rs ->
                    assertTrue(rs.next())
                    assertEquals("Česká", rs.getString(1))
                    assertEquals("Hlavní nádraží", rs.getString(2))
                }
            }

            // Verify commute_watches columns, nullability, types, and primary key
            data class ColumnMeta(val type: String, val notNull: Int, val pk: Int)
            val columns = mutableMapOf<String, ColumnMeta>()
            conn.createStatement().use { st ->
                st.executeQuery("PRAGMA table_info(`commute_watches`)").use { rs ->
                    while (rs.next()) {
                        columns[rs.getString("name")] = ColumnMeta(
                            type = rs.getString("type"),
                            notNull = rs.getInt("notnull"),
                            pk = rs.getInt("pk"),
                        )
                    }
                }
            }
            assertEquals(
                mapOf(
                    "pinned_route_id" to ColumnMeta("INTEGER", 1, 1),
                    "region_id" to ColumnMeta("TEXT", 1, 0),
                    "label" to ColumnMeta("TEXT", 1, 0),
                    "departure_minutes_of_day" to ColumnMeta("INTEGER", 1, 0),
                    "days_of_week_mask" to ColumnMeta("INTEGER", 1, 0),
                    "lead_minutes" to ColumnMeta("INTEGER", 1, 0),
                    "delay_threshold_minutes" to ColumnMeta("INTEGER", 1, 0),
                    "enabled" to ColumnMeta("INTEGER", 1, 0),
                    "last_notified_date_iso" to ColumnMeta("TEXT", 0, 0),
                ),
                columns,
            )

            // Verify index on region_id exists
            val indices = mutableListOf<String>()
            conn.createStatement().use { st ->
                st.executeQuery("PRAGMA index_list(`commute_watches`)").use { rs ->
                    while (rs.next()) {
                        indices.add(rs.getString("name"))
                    }
                }
            }
            assertTrue(
                "Expected index index_commute_watches_region_id, got $indices",
                "index_commute_watches_region_id" in indices,
            )

            val indexedCols = mutableListOf<String>()
            conn.createStatement().use { st ->
                st.executeQuery("PRAGMA index_info(`index_commute_watches_region_id`)").use { rs ->
                    while (rs.next()) {
                        indexedCols.add(rs.getString("name"))
                    }
                }
            }
            assertEquals(listOf("region_id"), indexedCols)

            // Verify full CRUD lifecycle against migrated schema
            conn.createStatement().use { st ->
                // Upsert two watches
                st.execute(
                    """
                    INSERT OR REPLACE INTO commute_watches (
                        pinned_route_id, region_id, label, departure_minutes_of_day,
                        days_of_week_mask, lead_minutes, delay_threshold_minutes, enabled, last_notified_date_iso
                    ) VALUES (
                        10, 'cz_brno_jmk', 'Ráno do práce', 450, 31, 20, 4, 1, NULL
                    )
                    """.trimIndent()
                )
                st.execute(
                    """
                    INSERT OR REPLACE INTO commute_watches (
                        pinned_route_id, region_id, label, departure_minutes_of_day,
                        days_of_week_mask, lead_minutes, delay_threshold_minutes, enabled, last_notified_date_iso
                    ) VALUES (
                        20, 'sk_trencin_tsk', 'Víkend vlak', 540, 96, 15, 5, 0, NULL
                    )
                    """.trimIndent()
                )

                // Query getAllEnabled()
                st.executeQuery("SELECT pinned_route_id, label, last_notified_date_iso FROM commute_watches WHERE enabled = 1").use { rs ->
                    assertTrue(rs.next())
                    assertEquals(10L, rs.getLong(1))
                    assertEquals("Ráno do práce", rs.getString(2))
                    assertNull(rs.getString(3))
                    assertTrue(!rs.next())
                }

                // Query observeByRegion()
                st.executeQuery("SELECT COUNT(*) FROM commute_watches WHERE region_id = 'cz_brno_jmk'").use { rs ->
                    assertTrue(rs.next())
                    assertEquals(1, rs.getInt(1))
                }

                // updateLastNotified()
                st.execute("UPDATE commute_watches SET last_notified_date_iso = '2026-12-30' WHERE pinned_route_id = 10")
                st.executeQuery("SELECT last_notified_date_iso FROM commute_watches WHERE pinned_route_id = 10").use { rs ->
                    assertTrue(rs.next())
                    assertEquals("2026-12-30", rs.getString(1))
                }

                // Upsert replace on same PK
                st.execute(
                    """
                    INSERT OR REPLACE INTO commute_watches (
                        pinned_route_id, region_id, label, departure_minutes_of_day,
                        days_of_week_mask, lead_minutes, delay_threshold_minutes, enabled, last_notified_date_iso
                    ) VALUES (
                        10, 'cz_brno_jmk', 'Ráno do práce (aktualizované)', 465, 31, 25, 3, 1, '2026-12-30'
                    )
                    """.trimIndent()
                )
                st.executeQuery("SELECT label, departure_minutes_of_day, lead_minutes FROM commute_watches WHERE pinned_route_id = 10").use { rs ->
                    assertTrue(rs.next())
                    assertEquals("Ráno do práce (aktualizované)", rs.getString(1))
                    assertEquals(465, rs.getInt(2))
                    assertEquals(25, rs.getInt(3))
                }

                // deleteByRouteId()
                st.execute("DELETE FROM commute_watches WHERE pinned_route_id = 10")
                st.executeQuery("SELECT COUNT(*) FROM commute_watches").use { rs ->
                    assertTrue(rs.next())
                    assertEquals(1, rs.getInt(1))
                }
            }
        }
    }

    @Test
    fun `CommuteWatchEntity has expected default values`() {
        val watch = CommuteWatchEntity(
            pinnedRouteId = 7L,
            regionId = "cz_brno_jmk",
            label = "Do práce",
            departureMinutesOfDay = 450,
        )
        assertEquals(7L, watch.pinnedRouteId)
        assertEquals("cz_brno_jmk", watch.regionId)
        assertEquals("Do práce", watch.label)
        assertEquals(450, watch.departureMinutesOfDay)
        assertEquals(31, watch.daysOfWeekMask)
        assertEquals(20, watch.leadMinutes)
        assertEquals(4, watch.delayThresholdMinutes)
        assertTrue(watch.enabled)
        assertNull(watch.lastNotifiedDateIso)
    }

    @Test
    fun `MIGRATION_3_4 adds search_bar_at_bottom defaulting to true without losing preferences`() {
        DriverManager.getConnection("jdbc:sqlite::memory:").use { conn ->
            createV1Schema(conn)
            seedV1UserData(conn)

            val proxyDb = createExecSqlProxy(conn)
            AppMetaDatabase.MIGRATION_1_2.migrate(proxyDb)
            AppMetaDatabase.MIGRATION_2_3.migrate(proxyDb)

            assertEquals(3, AppMetaDatabase.MIGRATION_3_4.startVersion)
            assertEquals(4, AppMetaDatabase.MIGRATION_3_4.endVersion)
            AppMetaDatabase.MIGRATION_3_4.migrate(proxyDb)

            conn.createStatement().use { st ->
                st.executeQuery("SELECT active_region_id, search_bar_at_bottom FROM user_preferences WHERE id = 1").use { rs ->
                    assertTrue(rs.next())
                    assertEquals("cz_brno_jmk", rs.getString(1))
                    assertEquals(1, rs.getInt(2))
                }
                st.execute("UPDATE user_preferences SET search_bar_at_bottom = 0 WHERE id = 1")
                st.executeQuery("SELECT search_bar_at_bottom FROM user_preferences WHERE id = 1").use { rs ->
                    assertTrue(rs.next())
                    assertEquals(0, rs.getInt(1))
                }
            }
        }
    }

    @Test
    fun `MIGRATION_4_5 switches default search bar position to top while preserving user preferences`() {
        DriverManager.getConnection("jdbc:sqlite::memory:").use { conn ->
            createV1Schema(conn)
            seedV1UserData(conn)

            val proxyDb = createExecSqlProxy(conn)
            AppMetaDatabase.MIGRATION_1_2.migrate(proxyDb)
            AppMetaDatabase.MIGRATION_2_3.migrate(proxyDb)
            AppMetaDatabase.MIGRATION_3_4.migrate(proxyDb)

            assertEquals(4, AppMetaDatabase.MIGRATION_4_5.startVersion)
            assertEquals(5, AppMetaDatabase.MIGRATION_4_5.endVersion)
            AppMetaDatabase.MIGRATION_4_5.migrate(proxyDb)

            conn.createStatement().use { st ->
                st.executeQuery("SELECT active_region_id, search_bar_at_bottom FROM user_preferences WHERE id = 1").use { rs ->
                    assertTrue(rs.next())
                    assertEquals("cz_brno_jmk", rs.getString(1))
                    assertEquals(0, rs.getInt(2))
                }
                // User can still opt into bottom search bar in Settings
                st.execute("UPDATE user_preferences SET search_bar_at_bottom = 1 WHERE id = 1")
                st.executeQuery("SELECT search_bar_at_bottom FROM user_preferences WHERE id = 1").use { rs ->
                    assertTrue(rs.next())
                    assertEquals(1, rs.getInt(1))
                }
            }
        }
    }

    @Test
    fun `MIGRATION_5_6 adds include_walking_time defaulting to false without losing preferences`() {
        DriverManager.getConnection("jdbc:sqlite::memory:").use { conn ->
            createV1Schema(conn)
            seedV1UserData(conn)

            val proxyDb = createExecSqlProxy(conn)
            AppMetaDatabase.MIGRATION_1_2.migrate(proxyDb)
            AppMetaDatabase.MIGRATION_2_3.migrate(proxyDb)
            AppMetaDatabase.MIGRATION_3_4.migrate(proxyDb)
            AppMetaDatabase.MIGRATION_4_5.migrate(proxyDb)

            assertEquals(5, AppMetaDatabase.MIGRATION_5_6.startVersion)
            assertEquals(6, AppMetaDatabase.MIGRATION_5_6.endVersion)
            AppMetaDatabase.MIGRATION_5_6.migrate(proxyDb)

            conn.createStatement().use { st ->
                st.executeQuery("SELECT active_region_id, include_walking_time FROM user_preferences WHERE id = 1").use { rs ->
                    assertTrue(rs.next())
                    assertEquals("cz_brno_jmk", rs.getString(1))
                    assertEquals(0, rs.getInt(2))
                }
                st.execute("UPDATE user_preferences SET include_walking_time = 1 WHERE id = 1")
                st.executeQuery("SELECT include_walking_time FROM user_preferences WHERE id = 1").use { rs ->
                    assertTrue(rs.next())
                    assertEquals(1, rs.getInt(1))
                }
            }
        }
    }

    @Test
    fun `MIGRATION_6_7 adds bikes_only defaulting to false without losing preferences`() {
        DriverManager.getConnection("jdbc:sqlite::memory:").use { conn ->
            createV1Schema(conn)
            seedV1UserData(conn)

            val proxyDb = createExecSqlProxy(conn)
            AppMetaDatabase.MIGRATION_1_2.migrate(proxyDb)
            AppMetaDatabase.MIGRATION_2_3.migrate(proxyDb)
            AppMetaDatabase.MIGRATION_3_4.migrate(proxyDb)
            AppMetaDatabase.MIGRATION_4_5.migrate(proxyDb)
            AppMetaDatabase.MIGRATION_5_6.migrate(proxyDb)

            assertEquals(6, AppMetaDatabase.MIGRATION_6_7.startVersion)
            assertEquals(7, AppMetaDatabase.MIGRATION_6_7.endVersion)
            AppMetaDatabase.MIGRATION_6_7.migrate(proxyDb)

            conn.createStatement().use { st ->
                st.executeQuery("SELECT active_region_id, bikes_only FROM user_preferences WHERE id = 1").use { rs ->
                    assertTrue(rs.next())
                    assertEquals("cz_brno_jmk", rs.getString(1))
                    assertEquals(0, rs.getInt(2))
                }
                st.execute("UPDATE user_preferences SET bikes_only = 1 WHERE id = 1")
                st.executeQuery("SELECT bikes_only FROM user_preferences WHERE id = 1").use { rs ->
                    assertTrue(rs.next())
                    assertEquals(1, rs.getInt(1))
                }
            }

            val roundTrip = UserPreferencesEntity.fromAppSettings(AppSettings(bikesOnly = true))
            assertTrue(roundTrip.bikesOnly)
            assertTrue(roundTrip.toAppSettings().bikesOnly)
            assertTrue(roundTrip.toModel().bikesOnly)
        }
    }

    @Test
    fun `MIGRATION_7_8 adds less_walking and large_departure_times defaulting to false`() {
        DriverManager.getConnection("jdbc:sqlite::memory:").use { conn ->
            createV1Schema(conn)
            seedV1UserData(conn)

            val proxyDb = createExecSqlProxy(conn)
            AppMetaDatabase.MIGRATION_1_2.migrate(proxyDb)
            AppMetaDatabase.MIGRATION_2_3.migrate(proxyDb)
            AppMetaDatabase.MIGRATION_3_4.migrate(proxyDb)
            AppMetaDatabase.MIGRATION_4_5.migrate(proxyDb)
            AppMetaDatabase.MIGRATION_5_6.migrate(proxyDb)
            AppMetaDatabase.MIGRATION_6_7.migrate(proxyDb)

            assertEquals(7, AppMetaDatabase.MIGRATION_7_8.startVersion)
            assertEquals(8, AppMetaDatabase.MIGRATION_7_8.endVersion)
            AppMetaDatabase.MIGRATION_7_8.migrate(proxyDb)

            conn.createStatement().use { st ->
                st.executeQuery(
                    "SELECT active_region_id, less_walking, large_departure_times FROM user_preferences WHERE id = 1"
                ).use { rs ->
                    assertTrue(rs.next())
                    assertEquals("cz_brno_jmk", rs.getString(1))
                    assertEquals(0, rs.getInt(2))
                    assertEquals(0, rs.getInt(3))
                }
                st.execute("UPDATE user_preferences SET less_walking = 1, large_departure_times = 1 WHERE id = 1")
                st.executeQuery("SELECT less_walking, large_departure_times FROM user_preferences WHERE id = 1").use { rs ->
                    assertTrue(rs.next())
                    assertEquals(1, rs.getInt(1))
                    assertEquals(1, rs.getInt(2))
                }
            }

            val roundTrip = UserPreferencesEntity.fromAppSettings(
                AppSettings(lessWalking = true, largeDepartureTimes = true)
            )
            assertTrue(roundTrip.lessWalking)
            assertTrue(roundTrip.largeDepartureTimes)
            assertTrue(roundTrip.toAppSettings().lessWalking)
            assertTrue(roundTrip.toAppSettings().largeDepartureTimes)
            assertTrue(roundTrip.toModel().lessWalking)
            assertTrue(roundTrip.toModel().largeDepartureTimes)
        }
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
                "INSERT INTO pinned_shortcuts (shortcut_type, label, region_id, stop_id, stop_name, lat, lon) VALUES ('HOME', 'Domov', 'cz_brno_jmk', 'HL_1', 'Hlavní nádraží', 49.190, 16.612)"
            )
            st.execute(
                "INSERT INTO search_history (region_id, query, stop_id, stop_name, searched_at_epoch_ms) VALUES ('cz_brno_jmk', 'Česká', 'CES_1', 'Česká', 1700000100)"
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
