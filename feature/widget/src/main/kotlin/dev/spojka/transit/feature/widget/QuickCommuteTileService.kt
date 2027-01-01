package dev.spojka.transit.feature.widget

import android.Manifest
import android.annotation.SuppressLint
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.drawable.Icon
import android.location.LocationManager
import android.net.Uri
import android.os.Build
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import androidx.core.content.ContextCompat
import dev.spojka.transit.core.model.GeoCoordinates
import dev.spojka.transit.core.model.PinnedShortcut
import dev.spojka.transit.core.model.ShortcutType
import dev.spojka.transit.core.ui.locale.AppLanguage
import dev.spojka.transit.core.ui.locale.LocaleHelper
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.time.LocalTime
import java.util.Locale

data class QuickCommuteResolution(
    val target: QuickRouteTarget,
    val hasConfiguredShortcut: Boolean,
    val deepLinkUri: String = target.deepLinkUri,
)

/**
 * Pure-Kotlin, 100% JVM-unit-testable decision resolver for Spojka's Quick Settings Commute Tile.
 *
 * Smart target resolution rules:
 * - Both `HOME` and `WORK` exist:
 *   1. If last-known GPS is within 400 m of `HOME` -> target `WORK` (leaving home for work).
 *   2. Else if last-known GPS is within 400 m of `WORK` -> target `HOME` (leaving work for home).
 *   3. Else if `currentHourOfDay in 4..11` -> target `WORK`.
 *   4. Else -> target `HOME`.
 * - Only `WORK` exists -> target `WORK`.
 * - Only `HOME` exists -> target `HOME`.
 * - Neither exists -> target `HOME` (`spojka://route/home`, opening Spojka's Home shortcut setup).
 */
object QuickCommuteTileResolver {
    const val PROXIMITY_RADIUS_METERS = 400.0
    val MORNING_HOURS_RANGE: IntRange = 4..11

    fun resolve(
        homeShortcut: PinnedShortcut?,
        workShortcut: PinnedShortcut?,
        userLat: Double? = null,
        userLon: Double? = null,
        currentHourOfDay: Int = 12,
    ): QuickCommuteResolution {
        if (homeShortcut == null && workShortcut == null) {
            return QuickCommuteResolution(
                target = QuickRouteTarget.HOME,
                hasConfiguredShortcut = false,
            )
        }

        if (homeShortcut == null) {
            return QuickCommuteResolution(
                target = QuickRouteTarget.WORK,
                hasConfiguredShortcut = true,
            )
        }

        if (workShortcut == null) {
            return QuickCommuteResolution(
                target = QuickRouteTarget.HOME,
                hasConfiguredShortcut = true,
            )
        }

        val gpsLat = userLat
        val gpsLon = userLon
        val hasValidUserGps = gpsLat != null && gpsLon != null &&
            GeoCoordinates.isValid(gpsLat, gpsLon)

        val distToHome = if (gpsLat != null && gpsLon != null && hasValidUserGps &&
            GeoCoordinates.isValid(homeShortcut.lat, homeShortcut.lon)
        ) {
            GeoCoordinates.haversineMeters(gpsLat, gpsLon, homeShortcut.lat, homeShortcut.lon)
        } else {
            null
        }

        val distToWork = if (gpsLat != null && gpsLon != null && hasValidUserGps &&
            GeoCoordinates.isValid(workShortcut.lat, workShortcut.lon)
        ) {
            GeoCoordinates.haversineMeters(gpsLat, gpsLon, workShortcut.lat, workShortcut.lon)
        } else {
            null
        }

        val nearHome = distToHome != null && distToHome <= PROXIMITY_RADIUS_METERS
        val nearWork = distToWork != null && distToWork <= PROXIMITY_RADIUS_METERS
        val homeIsCloser = distToHome != null && nearHome &&
            (distToWork == null || !nearWork || distToHome <= distToWork)

        val target = when {
            homeIsCloser -> QuickRouteTarget.WORK
            nearWork -> QuickRouteTarget.HOME
            currentHourOfDay in MORNING_HOURS_RANGE -> QuickRouteTarget.WORK
            else -> QuickRouteTarget.HOME
        }

        return QuickCommuteResolution(
            target = target,
            hasConfiguredShortcut = true,
        )
    }

    fun formatSubtitle(
        target: QuickRouteTarget,
        locale: Locale = Locale.getDefault(),
    ): String = "→ ${QuickHomeWidgetHelper.labelFor(target, locale)}"
}

/**
 * Android Quick Settings Tile offering 1-tap smart commute routing (`spojka://route/work` or
 * `spojka://route/home`) directly from the system notification shade.
 */
class QuickCommuteTileService : TileService() {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    @Volatile
    private var cachedResolution: QuickCommuteResolution? = null

    override fun onStartListening() {
        super.onStartListening()
        val appContext = applicationContext
        serviceScope.launch {
            val (resolution, appLang) = loadCommuteState(appContext)
            cachedResolution = resolution

            withContext(Dispatchers.Main.immediate) {
                val tile = qsTile ?: return@withContext
                val localizedContext = LocaleHelper.wrapContext(this@QuickCommuteTileService, appLang)
                tile.state = if (resolution.hasConfiguredShortcut) {
                    Tile.STATE_ACTIVE
                } else {
                    Tile.STATE_INACTIVE
                }
                tile.icon = Icon.createWithResource(
                    this@QuickCommuteTileService,
                    R.drawable.ic_widget_transit,
                )
                tile.label = localizedContext.getString(R.string.qs_tile_spojka_label)
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    tile.subtitle = when (resolution.target) {
                        QuickRouteTarget.WORK -> localizedContext.getString(R.string.qs_tile_subtitle_work)
                        QuickRouteTarget.HOME -> localizedContext.getString(R.string.qs_tile_subtitle_home)
                    }
                }
                tile.updateTile()
            }
        }
    }

    override fun onClick() {
        super.onClick()
        val immediate = cachedResolution
        if (immediate != null) {
            launchDeepLinkAndCollapse(immediate.deepLinkUri)
            return
        }

        val appContext = applicationContext
        serviceScope.launch {
            val resolved = withTimeoutOrNull(400L) {
                loadCommuteState(appContext).first
            } ?: QuickCommuteTileResolver.resolve(
                homeShortcut = null,
                workShortcut = null,
                currentHourOfDay = LocalTime.now().hour,
            )
            cachedResolution = resolved
            withContext(Dispatchers.Main.immediate) {
                launchDeepLinkAndCollapse(resolved.deepLinkUri)
            }
        }
    }

    override fun onDestroy() {
        serviceScope.cancel()
        super.onDestroy()
    }

    private suspend fun loadCommuteState(context: Context): Pair<QuickCommuteResolution, AppLanguage> {
        val shortcutDao = WidgetServiceLocator.pinnedShortcutDao(context)
        val homeShortcut = runCatching {
            shortcutDao.getByType(ShortcutType.HOME.name)?.toModel()
        }.getOrNull()
        val workShortcut = runCatching {
            shortcutDao.getByType(ShortcutType.WORK.name)?.toModel()
        }.getOrNull()

        val lastGps = readLastKnownGps(context)
        val currentHour = LocalTime.now().hour
        val resolution = QuickCommuteTileResolver.resolve(
            homeShortcut = homeShortcut,
            workShortcut = workShortcut,
            userLat = lastGps?.first,
            userLon = lastGps?.second,
            currentHourOfDay = currentHour,
        )

        val storedLanguage = runCatching {
            WidgetServiceLocator.userPreferencesDao(context).get()?.appLanguage
        }.getOrNull()

        return resolution to AppLanguage.fromStored(storedLanguage)
    }

    private fun launchDeepLinkAndCollapse(deepLinkUri: String) {
        val intent = Intent(Intent.ACTION_VIEW, Uri.parse(deepLinkUri)).apply {
            setPackage(packageName)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            val pendingIntent = PendingIntent.getActivity(
                this,
                0,
                intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
            startActivityAndCollapse(pendingIntent)
        } else {
            @Suppress("DEPRECATION")
            startActivityAndCollapse(intent)
        }
    }

    @SuppressLint("MissingPermission")
    private fun readLastKnownGps(context: Context): Pair<Double, Double>? {
        val hasFine = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.ACCESS_FINE_LOCATION,
        ) == PackageManager.PERMISSION_GRANTED
        val hasCoarse = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.ACCESS_COARSE_LOCATION,
        ) == PackageManager.PERMISSION_GRANTED
        if (!hasFine && !hasCoarse) return null

        val locationManager = context.getSystemService(Context.LOCATION_SERVICE) as? LocationManager
            ?: return null
        val providers = runCatching { locationManager.getProviders(true) }
            .getOrDefault(listOf(LocationManager.GPS_PROVIDER, LocationManager.NETWORK_PROVIDER))

        val best = providers
            .mapNotNull { provider ->
                runCatching { locationManager.getLastKnownLocation(provider) }.getOrNull()
            }
            .filter { GeoCoordinates.isValid(it.latitude, it.longitude) }
            .maxByOrNull { it.time }
            ?: return null

        return best.latitude to best.longitude
    }
}
