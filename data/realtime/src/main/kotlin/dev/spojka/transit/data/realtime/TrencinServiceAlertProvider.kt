package dev.spojka.transit.data.realtime

import dev.spojka.transit.core.model.AlertEffect
import dev.spojka.transit.core.model.AlertSeverity
import dev.spojka.transit.core.model.ServiceAlert
import io.ktor.client.HttpClient
import io.ktor.client.call.body
import io.ktor.client.request.get
import io.ktor.http.isSuccess
import kotlinx.serialization.Serializable
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.temporal.ChronoUnit

@Serializable
data class TrencinWpRenderedDto(
    val rendered: String = "",
)

@Serializable
data class TrencinWpPostDto(
    val id: Long,
    val date: String = "",
    val modified: String = "",
    val link: String = "",
    val title: TrencinWpRenderedDto = TrencinWpRenderedDto(),
    val excerpt: TrencinWpRenderedDto = TrencinWpRenderedDto(),
)

/**
 * Live service alerts & operational announcements provider for MHD Trenčín using the official
 * public WordPress REST API on `trencin.transdev.sk/wp-json/wp/v2/posts`.
 */
class TrencinServiceAlertProvider(
    private val httpClient: HttpClient,
    private val feedUrl: String = DEFAULT_FEED_URL,
    override val regionId: String = "sk_trencin_tsk",
    private val nowProvider: () -> Instant = { Instant.now() },
) : ServiceAlertProvider {

    override suspend fun fetchAlerts(): Result<List<ServiceAlert>> = runCatching {
        val response = httpClient.get(feedUrl)
        check(response.status.isSuccess()) {
            "Trenčín alerts feed returned HTTP ${response.status.value}"
        }
        val posts: List<TrencinWpPostDto> = response.body()
        mapPostsToAlerts(posts, regionId, nowProvider())
    }

    companion object {
        const val DEFAULT_FEED_URL =
            "https://trencin.transdev.sk/wp-json/wp/v2/posts?per_page=10&_fields=id,date,modified,link,title,excerpt"

        private const val MAX_ALERT_AGE_DAYS = 35L
        private val BRATISLAVA_ZONE: ZoneId = ZoneId.of("Europe/Bratislava")
        private val HTML_TAG_REGEX = Regex("<[^>]+>")
        private val WHITESPACE_REGEX = Regex("\\s+")
        private val LINE_MENTION_REGEX = Regex(
            "(?:link(?:a|y|u|ou|e|ách|ami)?|č\\.)\\s+([A-Z]?\\d{1,2}[a-z]?(?:\\s*(?:,|a|/)\\s*[A-Z]?\\d{1,2}[a-z]?)*)",
            RegexOption.IGNORE_CASE,
        )
        private val LINE_TOKEN_REGEX = Regex("[A-Z]?\\d{1,2}[a-z]?", RegexOption.IGNORE_CASE)
        private val EXCLUDED_KEYWORDS = listOf(
            "kariéra",
            "hľadáme vodič",
            "pracovná ponuka",
            "voľné pracovné",
            "výberové konanie",
        )

        fun mapPostsToAlerts(
            posts: List<TrencinWpPostDto>,
            regionId: String,
            now: Instant = Instant.now(),
        ): List<ServiceAlert> {
            val cutoffEpochMs = now.minus(MAX_ALERT_AGE_DAYS, ChronoUnit.DAYS).toEpochMilli()
            return posts.mapNotNull { post ->
                val title = cleanHtml(post.title.rendered)
                if (title.isBlank()) return@mapNotNull null

                val description = cleanHtml(post.excerpt.rendered)
                val combinedLower = "$title $description".lowercase()
                if (EXCLUDED_KEYWORDS.any { it in combinedLower }) return@mapNotNull null

                val publishedMs = parseWpLocalDateTime(post.date)
                val modifiedMs = parseWpLocalDateTime(post.modified)
                val referenceMs = maxOf(publishedMs ?: 0L, modifiedMs ?: 0L)
                if (referenceMs in 1 until cutoffEpochMs) return@mapNotNull null

                val lines = extractAffectedLines("$title $description")
                ServiceAlert(
                    id = "tn_transdev_${post.id}",
                    regionId = regionId,
                    title = title,
                    description = description,
                    severity = classifySeverity(combinedLower),
                    effect = classifyEffect(combinedLower),
                    affectedRouteShortNames = lines,
                    activeFromEpochMs = publishedMs,
                    activeUntilEpochMs = null,
                    url = post.link.takeIf { it.isNotBlank() },
                )
            }
        }

        internal fun cleanHtml(raw: String): String {
            if (raw.isBlank()) return ""
            val stripped = HTML_TAG_REGEX.replace(raw, " ")
            val decoded = stripped
                .replace("&#8211;", "–")
                .replace("&#8212;", "—")
                .replace("&#8220;", "„")
                .replace("&#8221;", "“")
                .replace("&#8222;", "„")
                .replace("&#8230;", "…")
                .replace("&hellip;", "…")
                .replace("&nbsp;", " ")
                .replace("&amp;", "&")
                .replace("&quot;", "\"")
                .replace("&#038;", "&")
                .replace("[…]", "…")
            return WHITESPACE_REGEX.replace(decoded, " ").trim()
        }

        internal fun extractAffectedLines(text: String): List<String> =
            LINE_MENTION_REGEX.findAll(text)
                .flatMap { match -> LINE_TOKEN_REGEX.findAll(match.groupValues[1]).map { it.value.uppercase() } }
                .distinct()
                .toList()

        private fun parseWpLocalDateTime(raw: String): Long? {
            if (raw.isBlank()) return null
            return runCatching {
                LocalDateTime.parse(raw.trim())
                    .atZone(BRATISLAVA_ZONE)
                    .toInstant()
                    .toEpochMilli()
            }.getOrNull()
        }

        private fun classifySeverity(lower: String): AlertSeverity = when {
            "výluka" in lower || "uzávierk" in lower || "nepremáva" in lower || "obmedzenie" in lower ->
                AlertSeverity.WARNING
            "mimoriadn" in lower || "odklon" in lower || "zmena cestovného poriadku" in lower ->
                AlertSeverity.WARNING
            else -> AlertSeverity.INFO
        }

        private fun classifyEffect(lower: String): AlertEffect = when {
            "presun" in lower || "neobsluhuje" in lower -> AlertEffect.STOP_MOVED
            "odklon" in lower || "výluka" in lower || "obchádzk" in lower -> AlertEffect.DETOUR
            "nepremáva" in lower || "zrušen" in lower -> AlertEffect.NO_SERVICE
            "meškani" in lower -> AlertEffect.SIGNIFICANT_DELAYS
            else -> AlertEffect.MODIFIED_SERVICE
        }
    }
}
