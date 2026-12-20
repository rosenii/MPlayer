package com.rosenii.player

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

    }
}
