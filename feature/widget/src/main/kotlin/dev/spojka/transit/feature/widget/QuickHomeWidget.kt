package dev.spojka.transit.feature.widget

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.ColorFilter
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.GlanceTheme
import androidx.glance.Image
import androidx.glance.ImageProvider
import androidx.glance.LocalContext
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.SizeMode
import androidx.glance.appwidget.action.actionStartActivity
import androidx.glance.appwidget.cornerRadius
import androidx.glance.appwidget.provideContent
import androidx.glance.background
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxHeight
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.padding
import androidx.glance.layout.size
import androidx.glance.layout.width
import androidx.glance.material3.ColorProviders
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextStyle
import java.util.Locale

enum class QuickRouteTarget(val deepLinkUri: String) {
    HOME(QuickHomeWidgetHelper.HOME_DEEP_LINK),
    WORK(QuickHomeWidgetHelper.WORK_DEEP_LINK),
}

/**
 * Pure-JVM testable helper for 2x1 Quick Home / Work widget deep-links and SK/CS localization.
 */
object QuickHomeWidgetHelper {
    const val HOME_DEEP_LINK = "spojka://route/home"
    const val WORK_DEEP_LINK = "spojka://route/work"

    fun routeUriFor(target: QuickRouteTarget): String = target.deepLinkUri

    fun labelFor(target: QuickRouteTarget, locale: Locale = Locale.getDefault()): String {
        val isCzech = locale.language.equals("cs", ignoreCase = true) ||
            locale.language.equals("cz", ignoreCase = true)
        return when (target) {
            QuickRouteTarget.HOME -> "Domov"
            QuickRouteTarget.WORK -> if (isCzech) "Práce" else "Práca"
        }
    }

    fun createQuickRouteIntent(context: Context, target: QuickRouteTarget): Intent =
        Intent(Intent.ACTION_VIEW, Uri.parse(routeUriFor(target))).apply {
            `package` = context.packageName
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        }
}

private val QuickHomeLightColors = lightColorScheme(
    primary = Color(0xFF0B57D0),
    onPrimary = Color.White,
    primaryContainer = Color(0xFFD3E3FD),
    onPrimaryContainer = Color(0xFF041E49),
    secondary = Color(0xFF006A60),
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFBCECE3),
    onSecondaryContainer = Color(0xFF00201C),
    surface = Color(0xFFFFFFFF),
    onSurface = Color(0xFF1A1C1E),
    surfaceVariant = Color(0xFFE7EBF0),
    onSurfaceVariant = Color(0xFF44474E),
)

private val QuickHomeDarkColors = darkColorScheme(
    primary = Color(0xFFA8C7FA),
    onPrimary = Color(0xFF062E6F),
    primaryContainer = Color(0xFF0842A0),
    onPrimaryContainer = Color(0xFFD3E3FD),
    secondary = Color(0xFF80D5C8),
    onSecondary = Color(0xFF003731),
    secondaryContainer = Color(0xFF005048),
    onSecondaryContainer = Color(0xFFBCECE3),
    surface = Color(0xFF191C22),
    onSurface = Color(0xFFE2E2E9),
    surfaceVariant = Color(0xFF282C34),
    onSurfaceVariant = Color(0xFFC4C6D0),
)

private val QuickHomeColorProviders = ColorProviders(
    light = QuickHomeLightColors,
    dark = QuickHomeDarkColors,
)

/**
 * Compact 2x1 Material 3 Jetpack Glance pill widget offering 1-tap routing to
 * **Domov** (`spojka://route/home`) and **Práca / Práce** (`spojka://route/work`).
 */
class QuickHomeWidget : GlanceAppWidget() {

    override val sizeMode: SizeMode = SizeMode.Responsive(
        setOf(COMPACT_PILL_SIZE, WIDE_PILL_SIZE),
    )

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        provideContent {
            GlanceTheme(colors = QuickHomeColorProviders) {
                QuickHomeWidgetContent()
            }
        }
    }

    companion object {
        val COMPACT_PILL_SIZE = DpSize(110.dp, 56.dp)
        val WIDE_PILL_SIZE = DpSize(220.dp, 56.dp)
    }
}

@Composable
private fun QuickHomeWidgetContent() {
    val context = LocalContext.current
    val homeIntent = QuickHomeWidgetHelper.createQuickRouteIntent(context, QuickRouteTarget.HOME)
    val workIntent = QuickHomeWidgetHelper.createQuickRouteIntent(context, QuickRouteTarget.WORK)

    Box(
        modifier = GlanceModifier
            .fillMaxSize()
            .cornerRadius(20.dp)
            .background(GlanceTheme.colors.surface)
            .padding(6.dp),
        contentAlignment = Alignment.Center,
    ) {
        Row(
            modifier = GlanceModifier.fillMaxSize(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            QuickRoutePillButton(
                label = context.getString(R.string.quick_home_label),
                iconRes = R.drawable.ic_widget_home,
                isPrimary = true,
                onClickIntent = homeIntent,
                modifier = GlanceModifier.defaultWeight().fillMaxHeight(),
            )
            Spacer(GlanceModifier.width(6.dp))
            QuickRoutePillButton(
                label = context.getString(R.string.quick_work_label),
                iconRes = R.drawable.ic_widget_work,
                isPrimary = false,
                onClickIntent = workIntent,
                modifier = GlanceModifier.defaultWeight().fillMaxHeight(),
            )
        }
    }
}

@Composable
private fun QuickRoutePillButton(
    label: String,
    iconRes: Int,
    isPrimary: Boolean,
    onClickIntent: Intent,
    modifier: GlanceModifier,
) {
    val bgColor = if (isPrimary) {
        GlanceTheme.colors.primaryContainer
    } else {
        GlanceTheme.colors.secondaryContainer
    }
    val fgColor = if (isPrimary) {
        GlanceTheme.colors.onPrimaryContainer
    } else {
        GlanceTheme.colors.onSecondaryContainer
    }

    Row(
        modifier = modifier
            .cornerRadius(14.dp)
            .background(bgColor)
            .clickable(actionStartActivity(onClickIntent))
            .padding(horizontal = 8.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Image(
            provider = ImageProvider(iconRes),
            contentDescription = label,
            modifier = GlanceModifier.size(16.dp),
            colorFilter = ColorFilter.tint(fgColor),
        )
        Spacer(GlanceModifier.width(4.dp))
        Text(
            text = label,
            style = TextStyle(
                color = fgColor,
                fontSize = 12.sp,
                fontWeight = FontWeight.Bold,
            ),
            maxLines = 1,
        )
    }
}
