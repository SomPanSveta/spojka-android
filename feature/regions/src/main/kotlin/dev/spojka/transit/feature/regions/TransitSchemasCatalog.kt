package dev.spojka.transit.feature.regions

import dev.spojka.transit.core.model.LocalizedName
import dev.spojka.transit.data.gtfs.RegionRegistry

enum class SchemaLabelAlignment {
    TOP,
    BOTTOM,
    LEFT,
    RIGHT,
    TOP_LEFT,
    TOP_RIGHT,
    BOTTOM_LEFT,
    BOTTOM_RIGHT,
}

data class SchemaLine(
    val id: String,
    val code: String,
    val colorHex: Long,
    val description: LocalizedName,
    val intervalNote: LocalizedName? = null,
    val dashed: Boolean = false,
)

data class SchemaStation(
    val id: String,
    val name: String,
    val x: Float,
    val y: Float,
    val isHub: Boolean = false,
    val isTerminus: Boolean = false,
    val lineCodes: List<String> = emptyList(),
    val note: LocalizedName? = null,
    val labelAlignment: SchemaLabelAlignment = SchemaLabelAlignment.RIGHT,
)

data class SchemaSegment(
    val fromStationId: String,
    val toStationId: String,
    val lineId: String,
    val offsetIndex: Int = 0,
    val viaPoints: List<Pair<Float, Float>> = emptyList(),
)

data class TransitSchemaDefinition(
    val id: String,
    val regionId: String,
    val title: LocalizedName,
    val shortTitle: LocalizedName,
    val subtitle: LocalizedName,
    val footerNote: LocalizedName,
    val lines: List<SchemaLine>,
    val stations: List<SchemaStation>,
    val segments: List<SchemaSegment>,
) {
    fun stationById(stationId: String): SchemaStation? = stations.firstOrNull { it.id == stationId }
    fun lineById(lineId: String): SchemaLine? = lines.firstOrNull { it.id == lineId }
}

/**
 * 100% offline structured vector schematic maps for key CZ/SK transit networks.
 * Coordinates are normalized to `[0f, 1f]` for crisp resolution-independent Canvas rendering.
 */
object TransitSchemasCatalog {

    const val SCHEMA_BRNO_NIGHT = "brno_night_hub"
    const val SCHEMA_BRNO_TRAMS = "brno_backbone_trams"
    const val SCHEMA_PRAHA_METRO = "praha_metro"
    const val SCHEMA_BRATISLAVA_TRAMS = "bratislava_trams"
    const val SCHEMA_TRENCIN_MHD = "trencin_mhd"

    val brnoNightHub: TransitSchemaDefinition = TransitSchemaDefinition(
        id = SCHEMA_BRNO_NIGHT,
        regionId = RegionRegistry.REGION_BRNO_JMK,
        title = LocalizedName(
            cs = "Brno — Noční rozjezdy (Hlavní nádraží N89–N99)",
            sk = "Brno — Nočné rozjazdy (Hlavní nádraží N89–N99)",
            en = "Brno — Night Bus Star Hub (Hlavní nádraží N89–N99)",
        ),
        shortTitle = LocalizedName(
            cs = "Brno Noční",
            sk = "Brno Nočné",
            en = "Brno Night",
        ),
        subtitle = LocalizedName(
            cs = "Hvězdicový přestupní uzel u Hlavního nádraží — společné odjezdy v :00 a :30 (pá–ne i :15/:45)",
            sk = "Hviezdicový prestupný uzol pri Hlavnom nádraží — spoločné odchody v :00 a :30 (pi–ne aj :15/:45)",
            en = "Star interchange hub at Hlavní nádraží — synchronized departures at :00 and :30",
        ),
        footerNote = LocalizedName(
            cs = "Všechny linky N89–N99 na sebe u Hlavního nádraží vyčkávají 23:00–05:00. Interval 30–60 min (o víkendu posíleno na 15 min).",
            sk = "Všetky linky N89–N99 na seba pri Hlavnom nádraží vyčkávajú 23:00–05:00. Interval 30–60 min (cez víkend posilnené na 15 min).",
            en = "All N89–N99 night lines meet at Hlavní nádraží between 23:00 and 05:00.",
        ),
        lines = listOf(
            SchemaLine(
                id = "n89",
                code = "N89",
                colorHex = 0xFF00897BL,
                description = LocalizedName(
                    cs = "Hlavní nádraží ↔ Slatina ↔ Letiště Tuřany",
                    sk = "Hlavní nádraží ↔ Slatina ↔ Letiště Tuřany",
                ),
                intervalNote = LocalizedName(cs = "30–60 min", sk = "30–60 min"),
            ),
            SchemaLine(
                id = "n90",
                code = "N90",
                colorHex = 0xFF1E88E5L,
                description = LocalizedName(
                    cs = "Hlavní nádraží ↔ Královo Pole ↔ Ořešín",
                    sk = "Hlavní nádraží ↔ Královo Pole ↔ Ořešín",
                ),
                intervalNote = LocalizedName(cs = "30 min", sk = "30 min"),
            ),
            SchemaLine(
                id = "n91",
                code = "N91",
                colorHex = 0xFF5E35B1L,
                description = LocalizedName(
                    cs = "Hlavní nádraží ↔ Řečkovice ↔ Mokrá Hora",
                    sk = "Hlavní nádraží ↔ Řečkovice ↔ Mokrá Hora",
                ),
                intervalNote = LocalizedName(cs = "30 min", sk = "30 min"),
            ),
            SchemaLine(
                id = "n92",
                code = "N92",
                colorHex = 0xFFE53935L,
                description = LocalizedName(
                    cs = "Hlavní nádraží ↔ Česká ↔ Bystrc (Černého)",
                    sk = "Hlavní nádraží ↔ Česká ↔ Bystrc (Černého)",
                ),
                intervalNote = LocalizedName(cs = "15–30 min", sk = "15–30 min"),
            ),
            SchemaLine(
                id = "n93",
                code = "N93",
                colorHex = 0xFF00ACC1L,
                description = LocalizedName(
                    cs = "Hlavní nádraží ↔ Lesná ↔ Soběšice",
                    sk = "Hlavní nádraží ↔ Lesná ↔ Soběšice",
                ),
                intervalNote = LocalizedName(cs = "30 min", sk = "30 min"),
            ),
            SchemaLine(
                id = "n94",
                code = "N94",
                colorHex = 0xFFFB8C00L,
                description = LocalizedName(
                    cs = "Hlavní nádraží ↔ Mendlovo nám. ↔ Starý Lískovec",
                    sk = "Hlavní nádraží ↔ Mendlovo nám. ↔ Starý Lískovec",
                ),
                intervalNote = LocalizedName(cs = "15–30 min", sk = "15–30 min"),
            ),
            SchemaLine(
                id = "n95",
                code = "N95",
                colorHex = 0xFF43A047L,
                description = LocalizedName(
                    cs = "Hlavní nádraží ↔ Komárov ↔ Chrlice",
                    sk = "Hlavní nádraží ↔ Komárov ↔ Chrlice",
                ),
                intervalNote = LocalizedName(cs = "30 min", sk = "30 min"),
            ),
            SchemaLine(
                id = "n96",
                code = "N96",
                colorHex = 0xFF8E24AAL,
                description = LocalizedName(
                    cs = "Hlavní nádraží ↔ Bohunice ↔ Modřice / Bosonohy",
                    sk = "Hlavní nádraží ↔ Bohunice ↔ Modřice / Bosonohy",
                ),
                intervalNote = LocalizedName(cs = "30 min", sk = "30 min"),
            ),
            SchemaLine(
                id = "n97",
                code = "N97",
                colorHex = 0xFFF4511EL,
                description = LocalizedName(
                    cs = "Hlavní nádraží ↔ Líšeň (Jírova)",
                    sk = "Hlavní nádraží ↔ Líšeň (Jírova)",
                ),
                intervalNote = LocalizedName(cs = "15–30 min", sk = "15–30 min"),
            ),
            SchemaLine(
                id = "n98",
                code = "N98",
                colorHex = 0xFF3949ABL,
                description = LocalizedName(
                    cs = "Hlavní nádraží ↔ Kohoutovice ↔ Žebětín",
                    sk = "Hlavní nádraží ↔ Kohoutovice ↔ Žebětín",
                ),
                intervalNote = LocalizedName(cs = "30 min", sk = "30 min"),
            ),
            SchemaLine(
                id = "n99",
                code = "N99",
                colorHex = 0xFFD81B60L,
                description = LocalizedName(
                    cs = "Hlavní nádraží ↔ Stará osada ↔ Obřany / Mariánské údolí",
                    sk = "Hlavní nádraží ↔ Stará osada ↔ Obřany / Mariánské údolí",
                ),
                intervalNote = LocalizedName(cs = "15–30 min", sk = "15–30 min"),
            ),
        ),
        stations = listOf(
            SchemaStation(
                id = "hlavni_nadrazi",
                name = "Hlavní nádraží",
                x = 0.50f,
                y = 0.50f,
                isHub = true,
                lineCodes = listOf("N89", "N90", "N91", "N92", "N93", "N94", "N95", "N96", "N97", "N98", "N99"),
                note = LocalizedName(
                    cs = "Centrální rozjezd :00 / :30",
                    sk = "Centrálny rozjazd :00 / :30",
                ),
                labelAlignment = SchemaLabelAlignment.BOTTOM,
            ),
            SchemaStation("kralovo_pole", "Královo Pole", 0.50f, 0.28f, lineCodes = listOf("N90"), labelAlignment = SchemaLabelAlignment.RIGHT),
            SchemaStation("oresin", "Ořešín", 0.50f, 0.10f, isTerminus = true, lineCodes = listOf("N90"), labelAlignment = SchemaLabelAlignment.TOP),
            SchemaStation("reckovice", "Řečkovice", 0.37f, 0.26f, lineCodes = listOf("N91"), labelAlignment = SchemaLabelAlignment.LEFT),
            SchemaStation("mokra_hora", "Mokrá Hora", 0.30f, 0.12f, isTerminus = true, lineCodes = listOf("N91"), labelAlignment = SchemaLabelAlignment.TOP_LEFT),
            SchemaStation("lesna", "Lesná", 0.63f, 0.26f, lineCodes = listOf("N93"), labelAlignment = SchemaLabelAlignment.RIGHT),
            SchemaStation("sobesice", "Soběšice", 0.70f, 0.12f, isTerminus = true, lineCodes = listOf("N93"), labelAlignment = SchemaLabelAlignment.TOP_RIGHT),
            SchemaStation("stara_osada", "Stará osada", 0.68f, 0.36f, isHub = true, lineCodes = listOf("N99"), labelAlignment = SchemaLabelAlignment.TOP_RIGHT),
            SchemaStation("obrany", "Obřany / Mar. údolí", 0.85f, 0.24f, isTerminus = true, lineCodes = listOf("N99"), labelAlignment = SchemaLabelAlignment.TOP),
            SchemaStation("lisen", "Líšeň (Jírova)", 0.88f, 0.45f, isTerminus = true, lineCodes = listOf("N97"), labelAlignment = SchemaLabelAlignment.TOP),
            SchemaStation("slatina", "Slatina", 0.72f, 0.61f, lineCodes = listOf("N89"), labelAlignment = SchemaLabelAlignment.TOP_RIGHT),
            SchemaStation("letiste_turany", "Letiště Tuřany", 0.88f, 0.70f, isTerminus = true, lineCodes = listOf("N89"), labelAlignment = SchemaLabelAlignment.BOTTOM),
            SchemaStation("komarov", "Komárov", 0.63f, 0.71f, lineCodes = listOf("N95"), labelAlignment = SchemaLabelAlignment.RIGHT),
            SchemaStation("chrlice", "Chrlice", 0.74f, 0.87f, isTerminus = true, lineCodes = listOf("N95"), labelAlignment = SchemaLabelAlignment.BOTTOM),
            SchemaStation("bohunice", "Bohunice", 0.50f, 0.73f, lineCodes = listOf("N96"), labelAlignment = SchemaLabelAlignment.RIGHT),
            SchemaStation("modrice", "Modřice / Bosonohy", 0.50f, 0.90f, isTerminus = true, lineCodes = listOf("N96"), labelAlignment = SchemaLabelAlignment.BOTTOM),
            SchemaStation("mendlovo_nam", "Mendlovo nám.", 0.33f, 0.65f, isHub = true, lineCodes = listOf("N94"), labelAlignment = SchemaLabelAlignment.BOTTOM_RIGHT),
            SchemaStation("stary_liskovec", "Starý Lískovec", 0.17f, 0.83f, isTerminus = true, lineCodes = listOf("N94"), labelAlignment = SchemaLabelAlignment.BOTTOM),
            SchemaStation("kohoutovice", "Kohoutovice", 0.27f, 0.54f, lineCodes = listOf("N98"), labelAlignment = SchemaLabelAlignment.BOTTOM),
            SchemaStation("zebetin", "Žebětín", 0.11f, 0.57f, isTerminus = true, lineCodes = listOf("N98"), labelAlignment = SchemaLabelAlignment.TOP),
            SchemaStation("ceska", "Česká", 0.34f, 0.39f, isHub = true, lineCodes = listOf("N92"), labelAlignment = SchemaLabelAlignment.TOP_LEFT),
            SchemaStation("bystrc", "Bystrc (Černého)", 0.14f, 0.25f, isTerminus = true, lineCodes = listOf("N92"), labelAlignment = SchemaLabelAlignment.TOP),
        ),
        segments = listOf(
            SchemaSegment("hlavni_nadrazi", "kralovo_pole", "n90"),
            SchemaSegment("kralovo_pole", "oresin", "n90"),
            SchemaSegment("hlavni_nadrazi", "reckovice", "n91"),
            SchemaSegment("reckovice", "mokra_hora", "n91"),
            SchemaSegment("hlavni_nadrazi", "lesna", "n93"),
            SchemaSegment("lesna", "sobesice", "n93"),
            SchemaSegment("hlavni_nadrazi", "stara_osada", "n99"),
            SchemaSegment("stara_osada", "obrany", "n99"),
            SchemaSegment("hlavni_nadrazi", "lisen", "n97"),
            SchemaSegment("hlavni_nadrazi", "slatina", "n89"),
            SchemaSegment("slatina", "letiste_turany", "n89"),
            SchemaSegment("hlavni_nadrazi", "komarov", "n95"),
            SchemaSegment("komarov", "chrlice", "n95"),
            SchemaSegment("hlavni_nadrazi", "bohunice", "n96"),
            SchemaSegment("bohunice", "modrice", "n96"),
            SchemaSegment("hlavni_nadrazi", "mendlovo_nam", "n94"),
            SchemaSegment("mendlovo_nam", "stary_liskovec", "n94"),
            SchemaSegment("hlavni_nadrazi", "kohoutovice", "n98"),
            SchemaSegment("kohoutovice", "zebetin", "n98"),
            SchemaSegment("hlavni_nadrazi", "ceska", "n92"),
            SchemaSegment("ceska", "bystrc", "n92"),
        ),
    )

    val brnoBackboneTrams: TransitSchemaDefinition = TransitSchemaDefinition(
        id = SCHEMA_BRNO_TRAMS,
        regionId = RegionRegistry.REGION_BRNO_JMK,
        title = LocalizedName(
            cs = "Brno — Páteřní tramvaje (linky 1–12)",
            sk = "Brno — Chrbticové električky (linky 1–12)",
            en = "Brno — Backbone Tram Network (Lines 1–12)",
        ),
        shortTitle = LocalizedName(
            cs = "Brno Tramvaje",
            sk = "Brno Električky",
            en = "Brno Trams",
        ),
        subtitle = LocalizedName(
            cs = "Hlavní přestupní uzly Česká, Hlavní nádraží, Mendlovo nám., Moravské nám. a Stará osada",
            sk = "Hlavné prestupné uzly Česká, Hlavní nádraží, Mendlovo nám., Moravské nám. a Stará osada",
            en = "Key interchange hubs Česká, Hlavní nádraží, Mendlovo nám., Moravské nám., and Stará osada",
        ),
        footerNote = LocalizedName(
            cs = "Schéma znázorňuje páteřní koridory DPMB (linky 1, 2, 4, 6, 8, 12). Přesné odjezdy a výluky najdete v záložce Odjezdy.",
            sk = "Schéma zobrazuje chrbticové koridory DPMB (linky 1, 2, 4, 6, 8, 12). Presné odchody a výluky nájdete v záložke Odchody.",
            en = "Schematic of DPMB backbone corridors (lines 1, 2, 4, 6, 8, 12).",
        ),
        lines = listOf(
            SchemaLine(
                id = "t1",
                code = "1",
                colorHex = 0xFFD32F2FL,
                description = LocalizedName(
                    cs = "Řečkovice ↔ Moravské nám. ↔ Hlavní nádraží ↔ Mendlovo nám. ↔ Bystrc",
                    sk = "Řečkovice ↔ Moravské nám. ↔ Hlavní nádraží ↔ Mendlovo nám. ↔ Bystrc",
                ),
                intervalNote = LocalizedName(cs = "5 min špička", sk = "5 min špička"),
            ),
            SchemaLine(
                id = "t2",
                code = "2",
                colorHex = 0xFFE65100L,
                description = LocalizedName(
                    cs = "Stará osada ↔ Malinovského nám. ↔ Hlavní nádraží ↔ Mendlovo nám. ↔ Modřice",
                    sk = "Stará osada ↔ Malinovského nám. ↔ Hlavní nádraží ↔ Mendlovo nám. ↔ Modřice",
                ),
                intervalNote = LocalizedName(cs = "5–10 min", sk = "5–10 min"),
            ),
            SchemaLine(
                id = "t4",
                code = "4",
                colorHex = 0xFF1565C0L,
                description = LocalizedName(
                    cs = "Stará osada ↔ Malinovského nám. ↔ Česká ↔ Mendlovo náměstí",
                    sk = "Stará osada ↔ Malinovského nám. ↔ Česká ↔ Mendlovo náměstí",
                ),
                intervalNote = LocalizedName(cs = "5–10 min", sk = "5–10 min"),
            ),
            SchemaLine(
                id = "t6",
                code = "6",
                colorHex = 0xFF2E7D32L,
                description = LocalizedName(
                    cs = "Královo Pole, nádraží ↔ Moravské nám. ↔ Česká ↔ Mendlovo nám. ↔ Starý Lískovec",
                    sk = "Královo Pole, nádraží ↔ Moravské nám. ↔ Česká ↔ Mendlovo nám. ↔ Starý Lískovec",
                ),
                intervalNote = LocalizedName(cs = "5–10 min", sk = "5–10 min"),
            ),
            SchemaLine(
                id = "t8",
                code = "8",
                colorHex = 0xFF00796BL,
                description = LocalizedName(
                    cs = "Starý Lískovec ↔ Mendlovo nám. ↔ Hlavní nádraží ↔ Líšeň (Mifkova)",
                    sk = "Starý Lískovec ↔ Mendlovo nám. ↔ Hlavní nádraží ↔ Líšeň (Mifkova)",
                ),
                intervalNote = LocalizedName(cs = "5 min špička", sk = "5 min špička"),
            ),
            SchemaLine(
                id = "t12",
                code = "12",
                colorHex = 0xFF6A1B9AL,
                description = LocalizedName(
                    cs = "Technologický park ↔ Česká ↔ Hlavní nádraží ↔ Komárov",
                    sk = "Technologický park ↔ Česká ↔ Hlavní nádraží ↔ Komárov",
                ),
                intervalNote = LocalizedName(cs = "5–10 min", sk = "5–10 min"),
            ),
        ),
        stations = listOf(
            SchemaStation("bystrc", "Bystrc (Ečerova)", 0.11f, 0.24f, isTerminus = true, lineCodes = listOf("1"), labelAlignment = SchemaLabelAlignment.TOP),
            SchemaStation("tech_park", "Technologický park", 0.30f, 0.13f, isTerminus = true, lineCodes = listOf("12"), labelAlignment = SchemaLabelAlignment.TOP),
            SchemaStation("reckovice", "Řečkovice", 0.48f, 0.11f, isTerminus = true, lineCodes = listOf("1"), labelAlignment = SchemaLabelAlignment.TOP),
            SchemaStation("kralovo_pole", "Královo Pole", 0.68f, 0.14f, isTerminus = true, lineCodes = listOf("6"), labelAlignment = SchemaLabelAlignment.TOP),
            SchemaStation("moravske_nam", "Moravské náměstí", 0.54f, 0.30f, isHub = true, lineCodes = listOf("1", "6"), labelAlignment = SchemaLabelAlignment.RIGHT),
            SchemaStation("ceska", "Česká", 0.42f, 0.43f, isHub = true, lineCodes = listOf("1", "4", "6", "12"), labelAlignment = SchemaLabelAlignment.LEFT),
            SchemaStation("stara_osada", "Stará osada", 0.80f, 0.32f, isHub = true, lineCodes = listOf("2", "4"), labelAlignment = SchemaLabelAlignment.TOP),
            SchemaStation("malinovske_nam", "Malinovského nám.", 0.66f, 0.46f, lineCodes = listOf("2", "4"), labelAlignment = SchemaLabelAlignment.RIGHT),
            SchemaStation("hlavni_nadrazi", "Hlavní nádraží", 0.54f, 0.60f, isHub = true, lineCodes = listOf("1", "2", "8", "12"), labelAlignment = SchemaLabelAlignment.BOTTOM_RIGHT),
            SchemaStation("mendlovo_nam", "Mendlovo náměstí", 0.27f, 0.64f, isHub = true, lineCodes = listOf("1", "2", "4", "6", "8"), labelAlignment = SchemaLabelAlignment.TOP_LEFT),
            SchemaStation("stary_liskovec", "Starý Lískovec", 0.12f, 0.86f, isTerminus = true, lineCodes = listOf("6", "8"), labelAlignment = SchemaLabelAlignment.BOTTOM),
            SchemaStation("modrice", "Modřice", 0.36f, 0.88f, isTerminus = true, lineCodes = listOf("2"), labelAlignment = SchemaLabelAlignment.BOTTOM),
            SchemaStation("komarov", "Komárov", 0.64f, 0.87f, isTerminus = true, lineCodes = listOf("12"), labelAlignment = SchemaLabelAlignment.BOTTOM),
            SchemaStation("lisen", "Líšeň (Mifkova)", 0.88f, 0.60f, isTerminus = true, lineCodes = listOf("8"), labelAlignment = SchemaLabelAlignment.TOP),
        ),
        segments = listOf(
            // Line 1
            SchemaSegment("reckovice", "moravske_nam", "t1", offsetIndex = -1),
            SchemaSegment("moravske_nam", "ceska", "t1", offsetIndex = -1),
            SchemaSegment("ceska", "hlavni_nadrazi", "t1", offsetIndex = -1),
            SchemaSegment("hlavni_nadrazi", "mendlovo_nam", "t1", offsetIndex = -1),
            SchemaSegment("mendlovo_nam", "bystrc", "t1"),
            // Line 2
            SchemaSegment("stara_osada", "malinovske_nam", "t2", offsetIndex = -1),
            SchemaSegment("malinovske_nam", "hlavni_nadrazi", "t2"),
            SchemaSegment("hlavni_nadrazi", "mendlovo_nam", "t2", offsetIndex = 0),
            SchemaSegment("mendlovo_nam", "modrice", "t2"),
            // Line 4
            SchemaSegment("stara_osada", "malinovske_nam", "t4", offsetIndex = 1),
            SchemaSegment("malinovske_nam", "ceska", "t4"),
            SchemaSegment("ceska", "mendlovo_nam", "t4", offsetIndex = -1),
            // Line 6
            SchemaSegment("kralovo_pole", "moravske_nam", "t6"),
            SchemaSegment("moravske_nam", "ceska", "t6", offsetIndex = 1),
            SchemaSegment("ceska", "mendlovo_nam", "t6", offsetIndex = 1),
            SchemaSegment("mendlovo_nam", "stary_liskovec", "t6", offsetIndex = -1),
            // Line 8
            SchemaSegment("stary_liskovec", "mendlovo_nam", "t8", offsetIndex = 1),
            SchemaSegment("mendlovo_nam", "hlavni_nadrazi", "t8", offsetIndex = 1),
            SchemaSegment("hlavni_nadrazi", "lisen", "t8"),
            // Line 12
            SchemaSegment("tech_park", "ceska", "t12"),
            SchemaSegment("ceska", "hlavni_nadrazi", "t12", offsetIndex = 1),
            SchemaSegment("hlavni_nadrazi", "komarov", "t12"),
        ),
    )

    val prahaMetro: TransitSchemaDefinition = TransitSchemaDefinition(
        id = SCHEMA_PRAHA_METRO,
        regionId = RegionRegistry.REGION_CZ_PRAHA_PID,
        title = LocalizedName(
            cs = "Praha — Metro A / B / C",
            sk = "Praha — Metro A / B / C",
            en = "Prague — Metro A / B / C",
        ),
        shortTitle = LocalizedName(
            cs = "Praha Metro",
            sk = "Praha Metro",
            en = "Prague Metro",
        ),
        subtitle = LocalizedName(
            cs = "Přestupní trojúhelník Můstek (A/B), Muzeum (A/C) a Florenc (B/C)",
            sk = "Prestupný trojuholník Můstek (A/B), Muzeum (A/C) a Florenc (B/C)",
            en = "Central transfer triangle Můstek (A/B), Muzeum (A/C), and Florenc (B/C)",
        ),
        footerNote = LocalizedName(
            cs = "Letiště Václava Havla: z Nádraží Veleslavín (A) trolejbusem 59 (cca 15 min) nebo z Hlavního nádraží (C) expresní linkou AE.",
            sk = "Letisko Václava Havla: z Nádraží Veleslavín (A) trolejbusom 59 (cca 15 min) alebo z Hlavního nádraží (C) expresnou linkou AE.",
            en = "Václav Havel Airport: Trolleybus 59 from Nádraží Veleslavín (A) or Airport Express (AE) from Hlavní nádraží (C).",
        ),
        lines = listOf(
            SchemaLine(
                id = "metro_a",
                code = "A",
                colorHex = 0xFF00A562L,
                description = LocalizedName(
                    cs = "Nemocnice Motol ↔ Nádraží Veleslavín ↔ Můstek ↔ Muzeum ↔ Depo Hostivař",
                    sk = "Nemocnice Motol ↔ Nádraží Veleslavín ↔ Můstek ↔ Muzeum ↔ Depo Hostivař",
                ),
                intervalNote = LocalizedName(cs = "2–4 min špička", sk = "2–4 min špička"),
            ),
            SchemaLine(
                id = "metro_b",
                code = "B",
                colorHex = 0xFFF8B322L,
                description = LocalizedName(
                    cs = "Zličín ↔ Anděl ↔ Můstek ↔ Florenc ↔ Černý Most",
                    sk = "Zličín ↔ Anděl ↔ Můstek ↔ Florenc ↔ Černý Most",
                ),
                intervalNote = LocalizedName(cs = "2–4 min špička", sk = "2–4 min špička"),
            ),
            SchemaLine(
                id = "metro_c",
                code = "C",
                colorHex = 0xFFCF003DL,
                description = LocalizedName(
                    cs = "Letňany ↔ Florenc ↔ Hlavní nádraží ↔ Muzeum ↔ Háje",
                    sk = "Letňany ↔ Florenc ↔ Hlavní nádraží ↔ Muzeum ↔ Háje",
                ),
                intervalNote = LocalizedName(cs = "2–3 min špička", sk = "2–3 min špička"),
            ),
        ),
        stations = listOf(
            // Line A
            SchemaStation("nemocnice_motol", "Nemocnice Motol", 0.09f, 0.25f, isTerminus = true, lineCodes = listOf("A"), labelAlignment = SchemaLabelAlignment.TOP),
            SchemaStation(
                id = "nadrazi_veleslavin",
                name = "Nádr. Veleslavín",
                x = 0.18f,
                y = 0.32f,
                isHub = true,
                lineCodes = listOf("A"),
                note = LocalizedName(cs = "Trolejbus 59 → Letiště", sk = "Trolejbus 59 → Letisko"),
                labelAlignment = SchemaLabelAlignment.TOP_RIGHT,
            ),
            SchemaStation("dejvicka", "Dejvická", 0.27f, 0.39f, lineCodes = listOf("A"), labelAlignment = SchemaLabelAlignment.BOTTOM_LEFT),
            SchemaStation("malostranska", "Malostranská", 0.35f, 0.46f, lineCodes = listOf("A"), labelAlignment = SchemaLabelAlignment.TOP_RIGHT),
            SchemaStation("mustek", "Můstek", 0.44f, 0.53f, isHub = true, lineCodes = listOf("A", "B"), labelAlignment = SchemaLabelAlignment.LEFT),
            SchemaStation("muzeum", "Muzeum", 0.58f, 0.59f, isHub = true, lineCodes = listOf("A", "C"), labelAlignment = SchemaLabelAlignment.BOTTOM_RIGHT),
            SchemaStation("namesti_miru", "Náměstí Míru", 0.70f, 0.65f, lineCodes = listOf("A"), labelAlignment = SchemaLabelAlignment.TOP),
            SchemaStation("zelivskeho", "Želivského", 0.80f, 0.65f, lineCodes = listOf("A"), labelAlignment = SchemaLabelAlignment.BOTTOM),
            SchemaStation("depo_hostivar", "Depo Hostivař", 0.90f, 0.65f, isTerminus = true, lineCodes = listOf("A"), labelAlignment = SchemaLabelAlignment.TOP),
            // Line B
            SchemaStation("zlicin", "Zličín", 0.09f, 0.82f, isTerminus = true, lineCodes = listOf("B"), labelAlignment = SchemaLabelAlignment.BOTTOM),
            SchemaStation("nove_butovice", "Nové Butovice", 0.19f, 0.74f, lineCodes = listOf("B"), labelAlignment = SchemaLabelAlignment.BOTTOM_RIGHT),
            SchemaStation("andel", "Anděl", 0.29f, 0.66f, lineCodes = listOf("B"), labelAlignment = SchemaLabelAlignment.TOP_LEFT),
            SchemaStation("karlovo_nam", "Karlovo nám.", 0.37f, 0.59f, lineCodes = listOf("B"), labelAlignment = SchemaLabelAlignment.BOTTOM_RIGHT),
            SchemaStation("nam_republiky", "Nám. Republiky", 0.51f, 0.44f, lineCodes = listOf("B"), labelAlignment = SchemaLabelAlignment.LEFT),
            SchemaStation("florenc", "Florenc", 0.58f, 0.35f, isHub = true, lineCodes = listOf("B", "C"), labelAlignment = SchemaLabelAlignment.TOP_LEFT),
            SchemaStation("palmovka", "Palmovka", 0.71f, 0.27f, lineCodes = listOf("B"), labelAlignment = SchemaLabelAlignment.BOTTOM_RIGHT),
            SchemaStation("vysocanska", "Vysočanská", 0.81f, 0.21f, lineCodes = listOf("B"), labelAlignment = SchemaLabelAlignment.TOP_LEFT),
            SchemaStation("cerny_most", "Černý Most", 0.90f, 0.15f, isTerminus = true, lineCodes = listOf("B"), labelAlignment = SchemaLabelAlignment.TOP),
            // Line C
            SchemaStation("letnany", "Letňany", 0.64f, 0.09f, isTerminus = true, lineCodes = listOf("C"), labelAlignment = SchemaLabelAlignment.TOP),
            SchemaStation("ladvi", "Ládví", 0.58f, 0.17f, lineCodes = listOf("C"), labelAlignment = SchemaLabelAlignment.LEFT),
            SchemaStation("nadrazi_holesovice", "Nádr. Holešovice", 0.58f, 0.26f, lineCodes = listOf("C"), labelAlignment = SchemaLabelAlignment.LEFT),
            SchemaStation(
                id = "hlavni_nadrazi",
                name = "Hlavní nádraží",
                x = 0.58f,
                y = 0.47f,
                isHub = true,
                lineCodes = listOf("C"),
                note = LocalizedName(cs = "Vlaky + AE → Letiště", sk = "Vlaky + AE → Letisko"),
                labelAlignment = SchemaLabelAlignment.RIGHT,
            ),
            SchemaStation("ip_pavlova", "I. P. Pavlova", 0.58f, 0.70f, lineCodes = listOf("C"), labelAlignment = SchemaLabelAlignment.LEFT),
            SchemaStation("pankrac", "Pankrác", 0.63f, 0.79f, lineCodes = listOf("C"), labelAlignment = SchemaLabelAlignment.LEFT),
            SchemaStation("kacerov", "Kačerov", 0.73f, 0.85f, lineCodes = listOf("C"), labelAlignment = SchemaLabelAlignment.TOP_RIGHT),
            SchemaStation("haje", "Háje", 0.87f, 0.88f, isTerminus = true, lineCodes = listOf("C"), labelAlignment = SchemaLabelAlignment.BOTTOM),
        ),
        segments = listOf(
            // Line A
            SchemaSegment("nemocnice_motol", "nadrazi_veleslavin", "metro_a"),
            SchemaSegment("nadrazi_veleslavin", "dejvicka", "metro_a"),
            SchemaSegment("dejvicka", "malostranska", "metro_a"),
            SchemaSegment("malostranska", "mustek", "metro_a"),
            SchemaSegment("mustek", "muzeum", "metro_a"),
            SchemaSegment("muzeum", "namesti_miru", "metro_a"),
            SchemaSegment("namesti_miru", "zelivskeho", "metro_a"),
            SchemaSegment("zelivskeho", "depo_hostivar", "metro_a"),
            // Line B
            SchemaSegment("zlicin", "nove_butovice", "metro_b"),
            SchemaSegment("nove_butovice", "andel", "metro_b"),
            SchemaSegment("andel", "karlovo_nam", "metro_b"),
            SchemaSegment("karlovo_nam", "mustek", "metro_b"),
            SchemaSegment("mustek", "nam_republiky", "metro_b"),
            SchemaSegment("nam_republiky", "florenc", "metro_b"),
            SchemaSegment("florenc", "palmovka", "metro_b"),
            SchemaSegment("palmovka", "vysocanska", "metro_b"),
            SchemaSegment("vysocanska", "cerny_most", "metro_b"),
            // Line C
            SchemaSegment("letnany", "ladvi", "metro_c"),
            SchemaSegment("ladvi", "nadrazi_holesovice", "metro_c"),
            SchemaSegment("nadrazi_holesovice", "florenc", "metro_c"),
            SchemaSegment("florenc", "hlavni_nadrazi", "metro_c"),
            SchemaSegment("hlavni_nadrazi", "muzeum", "metro_c"),
            SchemaSegment("muzeum", "ip_pavlova", "metro_c"),
            SchemaSegment("ip_pavlova", "pankrac", "metro_c"),
            SchemaSegment("pankrac", "kacerov", "metro_c"),
            SchemaSegment("kacerov", "haje", "metro_c"),
        ),
    )

    val bratislavaTrams: TransitSchemaDefinition = TransitSchemaDefinition(
        id = SCHEMA_BRATISLAVA_TRAMS,
        regionId = RegionRegistry.REGION_SK_BRATISLAVA_IDSBK,
        title = LocalizedName(
            cs = "Bratislava — Tramvajové radiály (linky 1, 3, 4, 9)",
            sk = "Bratislava — Električkové radiály (linky 1, 3, 4, 9)",
            en = "Bratislava — Tram Radials (Lines 1, 3, 4, 9)",
        ),
        shortTitle = LocalizedName(
            cs = "BA Tramvaje",
            sk = "BA Električky",
            en = "BA Trams",
        ),
        subtitle = LocalizedName(
            cs = "Páteřní radiály DPB: Rača, Ružinov, Zlaté piesky, Dúbravka / Karlova Ves, Hlavná stanica a Petržalka",
            sk = "Nosné radiály DPB: Rača, Ružinov, Zlaté piesky, Dúbravka / Karlova Ves, Hlavná stanica a Petržalka",
            en = "DPB trunk tram radials connecting Rača, Ružinov, Zlaté piesky, Dúbravka, Hlavná stanica, and Petržalka",
        ),
        footerNote = LocalizedName(
            cs = "Přestupy v centru probíhají v uzlech Kamenné nám., Šafárikovo nám., Blumentál a Trnavské mýto.",
            sk = "Prestupy v centre prebiehajú v uzloch Kamenné nám., Šafárikovo nám., Blumentál a Trnavské mýto.",
            en = "Central transfers at Kamenné nám., Šafárikovo nám., Blumentál, and Trnavské mýto.",
        ),
        lines = listOf(
            SchemaLine(
                id = "ba_1",
                code = "1",
                colorHex = 0xFFD32F2FL,
                description = LocalizedName(
                    cs = "Hlavná stanica ↔ Blumentál ↔ Kamenné nám. ↔ Šafárikovo nám.",
                    sk = "Hlavná stanica ↔ Blumentál ↔ Kamenné nám. ↔ Šafárikovo nám.",
                ),
                intervalNote = LocalizedName(cs = "4–8 min", sk = "4–8 min"),
            ),
            SchemaLine(
                id = "ba_3",
                code = "3",
                colorHex = 0xFF1565C0L,
                description = LocalizedName(
                    cs = "Rača ↔ Blumentál ↔ Kamenné nám. ↔ Šafárikovo nám. ↔ Petržalka",
                    sk = "Rača ↔ Blumentál ↔ Kamenné nám. ↔ Šafárikovo nám. ↔ Petržalka",
                ),
                intervalNote = LocalizedName(cs = "2,5–5 min", sk = "2,5–5 min"),
            ),
            SchemaLine(
                id = "ba_4",
                code = "4",
                colorHex = 0xFF2E7D32L,
                description = LocalizedName(
                    cs = "Dúbravka ↔ Karlova Ves ↔ Šafárikovo nám. ↔ Kamenné nám. ↔ Zlaté piesky",
                    sk = "Dúbravka ↔ Karlova Ves ↔ Šafárikovo nám. ↔ Kamenné nám. ↔ Zlaté piesky",
                ),
                intervalNote = LocalizedName(cs = "4–8 min", sk = "4–8 min"),
            ),
            SchemaLine(
                id = "ba_9",
                code = "9",
                colorHex = 0xFF7B1FA2L,
                description = LocalizedName(
                    cs = "Karlova Ves ↔ Kamenné nám. ↔ Trnavské mýto ↔ Ružinov",
                    sk = "Karlova Ves ↔ Kamenné nám. ↔ Trnavské mýto ↔ Ružinov",
                ),
                intervalNote = LocalizedName(cs = "4–8 min", sk = "4–8 min"),
            ),
        ),
        stations = listOf(
            SchemaStation("dubravka", "Dúbravka", 0.11f, 0.22f, isTerminus = true, lineCodes = listOf("4"), labelAlignment = SchemaLabelAlignment.TOP),
            SchemaStation("karlova_ves", "Karlova Ves", 0.19f, 0.42f, isHub = true, lineCodes = listOf("4", "9"), labelAlignment = SchemaLabelAlignment.LEFT),
            SchemaStation("most_snp", "Most SNP", 0.33f, 0.62f, lineCodes = listOf("4", "9"), labelAlignment = SchemaLabelAlignment.BOTTOM_LEFT),
            SchemaStation("hlavna_stanica", "Hlavná stanica", 0.40f, 0.20f, isHub = true, isTerminus = true, lineCodes = listOf("1"), labelAlignment = SchemaLabelAlignment.TOP),
            SchemaStation("blumental", "Blumentál", 0.54f, 0.35f, isHub = true, lineCodes = listOf("1", "3"), labelAlignment = SchemaLabelAlignment.LEFT),
            SchemaStation("kamenne_nam", "Kamenné nám.", 0.46f, 0.54f, isHub = true, lineCodes = listOf("1", "3", "4", "9"), labelAlignment = SchemaLabelAlignment.TOP_LEFT),
            SchemaStation("safarikovo_nam", "Šafárikovo nám.", 0.48f, 0.70f, isHub = true, lineCodes = listOf("1", "3", "4"), labelAlignment = SchemaLabelAlignment.RIGHT),
            SchemaStation("petrzalka", "Petržalka", 0.48f, 0.89f, isTerminus = true, lineCodes = listOf("3"), labelAlignment = SchemaLabelAlignment.BOTTOM),
            SchemaStation("raca", "Rača", 0.71f, 0.12f, isTerminus = true, lineCodes = listOf("3"), labelAlignment = SchemaLabelAlignment.TOP),
            SchemaStation("trnavske_myto", "Trnavské mýto", 0.68f, 0.46f, isHub = true, lineCodes = listOf("4", "9"), labelAlignment = SchemaLabelAlignment.TOP_LEFT),
            SchemaStation("zlate_piesky", "Zlaté piesky", 0.88f, 0.25f, isTerminus = true, lineCodes = listOf("4"), labelAlignment = SchemaLabelAlignment.TOP),
            SchemaStation("ruzinov", "Ružinov", 0.88f, 0.63f, isTerminus = true, lineCodes = listOf("9"), labelAlignment = SchemaLabelAlignment.BOTTOM),
        ),
        segments = listOf(
            // Line 1
            SchemaSegment("hlavna_stanica", "blumental", "ba_1"),
            SchemaSegment("blumental", "kamenne_nam", "ba_1", offsetIndex = -1),
            SchemaSegment("kamenne_nam", "safarikovo_nam", "ba_1", offsetIndex = -1),
            // Line 3
            SchemaSegment("raca", "blumental", "ba_3"),
            SchemaSegment("blumental", "kamenne_nam", "ba_3", offsetIndex = 1),
            SchemaSegment("kamenne_nam", "safarikovo_nam", "ba_3", offsetIndex = 0),
            SchemaSegment("safarikovo_nam", "petrzalka", "ba_3"),
            // Line 4
            SchemaSegment("dubravka", "karlova_ves", "ba_4"),
            SchemaSegment("karlova_ves", "most_snp", "ba_4", offsetIndex = 1),
            SchemaSegment("most_snp", "safarikovo_nam", "ba_4"),
            SchemaSegment("safarikovo_nam", "kamenne_nam", "ba_4", offsetIndex = 1),
            SchemaSegment("kamenne_nam", "trnavske_myto", "ba_4", offsetIndex = -1),
            SchemaSegment("trnavske_myto", "zlate_piesky", "ba_4"),
            // Line 9
            SchemaSegment("karlova_ves", "most_snp", "ba_9", offsetIndex = -1),
            SchemaSegment("most_snp", "kamenne_nam", "ba_9"),
            SchemaSegment("kamenne_nam", "trnavske_myto", "ba_9", offsetIndex = 1),
            SchemaSegment("trnavske_myto", "ruzinov", "ba_9"),
        ),
    )

    val trencinMhd: TransitSchemaDefinition = TransitSchemaDefinition(
        id = SCHEMA_TRENCIN_MHD,
        regionId = RegionRegistry.REGION_TRENCIN_TSK,
        title = LocalizedName(
            cs = "Trenčín — Hlavní linky MHD",
            sk = "Trenčín — Hlavné linky MHD",
            en = "Trenčín — Main Urban Transit Lines",
        ),
        shortTitle = LocalizedName(
            cs = "Trenčín MHD",
            sk = "Trenčín MHD",
            en = "Trenčín MHD",
        ),
        subtitle = LocalizedName(
            cs = "Hlavní uzly Železničná stanica, Autobusová stanica, Hasičská a spojení přes Váh (Zámostie, Zlatovce)",
            sk = "Hlavné uzly Železničná stanica, Autobusová stanica, Hasičská a spojenie cez Váh (Zámostie, Zlatovce)",
            en = "Core hubs Železničná stanica, Autobusová stanica, Hasičská, and Váh river crossing to Zámostie & Zlatovce",
        ),
        footerNote = LocalizedName(
            cs = "Přestupy mezi MHD a regionálními vlaky/autobusy TSK v uzlech Železničná stanica a Autobusová stanica.",
            sk = "Prestupy medzi MHD a regionálnymi vlakmi/autobusmi TSK v uzloch Železničná stanica a Autobusová stanica.",
            en = "Transfers between urban buses and regional rail/bus at Železničná and Autobusová stanica.",
        ),
        lines = listOf(
            SchemaLine(
                id = "tn_1",
                code = "1",
                colorHex = 0xFF1565C0L,
                description = LocalizedName(
                    cs = "Kubrá ↔ Železničná st. ↔ Autobusová st. ↔ Hasičská ↔ Juh",
                    sk = "Kubrá ↔ Železničná st. ↔ Autobusová st. ↔ Hasičská ↔ Juh",
                ),
                intervalNote = LocalizedName(cs = "10–15 min", sk = "10–15 min"),
            ),
            SchemaLine(
                id = "tn_2",
                code = "2",
                colorHex = 0xFF2E7D32L,
                description = LocalizedName(
                    cs = "Sihoť ↔ Železničná st. ↔ Autobusová st. ↔ Hasičská ↔ Biskupice",
                    sk = "Sihoť ↔ Železničná st. ↔ Autobusová st. ↔ Hasičská ↔ Biskupice",
                ),
                intervalNote = LocalizedName(cs = "15–20 min", sk = "15–20 min"),
            ),
            SchemaLine(
                id = "tn_4",
                code = "4",
                colorHex = 0xFFD84315L,
                description = LocalizedName(
                    cs = "Zámostie ↔ Hasičská ↔ Autobusová st. ↔ Juh",
                    sk = "Zámostie ↔ Hasičská ↔ Autobusová st. ↔ Juh",
                ),
                intervalNote = LocalizedName(cs = "15–20 min", sk = "15–20 min"),
            ),
            SchemaLine(
                id = "tn_11",
                code = "11",
                colorHex = 0xFF6A1B9AL,
                description = LocalizedName(
                    cs = "Zlatovce ↔ Zámostie ↔ Hasičská ↔ Železničná st. ↔ Sihoť",
                    sk = "Zlatovce ↔ Zámostie ↔ Hasičská ↔ Železničná st. ↔ Sihoť",
                ),
                intervalNote = LocalizedName(cs = "15–30 min", sk = "15–30 min"),
            ),
            SchemaLine(
                id = "tn_24",
                code = "24",
                colorHex = 0xFF00838FL,
                description = LocalizedName(
                    cs = "Zlatovce ↔ Zámostie ↔ Hasičská ↔ Biskupice",
                    sk = "Zlatovce ↔ Zámostie ↔ Hasičská ↔ Biskupice",
                ),
                intervalNote = LocalizedName(cs = "20–30 min", sk = "20–30 min"),
            ),
        ),
        stations = listOf(
            SchemaStation("zlatovce", "Zlatovce", 0.12f, 0.34f, isTerminus = true, lineCodes = listOf("11", "24"), labelAlignment = SchemaLabelAlignment.TOP),
            SchemaStation(
                id = "zamostie",
                name = "Zámostie",
                x = 0.27f,
                y = 0.47f,
                isHub = true,
                lineCodes = listOf("4", "11", "24"),
                note = LocalizedName(cs = "Most přes Váh", sk = "Most cez Váh"),
                labelAlignment = SchemaLabelAlignment.BOTTOM_LEFT,
            ),
            SchemaStation("hasicska", "Hasičská / Centrum", 0.48f, 0.53f, isHub = true, lineCodes = listOf("1", "2", "4", "11", "24"), labelAlignment = SchemaLabelAlignment.TOP_LEFT),
            SchemaStation("autobusova_stanica", "Autobusová stanica", 0.58f, 0.39f, isHub = true, lineCodes = listOf("1", "2", "4"), labelAlignment = SchemaLabelAlignment.RIGHT),
            SchemaStation("zeleznicna_stanica", "Železničná stanica", 0.65f, 0.27f, isHub = true, lineCodes = listOf("1", "2", "11"), labelAlignment = SchemaLabelAlignment.LEFT),
            SchemaStation("sihot", "Sihoť", 0.74f, 0.13f, isTerminus = true, lineCodes = listOf("2", "11"), labelAlignment = SchemaLabelAlignment.TOP),
            SchemaStation("kubra", "Kubrá", 0.88f, 0.29f, isTerminus = true, lineCodes = listOf("1"), labelAlignment = SchemaLabelAlignment.BOTTOM),
            SchemaStation("juh", "Juh", 0.69f, 0.84f, isTerminus = true, lineCodes = listOf("1", "4"), labelAlignment = SchemaLabelAlignment.BOTTOM),
            SchemaStation("biskupice", "Biskupice", 0.34f, 0.84f, isTerminus = true, lineCodes = listOf("2", "24"), labelAlignment = SchemaLabelAlignment.BOTTOM),
        ),
        segments = listOf(
            // Line 1
            SchemaSegment("kubra", "zeleznicna_stanica", "tn_1"),
            SchemaSegment("zeleznicna_stanica", "autobusova_stanica", "tn_1", offsetIndex = -1),
            SchemaSegment("autobusova_stanica", "hasicska", "tn_1", offsetIndex = -1),
            SchemaSegment("hasicska", "juh", "tn_1", offsetIndex = -1),
            // Line 2
            SchemaSegment("sihot", "zeleznicna_stanica", "tn_2", offsetIndex = -1),
            SchemaSegment("zeleznicna_stanica", "autobusova_stanica", "tn_2", offsetIndex = 1),
            SchemaSegment("autobusova_stanica", "hasicska", "tn_2", offsetIndex = 0),
            SchemaSegment("hasicska", "biskupice", "tn_2", offsetIndex = -1),
            // Line 4
            SchemaSegment("zamostie", "hasicska", "tn_4", offsetIndex = 1),
            SchemaSegment("hasicska", "autobusova_stanica", "tn_4", offsetIndex = 1),
            SchemaSegment("autobusova_stanica", "juh", "tn_4"),
            // Line 11
            SchemaSegment("zlatovce", "zamostie", "tn_11", offsetIndex = -1),
            SchemaSegment("zamostie", "hasicska", "tn_11", offsetIndex = -1),
            SchemaSegment("hasicska", "zeleznicna_stanica", "tn_11"),
            SchemaSegment("zeleznicna_stanica", "sihot", "tn_11", offsetIndex = 1),
            // Line 24
            SchemaSegment("zlatovce", "zamostie", "tn_24", offsetIndex = 1),
            SchemaSegment("zamostie", "hasicska", "tn_24", offsetIndex = 0),
            SchemaSegment("hasicska", "biskupice", "tn_24", offsetIndex = 1),
        ),
    )

    val allSchemas: List<TransitSchemaDefinition> = listOf(
        brnoNightHub,
        brnoBackboneTrams,
        prahaMetro,
        bratislavaTrams,
        trencinMhd,
    )

    fun findById(schemaId: String): TransitSchemaDefinition? =
        allSchemas.firstOrNull { it.id == schemaId }

    fun schemasForRegion(regionId: String): List<TransitSchemaDefinition> =
        allSchemas.filter { it.regionId.equals(regionId, ignoreCase = true) }

    fun defaultSchemaForRegion(regionId: String?): TransitSchemaDefinition {
        if (regionId.isNullOrBlank()) return allSchemas.first()
        return allSchemas.firstOrNull { it.regionId.equals(regionId, ignoreCase = true) }
            ?: allSchemas.first()
    }
}
