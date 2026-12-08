package com.rosenii.player.network

import android.content.Context
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.Request

/**
 * Lyrics and cover of a song streamed from the network (see [SearchSongs]): a streamed file has no local tags
 * or sidecar .lrc, so what the music player shows for it comes from the music source (MusicFree plugin) that
 * found the song, or from the cover address its search result carried. Every call is best effort: a plugin
 * that fails or a host that is down gives null (nothing shown), never an error for the player.
 *
 * While the network music cache is on, what was found is also written to disk next to the song's audio (see
 * [NetworkMusicCache.readLyrics] / [NetworkMusicCache.readCover]) and read from there first, so a replayed song
 * shows its lyrics and cover at once, without its plugin, and offline.
 */
object NetSongMeta {
    private const val MAX_COVER_BYTES = 8 * 1024 * 1024

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    /** Where [info]'s extras are kept: its song's cache key; null for songs that are not from a music source. */
    private fun cacheKeyOf(info: SearchSongInfo): String? = NetworkMusicCache.keyForSong(info)

    /**
     * Fetches the lyrics and the cover of a song that has just been resolved for playing and stores them with its
     * audio, whether or not the lyrics panel is ever opened. Fire and forget; does nothing while the cache is off.
     */
    fun prefetch(context: Context, info: SearchSongInfo) {
        val app = context.applicationContext
        if (NetworkMusicCache.limitMb(app) == 0 || cacheKeyOf(info) == null) return
        scope.launch {
            runCatching { lyricsText(app, info) }
            runCatching { coverBytes(app, info) }
        }
    }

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
        val key = cacheKeyOf(info)
        if (key != null) NetworkMusicCache.readLyrics(context, key)?.let { return@withContext it }
        val source = sourceOf(context, info) ?: return@withContext null
        MusicPluginEngine.lyric(source, rawOf(info, source))?.also { text ->
            if (key != null) NetworkMusicCache.writeLyrics(context, key, text)
        }
    }

    /** The undecoded cover image of [info]'s song; null when it has none or it cannot be downloaded. */
    suspend fun coverBytes(context: Context, info: SearchSongInfo): ByteArray? = withContext(Dispatchers.IO) {
        val key = cacheKeyOf(info)
        if (key != null) NetworkMusicCache.readCover(context, key)?.let { return@withContext it }
        downloadCover(context, info)?.also { bytes ->
            if (key != null) NetworkMusicCache.writeCover(context, key, bytes)
        }
    }

    private suspend fun downloadCover(context: Context, info: SearchSongInfo): ByteArray? {
        var url = normalize(info.coverUrl)
        if (url == null) {
            // The search result carried no cover: the plugin may still know one.
            val source = sourceOf(context, info)
            if (source != null) url = normalize(MusicPluginEngine.artwork(source, rawOf(info, source)))
        }
        val address = url ?: return null
        return try {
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
