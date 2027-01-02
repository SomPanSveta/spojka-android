package dev.spojka.transit.update

import android.content.Context
import androidx.activity.ComponentActivity
import androidx.activity.result.ActivityResultLauncher
import androidx.activity.result.IntentSenderRequest
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Zero-dependency no-op implementation for the FOSS / GitHub APK flavor (which uses GitHub Releases).
 */
object PlayInAppUpdateFactory {
    fun create(context: Context): PlayInAppUpdateController = NoOpPlayInAppUpdateController
}

private object NoOpPlayInAppUpdateController : PlayInAppUpdateController {
    private val _isUpdateDownloaded = MutableStateFlow(false)
    override val isUpdateDownloaded: StateFlow<Boolean> = _isUpdateDownloaded.asStateFlow()

    override fun checkForUpdate(
        activity: ComponentActivity,
        launcher: ActivityResultLauncher<IntentSenderRequest>,
    ) = Unit

    override fun onResume(activity: ComponentActivity) = Unit

    override fun completeUpdate() = Unit

    override fun onDestroy() = Unit
}
