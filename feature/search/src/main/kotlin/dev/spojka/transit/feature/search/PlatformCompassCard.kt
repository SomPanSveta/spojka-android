package dev.spojka.transit.feature.search

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.os.Bundle
import android.os.Looper
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Explore
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Navigation
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import dev.spojka.transit.data.realtime.GeoMath
import kotlin.math.roundToInt

/**
 * Pure-Kotlin angular math powering [PlatformCompassCard]:
 *  - computes clockwise relative arrow angle in `[0, 360)` from device azimuth to target bearing
 *  - applies wraparound-safe shortest-arc low-pass smoothing
 */
object CompassGuidanceMath {

    fun normalizeDegrees(degrees: Float): Float {
        if (!degrees.isFinite()) return 0f
        val mod = degrees % 360f
        return if (mod < 0f) mod + 360f else mod
    }

    /**
     * Returns how many degrees clockwise from the top of the device the directional arrow should
     * rotate so it points directly toward [targetBearingDeg].
     */
    fun relativeArrowAngle(deviceAzimuthDeg: Float, targetBearingDeg: Float): Float =
        normalizeDegrees(targetBearingDeg - deviceAzimuthDeg)

    /**
     * Wraparound-safe shortest-arc exponential low-pass filter (`alpha` in `(0, 1]`).
     */
    fun smoothAngle(previousDeg: Float, nextDeg: Float, alpha: Float = 0.2f): Float {
        val clampedAlpha = alpha.coerceIn(0.01f, 1f)
        val prev = normalizeDegrees(previousDeg)
        val next = normalizeDegrees(nextDeg)
        var delta = (next - prev) % 360f
        if (delta > 180f) delta -= 360f
        if (delta < -180f) delta += 360f
        return normalizeDegrees(prev + clampedAlpha * delta)
    }
}

/**
 * Compact toggleable "Smer k nástupišťu" micro-orientation compass card rendered next to
 * boarding and transfer stops in [ConnectionDetailScreen].
 *
 * Uses `TYPE_ROTATION_VECTOR` (with `TYPE_ACCELEROMETER` + `TYPE_MAGNETIC_FIELD` fallback)
 * plus live `LocationManager` updates while expanded, and cleanly unregisters all listeners
 * in `DisposableEffect`. Falls back gracefully to static cardinal direction if no compass
 * sensor is present on the device.
 */
@Composable
fun PlatformCompassCard(
    stopName: String,
    platformCode: String?,
    targetLat: Double,
    targetLon: Double,
    modifier: Modifier = Modifier,
) {
    if (targetLat <= 1.0 || targetLon <= 1.0) return

    var expanded by remember(stopName, platformCode, targetLat, targetLon) { mutableStateOf(false) }

    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.42f),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .defaultMinSize(minHeight = 48.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .clickable(role = Role.Button) { expanded = !expanded }
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Icon(
                    imageVector = Icons.Rounded.Explore,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(18.dp),
                )
                Text(
                    text = stringResource(R.string.compass_toggle_label),
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.weight(1f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (!platformCode.isNullOrBlank()) {
                    Surface(
                        shape = RoundedCornerShape(6.dp),
                        color = MaterialTheme.colorScheme.primaryContainer,
                        contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                    ) {
                        Text(
                            text = stringResource(R.string.detail_platform_short, platformCode),
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                        )
                    }
                }
                Icon(
                    imageVector = if (expanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(20.dp),
                )
            }

            if (expanded) {
                PlatformCompassLiveBody(
                    stopName = stopName,
                    platformCode = platformCode,
                    targetLat = targetLat,
                    targetLon = targetLon,
                )
            }
        }
    }
}

@SuppressLint("MissingPermission")
@Composable
private fun PlatformCompassLiveBody(
    stopName: String,
    platformCode: String?,
    targetLat: Double,
    targetLon: Double,
) {
    val context = LocalContext.current
    var userLocation by remember { mutableStateOf<LocationSnapshot?>(null) }
    var deviceAzimuthDeg by remember { mutableFloatStateOf(0f) }
    var hasLiveSensor by remember { mutableStateOf(false) }

    DisposableEffect(context) {
        val sensorManager = context.getSystemService(Context.SENSOR_SERVICE) as? SensorManager
        val rotationVector = sensorManager?.getDefaultSensor(Sensor.TYPE_ROTATION_VECTOR)
        val accelerometer = sensorManager?.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)
        val magnetometer = sensorManager?.getDefaultSensor(Sensor.TYPE_MAGNETIC_FIELD)

        var lastAccel: FloatArray? = null
        var lastMag: FloatArray? = null
        var hasInitialAzimuth = false

        val sensorListener = object : SensorEventListener {
            private val rotationMatrix = FloatArray(9)
            private val orientationAngles = FloatArray(3)

            override fun onSensorChanged(event: SensorEvent) {
                val rawAzimuth: Float? = when (event.sensor.type) {
                    Sensor.TYPE_ROTATION_VECTOR -> {
                        SensorManager.getRotationMatrixFromVector(rotationMatrix, event.values)
                        SensorManager.getOrientation(rotationMatrix, orientationAngles)
                        Math.toDegrees(orientationAngles[0].toDouble()).toFloat()
                    }
                    Sensor.TYPE_ACCELEROMETER -> {
                        lastAccel = event.values.copyOf()
                        computeFallbackAzimuth(lastAccel, lastMag, rotationMatrix, orientationAngles)
                    }
                    Sensor.TYPE_MAGNETIC_FIELD -> {
                        lastMag = event.values.copyOf()
                        computeFallbackAzimuth(lastAccel, lastMag, rotationMatrix, orientationAngles)
                    }
                    else -> null
                }

                if (rawAzimuth != null && rawAzimuth.isFinite()) {
                    val normalized = CompassGuidanceMath.normalizeDegrees(rawAzimuth)
                    deviceAzimuthDeg = if (!hasInitialAzimuth) {
                        hasInitialAzimuth = true
                        normalized
                    } else {
                        CompassGuidanceMath.smoothAngle(deviceAzimuthDeg, normalized, alpha = 0.18f)
                    }
                }
            }

            override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit
        }

        val registeredSensor = if (sensorManager != null) {
            when {
                rotationVector != null -> {
                    sensorManager.registerListener(sensorListener, rotationVector, SensorManager.SENSOR_DELAY_UI)
                    true
                }
                accelerometer != null && magnetometer != null -> {
                    sensorManager.registerListener(sensorListener, accelerometer, SensorManager.SENSOR_DELAY_UI)
                    sensorManager.registerListener(sensorListener, magnetometer, SensorManager.SENSOR_DELAY_UI)
                    true
                }
                else -> false
            }
        } else {
            false
        }
        hasLiveSensor = registeredSensor

        val hasLocationPermission =
            ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED ||
                ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED

        val locationManager = if (hasLocationPermission) {
            context.getSystemService(Context.LOCATION_SERVICE) as? LocationManager
        } else {
            null
        }

        val locationListener = object : LocationListener {
            override fun onLocationChanged(location: Location) {
                userLocation = LocationSnapshot(location.latitude, location.longitude)
            }

            @Deprecated("Deprecated in Java")
            override fun onStatusChanged(provider: String?, status: Int, extras: Bundle?) = Unit
            override fun onProviderEnabled(provider: String) = Unit
            override fun onProviderDisabled(provider: String) = Unit
        }

        if (locationManager != null) {
            val providers = listOf(LocationManager.GPS_PROVIDER, LocationManager.NETWORK_PROVIDER)
            val bestLast = providers
                .mapNotNull { p -> runCatching { locationManager.getLastKnownLocation(p) }.getOrNull() }
                .maxByOrNull { it.time }
            if (bestLast != null) {
                userLocation = LocationSnapshot(bestLast.latitude, bestLast.longitude)
            }
            for (provider in providers) {
                runCatching {
                    if (locationManager.isProviderEnabled(provider)) {
                        locationManager.requestLocationUpdates(
                            provider,
                            3_000L,
                            3f,
                            locationListener,
                            Looper.getMainLooper(),
                        )
                    }
                }
            }
        }

        onDispose {
            if (registeredSensor) {
                runCatching { sensorManager?.unregisterListener(sensorListener) }
            }
            if (locationManager != null) {
                runCatching { locationManager.removeUpdates(locationListener) }
            }
        }
    }

    val loc = userLocation
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 12.dp, end = 12.dp, bottom = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        if (loc == null) {
            Text(
                text = stringResource(R.string.compass_waiting_gps),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        } else {
            val distanceMeters = GeoMath.haversineMeters(loc.lat, loc.lon, targetLat, targetLon)
                .roundToInt()
                .coerceAtLeast(0)
            val targetBearing = CompassHelper.bearingDegrees(loc.lat, loc.lon, targetLat, targetLon)
            val cardinal = CompassHelper.cardinalLabel(targetBearing)
            val arrowRotation = if (hasLiveSensor) {
                CompassGuidanceMath.relativeArrowAngle(deviceAzimuthDeg, targetBearing)
            } else {
                CompassGuidanceMath.normalizeDegrees(targetBearing)
            }

            Surface(
                modifier = Modifier.size(44.dp),
                shape = CircleShape,
                color = MaterialTheme.colorScheme.primaryContainer,
                contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = Icons.Rounded.Navigation,
                        contentDescription = cardinal,
                        modifier = Modifier
                            .size(24.dp)
                            .rotate(arrowRotation),
                    )
                }
            }

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Text(
                    text = buildString {
                        append(stopName)
                        if (!platformCode.isNullOrBlank()) {
                            append(" (")
                            append(platformCode)
                            append(")")
                        }
                    },
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = if (hasLiveSensor) {
                        "${stringResource(R.string.compass_distance_meters, distanceMeters)} • $cardinal"
                    } else {
                        "${stringResource(R.string.compass_distance_meters, distanceMeters)} • ${
                            stringResource(R.string.compass_static_fallback, cardinal)
                        }"
                    },
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

private fun computeFallbackAzimuth(
    accel: FloatArray?,
    mag: FloatArray?,
    rotationMatrix: FloatArray,
    orientationAngles: FloatArray,
): Float? {
    if (accel == null || mag == null) return null
    val ok = SensorManager.getRotationMatrix(rotationMatrix, null, accel, mag)
    if (!ok) return null
    SensorManager.getOrientation(rotationMatrix, orientationAngles)
    return Math.toDegrees(orientationAngles[0].toDouble()).toFloat()
}
