package dev.spojka.transit.core.model

import java.text.Normalizer
import java.util.Locale

/**
 * Czech & Slovak text normalization, diacritic stripping, FTS5 query escaping,
 * and transit stop abbreviation expansion ("hl. n." -> "hlavni nadrazi" / "hlavna stanica").
 */
object TextNormalizer {

    private val COMBINING_MARKS_REGEX = Regex("\\p{InCombiningDiacriticalMarks}+")
    private val MULTI_SPACE_REGEX = Regex("\\s+")
    private val NON_ALNUM_REGEX = Regex("[^a-z0-9\\s]+")

    /**
     * Common Czech & Slovak public transit stop abbreviations (already normalized to ASCII lowercase).
     * Each entry maps a normalized abbreviation pattern to one or more canonical expansions.
     */
    private val ABBREVIATION_EXPANSIONS: List<Pair<Regex, List<String>>> = listOf(
        Regex("\\bhl\\.?\\s*n\\.?\\b") to listOf("hlavni nadrazi", "hlavna stanica"),
        Regex("\\bhl\\.?\\s*st\\.?\\b") to listOf("hlavna stanica", "hlavni nadrazi"),
        Regex("\\bzel\\.?\\s*st\\.?\\b") to listOf("zeleznicna stanica", "zeleznicni stanice"),
        Regex("\\bzst\\.?\\b") to listOf("zeleznicna stanica", "zeleznicni stanice"),
        Regex("\\baut\\.?\\s*st\\.?\\b") to listOf("autobusova stanica", "autobusove nadrazi"),
        Regex("\\baut\\.?\\s*n\\.?\\b") to listOf("autobusove nadrazi", "autobusova stanica"),
        Regex("\\ban\\b") to listOf("autobusove nadrazi", "autobusova stanica"),
        Regex("\\bas\\b") to listOf("autobusova stanica"),
        Regex("\\bnam\\.?\\b") to listOf("namesti", "namestie"),
        Regex("\\bsidl\\.?\\b") to listOf("sidlisko", "sidliste"),
        Regex("\\bnem\\.?\\b") to listOf("nemocnice", "nemocnica"),
        Regex("\\bul\\.?\\b") to listOf("ulice", "ulica"),
        Regex("\\btr\\.?\\b") to listOf("trida", "trieda"),
        Regex("\\bnadr\\.?\\b") to listOf("nadrazi"),
    )

    /**
     * Strips Czech/Slovak diacritics and converts to lowercase ASCII.
     * Example: "Česká" -> "ceska", "Trenčín, Železničná stanica" -> "trencin, zeleznicna stanica".
     */
    fun toAsciiLowercase(input: String): String {
        if (input.isEmpty()) return ""
        val decomposed = Normalizer.normalize(input, Normalizer.Form.NFD)
        val stripped = COMBINING_MARKS_REGEX.replace(decomposed, "")
        return stripped
            .replace('ł', 'l')
            .replace('Ł', 'l')
            .replace('đ', 'd')
            .replace('Đ', 'd')
            .replace('ß', 's')
            .lowercase(Locale.ROOT)
            .replace(MULTI_SPACE_REGEX, " ")
            .trim()
    }

    /**
     * Normalizes a user search query and generates expanded variants for common CZ/SK abbreviations.
     * Always includes the normalized original query first.
     */
    fun expandSearchVariants(rawQuery: String): List<String> {
        val base = toAsciiLowercase(rawQuery)
        if (base.isEmpty()) return emptyList()

        val results = linkedSetOf<String>()
        results.add(cleanForFtsTokens(base))

        for ((pattern, replacements) in ABBREVIATION_EXPANSIONS) {
            if (pattern.containsMatchIn(base)) {
                for (replacement in replacements) {
                    val expanded = pattern.replace(base, replacement)
                    val cleaned = cleanForFtsTokens(expanded)
                    if (cleaned.isNotEmpty()) {
                        results.add(cleaned)
                    }
                }
            }
        }

        return results.filter { it.isNotEmpty() }
    }

    /**
     * Builds a safe SQLite FTS5 MATCH expression with prefix matching (`token*`) and OR-ed
     * abbreviation expansions.
     *
     * Example: "hl. n." -> `(hl* AND n*) OR (hlavni* AND nadrazi*) OR (hlavna* AND stanica*)`
     */
    fun buildFts5MatchQuery(rawQuery: String): String? {
        val variants = expandSearchVariants(rawQuery)
        if (variants.isEmpty()) return null

        val clauses = variants.mapNotNull { variant ->
            val tokens = variant
                .split(' ')
                .map { it.trim() }
                .filter { it.isNotEmpty() }
            if (tokens.isEmpty()) {
                null
            } else {
                tokens.joinToString(separator = " AND ", prefix = "(", postfix = ")") { token ->
                    "\"${token.replace("\"", "")}\"*"
                }
            }
        }

        if (clauses.isEmpty()) return null
        return clauses.distinct().joinToString(separator = " OR ")
    }

    private fun cleanForFtsTokens(asciiLower: String): String =
        NON_ALNUM_REGEX.replace(asciiLower, " ")
            .replace(MULTI_SPACE_REGEX, " ")
            .trim()
}
