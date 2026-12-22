package com.rosenii.player.network

import com.rosenii.player.library.MetaFiles
import com.rosenii.player.library.SongMetaCache
import com.rosenii.player.library.sha1Hex
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.net.Uri
import android.os.Handler
import android.os.Looper
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import java.io.ByteArrayOutputStream
import java.io.File
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.Request

/**
 * Cover and lyrics found on the network for songs that have none: a local song without tags / .lrc, or a song of a
 * VOD site (which has no music source of its own). The song is searched by title / artist / length in the music
 * sources (MusicFree plugins of 音源订阅); the best match above a threshold gives its lyrics and cover, which are kept
 * in the app's own storage (the audio files are not touched). The lyrics reader and the cover loaders look here after
 * everything the song carries itself.
 */
object FetchedSongMeta {
    enum class Reason { Ok, NoSource, NotFound }

    /** What [fetch] found: [matched] names the song of the music source that was used ("title - artist"). */
    data class Outcome(val reason: Reason, val lyrics: Boolean = false, val cover: Boolean = false, val matched: String? = null)

    /** Settings → Music playback → "Get cover & lyrics automatically" (on by default). */
    const val PREF_AUTO = "auto_fetch_song_meta"

    private const val DIR = "fetched_meta"
    private const val TRIED_PREFS = "fetched_meta_tried_v2"
    private const val RETRY_AFTER_MS = 3L * 24 * 60 * 60 * 1000
    private const val MAX_TRIED = 2000
    private const val MAX_DOWNLOAD_BYTES = 8 * 1024 * 1024
    private const val COVER_PX = 800

    private var versionState by mutableIntStateOf(0)

    /** Changes whenever something was stored: what shows lyrics / covers reads it to load again. */
    val version: Int get() = versionState

    private val main = Handler(Looper.getMainLooper())

    /** The identity of a song of a music search (a music source's or a VOD site's). */
    fun keyOf(info: SearchSongInfo): String = "net:${info.siteKey}:${info.itemId}"

    /** The identity of a song that is a file (or any other address) of its own. */
    fun keyOfLocal(uri: Uri): String = "uri:$uri"

    // ---- Storage -------------------------------------------------------------------------------

    private fun triedName(key: String): String = sha1Hex(key)

    private fun cache(context: Context) = SongMetaCache(DirectoryMetaFiles(File(context.applicationContext.filesDir, DIR)))

    fun readLyrics(context: Context, key: String): String? = cache(context).readLyrics(key)

    fun readCover(context: Context, key: String): ByteArray? = cache(context).readCover(key)

    private fun write(context: Context, key: String, lyrics: String?, cover: ByteArray?) {
        val cache = cache(context)
        if (lyrics != null) cache.writeLyrics(key, lyrics)
        if (cover != null) cache.writeCover(key, cover)
        main.post { versionState++ }
    }

    private class DirectoryMetaFiles(private val dir: File) : MetaFiles {
        override fun read(name: String): ByteArray? = File(dir, name).takeIf { it.isFile }?.readBytes()

        override fun write(name: String, bytes: ByteArray) {
            dir.mkdirs()
            val target = File(dir, name)
            val temp = File(dir, "$name.tmp")
            temp.writeBytes(bytes)
            if (!temp.renameTo(target)) {
                target.delete()
                if (!temp.renameTo(target)) temp.delete()
            }
        }

        override fun oldestFirst(): List<String> = dir.listFiles().orEmpty().sortedBy { it.lastModified() }.map { it.name }

        override fun delete(name: String) {
            File(dir, name).delete()
        }
    }

    // ---- Automatic search ----------------------------------------------------------------------

    private fun triedPrefs(context: Context) = context.applicationContext.getSharedPreferences(TRIED_PREFS, Context.MODE_PRIVATE)

    /** False while an earlier search for this song is recent: an automatic search runs once per song, not on every play. */
    fun shouldAutoTry(context: Context, key: String): Boolean {
        val last = triedPrefs(context).getLong(triedName(key), 0L)
        return System.currentTimeMillis() - last > RETRY_AFTER_MS
    }

    /** Remembers that this song was searched (found or not). */
    fun markTried(context: Context, key: String) {
        val prefs = triedPrefs(context)
        val edit = prefs.edit().putLong(triedName(key), System.currentTimeMillis())
        val all = prefs.all
        if (all.size > MAX_TRIED) {
            all.entries.sortedBy { (it.value as? Long) ?: 0L }.take(all.size - MAX_TRIED + 200).forEach { edit.remove(it.key) }
        }
        edit.apply()
    }

    // ---- Search --------------------------------------------------------------------------------

    /**
     * Looks for the lyrics ([needLyrics]) and / or the cover ([needCover]) of the song called [title] by [artist]
     * ([durationMs] 0 = unknown) in the music sources and stores what was found under [key]. Best effort: a source
     * that fails or answers slowly is skipped.
     */
    suspend fun fetch(
        context: Context,
        key: String,
        title: String,
        artist: String?,
        durationMs: Long,
        needLyrics: Boolean,
        needCover: Boolean,
    ): Outcome = withContext(Dispatchers.IO) {
        val app = context.applicationContext
        val sources = AudioSources.list(SubscriptionStore(app).load()).take(SONG_MATCH_MAX_SOURCES)
        if (sources.isEmpty()) return@withContext Outcome(Reason.NoSource)
        if (SongNameMatch.parse(title, artist).isEmpty()) return@withContext Outcome(Reason.NotFound)

        val candidates = searchMatchingSongs(
            sources,
            title,
            artist,
            search = { source, query -> MusicPluginEngine.search(source, query).songs },
            score = { guesses, song -> SongNameMatch.score(guesses, song.title, song.artist, song.durationMs, durationMs) },
        )
        if (candidates.isEmpty()) return@withContext Outcome(Reason.NotFound)

        var lyrics: String? = null
        var cover: ByteArray? = null
        var matched: AudioSong? = null
        for (song in candidates.take(SONG_MATCH_MAX_CANDIDATES)) {
            var gained = false
            if (needLyrics && lyrics == null) {
                val text = attemptWithin(SONG_MATCH_STEP_TIMEOUT_MS) { MusicPluginEngine.lyric(song.source, song.raw) }
                if (text != null && text.trim().length >= 10) {
                    lyrics = text
                    gained = true
                }
            }
            if (needCover && cover == null) {
                val bytes = attemptWithin(SONG_MATCH_STEP_TIMEOUT_MS) { coverOf(song) }
                if (bytes != null) {
                    cover = bytes
                    gained = true
                }
            }
            if (gained && matched == null) matched = song
            if ((!needLyrics || lyrics != null) && (!needCover || cover != null)) break
        }
        if (lyrics == null && cover == null) return@withContext Outcome(Reason.NotFound)
        write(app, key, lyrics, cover)
        val label = matched?.let { listOfNotNull(it.title.takeIf { t -> t.isNotBlank() }, it.artist?.takeIf { a -> a.isNotBlank() }).joinToString(" - ") }
        Outcome(Reason.Ok, lyrics = lyrics != null, cover = cover != null, matched = label)
    }

    private suspend fun coverOf(song: AudioSong): ByteArray? {
        val url = normalizeUrl(song.coverUrl) ?: normalizeUrl(MusicPluginEngine.artwork(song.source, song.raw)) ?: return null
        val raw = download(url) ?: return null
        return reencode(raw)
    }

    private suspend fun download(url: String): ByteArray? = try {
        HttpClients.forPin("").newCall(Request.Builder().url(url).build()).fetch { response ->
            if (!response.isSuccessful) {
                null
            } else {
                val body = response.body
                if (body == null || body.contentLength() > MAX_DOWNLOAD_BYTES) null else body.bytes().takeIf { it.size <= MAX_DOWNLOAD_BYTES }
            }
        }
    } catch (e: CancellationException) {
        throw e
    } catch (_: Exception) {
        null
    }

    /** The image as a JPEG of at most [COVER_PX] on its short side; null when it is not a usable picture. */
    private fun reencode(bytes: ByteArray): ByteArray? = runCatching {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        if (bounds.outWidth < 100 || bounds.outHeight < 100) return@runCatching null
        var sample = 1
        while (minOf(bounds.outWidth, bounds.outHeight) / (sample * 2) >= COVER_PX) sample *= 2
        val bitmap = BitmapFactory.decodeByteArray(bytes, 0, bytes.size, BitmapFactory.Options().apply { inSampleSize = sample })
            ?: return@runCatching null
        // A transparent PNG would turn black as a JPEG: draw it on white first.
        val flat = Bitmap.createBitmap(bitmap.width, bitmap.height, Bitmap.Config.ARGB_8888)
        Canvas(flat).apply { drawColor(Color.WHITE); drawBitmap(bitmap, 0f, 0f, null) }
        val out = ByteArrayOutputStream()
        flat.compress(Bitmap.CompressFormat.JPEG, 90, out)
        bitmap.recycle()
        flat.recycle()
        out.toByteArray()
    }.getOrNull()

    private fun normalizeUrl(url: String?): String? {
        val u = url?.trim().orEmpty()
        return when {
            u.startsWith("http://", true) || u.startsWith("https://", true) -> u
            u.startsWith("//") -> "https:$u"
            else -> null
        }
    }
}
