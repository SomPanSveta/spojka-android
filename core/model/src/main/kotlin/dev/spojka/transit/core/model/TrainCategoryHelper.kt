package dev.spojka.transit.core.model

/**
 * Recognized CZ/SK rail train category parsed from GTFS `route_short_name` (e.g. `Ex 605`, `R 704`,
 * `EC 274`, `SC 505`, `Os 3012`, `Sp 1720`, `S2`).
 */
data class TrainCategoryInfo(
    val code: String,
    val labelSk: String,
    val labelCs: String,
) {
    fun label(languageTag: String): String =
        if (languageTag.lowercase().startsWith("cs")) labelCs else labelSk
}

object TrainCategoryHelper {

    private val SUBURBAN_S_LINE_REGEX = Regex("^S\\d+[A-Z]?$", RegexOption.IGNORE_CASE)

    fun resolve(routeType: RouteType, routeShortName: String): TrainCategoryInfo? {
        if (routeType != RouteType.RAIL) return null
        val trimmed = routeShortName.trim()
        if (trimmed.isEmpty()) return null

        if (SUBURBAN_S_LINE_REGEX.matches(trimmed)) {
            return TrainCategoryInfo(
                code = trimmed.uppercase(),
                labelSk = "Prímestský vlak",
                labelCs = "Příměstský vlak",
            )
        }

        val prefix = trimmed.takeWhile { it.isLetter() }.uppercase()
        return when (prefix) {
            "SC" -> TrainCategoryInfo("SC", "SuperCity", "SuperCity")
            "EC" -> TrainCategoryInfo("EC", "EuroCity", "EuroCity")
            "IC" -> TrainCategoryInfo("IC", "InterCity", "InterCity")
            "EX" -> TrainCategoryInfo("Ex", "Expres", "Expres")
            "RJ" -> TrainCategoryInfo("RJ", "RegioJet", "RegioJet")
            "LE" -> TrainCategoryInfo("LE", "Leo Express", "Leo Express")
            "EN" -> TrainCategoryInfo("EN", "EuroNight", "EuroNight")
            "RR" -> TrainCategoryInfo("RR", "Regionálny rýchlik", "Regionální rychlík")
            "RX" -> TrainCategoryInfo("Rx", "Rýchlik vyššej kvality", "Rychlík vyšší kvality")
            "R" -> TrainCategoryInfo("R", "Rýchlik", "Rychlík")
            "SP" -> TrainCategoryInfo("Sp", "Spěšný / zrýchlený", "Spěšný vlak")
            "ZR" -> TrainCategoryInfo("Zr", "Zrýchlený vlak", "Zrychlený vlak")
            "OS" -> TrainCategoryInfo("Os", "Osobný vlak", "Osobní vlak")
            "REX" -> TrainCategoryInfo("REX", "Regionálny expres", "Regionální expres")
            else -> null
        }
    }
}
