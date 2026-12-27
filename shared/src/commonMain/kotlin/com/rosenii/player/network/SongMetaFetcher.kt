package com.rosenii.player.network

import com.rosenii.player.KeyValueStore
import com.rosenii.player.library.SongMetaCache
import com.rosenii.player.library.sha1Hex

/** Why [SongMetaFetcher.fetch] found nothing (or [Ok]). */
enum class SongMetaReason { Ok, NoSource, NotFound }

/** What [SongMetaFetcher.fetch] found: [matched] names the song of the music source that was used. */
data class SongMetaOutcome(
    val reason: SongMetaReason,
    val lyrics: Boolean = false,
    val cover: Boolean = false,
    val matched: String? = null,
)

/** The identities under which fetched lyrics / covers are cached, shared by the platforms. */
object SongMetaKeys {
    /** A song of a music search (a music source's or a VOD site's). */
    fun net(siteKey: String, itemId: String): String = "net:$siteKey:$itemId"

    /** A song that is a file (or any other address) of its own. */
    fun local(uri: String): String = "uri:$uri"
}

/**
 * Remembers when each song was searched automatically (found or not), so one song is searched once per few days
 * and not on every play. Stored as one value in a [KeyValueStore]; old entries are dropped after a cap.
 */
class SongMetaTried(private val store: KeyValueStore) {
    fun shouldTry(key: String, nowMs: Long): Boolean =
        (nowMs - (read()[sha1Hex(key)] ?: 0L)) > RETRY_AFTER_MS

    fun mark(key: String, nowMs: Long) {
        val next = read().toMutableMap()
        next[sha1Hex(key)] = nowMs
        if (next.size > MAX_TRIED) {
            next.entries.sortedBy { it.value }.take(next.size - MAX_TRIED + TRIM_EXTRA).forEach { next.remove(it.key) }
        }
        store.edit().putString(STORAGE_KEY, next.entries.joinToString("\n") { "${it.key}=${it.value}" }).apply()
    }

    private fun read(): Map<String, Long> {
        val raw = store.getString(STORAGE_KEY, null) ?: return emptyMap()
        val out = HashMap<String, Long>()
        for (line in raw.lineSequence()) {
            val at = line.lastIndexOf('=')
            if (at <= 0) continue
            val time = line.substring(at + 1).toLongOrNull() ?: continue
            out[line.substring(0, at)] = time
        }
        return out
    }

    private companion object {
        const val STORAGE_KEY = "song_meta_tried"
        const val RETRY_AFTER_MS = 3L * 24 * 60 * 60 * 1000
        const val MAX_TRIED = 2000
        const val TRIM_EXTRA = 200
    }
}

/**
 * Cover and lyrics found on the network for songs that have none: a local song without a .lrc / cover, or a song of
 * a VOD site (which has no music source of its own). The song is searched by title / artist / length in the music
 * sources; the best match above a threshold gives its lyrics and cover, which are kept in [cache]. The platform
 * supplies the music-source calls, HTTP download and cover processing; matching, limits and caching live here.
 */
class SongMetaFetcher(
    private val cache: SongMetaCache,
    private val tried: SongMetaTried,
    private val nowMs: () -> Long,
    private val sources: suspend () -> List<AudioSource>,
    private val search: suspend (AudioSource, String) -> List<AudioSong>,
    private val lyric: suspend (AudioSource, String) -> String?,
    private val artwork: suspend (AudioSource, String) -> String?,
    private val download: suspend (String) -> ByteArray?,
    private val processCover: (ByteArray) -> ByteArray? = { it },
    /** Called after something was stored, so the UI can reload lyrics / covers. */
    private val onStored: () -> Unit = {},
) {
    fun readLyrics(key: String): String? = cache.readLyrics(key)

    fun readCover(key: String): ByteArray? = cache.readCover(key)

    /** False while an earlier search for this song is recent: an automatic search runs once per song. */
    fun shouldAutoTry(key: String): Boolean = tried.shouldTry(key, nowMs())

    /** Remembers that this song was searched (found or not). */
    fun markTried(key: String) = tried.mark(key, nowMs())

    fun readPickedLyrics(key: String): String? = cache.readPickedLyrics(key)

    fun readPickedCover(key: String): ByteArray? = cache.readPickedCover(key)

    /**
     * Looks for the lyrics ([needLyrics]) and / or the cover ([needCover]) of the song called [title] by [artist]
     * ([durationMs] 0 = unknown) in the music sources and stores what was found under [key]. Best effort: a source
     * that fails or answers slowly is skipped. With [replace] the user wants something else than what is shown:
     * the sources are asked one at a time, starting after the one used last.
     */
    suspend fun fetch(
        key: String,
        title: String,
        artist: String?,
        durationMs: Long,
        needLyrics: Boolean,
        needCover: Boolean,
        replace: Boolean = false,
    ): SongMetaOutcome {
        val all = sources()
        if (all.isEmpty()) return SongMetaOutcome(SongMetaReason.NoSource)
        if (SongNameMatch.parse(title, artist).isEmpty()) return SongMetaOutcome(SongMetaReason.NotFound)

        if (!replace) {
            val found = find(all.take(SONG_MATCH_MAX_SOURCES), title, artist, durationMs, needLyrics, needCover)
                ?: return SongMetaOutcome(SongMetaReason.NotFound)
            found.lyrics?.let { cache.writeLyrics(key, it) }
            found.cover?.let { cache.writeCover(key, it) }
            cache.writeSource(key, found.song.source.key)
            onStored()
            return found.outcome(label(found.song))
        }

        // A music source's own song starts after that source.
        val last = cache.readSource(key)
            ?: all.firstOrNull { key.startsWith("net:${audioSiteKeyOf(it)}:") }?.key
        val from = all.indexOfFirst { it.key == last } + 1
        for (step in all.indices) {
            val source = all[(from + step) % all.size]
            val found = find(listOf(source), title, artist, durationMs, needLyrics = true, needCover = true) ?: continue
            found.lyrics?.let { cache.writePickedLyrics(key, it) }
            found.cover?.let { cache.writePickedCover(key, it) }
            cache.writeSource(key, source.key)
            onStored()
            return found.outcome("${label(found.song)} (${source.name})")
        }
        return SongMetaOutcome(SongMetaReason.NotFound)
    }

    private class Found(val song: AudioSong, val lyrics: String?, val cover: ByteArray?) {
        fun outcome(matched: String) =
            SongMetaOutcome(SongMetaReason.Ok, lyrics = lyrics != null, cover = cover != null, matched = matched)
    }

    private fun label(song: AudioSong): String =
        listOfNotNull(song.title.takeIf { it.isNotBlank() }, song.artist?.takeIf { it.isNotBlank() }).joinToString(" - ")

    private suspend fun find(
        sourceList: List<AudioSource>,
        title: String,
        artist: String?,
        durationMs: Long,
        needLyrics: Boolean,
        needCover: Boolean,
    ): Found? {
        val candidates = searchMatchingSongs(
            sourceList,
            title,
            artist,
            search = { source, query -> search(source, query) },
            score = { guesses, song -> SongNameMatch.score(guesses, song.title, song.artist, song.durationMs, durationMs) },
        )

        var lyrics: String? = null
        var cover: ByteArray? = null
        var matched: AudioSong? = null
        for (song in candidates.take(SONG_MATCH_MAX_CANDIDATES)) {
            var gained = false
            if (needLyrics && lyrics == null) {
                val text = attemptWithin(SONG_MATCH_STEP_TIMEOUT_MS) { lyric(song.source, song.raw) }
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
        return matched?.let { Found(it, lyrics, cover) }
    }

    private suspend fun coverOf(song: AudioSong): ByteArray? {
        val url = normalizeUrl(song.coverUrl) ?: normalizeUrl(artwork(song.source, song.raw)) ?: return null
        val raw = download(url) ?: return null
        return processCover(raw)
    }

    private fun normalizeUrl(url: String?): String? {
        val u = url?.trim().orEmpty()
        return when {
            u.startsWith("http://", true) || u.startsWith("https://", true) -> u
            u.startsWith("//") -> "https:$u"
            else -> null
        }
    }
}
