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
            val manager = context.getSystemService(LocaleManager::class.java) ?: return
            val desired = if (language.languageTag == null) {
                LocaleList.getEmptyLocaleList()
            } else {
                LocaleList.forLanguageTags(language.languageTag)
            }
            if (manager.applicationLocales.toLanguageTags() == desired.toLanguageTags()) {
                return
            }
            manager.applicationLocales = desired
        } else {
            val target = language.languageTag?.let { Locale.forLanguageTag(it) } ?: Locale.getDefault()
            if (Locale.getDefault().language != target.language) {
                Locale.setDefault(target)
            }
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

    /**
     * Resolves the effective UI language tag (`"cs"` or `"sk"`) matching Android's resource
     * resolution (`values-cs/` for Czech, default `values/` = Slovak for all other system locales).
     */
    fun effectiveLanguageTag(language: AppLanguage): String {
        val tag = language.languageTag ?: Locale.getDefault().language
        return if (tag.equals("cs", ignoreCase = true)) "cs" else "sk"
    }

    /**
     * Returns true when the OS system language (ignoring per-app locale overrides) is Slovak or Czech.
     */
    fun isSystemLocaleSkOrCs(): Boolean {
        val sysLang = runCatching {
            android.content.res.Resources.getSystem().configuration.locales[0]?.language
        }.getOrNull() ?: Locale.getDefault().language
        return sysLang.equals("sk", ignoreCase = true) || sysLang.equals("cs", ignoreCase = true)
    }
}
