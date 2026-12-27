package com.rosenii.player.network

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import java.io.File
import java.io.FileOutputStream
import java.security.MessageDigest
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import java.util.concurrent.ConcurrentHashMap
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
    private const val COVER_PX = 512
    private const val MAX_COVER_FILES = 400

    /** Directory (inside the app cache) of the small cover files made by [coverFile]. */
    const val COVER_DIR = "net_cover"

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

    private val coverUrls = ConcurrentHashMap<String, String>()
    private val coverGate = Semaphore(2)

    @Volatile
    private var sourcesAt = 0L

    @Volatile
    private var sourcesCache: List<AudioSource> = emptyList()

    private fun enabledSources(context: Context): List<AudioSource> {
        val now = System.currentTimeMillis()
        if (now - sourcesAt > 30_000L) {
            sourcesCache = AudioSources.list(SubscriptionStore(context).load())
            sourcesAt = now
        }
        return sourcesCache
    }

    /**
     * The cover address of a streamed song that was saved without one (an imported playlist keeps only names), asked of
     * its music source the first time its row is shown, two at a time; the answer, even "none", is remembered.
     */
    suspend fun lazyCoverUrl(context: Context, siteKey: String, itemId: String, title: String, artist: String?, extra: String): String? {
        val key = "$siteKey\u0000$itemId"
        coverUrls[key]?.let { return it.ifEmpty { null } }
        val url = coverGate.withPermit {
            val source = MusicPluginEngine.sourceOf(siteKey, enabledSources(context)) ?: return@withPermit null
            normalize(MusicPluginEngine.artwork(source, MusicPluginEngine.songFromFavorite(source, itemId, title, artist, null, extra).raw))
        }
        coverUrls[key] = url.orEmpty()
        return url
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
        FetchedSongMeta.readPickedLyrics(context, FetchedSongMeta.keyOf(info))?.let { return@withContext it }
        val key = cacheKeyOf(info)
        if (key != null) NetworkMusicCache.readLyrics(context, key)?.let { return@withContext it }
        val source = sourceOf(context, info)
        val fromPlugin = source?.let {
            MusicPluginEngine.lyric(it, rawOf(info, it))?.also { text ->
                if (key != null) NetworkMusicCache.writeLyrics(context, key, text)
            }
        }
        // Songs of VOD sites have no music source: what "Get cover & lyrics" found for them is kept here.
        fromPlugin ?: FetchedSongMeta.readLyrics(context, FetchedSongMeta.keyOf(info))
    }

    /** The undecoded cover image of [info]'s song; null when it has none or it cannot be downloaded. */
    suspend fun coverBytes(context: Context, info: SearchSongInfo): ByteArray? = withContext(Dispatchers.IO) {
        // A cover the user asked for ("Get cover & lyrics") comes first: it exists only for songs that had none.
        FetchedSongMeta.readCover(context, FetchedSongMeta.keyOf(info))?.let { return@withContext it }
        val key = cacheKeyOf(info)
        if (key != null) NetworkMusicCache.readCover(context, key)?.let { return@withContext it }
        downloadCover(context, info)?.also { bytes ->
            if (key != null) NetworkMusicCache.writeCover(context, key, bytes)
        }
    }

    /**
     * The cover of [info]'s song as a small JPEG file in the app cache (at most about 512 px), for what shows a cover
     * through a plain address: the media notification, the lock screen and the play queue rows. A raw cover can be
     * several MB, far too big to ride in a [androidx.media3.common.MediaMetadata]. The file is reused until the system
     * clears the cache; null when the song has no cover or it could not be fetched.
     */
    suspend fun coverFile(context: Context, info: SearchSongInfo): File? = withContext(Dispatchers.IO) {
        val dir = File(context.cacheDir, COVER_DIR).apply { mkdirs() }
        val id = MessageDigest.getInstance("SHA-1").digest("${info.siteKey}\u0000${info.itemId}".toByteArray())
            .joinToString("") { "%02x".format(it) }
        // A cover fetched again by hand gets a file of its own, so the earlier one is not reused.
        val picked = FetchedSongMeta.readPickedCover(context, FetchedSongMeta.keyOf(info))
        val file = File(dir, if (picked == null) "$id.jpg" else "$id-${picked.contentHashCode()}.jpg")
        if (file.isFile && file.length() > 0L) {
            file.setLastModified(System.currentTimeMillis())
            return@withContext file
        }
        val bytes = coverBytes(context, info) ?: return@withContext null
        val bitmap = runCatching {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
            var sample = 1
            while (minOf(bounds.outWidth, bounds.outHeight) / (sample * 2) >= COVER_PX) sample *= 2
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, BitmapFactory.Options().apply { inSampleSize = sample })
        }.getOrNull() ?: return@withContext null
        val temp = runCatching { File.createTempFile(id, ".tmp", dir) }.getOrNull() ?: return@withContext null
        val written = runCatching {
            // A transparent PNG would turn black as a JPEG: draw it on white first.
            val flat = Bitmap.createBitmap(bitmap.width, bitmap.height, Bitmap.Config.ARGB_8888)
            Canvas(flat).apply { drawColor(Color.WHITE); drawBitmap(bitmap, 0f, 0f, null) }
            FileOutputStream(temp).use { flat.compress(Bitmap.CompressFormat.JPEG, 88, it) }
            flat.recycle()
            temp.renameTo(file)
        }.getOrDefault(false)
        bitmap.recycle()
        if (!written) temp.delete()
        trimCovers(dir)
        file.takeIf { written && it.isFile }
    }

    private fun trimCovers(dir: File) {
        val files = dir.listFiles { f -> f.name.endsWith(".jpg") } ?: return
        if (files.size <= MAX_COVER_FILES) return
        files.sortedBy { it.lastModified() }.take(files.size - MAX_COVER_FILES + 100).forEach { it.delete() }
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
