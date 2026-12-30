package dev.spojka.transit.core.ui.locale

import android.app.LocaleManager
import android.content.Context
import android.content.res.Configuration
import android.os.Build
import android.os.LocaleList
import java.util.Locale

enum class AppLanguage(val languageTag: String?) {
    SYSTEM(null),
    SK("sk"),
    CS("cs");

    companion object {
        fun fromStored(value: String?): AppLanguage =
            entries.firstOrNull {
                it.name.equals(value, ignoreCase = true) ||
                    (it.languageTag != null && it.languageTag.equals(value, ignoreCase = true))
            } ?: SYSTEM
    }
}

/**
 * Applies user-selected bilingual language (`system` / `sk` / `cs`) safely on Android 8–16.
 */
object LocaleHelper {

    fun applyLanguage(context: Context, language: AppLanguage) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val manager = context.getSystemService(LocaleManager::class.java)
            manager?.applicationLocales = if (language.languageTag == null) {
                LocaleList.getEmptyLocaleList()
            } else {
                LocaleList.forLanguageTags(language.languageTag)
            }
        } else {
            val target = language.languageTag?.let { Locale.forLanguageTag(it) } ?: Locale.getDefault()
            Locale.setDefault(target)
        }
    }

    fun wrapContext(base: Context, language: AppLanguage): Context {
        val tag = language.languageTag ?: return base
        val locale = Locale.forLanguageTag(tag)
        val config = Configuration(base.resources.configuration)
        config.setLocale(locale)
        config.setLocales(LocaleList(locale))
        return base.createConfigurationContext(config)
    }

    fun effectiveLanguageTag(language: AppLanguage): String =
        language.languageTag ?: Locale.getDefault().language
}
