package dev.spojka.transit.backup

import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class SpojkaBackupManagerTest {

    private class FakeBackupDataSource : SpojkaBackupDataSource {
        val favorites = linkedMapOf<Pair<String, String>, BackupFavoriteStop>()
        val shortcuts = linkedMapOf<String, BackupPinnedShortcut>()
        val routes = linkedMapOf<Triple<String, String, String>, BackupPinnedRoute>()
        val starred = mutableListOf<BackupStarredTrip>()
        val passes = linkedMapOf<String, BackupTransitPass>()
        var prefs: BackupUserPreferences? = null

        override suspend fun getFavoriteStops(): List<BackupFavoriteStop> = favorites.values.toList()
        override suspend fun upsertFavoriteStop(item: BackupFavoriteStop) {
            favorites[item.regionId to item.stopId] = item
        }

        override suspend fun getPinnedShortcuts(): List<BackupPinnedShortcut> = shortcuts.values.toList()
        override suspend fun upsertPinnedShortcut(item: BackupPinnedShortcut) {
            val key = if (item.shortcutType == "HOME" || item.shortcutType == "WORK") {
                item.shortcutType
            } else {
                "${item.shortcutType}|${item.regionId}|${item.stopId}|${item.label}"
            }
            shortcuts[key] = item
        }

        override suspend fun getPinnedRoutes(): List<BackupPinnedRoute> = routes.values.toList()
        override suspend fun upsertPinnedRoute(item: BackupPinnedRoute) {
            routes[Triple(item.regionId, item.originId, item.destId)] = item
        }

        override suspend fun getStarredTrips(): List<BackupStarredTrip> = starred.toList()
        override suspend fun upsertStarredTrip(item: BackupStarredTrip) {
            starred.removeAll { it.id == item.id }
            starred.add(0, item)
        }

        override suspend fun getTransitPasses(): List<BackupTransitPass> = passes.values.toList()
        override suspend fun upsertTransitPass(item: BackupTransitPass) {
            passes[item.id] = item
        }

        override suspend fun getUserPreferences(): BackupUserPreferences? = prefs
        override suspend fun saveUserPreferences(prefs: BackupUserPreferences) {
            this.prefs = prefs
        }
    }

    @Test
    fun `exportJson and importJson round-trip all 6 entity categories cleanly`() = runTest {
        val source = FakeBackupDataSource().apply {
            upsertFavoriteStop(
                BackupFavoriteStop("sk_bratislava", "stop-1", "Hlavná stanica", 48.158, 17.106, 0, 1000L),
            )
            upsertPinnedShortcut(
                BackupPinnedShortcut("HOME", "Domov", "sk_bratislava", "stop-2", "Ružinov", 48.15, 17.15),
            )
            upsertPinnedShortcut(
                BackupPinnedShortcut("WORK", "Práca", "sk_bratislava", "stop-3", "Mlynské nivy", 48.146, 17.129),
            )
            upsertPinnedRoute(
                BackupPinnedRoute(
                    regionId = "sk_bratislava",
                    originType = "STOP",
                    originId = "stop-2",
                    originLabel = "Ružinov",
                    originLat = 48.15,
                    originLon = 17.15,
                    destType = "STOP",
                    destId = "stop-3",
                    destLabel = "Mlynské nivy",
                    destLat = 48.146,
                    destLon = 17.129,
                    createdAtEpochMs = 2000L,
                ),
            )
            upsertStarredTrip(
                BackupStarredTrip(
                    id = "sk_bratislava|9|stop-2|28800",
                    regionId = "sk_bratislava",
                    routeShortName = "9",
                    routeType = "TRAM",
                    headsign = "Karlova Ves",
                    boardStopId = "stop-2",
                    boardStopName = "Ružinov",
                    scheduledDepartureSec = 28800,
                ),
            )
            upsertTransitPass(
                BackupTransitPass("pass-1", "Električenka IDS BK", "2026-12-31"),
            )
            saveUserPreferences(
                BackupUserPreferences(
                    activeRegionId = "sk_bratislava",
                    themeMode = "AMOLED",
                    appLanguage = "SK",
                    maxTransfers = 2,
                    searchBarAtBottom = true,
                    includeWalkingTime = true,
                    bikesOnly = true,
                ),
            )
        }

        val exporter = SpojkaBackupManager(source, clockMs = { 1_750_000_000_000L })
        val exported = exporter.exportJson()

        assertTrue(exported.json.contains("\"version\": 1"))
        assertTrue(exported.json.contains("\"exportedAtEpochMs\": 1750000000000"))
        assertEquals(7, exported.totalItemCount)

        val target = FakeBackupDataSource()
        val importer = SpojkaBackupManager(target)
        val summary = importer.importJson(exported.json)

        assertEquals(1, summary.favoriteStopsCount)
        assertEquals(2, summary.pinnedShortcutsCount)
        assertEquals(1, summary.pinnedRoutesCount)
        assertEquals(1, summary.starredTripsCount)
        assertEquals(1, summary.transitPassesCount)
        assertTrue(summary.preferencesRestored)
        assertEquals(7, summary.totalItemsRestored)

        assertEquals("Hlavná stanica", target.getFavoriteStops().single().stopName)
        assertEquals(2, target.getPinnedShortcuts().size)
        assertEquals("Mlynské nivy", target.getPinnedRoutes().single().destLabel)
        assertEquals("9", target.getStarredTrips().single().routeShortName)
        assertEquals("Električenka IDS BK", target.getTransitPasses().single().name)
        assertEquals("AMOLED", target.getUserPreferences()?.themeMode)
        assertEquals(true, target.getUserPreferences()?.includeWalkingTime)
        assertEquals(true, target.getUserPreferences()?.bikesOnly)
    }

    @Test
    fun `importJson merges cleanly with existing local entities without wiping them`() = runTest {
        val target = FakeBackupDataSource().apply {
            upsertFavoriteStop(
                BackupFavoriteStop("cz_brno", "brno-1", "Hlavní nádraží", 49.19, 16.61, 0, 500L),
            )
        }
        val incomingJson = """
            {
              "version": 1,
              "exportedAtEpochMs": 1750000000000,
              "favoriteStops": [
                {
                  "regionId": "sk_trencin",
                  "stopId": "tn-1",
                  "stopName": "Železničná stanica",
                  "lat": 48.89,
                  "lon": 18.04
                }
              ],
              "unknownFutureField": "ignored-safely"
            }
        """.trimIndent()

        val summary = SpojkaBackupManager(target).importJson(incomingJson)
        assertEquals(1, summary.favoriteStopsCount)
        assertFalse(summary.preferencesRestored)
        assertEquals(2, target.getFavoriteStops().size)
    }

    @Test(expected = IllegalArgumentException::class)
    fun `importJson rejects unsupported future backup version`() = runTest {
        val manager = SpojkaBackupManager(FakeBackupDataSource())
        manager.importJson("""{"version": 99, "exportedAtEpochMs": 1000}""")
    }

    @Test
    fun `defaultBackupFileName formats ISO date`() {
        assertEquals(
            "spojka-zaloha-2026-06-15.json",
            SpojkaBackupManager.defaultBackupFileName(LocalDate.of(2026, 6, 15)),
        )
    }
}
