package dev.spojka.transit.data.realtime

import dev.spojka.transit.core.model.AlertEffect
import dev.spojka.transit.core.model.AlertSeverity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant

class TrencinServiceAlertProviderTest {

    @Test
    fun `maps recent operational WordPress posts and filters out career or stale posts`() {
        val now = Instant.parse("2027-01-02T10:00:00Z")
        val posts = listOf(
            TrencinWpPostDto(
                id = 101L,
                date = "2026-12-15T13:04:49",
                modified = "2026-12-15T13:04:49",
                link = "https://trencin.transdev.sk/premavka-na-prelome-rokov/",
                title = TrencinWpRenderedDto("Výluka na ulici Legionárska &#8211; linky 1, 24 a N2"),
                excerpt = TrencinWpRenderedDto("<p>Dočasný odklon spojov pre uzávierku cesty.</p>"),
            ),
            TrencinWpPostDto(
                id = 102L,
                date = "2026-12-20T09:00:00",
                modified = "2026-12-20T09:00:00",
                link = "https://trencin.transdev.sk/kariera/",
                title = TrencinWpRenderedDto("Hľadáme vodiča autobusu MHD"),
                excerpt = TrencinWpRenderedDto("<p>Voľné pracovné miesto v Trenčíne.</p>"),
            ),
            TrencinWpPostDto(
                id = 103L,
                date = "2026-10-01T09:00:00",
                modified = "2026-10-01T09:00:00",
                link = "https://trencin.transdev.sk/stary-oznam/",
                title = TrencinWpRenderedDto("Starý oznam z októbra"),
                excerpt = TrencinWpRenderedDto("<p>Už dávno neplatí.</p>"),
            ),
        )

        val alerts = TrencinServiceAlertProvider.mapPostsToAlerts(posts, "sk_trencin_tsk", now)
        assertEquals(1, alerts.size)
        val alert = alerts.first()
        assertEquals("tn_transdev_101", alert.id)
        assertEquals("sk_trencin_tsk", alert.regionId)
        assertEquals("Výluka na ulici Legionárska – linky 1, 24 a N2", alert.title)
        assertEquals("Dočasný odklon spojov pre uzávierku cesty.", alert.description)
        assertEquals(AlertSeverity.WARNING, alert.severity)
        assertEquals(AlertEffect.DETOUR, alert.effect)
        assertEquals(listOf("1", "24", "N2"), alert.affectedRouteShortNames)
        assertTrue(alert.url?.startsWith("https://trencin.transdev.sk/") == true)
    }
}
