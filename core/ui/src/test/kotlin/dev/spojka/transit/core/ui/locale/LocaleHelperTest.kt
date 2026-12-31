package dev.spojka.transit.core.ui.locale

import org.junit.Assert.assertEquals
import org.junit.Test
import java.util.Locale

class LocaleHelperTest {

    @Test
    fun `effectiveLanguageTag clamps non-CS system locales to Slovak to match Android resources`() {
        val original = Locale.getDefault()
        try {
            Locale.setDefault(Locale.US)
            assertEquals("sk", LocaleHelper.effectiveLanguageTag(AppLanguage.SYSTEM))
            assertEquals("sk", LocaleHelper.effectiveLanguageTag(AppLanguage.SK))
            assertEquals("cs", LocaleHelper.effectiveLanguageTag(AppLanguage.CS))

            Locale.setDefault(Locale.forLanguageTag("de-DE"))
            assertEquals("sk", LocaleHelper.effectiveLanguageTag(AppLanguage.SYSTEM))

            Locale.setDefault(Locale.forLanguageTag("cs-CZ"))
            assertEquals("cs", LocaleHelper.effectiveLanguageTag(AppLanguage.SYSTEM))

            Locale.setDefault(Locale.forLanguageTag("sk-SK"))
            assertEquals("sk", LocaleHelper.effectiveLanguageTag(AppLanguage.SYSTEM))
        } finally {
            Locale.setDefault(original)
        }
    }
}
