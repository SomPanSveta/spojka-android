package dev.spojka.transit.data.realtime

import dev.spojka.transit.core.model.AlertEffect
import dev.spojka.transit.core.model.AlertSeverity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant

class TrencinSadAlertParsingTest {

    @Test
    fun `parses SAD Trencin regional bus alerts and filters stale or job posts`() {
        val sampleHtml = """
            <div class="posts__list">
                <div class="posts__item">
                    <article class="post">
                        <a href="/aktualita/886-zmena-cp-od-13-12-2026">
                            <div class="post__published-date"><span>20.12<br>2026</span></div>
                            <div>
                                <h3 class="post__title">ZMENA CESTOVNÝCH PORIADKOV A VÝLUKA LINKY 304501</h3>
                                <p class="post__description">Odklon spojov cez centrum mesta z dôvodu uzávierky.</p>
                            </div>
                        </a>
                    </article>
                </div>
                <div class="posts__item">
                    <article class="post">
                        <a href="/aktualita/800-stary-oznam">
                            <div class="post__published-date"><span>01.09<br>2026</span></div>
                            <div>
                                <h3 class="post__title">Starý oznam mimo limitu</h3>
                                <p class="post__description">Tento oznam je starší ako 35 dní.</p>
                            </div>
                        </a>
                    </article>
                </div>
                <div class="posts__item">
                    <article class="post">
                        <a href="/aktualita/887-kariera">
                            <div class="post__published-date"><span>28.12<br>2026</span></div>
                            <div>
                                <h3 class="post__title">Hľadáme vodiča autobusu</h3>
                                <p class="post__description">Pracovná ponuka pre región Trenčín.</p>
                            </div>
                        </a>
                    </article>
                </div>
            </div>
        """.trimIndent()

        val now = Instant.parse("2027-01-02T12:00:00Z")
        val alerts = TrencinServiceAlertProvider.parseSadTrencinHtmlToAlerts(
            html = sampleHtml,
            regionId = "sk_trencin_tsk",
            now = now,
        )

        assertEquals(1, alerts.size)
        val alert = alerts.first()
        assertTrue(alert.title.startsWith("SAD Trenčín:"))
        assertEquals(AlertSeverity.WARNING, alert.severity)
        assertEquals(AlertEffect.DETOUR, alert.effect)
        assertEquals("https://sadtn.sk/aktualita/886-zmena-cp-od-13-12-2026", alert.url)
    }
}
