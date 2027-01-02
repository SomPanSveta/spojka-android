package dev.spojka.transit.feature.regions

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.SearchOff
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import dev.spojka.transit.core.model.CountryCode
import dev.spojka.transit.core.model.RegionCapability
import java.text.Normalizer

enum class RegionQuickFilter {
    ALL,
    CZ,
    SK,
    LIVE_GPS,
    INSTALLED,
}

/**
 * Pure, diacritics-insensitive region search & filter engine supporting CZ/SK city, region,
 * and carrier aliases so users can type any major city (e.g. Ostrava, Poprad, Prievidza, Plzeň)
 * and immediately find the matching timetable pack.
 */
object RegionSearchMatcher {

    private val DIACRITICS_REGEX = Regex("\\p{Mn}+")

    /** Extra city/region/carrier keywords mapped to region IDs (all normalized ASCII lowercase). */
    private val ALIASES_BY_REGION_ID: Map<String, String> = mapOf(
        "cz_brno_jmk" to "brno dpmb kordis ids jmk jihomoravsky juhomoravsky blansko vyskov znojmo breclav hodonin tisnov kurim slavkov mikulov",
        "cz_praha_pid" to "praha prague dpp pid litacka stredocesky kladno kolin benesov beroun melnik pribram kutna hora mlada boleslav metro",
        "cz_zlin_idzk" to "zlin otrokovice dszo idzk koved zlinsky vsetin uherske hradiste kromeriz valasske mezirici roznov",
        "cz_plzen_pmdp" to "plzen pmdp pilsen mhd plzen trolejbus tramvaj",
        "cz_olomouc_dpmo" to "olomouc dpmo mhd olomouc tramvaj",
        "cz_national_bus" to "ostrava dpo odis kodis opava havirov karvina frydek mistek liberec jablonec dpmlj idol usti nad labem duk dpmul most litvinov teplice decin chomutov jirkov hradec kralove pardubice iredo dpmhk dpmp ceske budejovice jikord dpmcb tabor karlovy vary idok dpkv marianske lazne sokolov jihlava vdv dpmj trebic prostějov prostejov prerov mlada boleslav cesko ceska republika autobusy cis jr jdf",
        "cz_national_rail" to "vlaky vlak zeleznice cd ceske drahy regiojet leo express arriva sprava zeleznic sz czptt cesko ceska republika",
        "sk_bratislava_idsbk" to "bratislava dpb ids bk idsbk malacky pezinok senec stupava vieden vienna letisko airport slovak lines",
        "sk_trencin_tsk" to "trencin tsk transdev td transport sad trencin prievidza bojnice horna nitra partizanske banovce nad bebravou povazska bystrica puchov dubnica nove mesto nad vahom myjava ilava",
        "sk_kosice_ksk" to "kosice ksk dpmk ids vychod eurobus michalovce spisska nova ves roznava trebisov gelnica sobrance",
        "sk_zilina_zsk" to "zilina zsk dpmz ids zsk sad zilina arriva liorbus mhd martin vrutky dpmm ruzomberok liptovsky mikulas dolny kubin cadca kysuce orava liptov namestovo tvrdosin",
        "sk_presov_psk" to "presov psk dpmp mhd presov sad presov mhd poprad sad poprad vysoke tatry tatry kezmarok stara lubovna levoca humenne vranov nad toplou snina bardejov sabinov svidnik stropkov medzilaborce",
        "sk_banska_bystrica_bbsk" to "mhd banska bystrica bbsk ids bbsk dpmbb zvolen lucenec sad zvolen sad lucenec brezno rimavska sobota ziar nad hronom detva velky krtis revuca zarnovica banska stiavnica",
        "sk_nitra_nsk" to "mhd nitra nsk transdev td transport arriva nitra nove zamky komarno levice topolcany sala sturovo surany zlate moravce",
        "sk_trnava_ttsk" to "mhd trnava ttsk arriva trnava dunajska streda sad dunajska streda piestany hlohovec senica skalica galanta samorin kompa vojka kyselica",
        "sk_national_rail" to "vlaky vlak zeleznice zssk zsr slovensko regiojet leo express ideme vlakom",
    )

    fun normalize(text: String): String {
        if (text.isBlank()) return ""
        val decomposed = Normalizer.normalize(text, Normalizer.Form.NFD)
        return DIACRITICS_REGEX.replace(decomposed, "").lowercase().trim()
    }

    fun matches(card: RegionCardUiModel, query: String, filter: RegionQuickFilter): Boolean {
        val def = card.definition
        val filterMatch = when (filter) {
            RegionQuickFilter.ALL -> true
            RegionQuickFilter.CZ -> def.country == CountryCode.CZ
            RegionQuickFilter.SK -> def.country == CountryCode.SK
            RegionQuickFilter.LIVE_GPS -> RegionCapability.LIVE_GPS in def.capabilities
            RegionQuickFilter.INSTALLED -> card.isInstalled
        }
        if (!filterMatch) return false

        val normalizedQuery = normalize(query)
        if (normalizedQuery.isEmpty()) return true

        val tokens = normalizedQuery.split(Regex("\\s+")).filter { it.isNotEmpty() }
        if (tokens.isEmpty()) return true

        val haystack = buildString {
            append(normalize(def.name.sk)).append(' ')
            append(normalize(def.name.cs)).append(' ')
            append(normalize(def.name.en)).append(' ')
            append(normalize(def.description.sk)).append(' ')
            append(normalize(def.description.cs)).append(' ')
            append(def.country.name.lowercase()).append(' ')
            append(if (def.country == CountryCode.CZ) "cesko cr czech " else "slovensko sr slovakia ")
            append(ALIASES_BY_REGION_ID[def.id].orEmpty())
        }

        return tokens.all { token -> haystack.contains(token) }
    }

    fun filterAndSort(
        regions: List<RegionCardUiModel>,
        query: String,
        filter: RegionQuickFilter,
        detectedRegionId: String? = null,
        preferredCountry: CountryCode? = null,
    ): List<RegionCardUiModel> {
        val normalizedQuery = normalize(query)
        val filtered = regions.filter { matches(it, query, filter) }
        return filtered.sortedWith(
            compareByDescending<RegionCardUiModel> { detectedRegionId != null && it.definition.id == detectedRegionId }
                .thenByDescending { card ->
                    if (normalizedQuery.isEmpty()) 0
                    else {
                        val nameSk = normalize(card.definition.name.sk)
                        val nameCs = normalize(card.definition.name.cs)
                        when {
                            nameSk.startsWith(normalizedQuery) || nameCs.startsWith(normalizedQuery) -> 3
                            nameSk.contains(normalizedQuery) || nameCs.contains(normalizedQuery) -> 2
                            else -> 1
                        }
                    }
                }
                .thenByDescending { card ->
                    preferredCountry != null && card.definition.country == preferredCountry
                }
        )
    }
}

@Composable
fun RegionSearchBarAndFilters(
    query: String,
    onQueryChange: (String) -> Unit,
    selectedFilter: RegionQuickFilter,
    onFilterSelected: (RegionQuickFilter) -> Unit,
    allRegions: List<RegionCardUiModel>,
    showInstalledFilter: Boolean,
    modifier: Modifier = Modifier,
) {
    val focusManager = LocalFocusManager.current
    val czCount = allRegions.count { it.definition.country == CountryCode.CZ }
    val skCount = allRegions.count { it.definition.country == CountryCode.SK }
    val liveCount = allRegions.count { RegionCapability.LIVE_GPS in it.definition.capabilities }
    val installedCount = allRegions.count { it.isInstalled }

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        OutlinedTextField(
            value = query,
            onValueChange = onQueryChange,
            modifier = Modifier.fillMaxWidth(),
            singleLine = true,
            shape = RoundedCornerShape(16.dp),
            placeholder = {
                Text(
                    text = stringResource(R.string.regions_search_placeholder),
                    maxLines = 1,
                )
            },
            leadingIcon = {
                Icon(
                    imageVector = Icons.Rounded.Search,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            },
            trailingIcon = {
                if (query.isNotEmpty()) {
                    IconButton(onClick = { onQueryChange("") }) {
                        Icon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = stringResource(R.string.regions_search_clear),
                        )
                    }
                }
            },
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
            keyboardActions = KeyboardActions(onSearch = { focusManager.clearFocus() }),
            colors = OutlinedTextFieldDefaults.colors(
                focusedContainerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                unfocusedBorderColor = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f),
            ),
        )

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            FilterChip(
                selected = selectedFilter == RegionQuickFilter.ALL,
                onClick = { onFilterSelected(RegionQuickFilter.ALL) },
                label = { Text(stringResource(R.string.regions_filter_all, allRegions.size), maxLines = 1, softWrap = false) },
            )
            if (showInstalledFilter && installedCount > 0) {
                FilterChip(
                    selected = selectedFilter == RegionQuickFilter.INSTALLED,
                    onClick = { onFilterSelected(RegionQuickFilter.INSTALLED) },
                    label = { Text(stringResource(R.string.regions_filter_installed, installedCount), maxLines = 1, softWrap = false) },
                )
            }
            FilterChip(
                selected = selectedFilter == RegionQuickFilter.CZ,
                onClick = { onFilterSelected(RegionQuickFilter.CZ) },
                label = { Text(stringResource(R.string.regions_filter_cz, czCount), maxLines = 1, softWrap = false) },
            )
            FilterChip(
                selected = selectedFilter == RegionQuickFilter.SK,
                onClick = { onFilterSelected(RegionQuickFilter.SK) },
                label = { Text(stringResource(R.string.regions_filter_sk, skCount), maxLines = 1, softWrap = false) },
            )
            FilterChip(
                selected = selectedFilter == RegionQuickFilter.LIVE_GPS,
                onClick = { onFilterSelected(RegionQuickFilter.LIVE_GPS) },
                label = { Text(stringResource(R.string.regions_filter_live, liveCount)) },
            )
        }
    }
}

@Composable
fun RegionEmptySearchState(
    onReset: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Icon(
                imageVector = Icons.Rounded.SearchOff,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(36.dp),
            )
            Text(
                text = stringResource(R.string.regions_search_empty_title),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                textAlign = TextAlign.Center,
            )
            Text(
                text = stringResource(R.string.regions_search_empty_subtitle),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
            Spacer(Modifier.height(4.dp))
            FilledTonalButton(onClick = onReset) {
                Text(stringResource(R.string.regions_search_reset))
            }
        }
    }
}
