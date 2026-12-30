package dev.spojka.transit.core.model

import kotlinx.serialization.Serializable

@Serializable
data class WearDepartureItem(
    val lineShortName: String,
    val headsign: String,
    val countdownMinutes: Int,
    val delayMinutes: Int = 0,
    val platformCode: String? = null,
)

@Serializable
data class WearDeparturesSnapshot(
    val stopName: String,
    val regionId: String,
    val generatedAtEpochMs: Long,
    val departures: List<WearDepartureItem>,
)

@Serializable
data class WearNotificationCopy(
    val title: String,
    val body: String,
)

/**
 * Formats concise 2-line Wear OS notification and tile strings in Slovak (SK) and Czech (CS).
 */
object WearNotificationFormatter {

    /**
     * Formats a single upcoming departure into a 2-line Wear OS notification:
     * - Line 1 (`title`): `"<line> → <headsign> · <countdown>"`
     * - Line 2 (`body`): platform (if known) + delay / on-time status.
     */
    fun formatDeparture(
        item: WearDepartureItem,
        languageTag: String = "sk",
    ): WearNotificationCopy {
        val isCzech = isCzechLocale(languageTag)
        val countdown = formatCountdown(item.countdownMinutes, isCzech)
        val headsign = item.headsign.trim().ifEmpty { if (isCzech) "Odjezd" else "Odchod" }
        val title = "${item.lineShortName.trim()} → $headsign · $countdown"

        val parts = buildList {
            item.platformCode?.trim()?.takeIf { it.isNotEmpty() }?.let { code ->
                add("Nást. $code")
            }
            add(formatStatus(item.delayMinutes, isCzech))
        }
        return WearNotificationCopy(
            title = title,
            body = parts.joinToString(" · "),
        )
    }

    /**
     * Formats a stop snapshot into a 2-line Wear OS notification or complication summary:
     * - Line 1 (`title`): stop name
     * - Line 2 (`body`): up to [maxItems] compact departure entries joined by `" · "`,
     *   or a localized empty-state message when no departures are available.
     */
    fun formatSnapshot(
        snapshot: WearDeparturesSnapshot,
        languageTag: String = "sk",
        maxItems: Int = 2,
    ): WearNotificationCopy {
        val isCzech = isCzechLocale(languageTag)
        val title = snapshot.stopName.trim()
        val limit = maxItems.coerceAtLeast(1)
        val body = if (snapshot.departures.isEmpty()) {
            if (isCzech) "Žádné blízké odjezdy" else "Žiadne blízke odchody"
        } else {
            snapshot.departures
                .take(limit)
                .joinToString(" · ") { formatCompactItem(it, languageTag) }
        }
        return WearNotificationCopy(title = title, body = body)
    }

    /**
     * Formats one departure into a short single-line token for Wear OS tiles/notifications,
     * e.g. `"1 Řečkovice 3 min (+2)"` or `"22 Bílá Hora teď"`.
     */
    fun formatCompactItem(
        item: WearDepartureItem,
        languageTag: String = "sk",
    ): String {
        val isCzech = isCzechLocale(languageTag)
        val countdown = formatCountdown(item.countdownMinutes, isCzech)
        val delaySuffix = when {
            item.delayMinutes > 0 -> " (+${item.delayMinutes})"
            item.delayMinutes < 0 -> " (${item.delayMinutes})"
            else -> ""
        }
        val headsign = item.headsign.trim()
        val linePrefix = if (headsign.isNotEmpty()) {
            "${item.lineShortName.trim()} $headsign"
        } else {
            item.lineShortName.trim()
        }
        return "$linePrefix $countdown$delaySuffix"
    }

    private fun isCzechLocale(languageTag: String): Boolean =
        languageTag.startsWith("cs", ignoreCase = true) ||
            languageTag.startsWith("cz", ignoreCase = true)

    private fun formatCountdown(minutes: Int, isCzech: Boolean): String =
        if (minutes <= 0) {
            if (isCzech) "teď" else "teraz"
        } else {
            "$minutes min"
        }

    private fun formatStatus(delayMinutes: Int, isCzech: Boolean): String = when {
        delayMinutes > 0 -> if (isCzech) "Zpoždění +$delayMinutes min" else "Meškanie +$delayMinutes min"
        delayMinutes < 0 -> if (isCzech) "Napřed $delayMinutes min" else "V predstihu $delayMinutes min"
        else -> if (isCzech) "Včas" else "Načas"
    }
}
