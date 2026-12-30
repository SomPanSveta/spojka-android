package dev.spojka.transit.feature.widget

import org.junit.Assert.assertEquals
import org.junit.Test
import java.util.Locale

class QuickHomeWidgetTest {

    @Test
    fun `routeUriFor returns canonical home and work deep links`() {
        assertEquals("spojka://route/home", QuickHomeWidgetHelper.routeUriFor(QuickRouteTarget.HOME))
        assertEquals("spojka://route/work", QuickHomeWidgetHelper.routeUriFor(QuickRouteTarget.WORK))
        assertEquals("spojka://route/home", QuickHomeWidgetHelper.HOME_DEEP_LINK)
        assertEquals("spojka://route/work", QuickHomeWidgetHelper.WORK_DEEP_LINK)
    }

    @Test
    fun `labelFor localizes Home and Work labels for Slovak and Czech locales`() {
        val sk = Locale.forLanguageTag("sk")
        val cs = Locale.forLanguageTag("cs")

        assertEquals("Domov", QuickHomeWidgetHelper.labelFor(QuickRouteTarget.HOME, sk))
        assertEquals("Práca", QuickHomeWidgetHelper.labelFor(QuickRouteTarget.WORK, sk))

        assertEquals("Domov", QuickHomeWidgetHelper.labelFor(QuickRouteTarget.HOME, cs))
        assertEquals("Práce", QuickHomeWidgetHelper.labelFor(QuickRouteTarget.WORK, cs))
    }
}
