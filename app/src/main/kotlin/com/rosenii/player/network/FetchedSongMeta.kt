package com.rosenii.player.network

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
import com.rosenii.player.SharedPreferencesStore
import com.rosenii.player.library.MetaFiles
import com.rosenii.player.library.SongMetaCache
import java.io.ByteArrayOutputStream
import java.io.File
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.Request

/**
 * Cover and lyrics found on the network for songs that have none (see the shared [SongMetaFetcher]). This object
 * supplies the Android music-source calls, OkHttp download, bitmap re-encode and storage; matching and caching are
 * shared with iOS.
 */
object FetchedSongMeta {
    enum class Reason { Ok, NoSource, NotFound }

    /** What [fetch] found: [matched] names the song of the music source that was used ("title - artist"). */
    data class Outcome(val reason: Reason, val lyrics: Boolean = false, val cover: Boolean = false, val matched: String? = null)

    /** Settings → Music playback → "Get cover & lyrics automatically" (on by default). */
    const val PREF_AUTO = "auto_fetch_song_meta"

    private const val DIR = "fetched_meta"
    private const val TRIED_PREFS = "fetched_meta_tried_v2"
    private const val MAX_DOWNLOAD_BYTES = 8 * 1024 * 1024
    private const val COVER_PX = 800

    private var versionState by mutableIntStateOf(0)

    /** Changes whenever something was stored: what shows lyrics / covers reads it to load again. */
    val version: Int get() = versionState

    private val main = Handler(Looper.getMainLooper())

    @Volatile
    private var instance: SongMetaFetcher? = null

    /** The identity of a song of a music search (a music source's or a VOD site's). */
    fun keyOf(info: SearchSongInfo): String = SongMetaKeys.net(info.siteKey, info.itemId)

    /** The identity of a song that is a file (or any other address) of its own. */
    fun keyOfLocal(uri: Uri): String = SongMetaKeys.local(uri.toString())

    private fun fetcher(context: Context): SongMetaFetcher {
        val app = context.applicationContext
        instance?.let { return it }
        synchronized(this) {
            return instance ?: SongMetaFetcher(
                cache = SongMetaCache(DirectoryMetaFiles(File(app.filesDir, DIR))),
                tried = SongMetaTried(SharedPreferencesStore(app.getSharedPreferences(TRIED_PREFS, Context.MODE_PRIVATE))),
                nowMs = { System.currentTimeMillis() },
                sources = { AudioSources.list(SubscriptionStore(app).load()).take(SONG_MATCH_MAX_SOURCES) },
                search = { source, query -> MusicPluginEngine.search(source, query).songs },
                lyric = { source, raw -> MusicPluginEngine.lyric(source, raw) },
                artwork = { source, raw -> MusicPluginEngine.artwork(source, raw) },
                download = { url -> download(url) },
                processCover = { bytes -> reencode(bytes) },
                onStored = { main.post { versionState++ } },
            ).also { instance = it }
        }
    }

    fun readLyrics(context: Context, key: String): String? = fetcher(context).readLyrics(key)

    fun readCover(context: Context, key: String): ByteArray? = fetcher(context).readCover(key)

    /** False while an earlier search for this song is recent: an automatic search runs once per song, not on every play. */
    fun shouldAutoTry(context: Context, key: String): Boolean = fetcher(context).shouldAutoTry(key)

    /** Remembers that this song was searched (found or not). */
    fun markTried(context: Context, key: String) = fetcher(context).markTried(key)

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
        val result = fetcher(context).fetch(key, title, artist, durationMs, needLyrics, needCover)
        Outcome(
            reason = when (result.reason) {
                SongMetaReason.Ok -> Reason.Ok
                SongMetaReason.NoSource -> Reason.NoSource
                SongMetaReason.NotFound -> Reason.NotFound
            },
            lyrics = result.lyrics,
            cover = result.cover,
            matched = result.matched,
        )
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
}
