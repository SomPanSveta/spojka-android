package dev.spojka.transit

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dev.spojka.transit.core.database.meta.FavoriteStopDao
import dev.spojka.transit.core.database.meta.InstalledRegionDao
import dev.spojka.transit.core.database.meta.UserPreferencesDao
import dev.spojka.transit.core.model.FavoriteStop
import dev.spojka.transit.core.model.ServiceAlert
import dev.spojka.transit.data.realtime.RealtimeRegistry
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class MoreOverviewUiState(
    val activeRegionId: String? = null,
    val favorites: List<FavoriteStop> = emptyList(),
    val alerts: List<ServiceAlert> = emptyList(),
    val isLoadingAlerts: Boolean = false,
)

class MoreOverviewViewModel(
    private val installedRegionDao: InstalledRegionDao,
    private val userPreferencesDao: UserPreferencesDao,
    private val favoriteStopDao: FavoriteStopDao,
    private val realtimeRegistry: RealtimeRegistry,
) : ViewModel() {

    private val _uiState = MutableStateFlow(MoreOverviewUiState())
    val uiState: StateFlow<MoreOverviewUiState> = _uiState.asStateFlow()

    init {
        viewModelScope.launch {
            favoriteStopDao.observeAll().collectLatest { entities ->
                _uiState.update { it.copy(favorites = entities.map { e -> e.toModel() }) }
            }
        }

        viewModelScope.launch {
            combine(
                userPreferencesDao.observe(),
                installedRegionDao.observeAll(),
            ) { prefs, installed ->
                val preferred = prefs?.activeRegionId
                when {
                    preferred != null && installed.any { it.regionId == preferred } -> preferred
                    else -> installed.firstOrNull { it.isActive }?.regionId ?: installed.firstOrNull()?.regionId
                }
            }.collectLatest { regionId ->
                _uiState.update { it.copy(activeRegionId = regionId) }
                if (regionId != null) {
                    refreshAlerts(regionId)
                } else {
                    _uiState.update { it.copy(alerts = emptyList(), isLoadingAlerts = false) }
                }
            }
        }
    }

    fun refreshAlerts(regionId: String? = _uiState.value.activeRegionId) {
        val target = regionId ?: return
        viewModelScope.launch {
            _uiState.update { it.copy(isLoadingAlerts = true) }
            val alerts = realtimeRegistry.getAlerts(target).getOrDefault(emptyList())
            _uiState.update { it.copy(alerts = alerts, isLoadingAlerts = false) }
        }
    }
}
