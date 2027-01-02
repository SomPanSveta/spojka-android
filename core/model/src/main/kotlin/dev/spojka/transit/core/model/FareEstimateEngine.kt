package dev.spojka.transit.core.model

/**
 * Estimated tariff / zone / price hint for an itinerary in CZ & SK integrated transit systems.
 */
data class FareEstimate(
    val priceLabel: String,
    val tariffLabelSk: String,
    val tariffLabelCs: String,
    val zoneCount: Int? = null,
    val recommendedSmsCode: String? = null,
    val recommendedSmsPrice: String? = null,
) {
    fun tariffLabel(languageTag: String): String =
        if (languageTag.lowercase().startsWith("cs")) tariffLabelCs else tariffLabelSk

    fun compactSummary(languageTag: String): String {
        val zonePart = zoneCount?.takeIf { it > 0 }?.let { count ->
            val isCs = languageTag.lowercase().startsWith("cs")
            when {
                count == 1 -> if (isCs) "1 zóna" else "1 zóna"
                count in 2..4 -> if (isCs) "$count zóny" else "$count zóny"
                else -> if (isCs) "$count zón" else "$count zón"
            }
        }
        return listOfNotNull(zonePart, priceLabel).joinToString(" • ")
    }
}

/**
 * Pure, deterministic fare & zone estimator for CZ/SK integrated transit networks (IDS JMK, PID,
 * IDS BK, MHD/SAD Trenčín, DPMK, DPMŽ, DPMP, SŽ, ZSSK).
 */
object FareEstimateEngine {

    fun estimate(
        regionId: String,
        durationSec: Int,
        zoneIds: List<String> = emptyList(),
        smsTickets: List<SmsTicketOption> = emptyList(),
        isRailOnly: Boolean = false,
    ): FareEstimate? {
        val safeDurationMin = (durationSec.coerceAtLeast(60) + 59) / 60
        val distinctZones = zoneIds.map { it.trim() }.filter { it.isNotEmpty() }.distinct()
        val recommendedSms = if (smsTickets.isNotEmpty()) {
            SmartTariffRecommender.recommend(durationSec, smsTickets)
        } else {
            null
        }

        return when (regionId) {
            "cz_brno_jmk" -> estimateBrnoJmk(safeDurationMin, distinctZones, recommendedSms)
            "cz_praha_pid" -> estimatePrahaPid(safeDurationMin, distinctZones, recommendedSms)
            "cz_zlin_idzk" -> FareEstimate(
                priceLabel = if (safeDurationMin <= 30) "od 20 Kč" else "od 28 Kč",
                tariffLabelSk = "Tarif IDZK / DSZO",
                tariffLabelCs = "Tarif IDZK / DSZO",
                zoneCount = distinctZones.size.takeIf { it > 0 },
                recommendedSmsCode = recommendedSms?.smsCode,
                recommendedSmsPrice = recommendedSms?.priceLabel,
            )
            "cz_plzen_pmdp" -> FareEstimate(
                priceLabel = if (safeDurationMin <= 30) "od 24 Kč" else "od 30 Kč",
                tariffLabelSk = "MHD Plzeň (PMDP)",
                tariffLabelCs = "MHD Plzeň (PMDP)",
                recommendedSmsCode = recommendedSms?.smsCode,
                recommendedSmsPrice = recommendedSms?.priceLabel,
            )
            "cz_olomouc_dpmo" -> FareEstimate(
                priceLabel = if (safeDurationMin <= 40) "od 20 Kč" else "od 30 Kč",
                tariffLabelSk = "MHD Olomouc (DPMO)",
                tariffLabelCs = "MHD Olomouc (DPMO)",
                recommendedSmsCode = recommendedSms?.smsCode,
                recommendedSmsPrice = recommendedSms?.priceLabel,
            )
            "sk_bratislava_idsbk" -> estimateBratislavaIdsBk(safeDurationMin, distinctZones, recommendedSms)
            "sk_trencin_tsk" -> estimateTrencin(safeDurationMin, recommendedSms)
            "sk_kosice_ksk" -> estimateSlovakCity(safeDurationMin, "1,00 €", "1,20 €", recommendedSms)
            "sk_zilina_zsk" -> estimateSlovakCity(safeDurationMin, "1,00 €", "1,20 €", recommendedSms)
            "sk_presov_psk" -> estimateSlovakCity(safeDurationMin, "1,00 €", "1,20 €", recommendedSms)
            "sk_banska_bystrica_bbsk" -> FareEstimate(
                priceLabel = "od 1,00 €",
                tariffLabelSk = "Regionálny tarif IDS BBSK",
                tariffLabelCs = "Regionální tarif IDS BBSK",
            )
            "sk_nitra_nsk" -> FareEstimate(
                priceLabel = "od 1,00 €",
                tariffLabelSk = "Regionálny tarif NSK (ARRIVA)",
                tariffLabelCs = "Regionální tarif NSK (ARRIVA)",
            )
            "sk_trnava_ttsk" -> FareEstimate(
                priceLabel = "od 1,00 €",
                tariffLabelSk = "Regionálny tarif TTSK",
                tariffLabelCs = "Regionální tarif TTSK",
            )
            "cz_national_rail" -> FareEstimate(
                priceLabel = "Tarif ČD / OneTicket",
                tariffLabelSk = "Cena podľa km (Můj vlak)",
                tariffLabelCs = "Cena dle km (Můj vlak)",
            )
            "sk_national_rail" -> FareEstimate(
                priceLabel = "Tarif ZSSK",
                tariffLabelSk = "Cena podľa km (Ideme vlakom)",
                tariffLabelCs = "Cena dle km (Ideme vlakom)",
            )
            else -> {
                when {
                    recommendedSms != null -> FareEstimate(
                        priceLabel = recommendedSms.priceLabel,
                        tariffLabelSk = recommendedSms.titleSk,
                        tariffLabelCs = recommendedSms.titleCs,
                        zoneCount = distinctZones.size.takeIf { it > 0 },
                        recommendedSmsCode = recommendedSms.smsCode,
                        recommendedSmsPrice = recommendedSms.priceLabel,
                    )
                    isRailOnly -> FareEstimate(
                        priceLabel = "Tarif podľa km",
                        tariffLabelSk = "Vlakový tarif",
                        tariffLabelCs = "Vlakový tarif",
                    )
                    else -> null
                }
            }
        }
    }

    private fun estimateBrnoJmk(
        durationMin: Int,
        distinctZones: List<String>,
        recommendedSms: SmsTicketOption?,
    ): FareEstimate {
        // Brno city (100+101) counts as 2 zones; regional trips use zone count.
        val effectiveZones = when {
            distinctZones.isEmpty() -> 2
            distinctZones.all { it == "100" || it == "101" } -> 2
            else -> distinctZones.size.coerceAtLeast(2)
        }
        val (price, skLabel, csLabel) = when {
            effectiveZones <= 2 && durationMin <= 15 -> Triple("od 20 Kč", "15 min (Brno 100+101)", "15 min (Brno 100+101)")
            effectiveZones <= 2 && durationMin <= 60 -> Triple("od 25 Kč", "60 min (Brno 100+101)", "60 min (Brno 100+101)")
            effectiveZones <= 2 -> Triple("od 25 Kč", "Brno 100+101 (2 zóny)", "Brno 100+101 (2 zóny)")
            effectiveZones == 3 -> Triple("od 34 Kč", "90 min • 3 zóny IDS JMK", "90 min • 3 zóny IDS JMK")
            effectiveZones == 4 -> Triple("od 42 Kč", "90 min • 4 zóny IDS JMK", "90 min • 4 zóny IDS JMK")
            effectiveZones == 5 -> Triple("od 50 Kč", "120 min • 5 zón IDS JMK", "120 min • 5 zón IDS JMK")
            else -> Triple("od 58 Kč", "$effectiveZones zón IDS JMK", "$effectiveZones zón IDS JMK")
        }
        return FareEstimate(
            priceLabel = price,
            tariffLabelSk = skLabel,
            tariffLabelCs = csLabel,
            zoneCount = effectiveZones,
            recommendedSmsCode = recommendedSms?.smsCode,
            recommendedSmsPrice = recommendedSms?.priceLabel,
        )
    }

    private fun estimatePrahaPid(
        durationMin: Int,
        distinctZones: List<String>,
        recommendedSms: SmsTicketOption?,
    ): FareEstimate {
        val pragueCoreZones = setOf("P", "0", "B")
        val isPragueOnly = distinctZones.isEmpty() || distinctZones.all { it.uppercase() in pragueCoreZones }
        val zoneCount = if (isPragueOnly) 3 else distinctZones.size.coerceAtLeast(4)
        val (price, skLabel, csLabel) = when {
            isPragueOnly && durationMin <= 30 -> Triple("30 Kč", "30 min (Praha P+0+B)", "30 min (Praha P+0+B)")
            isPragueOnly && durationMin <= 90 -> Triple("40 Kč", "90 min (Praha P+0+B)", "90 min (Praha P+0+B)")
            isPragueOnly -> Triple("od 40 Kč", "Praha P+0+B (PID)", "Praha P+0+B (PID)")
            else -> Triple("od 40 Kč", "$zoneCount pásiem PID", "$zoneCount pásem PID")
        }
        return FareEstimate(
            priceLabel = price,
            tariffLabelSk = skLabel,
            tariffLabelCs = csLabel,
            zoneCount = zoneCount,
            recommendedSmsCode = recommendedSms?.smsCode,
            recommendedSmsPrice = recommendedSms?.priceLabel,
        )
    }

    private fun estimateBratislavaIdsBk(
        durationMin: Int,
        distinctZones: List<String>,
        recommendedSms: SmsTicketOption?,
    ): FareEstimate {
        val baCore = setOf("100", "101")
        val isCityOnly = distinctZones.isEmpty() || distinctZones.all { it in baCore }
        val zoneCount = if (isCityOnly) 2 else distinctZones.size.coerceAtLeast(3)
        val (price, skLabel, csLabel) = when {
            isCityOnly && durationMin <= 30 -> Triple("1,10 €", "30 min (Bratislava 100+101)", "30 min (Bratislava 100+101)")
            isCityOnly && durationMin <= 60 -> Triple("1,60 €", "60 min (Bratislava 100+101)", "60 min (Bratislava 100+101)")
            isCityOnly -> Triple("od 1,60 €", "Bratislava 100+101 (IDS BK)", "Bratislava 100+101 (IDS BK)")
            else -> Triple("od 1,70 €", "$zoneCount zón IDS BK", "$zoneCount zón IDS BK")
        }
        return FareEstimate(
            priceLabel = price,
            tariffLabelSk = skLabel,
            tariffLabelCs = csLabel,
            zoneCount = zoneCount,
            recommendedSmsCode = recommendedSms?.smsCode,
            recommendedSmsPrice = recommendedSms?.priceLabel,
        )
    }

    private fun estimateTrencin(
        durationMin: Int,
        recommendedSms: SmsTicketOption?,
    ): FareEstimate {
        val isCityMhd = durationMin <= 60
        return FareEstimate(
            priceLabel = if (isCityMhd) "od 0,80 €" else "od 1,20 €",
            tariffLabelSk = if (isCityMhd) "MHD Trenčín 60 min (app/DK 0,80 € · karta 1,00 € · hotovosť 2,00 €)" else "Regionálny tarif TSK / SAD",
            tariffLabelCs = if (isCityMhd) "MHD Trenčín 60 min (app/DK 0,80 € · karta 1,00 € · hotovost 2,00 €)" else "Regionální tarif TSK / SAD",
            recommendedSmsCode = recommendedSms?.smsCode,
            recommendedSmsPrice = recommendedSms?.priceLabel,
        )
    }

    private fun estimateSlovakCity(
        durationMin: Int,
        price30: String,
        price60: String,
        recommendedSms: SmsTicketOption?,
    ): FareEstimate {
        val isShort = durationMin <= 30
        return FareEstimate(
            priceLabel = if (isShort) price30 else price60,
            tariffLabelSk = if (isShort) "30 min lístok MHD" else "60 min lístok MHD",
            tariffLabelCs = if (isShort) "30 min jízdenka MHD" else "60 min jízdenka MHD",
            recommendedSmsCode = recommendedSms?.smsCode,
            recommendedSmsPrice = recommendedSms?.priceLabel,
        )
    }
}
