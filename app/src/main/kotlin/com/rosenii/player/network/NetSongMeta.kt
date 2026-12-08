package com.rosenii.player.network

import android.content.Context
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.Request

/**
 * Lyrics and cover of a song streamed from the network (see [SearchSongs]): a streamed file has no local tags
 * or sidecar .lrc, so what the music player shows for it comes from the music source (MusicFree plugin) that
 * found the song, or from the cover address its search result carried. Every call is best effort: a plugin
 * that fails or a host that is down gives null (nothing shown), never an error for the player.
 */
object NetSongMeta {
    private const val MAX_COVER_BYTES = 8 * 1024 * 1024

    /** The plugin source a [info] song came from; null for songs of VOD sites or when the source was removed / switched off. */
    private fun sourceOf(context: Context, info: SearchSongInfo): AudioSource? {
        if (!MusicPluginEngine.isAudioSiteKey(info.siteKey)) return null
        return MusicPluginEngine.sourceOf(info.siteKey, AudioSources.list(SubscriptionStore(context).load()))
    }

    /** The song's own item as its plugin knows it: the stored one, or one rebuilt from what a favorite keeps. */
    private fun rawOf(info: SearchSongInfo, source: AudioSource): String =
        MusicPluginEngine.songFromFavorite(source, info.itemId, info.title, info.artist, info.coverUrl, info.extra).raw

    /** LRC (or plain) lyrics text of [info]'s song; null when its source has none. Only songs of music sources have any. */
    suspend fun lyricsText(context: Context, info: SearchSongInfo): String? = withContext(Dispatchers.IO) {
        val source = sourceOf(context, info) ?: return@withContext null
        MusicPluginEngine.lyric(source, rawOf(info, source))
    }

    /** The undecoded cover image of [info]'s song; null when it has none or it cannot be downloaded. */
    suspend fun coverBytes(context: Context, info: SearchSongInfo): ByteArray? = withContext(Dispatchers.IO) {
        var url = normalize(info.coverUrl)
        if (url == null) {
            // The search result carried no cover: the plugin may still know one.
            val source = sourceOf(context, info)
            if (source != null) url = normalize(MusicPluginEngine.artwork(source, rawOf(info, source)))
        }
        val address = url ?: return@withContext null
        try {
            val request = Request.Builder().url(address).build()
            HttpClients.forPin("").newCall(request).fetch { response ->
                if (!response.isSuccessful) {
                    null
                } else {
                    val body = response.body
                    if (body == null || body.contentLength() > MAX_COVER_BYTES) null else body.bytes().takeIf { it.size <= MAX_COVER_BYTES }
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            null
        }
    }

    private fun normalize(url: String?): String? {
        val u = url?.trim().orEmpty()
        return when {
            u.startsWith("http://", true) || u.startsWith("https://", true) -> u
            u.startsWith("//") -> "https:$u"
            else -> null
        }
    }
}
