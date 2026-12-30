package dev.spojka.transit.feature.regions

import dev.spojka.transit.core.database.meta.AppSettings
import dev.spojka.transit.core.model.InstalledRegionInfo
import dev.spojka.transit.core.model.RegionDataStatus
import dev.spojka.transit.core.model.RegionManifest
import dev.spojka.transit.core.model.RegionManifestEntry
import dev.spojka.transit.core.network.AppUpdateChecker
import dev.spojka.transit.core.network.ManifestClient
import dev.spojka.transit.core.network.SpojHttpClientFactory
import dev.spojka.transit.core.ui.locale.AppLanguage
import dev.spojka.transit.core.ui.theme.SpojThemeMode
import dev.spojka.transit.data.gtfs.RegionRegistry
import dev.spojka.transit.data.gtfs.RegionUpdateOutcome
import dev.spojka.transit.data.gtfs.RegionUpdateProgress
import dev.spojka.transit.data.gtfs.UpdateSourceMode
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.MockEngineConfig
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.io.File
import java.nio.file.Files
import java.time.LocalDate

@OptIn(ExperimentalCoroutinesApi::class)
class RegionsViewModelTest {

    private val testDispatcher = StandardTestDispatcher()

    private class FakeRegionsRepository : RegionsRepository {
        val installedFlow = MutableStateFlow<List<InstalledRegionInfo>>(emptyList())
        val settingsFlow = MutableStateFlow(AppSettings())
        val progressFlow = MutableStateFlow<Map<String, RegionUpdateProgress>>(emptyMap())

        var manifestResult: Result<RegionManifest> = Result.success(
            RegionManifest(
                schemaVersion = 1,
                generatedAt = "2026-12-30T02:00:00Z",
                regions = mapOf(
                    RegionRegistry.REGION_BRNO_JMK to RegionManifestEntry(
                        id = RegionRegistry.REGION_BRNO_JMK,
                        country = "CZ",
                        version = "20261230",
                        dbUrl = "https://example.com/region_cz_brno_jmk.db.gz",
                        dbSha256 = "new_sha_brno",
                        compressedSizeBytes = 22_300_000L,
                        uncompressedSizeBytes = 76_400_000L,
                        validFrom = 20261223,
                        validTo = 20270501,
                    )
                ),
            )
        )

        val installedCalls = mutableListOf<Pair<String, Boolean>>()
        val deletedCalls = mutableListOf<String>()
        var fetchManifestCalls = 0

        override fun observeInstalledRegions(): Flow<List<InstalledRegionInfo>> = installedFlow
        override fun observeSettings(): Flow<AppSettings> = settingsFlow
        override fun observeProgress(): StateFlow<Map<String, RegionUpdateProgress>> = progressFlow
        override suspend fun fetchManifest(): Result<RegionManifest> {
            fetchManifestCalls++
            return manifestResult
        }

        override suspend fun installOrUpdate(regionId: String, force: Boolean): RegionUpdateOutcome {
            installedCalls.add(regionId to force)
            val info = InstalledRegionInfo(
                regionId = regionId,
                version = "20261230",
                dbPath = "/tmp/region_$regionId.db",
                schemaVersion = 1,
                validFrom = 20261223,
                validTo = 20270501,
                installedAtEpochMs = 1_700_000_000_000L,
                sourceEtag = null,
                sourceLastModified = null,
                sourceContentLength = 22_300_000L,
                dbSha256 = "new_sha_brno",
                sizeBytes = 76_400_000L,
                isActive = true,
            )
            installedFlow.value = installedFlow.value.filterNot { it.regionId == regionId } + info
            return RegionUpdateOutcome.Updated(regionId, info, UpdateSourceMode.PREBUILT_DB_GZ)
        }

        override suspend fun setActiveRegion(regionId: String) {
            settingsFlow.value = settingsFlow.value.copy(activeRegionId = regionId)
        }

        override suspend fun deleteRegion(regionId: String) {
            deletedCalls.add(regionId)
            installedFlow.value = installedFlow.value.filterNot { it.regionId == regionId }
        }

        override suspend fun updateSettings(transform: (AppSettings) -> AppSettings) {
            settingsFlow.value = transform(settingsFlow.value)
        }
    }

    @Before
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun `cellular download shows exact size dialog and installs only after confirmation`() = runTest {
        val repo = FakeRegionsRepository()
        var isMetered = true
        val registry = RegionRegistry()
        val vm = RegionsViewModel(
            regionRegistry = registry,
            repository = repo,
            connectivityChecker = object : RegionConnectivityChecker {
                override fun isMeteredConnection(): Boolean = isMetered
            },
            todayProvider = { LocalDate.of(2026, 12, 30) },
            autoFetchManifestOnInit = false,
        )

        val collectJob = launch { vm.uiState.collect() }
        advanceUntilIdle()

        assertEquals(registry.enabledRegions().size, vm.uiState.value.enabledRegions.size)
        assertEquals(10, vm.uiState.value.enabledRegions.size)
        assertEquals(
            registry.allRegions().count { !it.isEnabled },
            vm.uiState.value.upcomingRegions.size,
        )

        // Fetch manifest first so exact compressed size is known
        vm.checkForUpdatesNow()
        advanceUntilIdle()

        // Request download over metered cellular -> must pause for confirmation
        vm.requestDownloadOrUpdate(RegionRegistry.REGION_BRNO_JMK, force = true, languageTag = "sk")
        advanceUntilIdle()

        val pending = vm.uiState.value.pendingCellularDownload
        assertNotNull(pending)
        assertEquals(22_300_000L, pending!!.estimatedBytes)
        assertTrue(repo.installedCalls.isEmpty())

        // User confirms cellular download
        vm.confirmCellularDownload()
        advanceUntilIdle()

        assertNull(vm.uiState.value.pendingCellularDownload)
        assertEquals(listOf(RegionRegistry.REGION_BRNO_JMK to true), repo.installedCalls)
        val brnoCard = vm.uiState.value.enabledRegions.first { it.definition.id == RegionRegistry.REGION_BRNO_JMK }
        assertTrue(brnoCard.isInstalled)
        assertEquals(RegionDataStatus.READY, brnoCard.status)

        // Delete flow requires confirmation
        vm.requestDeleteRegion(RegionRegistry.REGION_BRNO_JMK)
        advanceUntilIdle()
        assertNotNull(vm.uiState.value.pendingDeleteRegion)
        vm.confirmDeleteRegion()
        advanceUntilIdle()
        assertEquals(listOf(RegionRegistry.REGION_BRNO_JMK), repo.deletedCalls)

        collectJob.cancel()
    }

    @Test
    fun `settings updates persist theme, language, wifi-only, and routing preferences`() = runTest {
        val repo = FakeRegionsRepository()
        val vm = RegionsViewModel(
            regionRegistry = RegionRegistry(),
            repository = repo,
            connectivityChecker = object : RegionConnectivityChecker {
                override fun isMeteredConnection(): Boolean = false
            },
            autoFetchManifestOnInit = false,
        )

        val collectJob = launch { vm.uiState.collect() }
        advanceUntilIdle()

        vm.updateThemeMode(SpojThemeMode.AMOLED)
        vm.updateDynamicColor(false)
        vm.updateAppLanguage(AppLanguage.CS)
        vm.updateWifiOnlyUpdates(false)
        vm.updateWheelchairOnly(true)
        vm.updateMaxTransfers(1)
        vm.updateMinTransferTimeSec(300)
        vm.updateWalkingSpeedMps(1.65)
        advanceUntilIdle()

        val s = vm.uiState.value.settings
        assertEquals("AMOLED", s.themeMode)
        assertFalse(s.dynamicColor)
        assertEquals("CS", s.appLanguage)
        assertFalse(s.wifiOnlyUpdates)
        assertTrue(s.wheelchairAccessibleOnly)
        assertEquals(1, s.maxTransfers)
        assertEquals(300, s.minTransferTimeSec)
        assertEquals(1.65, s.walkingSpeedMps, 1e-6)

        collectJob.cancel()
    }

    @Test
    fun `autoFetchManifestOnInit populates download sizes and validity dates immediately`() = runTest {
        val repo = FakeRegionsRepository()
        val vm = RegionsViewModel(
            regionRegistry = RegionRegistry(),
            repository = repo,
            connectivityChecker = object : RegionConnectivityChecker {
                override fun isMeteredConnection(): Boolean = false
            },
            todayProvider = { LocalDate.of(2026, 12, 30) },
            autoFetchManifestOnInit = true,
        )

        val collectJob = launch { vm.uiState.collect() }
        advanceUntilIdle()

        assertEquals(1, repo.fetchManifestCalls)
        assertFalse(vm.uiState.value.isCheckingUpdates)
        val brnoCard = vm.uiState.value.enabledRegions.first { it.definition.id == RegionRegistry.REGION_BRNO_JMK }
        assertNotNull(brnoCard.manifestEntry)
        assertEquals(22_300_000L, brnoCard.downloadSizeBytes)
        assertEquals(76_400_000L, brnoCard.diskSizeBytes)
        assertEquals(20261223, brnoCard.manifestEntry!!.validFrom)
        assertEquals(20270501, brnoCard.manifestEntry!!.validTo)

        collectJob.cancel()
    }

    @Test
    fun `autoFetchManifestOnInit disabled stays deterministic and handles offline failure gracefully`() = runTest {
        val repo = FakeRegionsRepository()
        val deterministicVm = RegionsViewModel(
            regionRegistry = RegionRegistry(),
            repository = repo,
            connectivityChecker = object : RegionConnectivityChecker {
                override fun isMeteredConnection(): Boolean = false
            },
            autoFetchManifestOnInit = false,
        )
        val job1 = launch { deterministicVm.uiState.collect() }
        advanceUntilIdle()
        assertEquals(0, repo.fetchManifestCalls)
        job1.cancel()

        repo.manifestResult = Result.failure(RuntimeException("No network"))
        val offlineVm = RegionsViewModel(
            regionRegistry = RegionRegistry(),
            repository = repo,
            connectivityChecker = object : RegionConnectivityChecker {
                override fun isMeteredConnection(): Boolean = false
            },
            autoFetchManifestOnInit = true,
        )
        val job2 = launch { offlineVm.uiState.collect() }
        advanceUntilIdle()
        assertEquals(1, repo.fetchManifestCalls)
        assertFalse(offlineVm.uiState.value.isCheckingUpdates)
        assertEquals("No network", offlineVm.uiState.value.lastCheckMessage)
        job2.cancel()
    }

    @Test
    fun `checkForAppUpdate emits UpdateAvailable when newer GitHub release exists`() = runTest {
        val mockConfig = MockEngineConfig().apply {
            dispatcher = testDispatcher
            addHandler {
                respond(
                    content = """
                        {
                          "tag_name": "v0.3.0",
                          "html_url": "https://github.com/SomPanSveta/spojka-android/releases/tag/v0.3.0",
                          "assets": [
                            {
                              "name": "spoj-v0.3.0-arm64-v8a-release.apk",
                              "browser_download_url": "https://github.com/SomPanSveta/spojka-android/releases/download/v0.3.0/spoj-v0.3.0-arm64-v8a-release.apk"
                            }
                          ]
                        }
                    """.trimIndent(),
                    status = HttpStatusCode.OK,
                    headers = headersOf(HttpHeaders.ContentType, "application/json"),
                )
            }
        }
        val checker = AppUpdateChecker(SpojHttpClientFactory.create(engine = MockEngine(mockConfig)))
        val vm = RegionsViewModel(
            regionRegistry = RegionRegistry(),
            repository = FakeRegionsRepository(),
            connectivityChecker = object : RegionConnectivityChecker {
                override fun isMeteredConnection(): Boolean = false
            },
            appUpdateChecker = checker,
            currentVersionName = "0.2.0",
            autoFetchManifestOnInit = false,
        )

        val job = launch { vm.uiState.collect() }
        advanceUntilIdle()

        vm.checkForAppUpdate()
        advanceUntilIdle()

        val updateState = vm.uiState.value.appUpdateState
        assertTrue("Expected UpdateAvailable, got $updateState", updateState is AppUpdateUiState.UpdateAvailable)
        assertEquals("v0.3.0", (updateState as AppUpdateUiState.UpdateAvailable).release.tagName)
        job.cancel()
    }

    @Test
    fun `downloadAppUpdate streams APK via ApkSelfUpdater and resetApkDownload returns to Idle`() = runTest {
        val tempDir = Files.createTempDirectory("spoj-vm-apk-test").toFile()
        try {
            val fakeApkBytes = "PK\u0003\u0004spoj-apk-v0.4.0".toByteArray()
            val engine = MockEngine { request ->
                if (request.url.encodedPath.endsWith(".apk")) {
                    respond(
                        content = fakeApkBytes,
                        status = HttpStatusCode.OK,
                        headers = headersOf(
                            HttpHeaders.ContentType to listOf("application/vnd.android.package-archive"),
                            HttpHeaders.ContentLength to listOf(fakeApkBytes.size.toString()),
                        ),
                    )
                } else {
                    respond(
                        content = "Server error",
                        status = HttpStatusCode.InternalServerError,
                    )
                }
            }
            val manifestClient = ManifestClient(SpojHttpClientFactory.create(engine = engine))
            val updater = ApkSelfUpdater(
                manifestClient = manifestClient,
                updatesDirProvider = { File(tempDir, "updates") },
            )
            val vm = RegionsViewModel(
                regionRegistry = RegionRegistry(),
                repository = FakeRegionsRepository(),
                connectivityChecker = object : RegionConnectivityChecker {
                    override fun isMeteredConnection(): Boolean = false
                },
                currentVersionName = "0.3.0",
                autoFetchManifestOnInit = false,
                apkSelfUpdater = updater,
            )

            val job = launch { vm.uiState.collect() }
            advanceUntilIdle()

            assertEquals(ApkDownloadState.Idle, vm.uiState.value.apkDownloadState)

            vm.downloadAppUpdate("https://github.com/SomPanSveta/spojka-android/releases/download/v0.4.0/spoj.apk")
            val readyState = vm.uiState.first { it.apkDownloadState is ApkDownloadState.ReadyToInstall }.apkDownloadState
            assertTrue("Expected ReadyToInstall, got $readyState", readyState is ApkDownloadState.ReadyToInstall)
            assertEquals("spoj-update.apk", (readyState as ApkDownloadState.ReadyToInstall).file.name)
            assertEquals(fakeApkBytes.size.toLong(), readyState.file.length())

            vm.resetApkDownload()
            val resetState = vm.uiState.first { it.apkDownloadState is ApkDownloadState.Idle }.apkDownloadState
            assertEquals(ApkDownloadState.Idle, resetState)

            // Failed download emits Error state
            vm.downloadAppUpdate("https://github.com/SomPanSveta/spojka-android/releases/download/v0.4.0/broken")
            val errorState = vm.uiState.first { it.apkDownloadState is ApkDownloadState.Error }.apkDownloadState
            assertTrue("Expected Error state, got $errorState", errorState is ApkDownloadState.Error)

            job.cancel()
        } finally {
            tempDir.deleteRecursively()
        }
    }
}
