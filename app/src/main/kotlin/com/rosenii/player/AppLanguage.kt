package com.rosenii.player

import android.app.Activity
import android.app.LocaleManager
import android.content.Context
import android.content.ContextWrapper
import android.content.res.Configuration
import android.os.Build
import android.os.LocaleList
import java.util.Locale

/**
 * Languages the user can pick in Settings. Keep in sync with `res/xml/locales_config.xml`
 * and the `values-*` resource folders. [nativeName] is shown untranslated so a language stays
 * recognisable even when the UI is in one the user cannot read; [System] has none and uses
 * a translated "Follow system" label instead.
 */
enum class AppLanguage(val tag: String, val nativeName: String?) {
    System("", null),
    English("en", "English"),
    SimplifiedChinese("zh-CN", "简体中文"),
    TraditionalChinese("zh-TW", "繁體中文"),
    Japanese("ja", "日本語"),
    Korean("ko", "한국어"),
    Russian("ru", "Русский"),
    Spanish("es", "Español"),
    French("fr", "Français"),
    German("de", "Deutsch"),
    ;

    companion object {
        fun fromTag(tag: String?): AppLanguage = entries.firstOrNull { it.tag == tag } ?: System

        /** Maps a platform locale (e.g. one set from the system per-app language screen) to an entry. */
        fun fromLocale(locale: Locale): AppLanguage {
            if (locale.language == "zh") {
                val traditional = locale.script.equals("Hant", ignoreCase = true) ||
                    locale.country in TRADITIONAL_REGIONS
                return if (traditional) TraditionalChinese else SimplifiedChinese
            }
            return entries.firstOrNull { it.tag.isNotEmpty() && Locale.forLanguageTag(it.tag).language == locale.language }
                ?: System
        }

        private val TRADITIONAL_REGIONS = setOf("TW", "HK", "MO")
    }
}

/**
 * In-app language switching.
 *
 * Android 13+ stores the choice with the system (`LocaleManager`), so it also shows up in
 * system Settings → Apps → MPlayer → Language. Below that the choice lives in SharedPreferences and
 * is applied by wrapping the base context of [MainActivity] and [PlaybackService] ([wrap]).
 */
object AppLocale {
    private const val PREFS = "settings"
    private const val KEY_LANGUAGE = "language"

    fun current(context: Context): AppLanguage {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val locales = context.getSystemService(LocaleManager::class.java).applicationLocales
            return if (locales.isEmpty) AppLanguage.System else AppLanguage.fromLocale(locales[0])
        }
        val tag = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY_LANGUAGE, null)
        return AppLanguage.fromTag(tag)
    }

    /** Switches the language. Below Android 13 this recreates the activity so every string reloads. */
    fun apply(context: Context, language: AppLanguage) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            // MainActivity declares `locale` in configChanges, so Compose just recomposes with the new resources.
            context.getSystemService(LocaleManager::class.java).applicationLocales =
                if (language == AppLanguage.System) LocaleList.getEmptyLocaleList() else LocaleList.forLanguageTags(language.tag)
        } else {
            context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                .edit()
                .putString(KEY_LANGUAGE, language.tag)
                .commit()
            context.findActivity()?.recreate()
        }
    }

    /** For `attachBaseContext` on Android 12 and below; on 13+ the system already applies the app locale. */
    fun wrap(base: Context): Context {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) return base
        val language = current(base)
        if (language == AppLanguage.System) return base
        val locale = Locale.forLanguageTag(language.tag)
        Locale.setDefault(locale)
        val configuration = Configuration(base.resources.configuration).apply { setLocale(locale) }
        return base.createConfigurationContext(configuration)
    }

    private fun Context.findActivity(): Activity? {
        var ctx: Context? = this
        while (ctx is ContextWrapper) {
            if (ctx is Activity) return ctx
            ctx = ctx.baseContext
        }
        return null
    }
}
