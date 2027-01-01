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

    private const val PREFS_NAME = "spojka_locale"
    private const val KEY_LANGUAGE_TAG = "app_language_tag"

    /** Language persisted synchronously so `attachBaseContext` can localize the UI on Android 8–12. */
    fun storedLanguage(context: Context): AppLanguage {
        val tag = context.applicationContext
            .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getString(KEY_LANGUAGE_TAG, null)
        return AppLanguage.fromStored(tag?.takeIf { it.isNotBlank() })
    }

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
            // Android 8–12 has no per-app LocaleManager: persist the choice, wrap the Activity context in
            // `attachBaseContext` and recreate once (idempotent — no loop when nothing changed).
            val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            val desiredTag = language.languageTag.orEmpty()
            if (prefs.getString(KEY_LANGUAGE_TAG, "").orEmpty() == desiredTag) return
            prefs.edit().putString(KEY_LANGUAGE_TAG, desiredTag).apply()
            language.languageTag?.let { Locale.setDefault(Locale.forLanguageTag(it)) }
            (context as? android.app.Activity)?.recreate()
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
     * Returns true when the OS system language (NOT the per-app override) is Slovak or Czech.
     *
     * Note: on Android 13+ `Resources.getSystem()` reflects the per-app locale once the user picks one,
     * which would wrongly hide the language switch right after selecting CZ/SK — so the real system
     * locales are read from `LocaleManager.systemLocales` there.
     */
    fun isSystemLocaleSkOrCs(context: Context): Boolean {
        val sysLang = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            runCatching {
                context.getSystemService(LocaleManager::class.java)?.systemLocales?.takeIf { !it.isEmpty }?.get(0)?.language
            }.getOrNull()
        } else {
            runCatching { android.content.res.Resources.getSystem().configuration.locales[0]?.language }.getOrNull()
        } ?: Locale.getDefault().language
        return sysLang.equals("sk", ignoreCase = true) || sysLang.equals("cs", ignoreCase = true)
    }
}
