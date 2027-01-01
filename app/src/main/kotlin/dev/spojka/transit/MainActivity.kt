package dev.spojka.transit

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.spojka.transit.core.database.meta.AppSettings
import dev.spojka.transit.core.database.meta.UserPreferencesDao
import dev.spojka.transit.core.model.ShortcutType
import dev.spojka.transit.core.ui.locale.AppLanguage
import dev.spojka.transit.core.ui.locale.LocaleHelper
import dev.spojka.transit.core.ui.theme.SpojTheme
import dev.spojka.transit.core.ui.theme.SpojThemeMode
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map
import org.koin.android.ext.android.inject

class MainActivity : ComponentActivity() {

    private val userPreferencesDao: UserPreferencesDao by inject()
    private val deepLinkFlow = MutableStateFlow<SpojDeepLink?>(null)

    private val permissionsLauncher = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { /* Permissions are optional — FOSS LocationManager & notifications degrade gracefully when denied. */ }

    override fun attachBaseContext(newBase: Context) {
        // Android 13+ localizes via LocaleManager; on Android 8–12 wrap the context with the saved language.
        val wrapped = if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
            LocaleHelper.wrapContext(newBase, LocaleHelper.storedLanguage(newBase))
        } else {
            newBase
        }
        super.attachBaseContext(wrapped)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        handleDeepLinkIntent(intent)
        requestOptionalPermissionsIfNeeded()

        val settingsFlow = userPreferencesDao.observe().map { it?.toAppSettings() ?: AppSettings() }
        setContent {
            val loadedSettings by settingsFlow.collectAsStateWithLifecycle(initialValue = null)
            val settings = loadedSettings ?: AppSettings()
            val pendingDeepLink by deepLinkFlow.collectAsStateWithLifecycle()

            // Only sync LocaleManager AFTER Room has emitted the persisted language —
            // otherwise the initial placeholder AppSettings(appLanguage="system") would
            // overwrite a saved "cs"/"sk" locale and cause an infinite recreate() loop on Android 13+.
            LaunchedEffect(loadedSettings?.appLanguage) {
                val persistedLang = loadedSettings?.appLanguage ?: return@LaunchedEffect
                LocaleHelper.applyLanguage(this@MainActivity, AppLanguage.fromStored(persistedLang))
            }

            SpojTheme(
                themeMode = SpojThemeMode.fromStored(settings.themeMode),
                dynamicColor = false,
            ) {
                SpojAppShell(
                    settings = settings,
                    deepLinkTarget = pendingDeepLink,
                    onDeepLinkConsumed = { deepLinkFlow.value = null },
                )
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleDeepLinkIntent(intent)
    }

    private fun handleDeepLinkIntent(intent: Intent?) {
        val uri: Uri = intent?.data ?: return
        if (uri.scheme != "spojka") return
        when (uri.host) {
            "departures" -> {
                val segments = uri.pathSegments
                if (segments.size >= 2) {
                    val regionId = Uri.decode(segments[0])
                    val stopId = Uri.decode(segments[1])
                    if (regionId.isNotBlank() && stopId.isNotBlank()) {
                        deepLinkFlow.value = SpojDeepLink.Departures(regionId = regionId, stopId = stopId)
                    }
                }
            }
            "update" -> {
                deepLinkFlow.value = SpojDeepLink.AppUpdate()
            }
            "route" -> {
                val segments = uri.pathSegments
                val target = segments.firstOrNull()?.lowercase()
                when (target) {
                    "home" -> deepLinkFlow.value = SpojDeepLink.QuickRoute(ShortcutType.HOME)
                    "work" -> deepLinkFlow.value = SpojDeepLink.QuickRoute(ShortcutType.WORK)
                    "pinned" -> {
                        val pinnedRouteId = segments.getOrNull(1)?.toLongOrNull()
                        if (pinnedRouteId != null && pinnedRouteId > 0L) {
                            deepLinkFlow.value = SpojDeepLink.PinnedRoute(pinnedRouteId = pinnedRouteId)
                        }
                    }
                }
            }
        }
    }

    private fun requestOptionalPermissionsIfNeeded() {
        val needed = buildList {
            val hasFine = ContextCompat.checkSelfPermission(
                this@MainActivity,
                Manifest.permission.ACCESS_FINE_LOCATION,
            ) == PackageManager.PERMISSION_GRANTED
            val hasCoarse = ContextCompat.checkSelfPermission(
                this@MainActivity,
                Manifest.permission.ACCESS_COARSE_LOCATION,
            ) == PackageManager.PERMISSION_GRANTED
            if (!hasFine && !hasCoarse) {
                add(Manifest.permission.ACCESS_COARSE_LOCATION)
                add(Manifest.permission.ACCESS_FINE_LOCATION)
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                val hasNotif = ContextCompat.checkSelfPermission(
                    this@MainActivity,
                    Manifest.permission.POST_NOTIFICATIONS,
                ) == PackageManager.PERMISSION_GRANTED
                if (!hasNotif) {
                    add(Manifest.permission.POST_NOTIFICATIONS)
                }
            }
        }
        if (needed.isNotEmpty()) {
            permissionsLauncher.launch(needed.toTypedArray())
        }
    }
}
