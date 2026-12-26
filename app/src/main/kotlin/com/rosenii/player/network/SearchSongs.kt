package com.rosenii.player.network

import com.rosenii.player.library.FavoriteKind
import com.rosenii.player.library.FavoriteItem
import android.content.Context
import android.os.Handler
import android.os.Looper
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.net.URI
import java.util.Collections

/**
 * What the music player knows about a song that came from a bound music site's search results: which site and
 * which of its titles it is (so it can be favorited and played again later), its cover and display data.
 */
data class SearchSongInfo(
    val siteKey: String,
    val siteName: String,
    val itemId: String,
    val title: String,
    val artist: String?,
    val coverUrl: String?,
    val durationMs: Long,
    /** A music-source song's own item (JSON), handed back to its plugin to resolve the stream again; blank for site songs. */
    val extra: String = "",
    /**
     * The quality level this stream was asked for (Settings default, or the one the player menu switched to): with the
     * site and the song it is the song's identity in the network music cache, because a resolved address changes on every
     * play but the same song at the same level is the same file. Blank for songs that are not from a music source.
     */
    val quality: String = "",
)

/**
 * Registry of the songs started from the music page's site search, keyed by the stream URL the player got.
 * The music screen asks it whether the playing song is one of them, which is what shows its download and
 * favorite buttons. It is filled whenever such a song is resolved for playing / queueing, and the latest entries are
 * also kept on disk ([attach]): a queue, the history or the notification that outlives the process (or is opened offline)
 * would otherwise not know its songs, and with them the cache key of their audio, lyrics and cover.
 */
object SearchSongs {
    private const val MAX = 400

    private val byUrl: MutableMap<String, SearchSongInfo> = Collections.synchronizedMap(
        object : LinkedHashMap<String, SearchSongInfo>(16, 0.75f, true) {
            override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, SearchSongInfo>?): Boolean = size > MAX
        },
    )

    /** Signed streams change their query between plays, so the host and path identify the song. */
    internal fun keyOf(url: String): String =
        runCatching {
            val uri = URI(url)
            "${uri.host.orEmpty()}${uri.rawPath.orEmpty()}".ifEmpty { url }
        }.getOrDefault(url)

    fun register(url: String, info: SearchSongInfo) {
        byUrl[keyOf(url)] = info
        scheduleSave()
    }

    // ---- Persistence ---------------------------------------------------------------------------

    private const val FILE_NAME = "search_songs.json"
    private const val MAX_SAVED = 300
    private const val SAVE_DELAY_MS = 1_500L

    @Volatile
    private var file: File? = null
    private val handler by lazy { Handler(Looper.getMainLooper()) }
    private val saveTask = Runnable { saveNow() }

    /** Loads what an earlier run registered (entries registered since keep precedence). Call once, early. */
    fun attach(context: Context) {
        if (file != null) return
        val f = File(context.applicationContext.filesDir, FILE_NAME)
        file = f
        Thread({
            runCatching {
                if (!f.isFile) return@runCatching
                val array = JSONArray(f.readText())
                synchronized(byUrl) {
                    for (i in 0 until array.length()) {
                        val o = array.optJSONObject(i) ?: continue
                        val key = o.optString("k").takeIf { it.isNotEmpty() } ?: continue
                        if (byUrl.containsKey(key)) continue
                        byUrl[key] = SearchSongInfo(
                            siteKey = o.optString("siteKey"),
                            siteName = o.optString("siteName"),
                            itemId = o.optString("itemId"),
                            title = o.optString("title"),
                            artist = o.optString("artist").takeIf { it.isNotEmpty() },
                            coverUrl = o.optString("coverUrl").takeIf { it.isNotEmpty() },
                            durationMs = o.optLong("durationMs", 0L),
                            extra = o.optString("extra"),
                            quality = o.optString("quality"),
                        )
                    }
                }
            }
        }, "search-songs-load").start()
    }

    private fun scheduleSave() {
        if (file == null) return
        handler.removeCallbacks(saveTask)
        handler.postDelayed(saveTask, SAVE_DELAY_MS)
    }

    private fun saveNow() {
        val f = file ?: return
        val snapshot = synchronized(byUrl) { byUrl.entries.map { it.key to it.value } }.takeLast(MAX_SAVED)
        Thread({
            runCatching {
                val array = JSONArray()
                snapshot.forEach { (key, info) ->
                    array.put(
                        JSONObject()
                            .put("k", key)
                            .put("siteKey", info.siteKey)
                            .put("siteName", info.siteName)
                            .put("itemId", info.itemId)
                            .put("title", info.title)
                            .put("artist", info.artist ?: "")
                            .put("coverUrl", info.coverUrl ?: "")
                            .put("durationMs", info.durationMs)
                            .put("extra", info.extra)
                            .put("quality", info.quality),
                    )
                }
                val temp = File(f.parentFile, f.name + ".tmp")
                temp.writeText(array.toString())
                if (!temp.renameTo(f)) {
                    f.delete()
                    temp.renameTo(f)
                }
            }
        }, "search-songs-save").start()
    }

    /**
     * The song a stream address (or a queue placeholder, see [LazySong]) belongs to. A placeholder is looked up in the
     * lazy registry first, which is not limited to the latest 400 songs like the one of resolved streams: a queued
     * playlist can hold thousands of them. The saved registry still answers for one from an earlier run.
     */
    fun find(url: String?): SearchSongInfo? = url?.let { LazySong.infoOf(it) ?: byUrl[keyOf(it)] }

    /** The artist line shown for a search result (same choice as the result cards). */
    fun artistOf(item: EmbyItem): String? = com.rosenii.player.ui.siteArtistOf(item)
}

/** A song of a search as a favorite / playlist entry. */
fun SearchSongInfo.toFavoriteItem(): FavoriteItem = FavoriteItem(
    kind = FavoriteKind.NetworkSong,
    name = title,
    target = itemId,
    thumbnailUri = coverUrl,
    siteKey = siteKey,
    artist = artist,
    extra = extra,
)
