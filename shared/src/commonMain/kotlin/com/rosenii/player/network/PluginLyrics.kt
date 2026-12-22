package com.rosenii.player.network

import com.rosenii.player.ui.LYRIC_TRANSLATION_MARK
import kotlinx.coroutines.CancellationException

private const val MAX_LYRIC_CHARS = 1_000_000

/** What a plugin's `getLyric` answered. */
class PluginLyricAnswer(val rawLrc: String?, val lrc: String?, val translation: String?)

private fun cleanLyric(value: String?): String? =
    value?.trim()?.takeIf { it.isNotEmpty() && it != "null" }?.take(MAX_LYRIC_CHARS)

/**
 * The lyrics text of a plugin song, however each platform runs the plugin: the song item's own `rawLrc`, else
 * what [ask] (`getLyric`) returns, else the item's `lrc`. An address is downloaded with [download]; a
 * translation rides behind [LYRIC_TRANSLATION_MARK].
 */
suspend fun pluginLyrics(
    itemRawLrc: String?,
    itemLrc: String?,
    itemTranslation: String?,
    ask: suspend () -> PluginLyricAnswer?,
    download: suspend (String) -> String,
): String? {
    var text = cleanLyric(itemRawLrc)
    var translation = cleanLyric(itemTranslation)
    if (text == null) {
        val answer = ask()
        text = cleanLyric(answer?.rawLrc) ?: cleanLyric(answer?.lrc)
        translation = cleanLyric(answer?.translation)
    }
    var lyrics = text ?: cleanLyric(itemLrc) ?: return null
    if (lyrics.startsWith("http", ignoreCase = true) && '\n' !in lyrics) {
        lyrics = try {
            cleanLyric(download(lyrics))
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            null
        } ?: return null
    }
    val second = translation
    return if (second != null && '[' in second && LYRIC_TRANSLATION_MARK !in lyrics) {
        "$lyrics\n$LYRIC_TRANSLATION_MARK\n$second"
    } else {
        lyrics
    }
}
