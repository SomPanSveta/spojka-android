package dev.spojka.transit.data.realtime

import dev.spojka.transit.core.model.AlertEffect
import dev.spojka.transit.core.model.AlertSeverity
import dev.spojka.transit.core.model.ServiceAlert
import io.ktor.client.HttpClient
import io.ktor.client.call.body
import io.ktor.client.request.get
import io.ktor.client.statement.bodyAsText
import io.ktor.http.isSuccess
import kotlinx.serialization.Serializable
import java.time.Instant
import java.time.LocalDate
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
 * Live service alerts & operational announcements provider for Trenčín & Trenčín Region (`sk_trencin_tsk`):
 *  1. MHD Trenčín via the public WordPress REST API on `trencin.transdev.sk/wp-json/wp/v2/posts`
 *  2. Regional buses (SAD Trenčín / IDS TSK) via `sadtn.sk/aktuality/`
 */
class TrencinServiceAlertProvider(
    private val httpClient: HttpClient,
    private val feedUrl: String = DEFAULT_FEED_URL,
    private val sadTrencinAlertsUrl: String? = DEFAULT_SAD_TN_ALERTS_URL,
    override val regionId: String = "sk_trencin_tsk",
    private val nowProvider: () -> Instant = { Instant.now() },
) : ServiceAlertProvider {

    override suspend fun fetchAlerts(): Result<List<ServiceAlert>> = runCatching {
        val now = nowProvider()
        val mhdResult = runCatching {
            val response = httpClient.get(feedUrl)
            check(response.status.isSuccess()) {
                "Trenčín MHD alerts feed returned HTTP ${response.status.value}"
            }
            val posts: List<TrencinWpPostDto> = response.body()
            mapPostsToAlerts(posts, regionId, now)
        }

        val sadUrl = sadTrencinAlertsUrl?.takeIf { it.isNotBlank() }
        val sadResult = if (sadUrl != null) {
            runCatching {
                val response = httpClient.get(sadUrl)
                check(response.status.isSuccess()) {
                    "SAD Trenčín alerts feed returned HTTP ${response.status.value}"
                }
                parseSadTrencinHtmlToAlerts(response.bodyAsText(), regionId, now)
            }
        } else {
            Result.success(emptyList())
        }

        if (mhdResult.isFailure && sadResult.isFailure) {
            throw mhdResult.exceptionOrNull()!!
        }

        (mhdResult.getOrDefault(emptyList()) + sadResult.getOrDefault(emptyList()))
            .sortedByDescending { it.activeFromEpochMs ?: 0L }
    }

    companion object {
        const val DEFAULT_FEED_URL =
            "https://trencin.transdev.sk/wp-json/wp/v2/posts?per_page=10&_fields=id,date,modified,link,title,excerpt"
        const val DEFAULT_SAD_TN_ALERTS_URL = "https://sadtn.sk/aktuality/"
        private const val SAD_TN_BASE_URL = "https://sadtn.sk"

        private val SAD_POST_REGEX = Regex(
            "<article\\s+class=\"post\"[^>]*>[\\s\\S]*?<a\\s+href=\"([^\"]+)\"[^>]*>[\\s\\S]*?<div\\s+class=\"post__published-date\">\\s*<span>([^<]*?)(?:<br\\s*/?>\\s*([^<]*?))?</span>[\\s\\S]*?<h3\\s+class=\"post__title\">([\\s\\S]*?)</h3>[\\s\\S]*?(?:<p\\s+class=\"post__description\">([\\s\\S]*?)</p>)?[\\s\\S]*?</article>",
            RegexOption.IGNORE_CASE,
        )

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

        fun parseSadTrencinHtmlToAlerts(
            html: String,
            regionId: String,
            now: Instant = Instant.now(),
        ): List<ServiceAlert> {
            if (html.isBlank()) return emptyList()
            val cutoffEpochMs = now.minus(MAX_ALERT_AGE_DAYS, ChronoUnit.DAYS).toEpochMilli()
            return SAD_POST_REGEX.findAll(html)
                .take(10)
                .mapNotNull { match ->
                    val rawHref = match.groupValues[1].trim()
                    val dayMonth = cleanHtml(match.groupValues[2])
                    val year = cleanHtml(match.groupValues[3])
                    val rawTitle = cleanHtml(match.groupValues[4])
                    val description = cleanHtml(match.groupValues[5])
                    if (rawTitle.isBlank()) return@mapNotNull null

                    val combinedLower = "$rawTitle $description".lowercase()
                    if (EXCLUDED_KEYWORDS.any { it in combinedLower }) return@mapNotNull null

                    val publishedMs = parseSadDate(dayMonth, year)
                    if (publishedMs != null && publishedMs < cutoffEpochMs) return@mapNotNull null

                    val fullUrl = when {
                        rawHref.startsWith("http", ignoreCase = true) -> rawHref
                        rawHref.startsWith("/") -> "$SAD_TN_BASE_URL$rawHref"
                        rawHref.isNotBlank() -> "$SAD_TN_BASE_URL/$rawHref"
                        else -> null
                    }
                    val slugId = rawHref.trim('/').substringAfterLast('/').take(40).ifBlank { rawTitle.hashCode().toString() }
                    ServiceAlert(
                        id = "tn_sadtn_$slugId",
                        regionId = regionId,
                        title = "SAD Trenčín: $rawTitle",
                        description = description,
                        severity = classifySeverity(combinedLower),
                        effect = classifyEffect(combinedLower),
                        affectedRouteShortNames = extractAffectedLines("$rawTitle $description"),
                        activeFromEpochMs = publishedMs,
                        activeUntilEpochMs = null,
                        url = fullUrl,
                    )
                }
                .toList()
        }

        private fun parseSadDate(dayMonth: String, year: String): Long? {
            val parts = dayMonth.trim().split('.')
            if (parts.size < 2) return null
            val day = parts[0].trim().toIntOrNull() ?: return null
            val month = parts[1].trim().toIntOrNull() ?: return null
            val yearInt = year.trim().toIntOrNull() ?: return null
            return runCatching {
                LocalDate.of(yearInt, month, day)
                    .atStartOfDay(BRATISLAVA_ZONE)
                    .toInstant()
                    .toEpochMilli()
            }.getOrNull()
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
