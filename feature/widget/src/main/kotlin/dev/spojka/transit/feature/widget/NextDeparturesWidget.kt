package dev.spojka.transit.feature.widget

import android.content.Context
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.datastore.preferences.core.Preferences
import androidx.glance.ColorFilter
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.GlanceTheme
import androidx.glance.Image
import androidx.glance.ImageProvider
import androidx.glance.LocalContext
import androidx.glance.LocalSize
import androidx.glance.action.ActionParameters
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetManager
import androidx.glance.appwidget.SizeMode
import androidx.glance.appwidget.action.ActionCallback
import androidx.glance.appwidget.action.actionRunCallback
import androidx.glance.appwidget.action.actionStartActivity
import androidx.glance.appwidget.cornerRadius
import androidx.glance.appwidget.provideContent
import androidx.glance.appwidget.state.getAppWidgetState
import androidx.glance.background
import androidx.glance.currentState
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
import androidx.glance.layout.Column
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.layout.size
import androidx.glance.layout.width
import androidx.glance.material3.ColorProviders
import androidx.glance.state.GlanceStateDefinition
import androidx.glance.state.PreferencesGlanceStateDefinition
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextAlign
import androidx.glance.text.TextStyle
import androidx.glance.unit.ColorProvider
import dev.spojka.transit.core.ui.theme.TransportModeStyles

private val SpojGlanceLightColors = lightColorScheme(
    primary = Color(0xFF1D4ED8),
    onPrimary = Color.White,
    primaryContainer = Color(0xFFDBEAFE),
    onPrimaryContainer = Color(0xFF1E3A8A),
    secondary = Color(0xFF0369A1),
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFE0F2FE),
    onSecondaryContainer = Color(0xFF0C4A6E),
    background = Color(0xFFF3F6FB),
    onBackground = Color(0xFF0F172A),
    surface = Color(0xFFFFFFFF),
    onSurface = Color(0xFF0F172A),
    surfaceVariant = Color(0xFFE2E8F0),
    onSurfaceVariant = Color(0xFF334155),
    outline = Color(0xFF526075),
    error = Color(0xFFB91C1C),
    onError = Color.White,
)

private val SpojGlanceDarkColors = darkColorScheme(
    primary = Color(0xFF60A5FA),
    onPrimary = Color(0xFF071B3D),
    primaryContainer = Color(0xFF1E3A8A),
    onPrimaryContainer = Color(0xFFDBEAFE),
    secondary = Color(0xFF38BDF8),
    onSecondary = Color(0xFF082F49),
    secondaryContainer = Color(0xFF0C4A6E),
    onSecondaryContainer = Color(0xFFE0F2FE),
    background = Color(0xFF0B1120),
    onBackground = Color(0xFFF8FAFC),
    surface = Color(0xFF131C31),
    onSurface = Color(0xFFF8FAFC),
    surfaceVariant = Color(0xFF1C2842),
    onSurfaceVariant = Color(0xFFB6C4D8),
    outline = Color(0xFF8C9BB5),
    error = Color(0xFFFCA5A5),
    onError = Color(0xFF450A0A),
)

private val SpojGlanceColorProviders = ColorProviders(
    light = SpojGlanceLightColors,
    dark = SpojGlanceDarkColors,
)

// High-contrast WCAG AA live GTFS-RT delay pill colors
private val DelayOnTimeColor = Color(0xFF2E7D32)
private val DelayLatePillColor = Color(0xFFC62828)
private val DelayEarlyPillColor = Color(0xFF1D4ED8)
private val DelayPillTextColor = Color.White

/**
 * Jetpack Glance home-screen widget displaying the next 4 upcoming departures for a pinned stop,
 * with live relative countdown, exact time, high-contrast GTFS-RT delay pill badge, transport-mode
 * badge, 1-tap manual refresh ([RefreshWidgetAction]), and deep link launch into Spojka
 * (`spojka://departures/{regionId}/{stopId}`).
 */
class NextDeparturesWidget : GlanceAppWidget() {

    override val stateDefinition: GlanceStateDefinition<Preferences> =
        PreferencesGlanceStateDefinition

    override val sizeMode: SizeMode = SizeMode.Responsive(
        setOf(COMPACT_SIZE, MEDIUM_SIZE, EXPANDED_SIZE)
    )

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val manager = GlanceAppWidgetManager(context)
        val appWidgetId = runCatching { manager.getAppWidgetId(id) }.getOrDefault(-1)
        val initialPrefs = getAppWidgetState(context, PreferencesGlanceStateDefinition, id)
        val initialBinding = initialPrefs.toWidgetStopBinding()

        val recentCached = if (appWidgetId != -1) {
            WidgetSnapshotCache.getFresh(appWidgetId, maxAgeMs = FRESH_SNAPSHOT_WINDOW_MS)
        } else {
            null
        }
        val preloadedState = recentCached ?: WidgetServiceLocator.dataLoader(context).load(initialBinding).also {
            if (appWidgetId != -1) {
                WidgetSnapshotCache.put(appWidgetId, it)
            }
        }

        provideContent {
            val prefs = currentState<Preferences>()
            // Subscribe composition to refresh trigger & binding keys so updates recompose immediately
            @Suppress("UNUSED_VARIABLE")
            val refreshStamp = prefs[WidgetStateKeys.LAST_REFRESH_TRIGGER_MS] ?: 0L
            val currentBinding = prefs.toWidgetStopBinding()

            val cachedState = if (appWidgetId != -1) WidgetSnapshotCache.get(appWidgetId) else null
            val uiState = when {
                cachedState != null -> cachedState
                currentBinding == null -> preloadedState
                else -> preloadedState
            }

            GlanceTheme(colors = SpojGlanceColorProviders) {
                NextDeparturesWidgetRoot(
                    state = uiState,
                    appWidgetId = appWidgetId,
                )
            }
        }
    }

    companion object {
        private const val FRESH_SNAPSHOT_WINDOW_MS = 1_500L
        val COMPACT_SIZE = DpSize(250.dp, 110.dp)
        val MEDIUM_SIZE = DpSize(250.dp, 175.dp)
        val EXPANDED_SIZE = DpSize(250.dp, 240.dp)
    }
}

/**
 * Immediate 1-tap manual refresh Glance [ActionCallback] reloading offline schedule + live GTFS-RT
 * delays via [WidgetDataLoader] and pushing `NextDeparturesWidget().update(context, glanceId)` right away.
 */
class RefreshWidgetAction : ActionCallback {
    override suspend fun onAction(
        context: Context,
        glanceId: GlanceId,
        parameters: ActionParameters,
    ) {
        WidgetRefreshCoordinator.refreshWidget(
            context = context,
            glanceId = glanceId,
            forceFreshRealtime = true,
        )
    }
}

typealias RefreshDeparturesAction = RefreshWidgetAction

@Composable
private fun NextDeparturesWidgetRoot(
    state: WidgetUiState,
    appWidgetId: Int,
) {
    val size = LocalSize.current
    val isCompact = size.height < 165.dp
    val isExpanded = size.height >= 225.dp

    Box(
        modifier = GlanceModifier
            .fillMaxSize()
            .cornerRadius(20.dp)
            .background(GlanceTheme.colors.surface)
            .padding(if (isCompact) 10.dp else 12.dp),
    ) {
        when (state) {
            WidgetUiState.NoRegionInstalled -> EmptyRegionState()
            WidgetUiState.NoStopSelected -> EmptyStopState(appWidgetId = appWidgetId)
            is WidgetUiState.Ready -> ReadyDeparturesContent(
                state = state,
                isCompact = isCompact,
                isExpanded = isExpanded,
            )
        }
    }
}

@Composable
private fun ReadyDeparturesContent(
    state: WidgetUiState.Ready,
    isCompact: Boolean,
    isExpanded: Boolean,
) {
    val context = LocalContext.current
    val deepLinkAction = actionStartActivity(
        WidgetDeepLinks.createDepartureIntent(
            context = context,
            regionId = state.regionId,
            stopId = state.stopId,
        )
    )
    val maxRows = if (isCompact) 3 else WidgetDataLoader.MAX_DEPARTURES
    val visibleDepartures = state.departures.take(maxRows)

    val subtitleParts = buildList {
        state.platformLabel?.let {
            add(context.getString(R.string.widget_platform_prefix, it))
        }
        if (state.regionLabel.isNotBlank()) {
            add(state.regionLabel)
        }
    }
    val subtitleText = subtitleParts.joinToString(" • ")

    Column(modifier = GlanceModifier.fillMaxSize()) {
        // Header row: Stop name + platform/region label + live indicator + timestamp + 1-tap refresh
        Row(
            modifier = GlanceModifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(
                modifier = GlanceModifier
                    .defaultWeight()
                    .clickable(deepLinkAction),
            ) {
                Text(
                    text = state.stopName,
                    style = TextStyle(
                        color = GlanceTheme.colors.onSurface,
                        fontSize = if (isCompact) 14.sp else 16.sp,
                        fontWeight = FontWeight.Bold,
                    ),
                    maxLines = 1,
                )
                if (subtitleText.isNotEmpty()) {
                    Text(
                        text = subtitleText,
                        style = TextStyle(
                            color = GlanceTheme.colors.onSurfaceVariant,
                            fontSize = 11.sp,
                        ),
                        maxLines = 1,
                    )
                }
            }

            Spacer(GlanceModifier.width(6.dp))

            // Compact live indicator + timestamp + 1-tap manual refresh button
            Row(
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (state.isLiveData && !isExpanded) {
                    Text(
                        text = "●",
                        style = TextStyle(
                            color = ColorProvider(DelayOnTimeColor),
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold,
                        ),
                        maxLines = 1,
                    )
                    Spacer(GlanceModifier.width(3.dp))
                }
                Text(
                    text = state.lastRefreshedLabel,
                    style = TextStyle(
                        color = GlanceTheme.colors.onSurfaceVariant,
                        fontSize = 11.sp,
                    ),
                    maxLines = 1,
                )
                Spacer(GlanceModifier.width(4.dp))
                Box(
                    modifier = GlanceModifier
                        .size(28.dp)
                        .cornerRadius(14.dp)
                        .background(GlanceTheme.colors.surfaceVariant)
                        .clickable(actionRunCallback<RefreshWidgetAction>()),
                    contentAlignment = Alignment.Center,
                ) {
                    Image(
                        provider = ImageProvider(R.drawable.ic_widget_refresh),
                        contentDescription = context.getString(R.string.widget_refresh),
                        modifier = GlanceModifier.size(16.dp),
                        colorFilter = ColorFilter.tint(GlanceTheme.colors.primary),
                    )
                }
            }
        }

        Spacer(GlanceModifier.height(if (isCompact) 6.dp else 8.dp))

        if (visibleDepartures.isEmpty()) {
            Box(
                modifier = GlanceModifier
                    .fillMaxWidth()
                    .defaultWeight()
                    .clickable(deepLinkAction),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = context.getString(R.string.widget_no_departures),
                    style = TextStyle(
                        color = GlanceTheme.colors.onSurfaceVariant,
                        fontSize = 13.sp,
                        textAlign = TextAlign.Center,
                    ),
                )
            }
        } else {
            Column(
                modifier = GlanceModifier
                    .fillMaxWidth()
                    .defaultWeight(),
            ) {
                visibleDepartures.forEachIndexed { index, item ->
                    if (index > 0) {
                        Spacer(GlanceModifier.height(if (isExpanded) 6.dp else 4.dp))
                    }
                    DepartureRow(
                        item = item,
                        isCompact = isCompact,
                        onClickAction = deepLinkAction,
                    )
                }
            }
        }

        if (isExpanded) {
            Spacer(GlanceModifier.height(4.dp))
            Row(
                modifier = GlanceModifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = context.getString(R.string.widget_updated_at, state.lastRefreshedLabel),
                    style = TextStyle(
                        color = GlanceTheme.colors.onSurfaceVariant,
                        fontSize = 10.sp,
                    ),
                    maxLines = 1,
                )
                Spacer(GlanceModifier.defaultWeight())
                if (state.isLiveData) {
                    Text(
                        text = "● LIVE",
                        style = TextStyle(
                            color = ColorProvider(DelayOnTimeColor),
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold,
                        ),
                        maxLines = 1,
                    )
                }
            }
        }
    }
}

@Composable
private fun DepartureRow(
    item: WidgetDepartureItem,
    isCompact: Boolean,
    onClickAction: androidx.glance.action.Action,
) {
    val modeStyle = TransportModeStyles.resolve(
        routeType = item.routeType,
        routeShortName = item.routeShortName,
        routeColorHex = item.routeColorHex,
        routeTextColorHex = item.routeTextColorHex,
    )

    Row(
        modifier = GlanceModifier
            .fillMaxWidth()
            .cornerRadius(10.dp)
            .background(GlanceTheme.colors.surfaceVariant)
            .clickable(onClickAction)
            .padding(
                horizontal = 8.dp,
                vertical = if (isCompact) 4.dp else 6.dp,
            ),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        // Transport-mode colored line badge
        Box(
            modifier = GlanceModifier
                .width(42.dp)
                .cornerRadius(7.dp)
                .background(modeStyle.badgeColor)
                .padding(horizontal = 4.dp, vertical = 3.dp),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = item.routeShortName,
                style = TextStyle(
                    color = ColorProvider(modeStyle.onBadgeColor),
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold,
                    textAlign = TextAlign.Center,
                ),
                maxLines = 1,
            )
        }

        Spacer(GlanceModifier.width(8.dp))

        // Destination headsign
        Text(
            text = item.headsign,
            style = TextStyle(
                color = GlanceTheme.colors.onSurface,
                fontSize = if (isCompact) 12.sp else 13.sp,
                fontWeight = FontWeight.Medium,
            ),
            maxLines = 1,
            modifier = GlanceModifier.defaultWeight(),
        )

        Spacer(GlanceModifier.width(6.dp))

        // Countdown + exact time + high-contrast live delay badge
        Column(horizontalAlignment = Alignment.End) {
            Text(
                text = item.countdownLabel,
                style = TextStyle(
                    color = GlanceTheme.colors.onSurface,
                    fontSize = if (isCompact) 12.sp else 13.sp,
                    fontWeight = FontWeight.Bold,
                ),
                maxLines = 1,
            )
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = item.exactTimeLabel,
                    style = TextStyle(
                        color = GlanceTheme.colors.onSurfaceVariant,
                        fontSize = 10.sp,
                    ),
                    maxLines = 1,
                )
                Spacer(GlanceModifier.width(4.dp))
                DelayBadge(item = item)
            }
        }
    }
}

@Composable
private fun DelayBadge(item: WidgetDepartureItem) {
    val delayMin = item.delayMinutes
    when {
        // Late (+X min): crisp high-contrast red pill (#C62828) with white bold text
        item.isRealtime && delayMin != null && delayMin > 0 -> {
            Box(
                modifier = GlanceModifier
                    .cornerRadius(6.dp)
                    .background(DelayLatePillColor)
                    .padding(horizontal = 5.dp, vertical = 1.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = item.delayLabel,
                    style = TextStyle(
                        color = ColorProvider(DelayPillTextColor),
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                    ),
                    maxLines = 1,
                )
            }
        }

        // Early (-X min): crisp high-contrast blue pill (#1565C0) with white bold text
        item.isRealtime && delayMin != null && delayMin < 0 -> {
            Box(
                modifier = GlanceModifier
                    .cornerRadius(6.dp)
                    .background(DelayEarlyPillColor)
                    .padding(horizontal = 5.dp, vertical = 1.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = item.delayLabel,
                    style = TextStyle(
                        color = ColorProvider(DelayPillTextColor),
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                    ),
                    maxLines = 1,
                )
            }
        }

        // Live on-time (Načas / Včas): crisp green indicator pill (#2E7D32) with white bold text
        item.isRealtime && (delayMin == null || delayMin == 0) -> {
            Box(
                modifier = GlanceModifier
                    .cornerRadius(6.dp)
                    .background(DelayOnTimeColor)
                    .padding(horizontal = 5.dp, vertical = 1.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = item.delayLabel,
                    style = TextStyle(
                        color = ColorProvider(DelayPillTextColor),
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                    ),
                    maxLines = 1,
                )
            }
        }

        // Offline / scheduled fallback (Plán / JŘ)
        else -> {
            Text(
                text = item.delayLabel,
                style = TextStyle(
                    color = GlanceTheme.colors.onSurfaceVariant,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Medium,
                ),
                maxLines = 1,
            )
        }
    }
}

@Composable
private fun EmptyStopState(appWidgetId: Int) {
    val context = LocalContext.current
    val configAction = actionStartActivity(
        WidgetDeepLinks.createConfigIntent(context, appWidgetId)
    )

    Column(
        modifier = GlanceModifier
            .fillMaxSize()
            .clickable(configAction)
            .padding(8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(
            modifier = GlanceModifier
                .size(36.dp)
                .cornerRadius(18.dp)
                .background(GlanceTheme.colors.primaryContainer),
            contentAlignment = Alignment.Center,
        ) {
            Image(
                provider = ImageProvider(R.drawable.ic_widget_transit),
                contentDescription = null,
                modifier = GlanceModifier.size(20.dp),
                colorFilter = ColorFilter.tint(GlanceTheme.colors.onPrimaryContainer),
            )
        }
        Spacer(GlanceModifier.height(8.dp))
        Text(
            text = context.getString(R.string.widget_select_stop),
            style = TextStyle(
                color = GlanceTheme.colors.onSurface,
                fontSize = 14.sp,
                fontWeight = FontWeight.Bold,
                textAlign = TextAlign.Center,
            ),
            maxLines = 2,
        )
        Spacer(GlanceModifier.height(2.dp))
        Text(
            text = context.getString(R.string.widget_select_stop_hint),
            style = TextStyle(
                color = GlanceTheme.colors.primary,
                fontSize = 12.sp,
                fontWeight = FontWeight.Medium,
                textAlign = TextAlign.Center,
            ),
            maxLines = 1,
        )
    }
}

@Composable
private fun EmptyRegionState() {
    val context = LocalContext.current
    val launchAppAction = actionStartActivity(
        WidgetDeepLinks.createLaunchAppIntent(context)
    )

    Column(
        modifier = GlanceModifier
            .fillMaxSize()
            .clickable(launchAppAction)
            .padding(8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(
            modifier = GlanceModifier
                .size(36.dp)
                .cornerRadius(18.dp)
                .background(GlanceTheme.colors.secondaryContainer),
            contentAlignment = Alignment.Center,
        ) {
            Image(
                provider = ImageProvider(R.drawable.ic_widget_transit),
                contentDescription = null,
                modifier = GlanceModifier.size(20.dp),
                colorFilter = ColorFilter.tint(GlanceTheme.colors.onSecondaryContainer),
            )
        }
        Spacer(GlanceModifier.height(8.dp))
        Text(
            text = context.getString(R.string.widget_download_region),
            style = TextStyle(
                color = GlanceTheme.colors.onSurface,
                fontSize = 14.sp,
                fontWeight = FontWeight.Bold,
                textAlign = TextAlign.Center,
            ),
            maxLines = 2,
        )
        Spacer(GlanceModifier.height(2.dp))
        Text(
            text = context.getString(R.string.widget_download_region_hint),
            style = TextStyle(
                color = GlanceTheme.colors.primary,
                fontSize = 12.sp,
                fontWeight = FontWeight.Medium,
                textAlign = TextAlign.Center,
            ),
            maxLines = 2,
        )
    }
}
