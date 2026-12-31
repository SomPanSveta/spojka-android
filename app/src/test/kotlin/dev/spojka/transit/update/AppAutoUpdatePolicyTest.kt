package dev.spojka.transit.update

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AppAutoUpdatePolicyTest {

    @Test
    fun `startup check respects 6-hour cooldown unless forced`() {
        val t0 = 1_700_000_000_000L
        assertTrue(AppUpdatePolicy.isStartupCheckDue(nowEpochMs = t0, lastCheckEpochMs = 0L))
        assertFalse(
            AppUpdatePolicy.isStartupCheckDue(
                nowEpochMs = t0 + 2L * 60 * 60 * 1000L,
                lastCheckEpochMs = t0,
                force = false,
            )
        )
        assertTrue(
            AppUpdatePolicy.isStartupCheckDue(
                nowEpochMs = t0 + AppUpdatePolicy.STARTUP_CHECK_COOLDOWN_MS,
                lastCheckEpochMs = t0,
                force = false,
            )
        )
        assertTrue(
            AppUpdatePolicy.isStartupCheckDue(
                nowEpochMs = t0 + 1_000L,
                lastCheckEpochMs = t0,
                force = true,
            )
        )
    }

    @Test
    fun `skipped version suppresses prompt and notification until a newer version arrives`() {
        assertFalse(
            AppUpdatePolicy.shouldPromptForRelease(
                remoteVersion = "v0.17.1",
                skippedVersion = "0.17.1",
                force = false,
            )
        )
        assertTrue(
            AppUpdatePolicy.shouldPromptForRelease(
                remoteVersion = "v0.17.1",
                skippedVersion = "0.17.1",
                force = true,
            )
        )
        assertTrue(
            AppUpdatePolicy.shouldPromptForRelease(
                remoteVersion = "v0.17.2",
                skippedVersion = "0.17.1",
                force = false,
            )
        )

        assertFalse(
            AppUpdatePolicy.shouldNotifyInBackground(
                remoteVersion = "v0.17.1",
                skippedVersion = "0.17.1",
                lastNotifiedVersion = null,
            )
        )
        assertFalse(
            AppUpdatePolicy.shouldNotifyInBackground(
                remoteVersion = "v0.17.1",
                skippedVersion = null,
                lastNotifiedVersion = "0.17.1",
            )
        )
        assertTrue(
            AppUpdatePolicy.shouldNotifyInBackground(
                remoteVersion = "v0.17.2",
                skippedVersion = "0.17.1",
                lastNotifiedVersion = "0.17.1",
            )
        )
    }

    @Test
    fun `formatReleaseNotesPreview strips markdown clutter and limits lines`() {
        val raw = """
            ### What's New
            - **Auto-updater**: checks GitHub Releases automatically
            * Fixed [Trenčín MHD](https://example.com) stops
            `v0.17.0`
        """.trimIndent()
        val formatted = AppUpdatePolicy.formatReleaseNotesPreview(raw)
        assertEquals(
            "What's New\n• Auto-updater: checks GitHub Releases automatically\n• Fixed Trenčín MHD stops\nv0.17.0",
            formatted,
        )
        assertNull(AppUpdatePolicy.formatReleaseNotesPreview("   \n  "))
    }
}
