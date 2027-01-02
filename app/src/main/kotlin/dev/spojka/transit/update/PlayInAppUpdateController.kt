package dev.spojka.transit.update

import androidx.activity.ComponentActivity
import androidx.activity.result.ActivityResultLauncher
import androidx.activity.result.IntentSenderRequest
import kotlinx.coroutines.flow.StateFlow

/**
 * Flavor-isolated controller for Google Play In-App Updates (Flexible flow).
 * The `play` flavor uses `com.google.android.play:app-update-ktx`; the `github` flavor provides
 * a zero-dependency no-op implementation.
 */
interface PlayInAppUpdateController {
    /** Emits `true` once a Flexible update has finished downloading and awaits user restart. */
    val isUpdateDownloaded: StateFlow<Boolean>

    fun checkForUpdate(
        activity: ComponentActivity,
        launcher: ActivityResultLauncher<IntentSenderRequest>,
    )

    fun onResume(activity: ComponentActivity)

    fun completeUpdate()

    fun onDestroy()
}
