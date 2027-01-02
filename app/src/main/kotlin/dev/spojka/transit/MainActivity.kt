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
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.spojka.transit.core.database.meta.AppSettings
import dev.spojka.transit.core.database.meta.UserPreferencesDao
import dev.spojka.transit.core.model.ShortcutType
import dev.spojka.transit.core.ui.locale.AppLanguage
import dev.spojka.transit.core.ui.locale.LocaleHelper
import dev.spojka.transit.core.ui.theme.SpojTheme
import dev.spojka.transit.core.ui.theme.SpojThemeMode
import dev.spojka.transit.update.PlayInAppUpdateController
import dev.spojka.transit.update.PlayInAppUpdateFactory
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map
import org.koin.android.ext.android.inject

class MainActivity : ComponentActivity() {

    private val userPreferencesDao: UserPreferencesDao by inject()
    private val deepLinkFlow = MutableStateFlow<SpojDeepLink?>(null)
    private lateinit var playUpdateController: PlayInAppUpdateController

    private val permissionsLauncher = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { /* Permissions are optional — FOSS LocationManager & notifications degrade gracefully when denied. */ }

    private val playUpdateLauncher = registerForActivityResult(
        ActivityResultContracts.StartIntentSenderForResult()
    ) { /* User accepted or dismissed the Google Play Flexible update prompt. */ }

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
        playUpdateController = PlayInAppUpdateFactory.create(this)
        playUpdateController.checkForUpdate(this, playUpdateLauncher)

        val settingsFlow = userPreferencesDao.observe().map { it?.toAppSettings() ?: AppSettings() }
        setContent {
            val loadedSettings by settingsFlow.collectAsStateWithLifecycle(initialValue = null)
            val settings = loadedSettings ?: AppSettings()
            val pendingDeepLink by deepLinkFlow.collectAsStateWithLifecycle()
            val isPlayUpdateReady by playUpdateController.isUpdateDownloaded.collectAsStateWithLifecycle()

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
                Box(modifier = Modifier.fillMaxSize()) {
                    SpojAppShell(
                        settings = settings,
                        deepLinkTarget = pendingDeepLink,
                        onDeepLinkConsumed = { deepLinkFlow.value = null },
                    )
                    if (isPlayUpdateReady) {
                        Surface(
                            modifier = Modifier
                                .align(Alignment.TopCenter)
                                .statusBarsPadding()
                                .padding(horizontal = 16.dp, vertical = 10.dp)
                                .fillMaxWidth(),
                            shape = RoundedCornerShape(16.dp),
                            color = MaterialTheme.colorScheme.primaryContainer,
                            contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                            shadowElevation = 8.dp,
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 14.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Text(
                                    text = stringResource(R.string.play_update_ready_banner),
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = FontWeight.SemiBold,
                                    modifier = Modifier.weight(1f),
                                )
                                TextButton(
                                    onClick = { playUpdateController.completeUpdate() },
                                    colors = ButtonDefaults.textButtonColors(
                                        contentColor = MaterialTheme.colorScheme.primary,
                                    ),
                                ) {
                                    Text(
                                        text = stringResource(R.string.play_update_restart_action),
                                        fontWeight = FontWeight.Bold,
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        if (::playUpdateController.isInitialized) {
            playUpdateController.onResume(this)
        }
    }

    override fun onDestroy() {
        if (::playUpdateController.isInitialized) {
            playUpdateController.onDestroy()
        }
        super.onDestroy()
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
        val hasFine = ContextCompat.checkSelfPermission(
            this@MainActivity,
            Manifest.permission.ACCESS_FINE_LOCATION,
        ) == PackageManager.PERMISSION_GRANTED
        val hasCoarse = ContextCompat.checkSelfPermission(
            this@MainActivity,
            Manifest.permission.ACCESS_COARSE_LOCATION,
        ) == PackageManager.PERMISSION_GRANTED

        val gate = StartupLocationPermissionGate(this)
        if (gate.shouldRequestOnStartup(hasLocationPermission = hasFine || hasCoarse)) {
            permissionsLauncher.launch(
                arrayOf(
                    Manifest.permission.ACCESS_COARSE_LOCATION,
                    Manifest.permission.ACCESS_FINE_LOCATION,
                ),
            )
        }
    }
}
