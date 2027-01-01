package dev.spojka.transit.update

import android.content.Context
import androidx.core.content.edit
import dev.spojka.transit.core.network.AppUpdateChecker

/**
 * Lightweight persisted state for automatic GitHub Release update checks.
 */
interface AppUpdatePreferences {
    fun getLastCheckEpochMs(): Long
    fun setLastCheckEpochMs(epochMs: Long)

    fun getSkippedVersion(): String?
    fun setSkippedVersion(version: String?)

    fun getLastNotifiedVersion(): String?
    fun setLastNotifiedVersion(version: String?)
}

class SharedPreferencesAppUpdatePreferences(
    context: Context,
) : AppUpdatePreferences {

    private val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    override fun getLastCheckEpochMs(): Long = prefs.getLong(KEY_LAST_CHECK_MS, 0L)

    override fun setLastCheckEpochMs(epochMs: Long) {
        prefs.edit { putLong(KEY_LAST_CHECK_MS, epochMs) }
    }

    override fun getSkippedVersion(): String? = prefs.getString(KEY_SKIPPED_VERSION, null)

    override fun setSkippedVersion(version: String?) {
        prefs.edit { putString(KEY_SKIPPED_VERSION, version) }
    }

    override fun getLastNotifiedVersion(): String? = prefs.getString(KEY_LAST_NOTIFIED_VERSION, null)

    override fun setLastNotifiedVersion(version: String?) {
        prefs.edit { putString(KEY_LAST_NOTIFIED_VERSION, version) }
    }

    companion object {
        private const val PREFS_NAME = "spojka_app_auto_update"
        private const val KEY_LAST_CHECK_MS = "last_check_epoch_ms"
        private const val KEY_SKIPPED_VERSION = "skipped_version"
        private const val KEY_LAST_NOTIFIED_VERSION = "last_notified_version"
    }
}

/**
 * Pure-JVM policy rules governing startup throttle, version skipping, notification deduplication,
 * and clean release-note formatting.
 */
object AppUpdatePolicy {
    const val STARTUP_CHECK_COOLDOWN_MS: Long = 6L * 60L * 60L * 1000L // 6 hours

    fun isStartupCheckDue(
        nowEpochMs: Long,
        lastCheckEpochMs: Long,
        force: Boolean = false,
        cooldownMs: Long = STARTUP_CHECK_COOLDOWN_MS,
    ): Boolean {
        if (force) return true
        if (lastCheckEpochMs <= 0L) return true
        return (nowEpochMs - lastCheckEpochMs) >= cooldownMs
    }

    fun shouldPromptForRelease(
        remoteVersion: String,
        skippedVersion: String?,
        force: Boolean = false,
    ): Boolean {
        if (force) return true
        val normRemote = AppUpdateChecker.normalizeVersionTag(remoteVersion)
        val normSkipped = skippedVersion?.let { AppUpdateChecker.normalizeVersionTag(it) }
        return normSkipped == null || normSkipped != normRemote
    }

    fun shouldNotifyInBackground(
        remoteVersion: String,
        skippedVersion: String?,
        lastNotifiedVersion: String?,
    ): Boolean {
        val normRemote = AppUpdateChecker.normalizeVersionTag(remoteVersion)
        val normSkipped = skippedVersion?.let { AppUpdateChecker.normalizeVersionTag(it) }
        val normNotified = lastNotifiedVersion?.let { AppUpdateChecker.normalizeVersionTag(it) }
        return normRemote != normSkipped && normRemote != normNotified
    }

    /**
     * Strips raw GitHub Markdown syntax (headings, bold/code markers, links) for clean
     * display inside the in-app update dialog.
     */
    fun formatReleaseNotesPreview(rawNotes: String?, maxLines: Int = 10): String? {
        if (rawNotes.isNullOrBlank()) return null
        val cleanedLines = rawNotes
            .lineSequence()
            .map { line ->
                line.trim()
                    .replace(Regex("^#{1,6}\\s+"), "")
                    .replace(Regex("^[-*]\\s+"), "• ")
                    .replace("**", "")
                    .replace("__", "")
                    .replace("`", "")
                    .replace(Regex("\\[([^]]+)]\\([^)]+\\)"), "$1")
                    .trim()
            }
            .filter { it.isNotBlank() && !it.startsWith("<!--") }
            .take(maxLines)
            .toList()
        return cleanedLines.joinToString("\n").takeIf { it.isNotBlank() }
    }
}
