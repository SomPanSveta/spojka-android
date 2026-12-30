package dev.spojka.transit.feature.widget

import android.appwidget.AppWidgetManager
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DirectionsTransit
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.LocationOn
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.glance.appwidget.GlanceAppWidgetManager
import androidx.lifecycle.lifecycleScope
import dev.spojka.transit.core.database.region.StopGroup
import dev.spojka.transit.core.model.FavoriteStop
import dev.spojka.transit.core.ui.components.EmptyStateCard
import dev.spojka.transit.core.ui.theme.SpojTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Locale

private data class InstalledRegionOption(
    val regionId: String,
    val displayName: String,
    val isActive: Boolean,
)

/**
 * Material 3 Compose configuration activity allowing the user to bind a specific `appWidgetId`
 * to an installed transit region and favorite or searched stop, then immediately refreshing the widget.
 */
class NextDeparturesWidgetConfigActivity : ComponentActivity() {

    private var appWidgetId: Int = AppWidgetManager.INVALID_APPWIDGET_ID

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setResult(RESULT_CANCELED)

        appWidgetId = intent?.extras?.getInt(
            AppWidgetManager.EXTRA_APPWIDGET_ID,
            AppWidgetManager.INVALID_APPWIDGET_ID,
        ) ?: AppWidgetManager.INVALID_APPWIDGET_ID

        if (appWidgetId == AppWidgetManager.INVALID_APPWIDGET_ID) {
            finish()
            return
        }

        enableEdgeToEdge()
        setContent {
            SpojTheme {
                WidgetConfigScreen(
                    onClose = { finish() },
                    onOpenMainApp = {
                        startActivity(WidgetDeepLinks.createLaunchAppIntent(this))
                        finish()
                    },
                    onStopSelected = { binding ->
                        bindAndFinish(binding)
                    },
                )
            }
        }
    }

    private fun bindAndFinish(binding: WidgetStopBinding) {
        val context = applicationContext
        val widgetId = appWidgetId
        val resultIntent = Intent().putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, widgetId)

        lifecycleScope.launch {
            runCatching {
                val glanceId = GlanceAppWidgetManager(context).getGlanceIdBy(widgetId)
                saveWidgetBinding(
                    context = context,
                    glanceId = glanceId,
                    binding = binding,
                )
                WidgetRefreshCoordinator.refreshWidget(context, glanceId)
                WidgetRefreshWorker.schedulePeriodic(context)
            }
            setResult(RESULT_OK, resultIntent)
            finish()
        }
    }

    @OptIn(ExperimentalMaterial3Api::class)
    @Composable
    private fun WidgetConfigScreen(
        onClose: () -> Unit,
        onOpenMainApp: () -> Unit,
        onStopSelected: (WidgetStopBinding) -> Unit,
    ) {
        val scope = rememberCoroutineScope()
        var isLoading by remember { mutableStateOf(true) }
        var isSaving by remember { mutableStateOf(false) }
        var installedRegions by remember { mutableStateOf<List<InstalledRegionOption>>(emptyList()) }
        var selectedRegionId by remember { mutableStateOf<String?>(null) }
        var favorites by remember { mutableStateOf<List<FavoriteStop>>(emptyList()) }
        var searchQuery by remember { mutableStateOf("") }
        var searchResults by remember { mutableStateOf<List<StopGroup>>(emptyList()) }
        var isSearching by remember { mutableStateOf(false) }

        // Initial load of installed regions
        LaunchedEffect(Unit) {
            isLoading = true
            val regions = withContext(Dispatchers.IO) {
                val installedDao = WidgetServiceLocator.installedRegionDao(this@NextDeparturesWidgetConfigActivity)
                val dbManager = WidgetServiceLocator.regionDatabaseManager(this@NextDeparturesWidgetConfigActivity)
                val registry = WidgetServiceLocator.regionRegistry()
                val lang = Locale.getDefault().language

                installedDao.getAll()
                    .filter { dbManager.isRegionInstalledOnDisk(it.regionId) }
                    .map { entity ->
                        val label = registry.getById(entity.regionId)
                            ?.definition?.name?.forLocale(lang)
                            ?: entity.regionId
                        InstalledRegionOption(
                            regionId = entity.regionId,
                            displayName = label,
                            isActive = entity.isActive,
                        )
                    }
            }
            installedRegions = regions
            selectedRegionId = regions.firstOrNull { it.isActive }?.regionId
                ?: regions.firstOrNull()?.regionId
            isLoading = false
        }

        // Load favorites whenever region changes
        LaunchedEffect(selectedRegionId) {
            val regionId = selectedRegionId
            if (regionId == null) {
                favorites = emptyList()
                return@LaunchedEffect
            }
            favorites = withContext(Dispatchers.IO) {
                WidgetServiceLocator.favoriteStopDao(this@NextDeparturesWidgetConfigActivity)
                    .observeByRegion(regionId)
                    .first()
                    .map { it.toModel() }
            }
        }

        // Debounced FTS5 stop search
        LaunchedEffect(selectedRegionId, searchQuery) {
            val regionId = selectedRegionId
            val trimmed = searchQuery.trim()
            if (regionId == null || trimmed.length < 2) {
                searchResults = emptyList()
                isSearching = false
                return@LaunchedEffect
            }
            isSearching = true
            delay(180L)
            searchResults = withContext(Dispatchers.IO) {
                WidgetServiceLocator.regionDatabaseManager(this@NextDeparturesWidgetConfigActivity)
                    .withRegionDao(regionId) { dao ->
                        dao.searchStopsGrouped(trimmed, limit = 25)
                    }.orEmpty()
            }
            isSearching = false
        }

        Scaffold(
            topBar = {
                TopAppBar(
                    title = {
                        Text(
                            text = stringResource(R.string.widget_config_title),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    },
                    navigationIcon = {
                        IconButton(onClick = onClose) {
                            Icon(
                                imageVector = Icons.Rounded.Close,
                                contentDescription = stringResource(R.string.widget_config_close),
                            )
                        }
                    },
                )
            },
        ) { innerPadding ->
            when {
                isLoading || isSaving -> {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(innerPadding),
                        contentAlignment = Alignment.Center,
                    ) {
                        CircularProgressIndicator()
                    }
                }

                installedRegions.isEmpty() -> {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(innerPadding)
                            .padding(20.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        EmptyStateCard(
                            icon = Icons.Rounded.Download,
                            title = stringResource(R.string.widget_download_region),
                            subtitle = stringResource(R.string.widget_download_region_hint),
                            actionLabel = stringResource(R.string.widget_config_open_app),
                            onAction = onOpenMainApp,
                        )
                    }
                }

                else -> {
                    val activeRegion = installedRegions.firstOrNull { it.regionId == selectedRegionId }
                        ?: installedRegions.first()

                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(innerPadding),
                    ) {
                        // Region selector chips
                        Text(
                            text = stringResource(R.string.widget_config_region_section),
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
                        )
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState())
                                .padding(horizontal = 16.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            installedRegions.forEach { region ->
                                FilterChip(
                                    selected = region.regionId == activeRegion.regionId,
                                    onClick = {
                                        selectedRegionId = region.regionId
                                        searchQuery = ""
                                    },
                                    label = {
                                        Text(
                                            text = region.displayName,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    },
                                )
                            }
                        }

                        Spacer(Modifier.height(8.dp))

                        // Search bar
                        OutlinedTextField(
                            value = searchQuery,
                            onValueChange = { searchQuery = it },
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp),
                            placeholder = {
                                Text(stringResource(R.string.widget_config_search_placeholder))
                            },
                            leadingIcon = {
                                Icon(Icons.Rounded.Search, contentDescription = null)
                            },
                            trailingIcon = {
                                if (searchQuery.isNotEmpty()) {
                                    IconButton(onClick = { searchQuery = "" }) {
                                        Icon(Icons.Rounded.Close, contentDescription = null)
                                    }
                                }
                            },
                            singleLine = true,
                            shape = RoundedCornerShape(14.dp),
                        )

                        Spacer(Modifier.height(8.dp))

                        LazyColumn(
                            modifier = Modifier.fillMaxSize(),
                            contentPadding = PaddingValues(bottom = 24.dp),
                        ) {
                            if (searchQuery.trim().length >= 2) {
                                item {
                                    SectionHeader(
                                        text = stringResource(R.string.widget_config_search_results_section),
                                    )
                                }
                                if (isSearching) {
                                    item {
                                        Box(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(24.dp),
                                            contentAlignment = Alignment.Center,
                                        ) {
                                            CircularProgressIndicator(modifier = Modifier.size(28.dp))
                                        }
                                    }
                                } else if (searchResults.isEmpty()) {
                                    item {
                                        Text(
                                            text = stringResource(dev.spojka.transit.core.ui.R.string.empty_no_results),
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                                        )
                                    }
                                } else {
                                    items(
                                        items = searchResults,
                                        key = { it.primaryStop.stopId },
                                    ) { group ->
                                        val stop = group.primaryStop
                                        val supporting = when {
                                            group.platforms.size > 1 -> stringResource(
                                                R.string.widget_config_platforms_count,
                                                group.platforms.size,
                                            )
                                            !stop.platformCode.isNullOrBlank() -> stringResource(
                                                R.string.widget_platform_prefix,
                                                stop.platformCode.orEmpty(),
                                            )
                                            else -> activeRegion.displayName
                                        }
                                        StopPickerRow(
                                            title = stop.stopName,
                                            subtitle = supporting,
                                            isFavorite = false,
                                            onClick = {
                                                if (!isSaving) {
                                                    isSaving = true
                                                    scope.launch {
                                                        onStopSelected(
                                                            WidgetStopBinding(
                                                                regionId = activeRegion.regionId,
                                                                regionLabel = activeRegion.displayName,
                                                                stopId = stop.stopId,
                                                                stopName = stop.stopName,
                                                                platformCode = if (group.platforms.size > 1) null else stop.platformCode,
                                                                stopIds = group.allStopIds,
                                                            )
                                                        )
                                                    }
                                                }
                                            },
                                        )
                                    }
                                }
                            } else {
                                item {
                                    SectionHeader(
                                        text = stringResource(R.string.widget_config_favorites_section),
                                    )
                                }
                                if (favorites.isEmpty()) {
                                    item {
                                        Surface(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(horizontal = 16.dp, vertical = 8.dp),
                                            shape = RoundedCornerShape(14.dp),
                                            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
                                        ) {
                                            Row(
                                                modifier = Modifier.padding(16.dp),
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                                            ) {
                                                Icon(
                                                    imageVector = Icons.Rounded.DirectionsTransit,
                                                    contentDescription = null,
                                                    tint = MaterialTheme.colorScheme.primary,
                                                )
                                                Text(
                                                    text = stringResource(R.string.widget_config_no_favorites),
                                                    style = MaterialTheme.typography.bodyMedium,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                )
                                            }
                                        }
                                    }
                                } else {
                                    items(
                                        items = favorites,
                                        key = { "${it.regionId}:${it.stopId}" },
                                    ) { fav ->
                                        StopPickerRow(
                                            title = fav.stopName,
                                            subtitle = activeRegion.displayName,
                                            isFavorite = true,
                                            onClick = {
                                                if (!isSaving) {
                                                    isSaving = true
                                                    scope.launch {
                                                        onStopSelected(
                                                            WidgetStopBinding(
                                                                regionId = fav.regionId,
                                                                regionLabel = activeRegion.displayName,
                                                                stopId = fav.stopId,
                                                                stopName = fav.stopName,
                                                            )
                                                        )
                                                    }
                                                }
                                            },
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SectionHeader(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.titleSmall,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
    )
}

@Composable
private fun StopPickerRow(
    title: String,
    subtitle: String,
    isFavorite: Boolean,
    onClick: () -> Unit,
) {
    ListItem(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick),
        leadingContent = {
            Icon(
                imageVector = if (isFavorite) Icons.Rounded.Star else Icons.Rounded.LocationOn,
                contentDescription = null,
                tint = if (isFavorite) {
                    MaterialTheme.colorScheme.primary
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant
                },
            )
        },
        headlineContent = {
            Text(
                text = title,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        },
        supportingContent = {
            Text(
                text = subtitle,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        },
    )
}
