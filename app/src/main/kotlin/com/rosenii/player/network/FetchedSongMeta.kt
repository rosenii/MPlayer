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
import java.io.ByteArrayOutputStream
import java.io.File
import java.security.MessageDigest
import java.text.Normalizer
import java.util.Locale
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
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
    private const val TRIED_PREFS = "fetched_meta_tried"
    private const val RETRY_AFTER_MS = 3L * 24 * 60 * 60 * 1000
    private const val MAX_TRIED = 2000
    private const val MAX_FILES = 3000
    private const val MAX_SOURCES = 6
    private const val MAX_CANDIDATES = 6
    private const val SEARCH_TIMEOUT_MS = 20_000L
    private const val STEP_TIMEOUT_MS = 25_000L
    private const val MIN_SCORE = 0.7
    private const val MAX_DOWNLOAD_BYTES = 8 * 1024 * 1024
    private const val COVER_PX = 800
    private const val MAX_LYRICS_BYTES = 2L * 1024 * 1024

    private var versionState by mutableIntStateOf(0)

    /** Changes whenever something was stored: what shows lyrics / covers reads it to load again. */
    val version: Int get() = versionState

    private val main = Handler(Looper.getMainLooper())

    /** The identity of a song of a music search (a music source's or a VOD site's). */
    fun keyOf(info: SearchSongInfo): String = "net:${info.siteKey}:${info.itemId}"

    /** The identity of a song that is a file (or any other address) of its own. */
    fun keyOfLocal(uri: Uri): String = "uri:$uri"

    // ---- Storage -------------------------------------------------------------------------------

    private fun triedName(key: String): String =
        MessageDigest.getInstance("SHA-1").digest(key.toByteArray()).joinToString("") { "%02x".format(it) }

    private fun base(context: Context, key: String): File {
        val dir = File(context.applicationContext.filesDir, DIR).apply { mkdirs() }
        return File(dir, triedName(key))
    }

    fun readLyrics(context: Context, key: String): String? = runCatching {
        val file = File(base(context, key).path + ".lrc")
        if (!file.isFile || file.length() <= 0L || file.length() > MAX_LYRICS_BYTES) null else file.readText()
    }.getOrNull()

    fun readCover(context: Context, key: String): ByteArray? = runCatching {
        val file = File(base(context, key).path + ".jpg")
        if (!file.isFile || file.length() <= 0L) null else file.readBytes()
    }.getOrNull()

    private fun write(context: Context, key: String, lyrics: String?, cover: ByteArray?) {
        val base = base(context, key)
        if (lyrics != null) store(File(base.path + ".lrc"), lyrics.toByteArray(Charsets.UTF_8))
        if (cover != null) store(File(base.path + ".jpg"), cover)
        trim(base.parentFile)
        main.post { versionState++ }
    }

    private fun store(target: File, bytes: ByteArray) {
        val temp = File(target.parentFile, target.name + ".tmp")
        temp.writeBytes(bytes)
        if (!temp.renameTo(target)) {
            target.delete()
            if (!temp.renameTo(target)) temp.delete()
        }
    }

    private fun trim(dir: File?) {
        val files = dir?.listFiles() ?: return
        if (files.size <= MAX_FILES) return
        files.sortedBy { it.lastModified() }.take(files.size - MAX_FILES + 200).forEach { it.delete() }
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

    private class Candidate(val song: AudioSong, val score: Double)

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
        val sources = AudioSources.list(SubscriptionStore(app).load()).take(MAX_SOURCES)
        if (sources.isEmpty()) return@withContext Outcome(Reason.NoSource)
        val (cleanTitle, cleanArtist) = identity(title, artist)
        if (norm(cleanTitle).isEmpty()) return@withContext Outcome(Reason.NotFound)

        var candidates = search(sources, "$cleanTitle $cleanArtist".trim(), cleanTitle, cleanArtist, durationMs)
        if (candidates.isEmpty() && cleanArtist.isNotBlank()) {
            candidates = search(sources, cleanTitle, cleanTitle, cleanArtist, durationMs)
        }
        if (candidates.isEmpty()) return@withContext Outcome(Reason.NotFound)

        var lyrics: String? = null
        var cover: ByteArray? = null
        var matched: AudioSong? = null
        for (candidate in candidates.take(MAX_CANDIDATES)) {
            val song = candidate.song
            var gained = false
            if (needLyrics && lyrics == null) {
                val text = attempt { withTimeoutOrNull(STEP_TIMEOUT_MS) { MusicPluginEngine.lyric(song.source, song.raw) } }
                if (text != null && text.trim().length >= 10) {
                    lyrics = text
                    gained = true
                }
            }
            if (needCover && cover == null) {
                val bytes = attempt { withTimeoutOrNull(STEP_TIMEOUT_MS) { coverOf(song) } }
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

    private suspend fun <T> attempt(block: suspend () -> T): T? = try {
        block()
    } catch (e: CancellationException) {
        throw e
    } catch (_: Exception) {
        null
    }

    /** Every source's answer to [query], the songs that match the wanted one, best first. */
    private suspend fun search(sources: List<AudioSource>, query: String, title: String, artist: String, durationMs: Long): List<Candidate> =
        coroutineScope {
            sources.map { source ->
                async {
                    val page = attempt { withTimeoutOrNull(SEARCH_TIMEOUT_MS) { MusicPluginEngine.search(source, query) } }
                    page?.songs.orEmpty().mapNotNull { song ->
                        val score = score(song, title, artist, durationMs)
                        if (score >= MIN_SCORE) Candidate(song, score) else null
                    }
                }
            }.awaitAll().flatten().sortedByDescending { it.score }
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

    // ---- Matching ------------------------------------------------------------------------------

    private val EXTENSION = Regex("""\.[A-Za-z0-9]{2,4}$""")
    // "01 - ", "01.", "07 " are track numbers; a lone digit needs a separator and a space ("7 Rings" stays).
    private val TRACK_NUMBER = Regex("""^\d{2,3}\s*[._)\-]\s*|^\d\s*[._)\-]\s+|^0\d\s+""")
    private val BRACKETS = Regex("""[(\[{（【《][^)\]}）】》]*[)\]}）】》]""")
    private val NOISE = Regex("""[\p{P}\p{S}\s]+""")
    private val ARTIST_SPLIT = Regex("""\s*[/、,，&;；＋+]\s*|\s+feat\.?\s+|\s+and\s+""", RegexOption.IGNORE_CASE)

    /** The title and artist to search for: a file name like "artist - title" or "01 title.mp3" is taken apart. */
    private fun identity(title: String, artist: String?): Pair<String, String> {
        var t = title.trim().replace(EXTENSION, "").replace(TRACK_NUMBER, "").trim()
        var a = artist?.trim().orEmpty()
        if (a.equals("<unknown>", ignoreCase = true)) a = ""
        val dash = t.indexOf(" - ")
        if (dash > 0) {
            val left = t.substring(0, dash).trim()
            val right = t.substring(dash + 3).trim()
            if (right.isNotEmpty() && (a.isEmpty() || artistTokens(a).any { it == norm(left) })) {
                if (a.isEmpty()) a = left
                t = right
            }
        }
        return t to a
    }

    private fun norm(text: String?): String {
        val folded = Normalizer.normalize(text.orEmpty(), Normalizer.Form.NFKC).lowercase(Locale.ROOT)
        val stripped = folded.replace(BRACKETS, "").replace(NOISE, "")
        // A title that is nothing but a bracket keeps its letters.
        return stripped.ifEmpty { folded.replace(NOISE, "") }
    }

    private fun artistTokens(artist: String?): List<String> =
        artist.orEmpty().split(ARTIST_SPLIT).map { norm(it) }.filter { it.isNotEmpty() }

    private fun close(a: String, b: String): Boolean =
        a == b || (minOf(a.length, b.length) >= 2 && (a.contains(b) || b.contains(a)))

    /** 0..1: how well [song] is the wanted one (title must match; artist and length refine). */
    private fun score(song: AudioSong, title: String, artist: String, durationMs: Long): Double {
        val wanted = norm(title)
        val found = norm(song.title)
        if (wanted.isEmpty() || found.isEmpty()) return 0.0
        val titleScore = when {
            wanted == found -> 1.0
            close(wanted, found) && minOf(wanted.length, found.length).toDouble() / maxOf(wanted.length, found.length) >= 0.5 -> 0.8
            else -> return 0.0
        }
        val mine = artistTokens(artist)
        val theirs = artistTokens(song.artist)
        val artistScore = if (mine.isEmpty() || theirs.isEmpty()) 0.5 else if (mine.any { m -> theirs.any { close(m, it) } }) 1.0 else 0.0
        val durationScore = if (durationMs > 0 && song.durationMs > 0) {
            val diff = kotlin.math.abs(durationMs - song.durationMs)
            when {
                diff <= 3_000 -> 1.0
                diff <= 8_000 -> 0.6
                diff <= 15_000 -> 0.3
                else -> 0.0
            }
        } else {
            0.5
        }
        return 0.55 * titleScore + 0.25 * artistScore + 0.20 * durationScore
    }
}
