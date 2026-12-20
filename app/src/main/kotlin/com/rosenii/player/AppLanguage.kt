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
            return if (locales.isEmpty) AppLanguage.System else languageOf(locales[0])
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

private val TRADITIONAL_REGIONS = setOf("TW", "HK", "MO")

/** Maps a platform locale (e.g. one set from the system per-app language screen) to an entry. */
private fun languageOf(locale: Locale): AppLanguage {
    if (locale.language == "zh") {
        val traditional = locale.script.equals("Hant", ignoreCase = true) ||
            locale.country in TRADITIONAL_REGIONS
        return if (traditional) AppLanguage.TraditionalChinese else AppLanguage.SimplifiedChinese
    }
    return AppLanguage.entries.firstOrNull { it.tag.isNotEmpty() && Locale.forLanguageTag(it.tag).language == locale.language }
        ?: AppLanguage.System
}
