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
        var installOutcomeOverride: ((String, Boolean) -> RegionUpdateOutcome)? = null

        override fun observeInstalledRegions(): Flow<List<InstalledRegionInfo>> = installedFlow
        override fun observeSettings(): Flow<AppSettings> = settingsFlow
        override fun observeProgress(): StateFlow<Map<String, RegionUpdateProgress>> = progressFlow
        override suspend fun fetchManifest(): Result<RegionManifest> {
            fetchManifestCalls++
            return manifestResult
        }

        override suspend fun installOrUpdate(regionId: String, force: Boolean): RegionUpdateOutcome {
            installedCalls.add(regionId to force)
            installOutcomeOverride?.let { return it(regionId, force) }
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
        assertEquals(16, vm.uiState.value.enabledRegions.size)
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
        val checker = AppUpdateChecker(
            httpClient = SpojHttpClientFactory.create(engine = MockEngine(mockConfig)),
            cacheTtlMs = 0L,
        )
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

    @Test
    fun `hasRemoteUpdate compares sha256 case-insensitively and progress status prioritizes downloading and importing`() = runTest {
        val repo = FakeRegionsRepository()
        val brnoInfo = InstalledRegionInfo(
            regionId = RegionRegistry.REGION_BRNO_JMK,
            version = "20261220",
            dbPath = "/tmp/region_cz_brno_jmk.db",
            schemaVersion = 1,
            validFrom = 20261201,
            validTo = 20270501,
            installedAtEpochMs = 1_000L,
            sourceEtag = null,
            sourceLastModified = null,
            sourceContentLength = 20_000_000L,
            dbSha256 = "old_sha_brno",
            sizeBytes = 70_000_000L,
            isActive = true,
        )
        repo.installedFlow.value = listOf(brnoInfo)

        val vm = RegionsViewModel(
            regionRegistry = RegionRegistry(),
            repository = repo,
            connectivityChecker = object : RegionConnectivityChecker {
                override fun isMeteredConnection(): Boolean = false
            },
            todayProvider = { LocalDate.of(2026, 12, 30) },
            autoFetchManifestOnInit = true,
        )
        val job = launch { vm.uiState.collect() }
        advanceUntilIdle()

        // Different sha256 -> hasRemoteUpdate = true
        var brnoCard = vm.uiState.value.enabledRegions.first { it.definition.id == RegionRegistry.REGION_BRNO_JMK }
        assertTrue(brnoCard.hasRemoteUpdate)
        assertEquals(RegionDataStatus.READY, brnoCard.status)

        // Matching sha256 in different case -> hasRemoteUpdate = false
        repo.installedFlow.value = listOf(brnoInfo.copy(dbSha256 = "NEW_SHA_BRNO"))
        advanceUntilIdle()
        brnoCard = vm.uiState.value.enabledRegions.first { it.definition.id == RegionRegistry.REGION_BRNO_JMK }
        assertFalse("SHA-256 comparison must be case-insensitive", brnoCard.hasRemoteUpdate)

        // Active DOWNLOADING / IMPORTING progress overrides READY status
        repo.progressFlow.value = mapOf(
            RegionRegistry.REGION_BRNO_JMK to RegionUpdateProgress(
                regionId = RegionRegistry.REGION_BRNO_JMK,
                status = RegionDataStatus.DOWNLOADING,
                stage = "Downloading",
                progressPercent = 40,
            )
        )
        advanceUntilIdle()
        assertEquals(
            RegionDataStatus.DOWNLOADING,
            vm.uiState.value.enabledRegions.first { it.definition.id == RegionRegistry.REGION_BRNO_JMK }.status,
        )

        repo.progressFlow.value = mapOf(
            RegionRegistry.REGION_BRNO_JMK to RegionUpdateProgress(
                regionId = RegionRegistry.REGION_BRNO_JMK,
                status = RegionDataStatus.IMPORTING,
                stage = "Importing",
                progressPercent = 80,
            )
        )
        advanceUntilIdle()
        assertEquals(
            RegionDataStatus.IMPORTING,
            vm.uiState.value.enabledRegions.first { it.definition.id == RegionRegistry.REGION_BRNO_JMK }.status,
        )

        // Failed update (ERROR) must NOT overwrite READY status for an already installed region
        repo.progressFlow.value = mapOf(
            RegionRegistry.REGION_BRNO_JMK to RegionUpdateProgress(
                regionId = RegionRegistry.REGION_BRNO_JMK,
                status = RegionDataStatus.ERROR,
                stage = "Error",
                progressPercent = 0,
                errorMessage = "Network timeout",
            ),
            RegionRegistry.REGION_TRENCIN_TSK to RegionUpdateProgress(
                regionId = RegionRegistry.REGION_TRENCIN_TSK,
                status = RegionDataStatus.ERROR,
                stage = "Error",
                progressPercent = 0,
                errorMessage = "Network timeout",
            ),
        )
        advanceUntilIdle()
        assertEquals(
            RegionDataStatus.READY,
            vm.uiState.value.enabledRegions.first { it.definition.id == RegionRegistry.REGION_BRNO_JMK }.status,
        )
        assertEquals(
            RegionDataStatus.ERROR,
            vm.uiState.value.enabledRegions.first { it.definition.id == RegionRegistry.REGION_TRENCIN_TSK }.status,
        )
        job.cancel()
    }

    @Test
    fun `unmetered download skips cellular dialog, surfaces failure, and dismiss actions leave repo untouched`() = runTest {
        val repo = FakeRegionsRepository()
        var isMetered = true
        val vm = RegionsViewModel(
            regionRegistry = RegionRegistry(),
            repository = repo,
            connectivityChecker = object : RegionConnectivityChecker {
                override fun isMeteredConnection(): Boolean = isMetered
            },
            autoFetchManifestOnInit = false,
        )
        val job = launch { vm.uiState.collect() }
        advanceUntilIdle()

        // Dismiss cellular dialog -> no install call
        vm.requestDownloadOrUpdate(RegionRegistry.REGION_BRNO_JMK)
        advanceUntilIdle()
        assertNotNull(vm.uiState.value.pendingCellularDownload)
        vm.dismissCellularDownload()
        advanceUntilIdle()
        assertNull(vm.uiState.value.pendingCellularDownload)
        assertTrue(repo.installedCalls.isEmpty())

        // Dismiss delete dialog -> no delete call
        vm.requestDeleteRegion(RegionRegistry.REGION_BRNO_JMK)
        advanceUntilIdle()
        assertNotNull(vm.uiState.value.pendingDeleteRegion)
        vm.dismissDeleteRegion()
        advanceUntilIdle()
        assertNull(vm.uiState.value.pendingDeleteRegion)
        assertTrue(repo.deletedCalls.isEmpty())

        // Unmetered Wi-Fi download invokes repo immediately and surfaces Failed outcome message
        isMetered = false
        repo.installOutcomeOverride = { id, _ -> RegionUpdateOutcome.Failed(id, "Disk full") }
        vm.requestDownloadOrUpdate(RegionRegistry.REGION_BRNO_JMK, force = false)
        advanceUntilIdle()
        assertNull(vm.uiState.value.pendingCellularDownload)
        assertEquals(listOf(RegionRegistry.REGION_BRNO_JMK to false), repo.installedCalls)
        assertEquals("Disk full", vm.uiState.value.lastCheckMessage)

        // Switching tabs & active region
        vm.selectTab(RegionsTab.SETTINGS)
        vm.setActiveRegion(RegionRegistry.REGION_TRENCIN_TSK)
        advanceUntilIdle()
        assertEquals(RegionsTab.SETTINGS, vm.uiState.value.selectedTab)
        assertEquals(RegionRegistry.REGION_TRENCIN_TSK, vm.uiState.value.settings.activeRegionId)
        assertTrue(vm.uiState.value.enabledRegions.first { it.definition.id == RegionRegistry.REGION_TRENCIN_TSK }.isActive)

        job.cancel()
    }

    @Test
    fun `settings clamp out-of-range values and checkForAppUpdate handles UpToDate and Error`() = runTest {
        val repo = FakeRegionsRepository()
        var returnError = false
        val mockConfig = MockEngineConfig().apply {
            dispatcher = testDispatcher
            addHandler {
                if (returnError) {
                    respond(content = "Rate limited", status = HttpStatusCode.Forbidden)
                } else {
                    respond(
                        content = """{"tag_name": "v0.14.0", "html_url": "https://example.com", "assets": []}""",
                        status = HttpStatusCode.OK,
                        headers = headersOf(HttpHeaders.ContentType, "application/json"),
                    )
                }
            }
        }
        val checker = AppUpdateChecker(
            httpClient = SpojHttpClientFactory.create(engine = MockEngine(mockConfig)),
            cacheTtlMs = 0L,
        )
        val vm = RegionsViewModel(
            regionRegistry = RegionRegistry(),
            repository = repo,
            connectivityChecker = object : RegionConnectivityChecker {
                override fun isMeteredConnection(): Boolean = false
            },
            appUpdateChecker = checker,
            currentVersionName = "0.14.0",
            autoFetchManifestOnInit = false,
        )
        val job = launch { vm.uiState.collect() }
        advanceUntilIdle()

        // Clamping bounds
        vm.updateMaxTransfers(-5)
        vm.updateMinTransferTimeSec(10)
        vm.updateWalkingSpeedMps(0.1)
        vm.updateSearchBarAtBottom(true)
        vm.updateAutoUpdateEnabled(false)
        advanceUntilIdle()
        assertEquals(0, vm.uiState.value.settings.maxTransfers)
        assertEquals(60, vm.uiState.value.settings.minTransferTimeSec)
        assertEquals(0.8, vm.uiState.value.settings.walkingSpeedMps, 1e-6)
        assertTrue(vm.uiState.value.settings.searchBarAtBottom)
        assertFalse(vm.uiState.value.settings.autoUpdateEnabled)

        vm.updateMaxTransfers(99)
        vm.updateMinTransferTimeSec(9_999)
        vm.updateWalkingSpeedMps(9.9)
        advanceUntilIdle()
        assertEquals(5, vm.uiState.value.settings.maxTransfers)
        assertEquals(600, vm.uiState.value.settings.minTransferTimeSec)
        assertEquals(2.0, vm.uiState.value.settings.walkingSpeedMps, 1e-6)

        // UpToDate when remote release == currentVersionName
        vm.checkForAppUpdate()
        advanceUntilIdle()
        assertEquals(AppUpdateUiState.UpToDate("0.14.0"), vm.uiState.value.appUpdateState)

        // HTTP failure -> Error state
        returnError = true
        vm.checkForAppUpdate()
        advanceUntilIdle()
        assertTrue(vm.uiState.value.appUpdateState is AppUpdateUiState.Error)

        job.cancel()
    }

    @Test
    fun `storage summary aggregates disk size and requestUpdateAll updates outdated packs respecting cellular confirmation`() = runTest {
        val repo = FakeRegionsRepository()
        val registry = RegionRegistry()
        val brnoKey = registry.getById(RegionRegistry.REGION_BRNO_JMK)!!.definition.gtfsSource.prebuiltRegionKey
        val trencinKey = registry.getById(RegionRegistry.REGION_TRENCIN_TSK)!!.definition.gtfsSource.prebuiltRegionKey
        var isMetered = true

        repo.manifestResult = Result.success(
            RegionManifest(
                schemaVersion = 1,
                generatedAt = "2026-12-30T02:00:00Z",
                regions = mapOf(
                    brnoKey to RegionManifestEntry(
                        id = brnoKey,
                        country = "CZ",
                        version = "20261231",
                        dbUrl = "https://example.com/brno.db.gz",
                        dbSha256 = "sha_brno_new",
                        compressedSizeBytes = 20_000_000L,
                        uncompressedSizeBytes = 70_000_000L,
                        validFrom = 20261223,
                        validTo = 20270501,
                    ),
                    trencinKey to RegionManifestEntry(
                        id = trencinKey,
                        country = "SK",
                        version = "20261230",
                        dbUrl = "https://example.com/trencin.db.gz",
                        dbSha256 = "sha_tn_current",
                        compressedSizeBytes = 5_000_000L,
                        uncompressedSizeBytes = 15_000_000L,
                        validFrom = 20261223,
                        validTo = 20270501,
                    ),
                ),
            )
        )
        repo.installedFlow.value = listOf(
            InstalledRegionInfo(
                regionId = RegionRegistry.REGION_BRNO_JMK,
                version = "20261230",
                dbPath = "/tmp/brno.db",
                schemaVersion = 1,
                validFrom = 20261223,
                validTo = 20270501,
                installedAtEpochMs = 1_700_000_000_000L,
                sourceEtag = null,
                sourceLastModified = null,
                sourceContentLength = 19_000_000L,
                dbSha256 = "sha_brno_old",
                sizeBytes = 68_000_000L,
                isActive = true,
            ),
            InstalledRegionInfo(
                regionId = RegionRegistry.REGION_TRENCIN_TSK,
                version = "20261230",
                dbPath = "/tmp/trencin.db",
                schemaVersion = 1,
                validFrom = 20261223,
                validTo = 20270501,
                installedAtEpochMs = 1_700_000_000_000L,
                sourceEtag = null,
                sourceLastModified = null,
                sourceContentLength = 5_000_000L,
                dbSha256 = "sha_tn_current",
                sizeBytes = 15_000_000L,
                isActive = false,
            ),
        )

        val vm = RegionsViewModel(
            regionRegistry = registry,
            repository = repo,
            connectivityChecker = object : RegionConnectivityChecker {
                override fun isMeteredConnection(): Boolean = isMetered
            },
            todayProvider = { LocalDate.of(2026, 12, 30) },
            autoFetchManifestOnInit = true,
        )
        val job = launch { vm.uiState.collect() }
        advanceUntilIdle()

        val summary = vm.uiState.value
        assertTrue(summary.hasManifestData)
        assertEquals(2, summary.installedRegionsCount)
        assertEquals(83_000_000L, summary.totalInstalledDiskBytes)
        assertEquals(1, summary.outdatedRegionsCount)
        assertEquals(1, summary.attentionRegionsCount)

        // Metered connection pauses with cellular dialog targeting only the outdated pack
        vm.requestUpdateAll("sk")
        advanceUntilIdle()
        val pending = vm.uiState.value.pendingCellularDownload
        assertNotNull(pending)
        assertEquals(listOf(RegionRegistry.REGION_BRNO_JMK), pending!!.regionIds)
        assertEquals(20_000_000L, pending.estimatedBytes)
        assertTrue(repo.installedCalls.isEmpty())

        vm.confirmCellularDownload()
        advanceUntilIdle()
        assertEquals(listOf(RegionRegistry.REGION_BRNO_JMK to false), repo.installedCalls)

        // Two outdated packs over Wi-Fi update sequentially without cellular dialog
        repo.installedCalls.clear()
        isMetered = false
        repo.manifestResult = Result.success(
            repo.manifestResult.getOrThrow().copy(
                regions = mapOf(
                    brnoKey to repo.manifestResult.getOrThrow().regions[brnoKey]!!.copy(dbSha256 = "sha_brno_v3"),
                    trencinKey to repo.manifestResult.getOrThrow().regions[trencinKey]!!.copy(dbSha256 = "sha_tn_v3"),
                )
            )
        )
        vm.checkForUpdatesNow()
        advanceUntilIdle()
        assertEquals(2, vm.uiState.value.outdatedRegionsCount)

        vm.requestUpdateAll("sk")
        advanceUntilIdle()
        assertNull(vm.uiState.value.pendingCellularDownload)
        assertFalse(vm.uiState.value.isBulkUpdating)
        assertEquals(
            setOf(RegionRegistry.REGION_BRNO_JMK, RegionRegistry.REGION_TRENCIN_TSK),
            repo.installedCalls.map { it.first }.toSet(),
        )
        assertEquals(2, repo.installedCalls.size)

        job.cancel()
    }

    @Test
    fun `failed region download surfaces ERROR status and errorMessage on uninstalled RegionCardUiModel`() = runTest {
        val repo = FakeRegionsRepository()
        val vm = RegionsViewModel(
            regionRegistry = RegionRegistry(),
            repository = repo,
            connectivityChecker = object : RegionConnectivityChecker {
                override fun isMeteredConnection(): Boolean = false
            },
            autoFetchManifestOnInit = false,
        )

        val job = launch { vm.uiState.collect() }
        advanceUntilIdle()

        repo.progressFlow.value = mapOf(
            RegionRegistry.REGION_TRENCIN_TSK to RegionUpdateProgress(
                regionId = RegionRegistry.REGION_TRENCIN_TSK,
                status = RegionDataStatus.ERROR,
                stage = "failed",
                progressPercent = 0,
                errorMessage = "Staging DB validation failed: locale mismatch",
            )
        )
        advanceUntilIdle()

        val trencinCard = vm.uiState.value.enabledRegions.first {
            it.definition.id == RegionRegistry.REGION_TRENCIN_TSK
        }
        assertFalse(trencinCard.isInstalled)
        assertFalse(trencinCard.isBusy)
        assertEquals(RegionDataStatus.ERROR, trencinCard.status)
        assertEquals("Staging DB validation failed: locale mismatch", trencinCard.progress?.errorMessage)

        job.cancel()
    }
}
