package com.rosenii.player.network

import java.util.concurrent.LinkedBlockingQueue
import okhttp3.Response
import okhttp3.Callback
import okhttp3.Call
import android.util.Base64
import android.util.Log
import com.rosenii.player.AppLog
import com.whl.quickjs.android.QuickJSLoader
import com.whl.quickjs.wrapper.JSCallFunction
import com.whl.quickjs.wrapper.QuickJSContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.Json
import okhttp3.MediaType.Companion.toMediaTypeOrNull
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.io.IOException
import java.security.MessageDigest
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import java.security.SecureRandom


/**
 * Runs MusicFree plugin scripts in QuickJS. A plugin is a CommonJS module (`module.exports = { platform, search,
 * getMediaSource, ... }`) written for React Native, so the few node / RN modules such scripts commonly import are
 * provided here: axios (through OkHttp) and a minimal Buffer in [PRELUDE]; crypto-js, qs, he, dayjs, big-integer,
 * cheerio and URL are the real libraries, bundled in resources/musicfree and loaded on first use. Anything else
 * (webdav, ...) loads as a stub that fails with a clear message only when the plugin actually calls it.
 *
 * Every call runs in a fresh engine, bound to the thread that created it. HTTP requests are enqueued on OkHttp, so
 * those of one plugin run side by side; their answers are queued and handed to the script on the engine's thread.
 * The engine runs the pending promise jobs after each evaluate, so async/await works.
 */
object MusicPluginEngine {
    private const val SEARCH_TIMEOUT_MS = 30_000L
    /** Importing a shared playlist walks every page of it inside the plugin, so it gets longer than a search. */
    private const val IMPORT_TIMEOUT_MS = 60_000L
    private const val RESOLVE_TIMEOUT_MS = 30_000L
    private const val ARTIST_LOOKUP_TIMEOUT_MS = 20_000L
    private const val LYRIC_TIMEOUT_MS = 20_000L

    /** Largest HTTP answer a plugin gets (as text). */
    private const val MAX_BODY_BYTES = 8L * 1024 * 1024
    /**
     * Largest part of a binary (`responseType: 'arraybuffer'`) answer to a `Range` request that a plugin gets. Plugins
     * probe a stream's first bytes this way (file magic, size); a server that ignores `Range` and starts sending the
     * whole file is cut off here instead of being downloaded or failing the probe.
     */
    private const val MAX_RANGE_BODY_BYTES = 256L * 1024
    private const val MAX_TRACE_CHARS = 9_000
    /** A downloaded plugin script is reused from disk for this long. */
    private const val SCRIPT_CACHE_MS = 24L * 60 * 60 * 1000
    private const val USER_AGENT = "Mozilla/5.0 (Linux; Android 14; Pixel 8) AppleWebKit/537.36 " +
        "(KHTML, like Gecko) Chrome/126.0.0.0 Mobile Safari/537.36"

    private val scripts = ConcurrentHashMap<String, String>()

    /** Where downloaded plugin scripts are kept between runs (set by the application); null = memory only. */
    @Volatile
    var cacheDir: java.io.File? = null

    private val nativeLibrary by lazy { QuickJSLoader.init() }

    /** One page of a plugin's search; [isEnd] is the plugin saying there is no further page. */
    data class SearchPage(val songs: List<AudioSong>, val isEnd: Boolean)

    /**
     * Runs one call of the client shared with iOS on the plugin of [source]. This object only supplies the engine
     * ([runtime]) and the script.
     */
    private suspend fun <T> shared(
        source: AudioSource,
        timeoutMs: Long,
        trace: StringBuilder? = null,
        block: suspend (MusicFreeClient, MusicFreeClient.Source) -> T,
    ): T {
        val script = withContext(Dispatchers.IO) { scriptOf(source) }
        val client = MusicFreeClient(runtime(timeoutMs, trace)) { download(it.trim()) }
        return try {
            block(client, MusicFreeClient.Source(source.key, script))
        } catch (e: IllegalStateException) {
            // CancellationException is an IllegalStateException too.
            if (e is CancellationException) throw e
            throw MusicPluginException(e.message ?: "插件执行失败")
        } catch (e: IllegalArgumentException) {
            throw MusicPluginException("插件返回的数据无效")
        }
    }

    private fun runtime(timeoutMs: Long, trace: StringBuilder?) = MusicFreeRuntime { script, method, args ->
        val job = currentCoroutineContext()[Job]
        withContext(Dispatchers.IO) {
            val call = MusicFreeInvocation.call(method, args)
            Json.parseToJsonElement(runGuarded(script, call, timeoutMs, trace) { job?.isActive != false })
        }
    }

    private fun itemOf(raw: String): JsonObject =
        runCatching { Json.parseToJsonElement(raw) as? JsonObject }.getOrNull() ?: JsonObject(emptyMap())

    /** Searches page [page] (1-based) of [source] for [query]; throws [MusicPluginException] with a readable reason when the plugin cannot. */
    suspend fun search(source: AudioSource, query: String, page: Int = 1): SearchPage {
        val found = shared(source, SEARCH_TIMEOUT_MS) { client, plugin -> client.search(plugin, query, page) }
        return SearchPage(found.audioSongs(source), found.end)
    }

    /** Runs a browsing call of the catalog shared with iOS on the plugin of [source]. */
    private suspend fun <T> catalog(
        source: AudioSource,
        timeoutMs: Long = SEARCH_TIMEOUT_MS,
        block: suspend (MusicFreeCatalog) -> T,
    ): T {
        val script = withContext(Dispatchers.IO) { scriptOf(source) }
        return try {
            withContext(Dispatchers.Default) { block(MusicFreeCatalog(runtime(timeoutMs, null), script)) }
        } catch (e: IllegalStateException) {
            if (e is CancellationException) throw e
            throw MusicPluginException(e.message ?: "插件执行失败")
        } catch (e: IllegalArgumentException) {
            throw MusicPluginException("插件返回的数据无效")
        }
    }

    /** The plugin's charts (`getTopLists`), group after group; null when it has none. */
    suspend fun topLists(source: AudioSource): List<PluginSheet>? =
        catalog(source) { it.topLists() }?.map { sheetOf(source, it, isTopList = true) }

    /** The first page of recommended playlists under the default tag (as MusicFree asks); null when unsupported. */
    suspend fun recommendSheets(source: AudioSource): List<PluginSheet>? =
        catalog(source) { it.recommendSheets() }?.map { sheetOf(source, it) }

    /**
     * The songs of a shared playlist link, read by the plugin's `importMusicSheet` (MusicFree's own way to import a
     * playlist from its platform). Null when the plugin cannot import playlists; empty when the link is not one of its
     * platform's or the playlist has no songs.
     */
    suspend fun importSheet(source: AudioSource, urlLike: String): List<AudioSong>? =
        catalog(source, IMPORT_TIMEOUT_MS) { it.importSheet(urlLike) }?.let { songsOf(source, it) }

    /** The tags the plugin sorts its recommended playlists by (pinned ones first, then each group); null when it has none. */
    suspend fun recommendTags(source: AudioSource): List<PluginTag>? = catalog(source) { it.recommendTags() }

    /** The first page of the recommended playlists under [tag]. */
    suspend fun recommendSheetsByTag(source: AudioSource, tag: PluginTag): List<PluginSheet>? =
        catalog(source) { it.recommendSheets(tag.raw) }?.map { sheetOf(source, it) }

    /** Page [page] (1-based) of the songs of a chart or playlist. */
    suspend fun sheetSongs(sheet: PluginSheet, page: Int): SearchPage {
        if (sheet.isArtist) return artistSongs(sheet, page)
        if (sheet.isAlbum) return albumSongs(sheet, page)
        val found = catalog(sheet.source) { it.sheetSongs(sheet.raw, sheet.isTopList, page) }
            ?: throw MusicPluginException("插件不支持查看歌曲列表")
        return SearchPage(songsOf(sheet.source, found.items), found.isEnd)
    }


    private val artistGate = kotlinx.coroutines.sync.Semaphore(3)
    private val artistCache = java.util.concurrent.ConcurrentHashMap<String, PluginSheet>()

    /** A preset artist already looked up in [source] (see [presetArtist]); null before that. */
    fun cachedArtist(source: AudioSource, name: String): PluginSheet? = artistCache["${source.key}|$name"]

    /**
     * The preset artist [name] in [source]: the plugin's own artist (avatar, id) when its artist search finds one,
     * else a name-only artist whose songs come from a song search. Looked up three at a time and remembered.
     */
    suspend fun presetArtist(source: AudioSource, name: String): PluginSheet {
        val key = "${source.key}|$name"
        artistCache[key]?.let { return it }
        val found = artistGate.withPermit {
            kotlinx.coroutines.withTimeoutOrNull(ARTIST_LOOKUP_TIMEOUT_MS) { findArtist(source, name) }
        }
        if (found == null) return namedArtist(source, name)
        if (found.raw.isNotBlank()) artistCache[key] = found
        return found
    }

    /** [names] as artists of [source], in the given order ([presetArtist] for each). */
    suspend fun presetArtists(source: AudioSource, names: List<String>): List<PluginSheet> =
        kotlinx.coroutines.coroutineScope { names.map { async { presetArtist(source, it) } }.awaitAll() }
            .distinctBy { it.id }

    /** The artist [name] of a [source] song as a page to open: the plugin's own artist when it finds one, else a name-only artist. */
    suspend fun artistSheet(source: AudioSource, name: String): PluginSheet =
        kotlinx.coroutines.withTimeoutOrNull(ARTIST_LOOKUP_TIMEOUT_MS) { findArtist(source, name) } ?: namedArtist(source, name)

    /** The first of the artist names in a song's artist text (\"A、B\" → \"A\"); null when blank. */
    fun firstArtistName(artist: String?): String? = artistNames(artist).firstOrNull()

    /** Every artist name of a song's artist text. */
    fun artistNamesOf(artist: String?): List<String> = artistNames(artist)

    private fun artistNames(artist: String?): List<String> = pluginArtistNames(artist)

    /** A name-only artist page, available at once; the page itself looks up the plugin's own artist afterwards ([artistSheet]). */
    fun namedArtistSheet(source: AudioSource, name: String): PluginSheet = namedArtist(source, name)

    private fun namedArtist(source: AudioSource, name: String) = PluginSheet(
        source = source, id = name, title = name, group = "", author = null, coverUrl = null,
        playCount = 0L, isTopList = false, raw = "", isArtist = true,
    )

    /** The plugin's artist search for [name]; the matching artist, else the first artist item; a name-only artist when none. */
    private suspend fun findArtist(source: AudioSource, name: String): PluginSheet {
        val found = try {
            catalog(source) { it.findArtist(name) }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            null
        } ?: return namedArtist(source, name)
        return sheetOf(source, found).copy(isArtist = true)
    }

    /**
     * The album [title] of a [source] song as a page to open, found with the plugin's album search (the song itself
     * only carries the album's name); null when the plugin cannot search albums or has no such album.
     */
    suspend fun albumSheet(source: AudioSource, title: String, artist: String?): PluginSheet? =
        kotlinx.coroutines.withTimeoutOrNull(ARTIST_LOOKUP_TIMEOUT_MS) {
            catalog(source) { it.findAlbum(title, artist) }?.let { sheetOf(source, it).copy(isAlbum = true) }
        }

    /** One page of an album's songs (`getAlbumInfo`). */
    private suspend fun albumSongs(sheet: PluginSheet, page: Int): SearchPage {
        val found = catalog(sheet.source) { it.albumSongs(sheet.raw, page) }
            ?: throw MusicPluginException("插件不支持查看专辑")
        return SearchPage(songsOf(sheet.source, found.items), found.isEnd)
    }

    /** One page of an artist's songs: `getArtistWorks` when the plugin has it and knows the artist, else a song search of the name. */
    private suspend fun artistSongs(sheet: PluginSheet, page: Int): SearchPage {
        if (sheet.raw.isNotBlank()) {
            val works = catalog(sheet.source) { it.artistWorks(sheet.raw, page) }
            if (works != null) return SearchPage(songsOf(sheet.source, works.items), works.isEnd)
        }
        val found = search(sheet.source, sheet.title, page)
        val own = found.songs.filter { song -> artistNames(song.artist).any { it.equals(sheet.title, ignoreCase = true) } }
        return SearchPage(own.ifEmpty { found.songs }, found.isEnd)
    }

    private fun sheetOf(source: AudioSource, item: PluginSheetItem, isTopList: Boolean = false) = PluginSheet(
        source = source,
        id = item.id,
        title = item.title,
        group = item.group,
        author = item.author,
        coverUrl = item.coverUrl,
        playCount = item.playCount,
        isTopList = isTopList,
        raw = item.raw,
        worksNum = item.worksNum,
    )

    private fun songsOf(source: AudioSource, items: List<kotlinx.serialization.json.JsonObject>): List<AudioSong> =
        items.mapNotNull { audioSongOf(source, it) }.distinctBy { it.id }

    /** Quality levels a MusicFree plugin understands, lowest to highest. */
    val QUALITY_LEVELS = listOf("low", "standard", "high", "super", "lossless")

    /**
     * The levels tried in order: just [quality] when the user switched one song to a level, else the default level
     * ([preferred], from Settings) first and the nearest other levels as fallbacks.
     */
    private fun qualityOrder(quality: String?, preferred: String): List<String> =
        if (quality != null && quality in QUALITY_LEVELS) listOf(quality) else NetMusicQuality.fallbackOrder(preferred).toList()

    /**
     * Resolves the stream of [song] (at [quality] when given); null when the plugin has none for it.
     *
     * A song imported from a platform playlist only carries the platform's plain id, while an aggregating plugin
     * (netease-source and the like) plays the items of its own search, which hold more (`_src`, ...). When such a
     * bare item cannot be resolved, the song is searched in the same plugin by name and artist, and the search hit
     * (a real plugin item) is resolved instead.
     */
    suspend fun resolve(
        song: AudioSong,
        quality: String? = null,
        preferred: String = "standard",
        /** Also search by title when the stored item already has a plugin shape (used when switching sources). */
        forceSearch: Boolean = false,
    ): PluginMedia? {
        var failure: MusicPluginException? = null
        val direct = try {
            resolveItem(song, quality, preferred)
        } catch (e: MusicPluginException) {
            failure = e
            null
        }
        if (direct != null) return direct
        val hit = if (!forceSearch && hasPluginShape(song)) null else findPluginItem(song)
        if (hit == null) {
            failure?.let { throw it }
            return null
        }
        AppLog.playback("音源取链：《${song.title}》的条目缺少插件信息，改用搜索结果", "${song.source.name}: ${song.id} -> ${hit.id}")
        return resolveItem(hit, quality, preferred)
    }

    /** True when the song's item has what an aggregating plugin keeps (`_src`), i.e. came from the plugin itself. */
    private fun hasPluginShape(song: AudioSong): Boolean =
        runCatching { JSONObject(song.raw).has("_src") }.getOrDefault(false)

    private fun normName(text: String?): String =
        text.orEmpty().lowercase().filter { it.isLetterOrDigit() }

    /** The plugin's own search hit for [song] (same title, a matching artist and length), or null. */
    private suspend fun findPluginItem(song: AudioSong): AudioSong? {
        val title = normName(song.title)
        if (title.isEmpty()) return null
        val artists = artistNames(song.artist).map(::normName).filter { it.isNotEmpty() }
        val queries = listOf(
            listOfNotNull(song.title, artistNames(song.artist).firstOrNull()).joinToString(" "),
            song.title,
        ).distinct()
        for (query in queries) {
            val songs = try {
                search(song.source, query, 1).songs
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                continue
            }
            val sameTitle = songs.filter { normName(it.title) == title }
            val ranked = sameTitle.sortedBy { hit ->
                val hitArtists = artistNames(hit.artist).map(::normName)
                val artistScore = if (artists.isEmpty() || hitArtists.any { h -> artists.any { a -> a in h || h in a } }) 0 else 2
                val durationScore = if (song.durationMs > 0 && hit.durationMs > 0 &&
                    kotlin.math.abs(song.durationMs - hit.durationMs) > 5_000
                ) 1 else 0
                artistScore + durationScore
            }
            val best = ranked.firstOrNull() ?: continue
            // A hit whose artist does not match at all is another song of the same name.
            val hitArtists = artistNames(best.artist).map(::normName)
            if (artists.isNotEmpty() && hitArtists.isNotEmpty() &&
                hitArtists.none { h -> artists.any { a -> a in h || h in a } }
            ) continue
            return best
        }
        return null
    }

    private suspend fun resolveItem(song: AudioSong, quality: String?, preferred: String): PluginMedia? {
        val trace = StringBuilder()
        val media = try {
            shared(song.source, RESOLVE_TIMEOUT_MS, trace) { client, plugin ->
                client.media(plugin, itemOf(song.raw), qualityOrder(quality, preferred))
            }
        } catch (e: MusicPluginException) {
            AppLog.playback("音源取链失败：${song.source.name}《${song.title}》", "${e.message}\n$trace")
            throw e
        }
        if (media == null) AppLog.playback("音源没有返回链接：${song.source.name}《${song.title}》", trace.toString())
        return media
    }

    /**
     * The lyrics a plugin has for the song whose own item is [raw] (the plugin's `getLyric`): LRC text, or null when
     * the plugin has no lyrics for it. A plugin without `getLyric` may still hand lyrics along on the item itself
     * (`rawLrc`, or `lrc` as text or as an address). A failing plugin is "no lyrics", never an error for the player.
     */
    suspend fun lyric(source: AudioSource, raw: String): String? =
        shared(source, LYRIC_TIMEOUT_MS) { client, plugin -> client.lyric(plugin, itemOf(raw)) }

    /**
     * One page (1-based) of the comments of the song whose own item is [raw] (the plugin's `getMusicComments`);
     * null when the plugin has no comments feature. A failing plugin throws [MusicPluginException]-style errors to the caller.
     */
    suspend fun comments(source: AudioSource, raw: String, page: Int): CommentPage? =
        catalog(source) { it.comments(raw, page) }

    /**
     * The cover address a plugin knows for the song whose own item is [raw] (its `getMusicInfo`), for songs whose
     * search result carried none; null when it has none.
     */
    suspend fun artwork(source: AudioSource, raw: String): String? = try {
        shared(source, LYRIC_TIMEOUT_MS) { client, plugin -> client.artwork(plugin, itemOf(raw)) }
    } catch (e: CancellationException) {
        throw e
    } catch (_: Exception) {
        null
    }

    /** [SearchSongInfo.siteKey] / favorite site key of a song of [source]: tells it apart from the VOD sites' bind keys. */
    fun siteKeyOf(source: AudioSource): String = audioSiteKeyOf(source)

    /** True for the site key of a music source's song (see [siteKeyOf]). */
    fun isAudioSiteKey(siteKey: String): Boolean = isMusicAudioSiteKey(siteKey)

    /** The source a [siteKeyOf] key points at, among the enabled ones; null when it was removed or switched off. */
    fun sourceOf(siteKey: String, sources: List<AudioSource>): AudioSource? = musicAudioSourceOf(siteKey, sources)

    /** Rebuilds a favorited song: from the plugin's own item when it was kept, else from what a favorite shows. */
    fun songFromFavorite(source: AudioSource, id: String, title: String, artist: String?, coverUrl: String?, extra: String): AudioSong {
        val bare = buildJsonObject {
            put("id", id)
            put("title", title)
        }
        val item = runCatching { Json.parseToJsonElement(extra) as? JsonObject }.getOrNull()
            ?: buildJsonObject {
                put("id", id)
                put("title", title)
                artist?.let { put("artist", it) }
                coverUrl?.let { put("artwork", it) }
            }
        return audioSongOf(source, item) ?: audioSongOf(source, bare)!!
    }

    data class ResolvedFavorite(val source: AudioSource, val media: PluginMedia)

    /**
     * Resolves a playlist / favorite song without binding it to one music source: the source encoded in [siteKey]
     * (the imported platform's preferred source) is tried first; when it was removed, disabled or fails, the other
     * enabled sources are searched by title / artist. [siteKey] itself is left unchanged so the song's cache key and
     * playlist identity stay stable.
     */
    suspend fun resolveFavorite(
        siteKey: String,
        itemId: String,
        title: String,
        artist: String?,
        coverUrl: String?,
        extra: String,
        sources: List<AudioSource>,
        quality: String? = null,
        preferred: String = "standard",
    ): ResolvedFavorite? {
        if (sources.isEmpty()) return null
        val preferredKey = if (isMusicAudioSiteKey(siteKey)) siteKey.removePrefix(AUDIO_SITE_PREFIX) else ""
        val ordered = buildList {
            sources.firstOrNull { it.key == preferredKey }?.let(::add)
            sources.filterTo(this) { it.key != preferredKey }
        }
        var lastFailure: Exception? = null
        for (source in ordered) {
            val song = songFromFavorite(source, itemId, title, artist, coverUrl, extra)
            try {
                val media = resolve(song, quality, preferred, forceSearch = source.key != preferredKey)
                if (media != null) return ResolvedFavorite(source, media)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                lastFailure = e
            }
        }
        lastFailure?.let { throw it }
        return null
    }

    /** The plugin's script: downloaded once per address (kept in memory), or the pasted text of its subscription. */
    private suspend fun scriptOf(source: AudioSource): String {
        val url = source.plugin.url
        val key = url.ifBlank { source.key }
        scripts[key]?.let { return it }
        if (url.isBlank()) {
            val text = source.subscriptionAddress
            if (text.isBlank()) throw MusicPluginException("插件脚本为空")
            scripts[key] = text
            return text
        }
        // A script downloaded earlier is read from disk: no network round trip before every first search.
        val file = cacheDir?.let { java.io.File(it, "plugin-" + hashOf(url) + ".js") }
        val cached = withContext(Dispatchers.IO) {
            runCatching { file?.takeIf { it.isFile && it.length() > 0 }?.let { it to it.readText() } }.getOrNull()
        }
        if (cached != null && System.currentTimeMillis() - cached.first.lastModified() < SCRIPT_CACHE_MS) {
            scripts[key] = cached.second
            return cached.second
        }
        val text = try {
            download(url)
        } catch (e: MusicPluginException) {
            // Offline or the host is down: an older copy still works.
            if (cached != null) cached.second else throw e
        }
        if (text.isBlank()) throw MusicPluginException("插件脚本为空")
        if (text !== cached?.second) {
            withContext(Dispatchers.IO) { runCatching { file?.writeText(text) } }
        }
        scripts[key] = text
        return text
    }

    private fun hashOf(text: String): String =
        MessageDigest.getInstance("SHA-1").digest(text.toByteArray()).joinToString("") { "%02x".format(it) }

    private suspend fun download(url: String): String {
        try {
            val client = HttpClients.forPin("").newBuilder().callTimeout(20, TimeUnit.SECONDS).build()
            return client.newCall(Request.Builder().url(url).header("User-Agent", USER_AGENT).build()).fetch { response ->
                if (!response.isSuccessful) throw MusicPluginException("下载插件失败（HTTP ${response.code}）")
                response.body?.string().orEmpty()
            }
        } catch (e: MusicPluginException) {
            throw e
        } catch (e: IOException) {
            throw MusicPluginException("下载插件失败：${e.message.orEmpty()}")
        } catch (e: IllegalArgumentException) {
            throw MusicPluginException("插件地址无效")
        }
    }

    /** [run], with running out of memory (a plugin that builds or fetches something huge) turned into a plain failure. */
    private fun runGuarded(
        script: String,
        call: String,
        timeoutMs: Long,
        trace: StringBuilder? = null,
        alive: () -> Boolean,
    ): String =
        try {
            run(script, call, timeoutMs, trace, alive)
        } catch (e: OutOfMemoryError) {
            throw MusicPluginException("插件占用内存过大")
        }

    /**
     * Loads [script] as the plugin, runs [call] (which ends in `done(value)` / `fail(error)`) and returns the
     * JSON that `done` was given. Throws [MusicPluginException] when the script fails or does not answer in time.
     */
    private fun run(script: String, call: String, timeoutMs: Long, trace: StringBuilder?, alive: () -> Boolean): String {
        val deadline = System.currentTimeMillis() + timeoutMs
        val host = Host(deadline, trace)
        nativeLibrary
        val engine = QuickJSContext.create()
        try {
            engine.globalObject.setProperty(
                "__hostCall",
                JSCallFunction { args -> host.call(args[0].toString(), args[1].toString(), args[2].toString()) },
            )
            engine.evaluate(PRELUDE, "prelude.js")
            try {
                engine.evaluate(
                    MusicFreeBridge.wrap(script),
                    "plugin.js",
                )
            } catch (e: Exception) {
                val message = e.message ?: e.toString()
                // A stray rejection while loading leaves the plugin itself loaded (see Host.tolerate).
                if ("UnhandledPromiseRejectionException" !in message) {
                    throw MusicPluginException("插件加载失败：" + message.take(200))
                }
            }
            try {
                engine.evaluate(call, "call.js")
            } catch (e: Exception) {
                host.tolerate(e)
            }
            // Promise jobs already ran inside evaluate. Until the plugin has answered, wait for finished requests
            // and due timers, and run what they unblock.
            while (host.payload == null && host.error == null) {
                if (!alive()) throw CancellationException()
                if (System.currentTimeMillis() > deadline) throw MusicPluginException("插件没有响应（超时）")
                val finished = host.finished.poll(10, TimeUnit.MILLISECONDS)
                try {
                    if (finished != null) engine.evaluate("__httpDone($finished);", "http.js")
                    engine.evaluate("__drain();", "drain.js")
                } catch (e: Exception) {
                    host.tolerate(e)
                }
            }
            host.error?.let { throw MusicPluginException(it.take(200)) }
            return host.payload ?: "null"
        } finally {
            host.cancelRequests()
            engine.destroy()
        }
    }

    /** The app's side of the `host` object the scripts talk to. */
    private class Host(private val deadline: Long, private val trace: StringBuilder?) {
        /** Ids of requests whose answer waits in [answers]; filled by OkHttp's threads. */
        val finished = LinkedBlockingQueue<Int>()
        private val answers = ConcurrentHashMap<Int, String>()
        private val calls = ConcurrentHashMap<Int, Call>()
        private var lastId = 0

        fun cancelRequests() {
            calls.values.forEach { it.cancel() }
            calls.clear()
        }

        private fun answer(id: Int, json: String) {
            calls.remove(id)
            answers[id] = json
            finished.offer(id)
        }

        private fun failureJson(e: Exception): String = JSONObject().put("error", e.message ?: e.toString()).toString()

        @Volatile var payload: String? = null
        @Volatile var error: String? = null

        /**
         * The engine throws for any promise rejection nobody handled, also one the plugin merely fired and forgot.
         * Such a stray one is ignored (the call goes on, or already has its answer); other errors fail the call.
         */
        fun tolerate(e: Exception) {
            val message = e.message ?: e.toString()
            if (payload != null || error != null || "UnhandledPromiseRejectionException" in message) {
                Log.d("MusicPlugin", message)
                // Swallowed on purpose, but the reason a call failed may be in here: keep it in the failure trace.
                if (payload == null && error == null) note("引擎异常(已忽略): ${message.take(160)}")
                return
            }
            throw MusicPluginException("插件执行失败：" + message.take(200))
        }

        fun call(op: String, a: String, b: String): String = try {
            when (op) {
                "log" -> { Log.d("MusicPlugin", a); note(a); "" }
                "module" -> moduleSource(a)
                "random" -> hex(ByteArray(a.toInt().coerceIn(0, 65_536)).also(SecureRandom()::nextBytes))
                "done" -> { payload = a; "" }
                "fail" -> { error = a.ifBlank { "未知错误" }; "" }
                "http" -> send(a)
                "take" -> answers.remove(a.toInt()).orEmpty()
                "utf8hex" -> hex(a.toByteArray(Charsets.UTF_8))
                "hex2utf8" -> String(unhex(a), Charsets.UTF_8)
                "hex2b64" -> Base64.encodeToString(unhex(a), Base64.NO_WRAP)
                "b642hex" -> hex(Base64.decode(a, Base64.DEFAULT))
                else -> ""
            }
        } catch (e: Exception) {
            ""
        }

        @Synchronized
        private fun note(line: String) {
            val out = trace ?: return
            if (out.length < MAX_TRACE_CHARS) out.appendLine(line.take(200))
        }

        /** The source of a bundled library (resources/musicfree); empty when there is none of that name. */
        private fun moduleSource(name: String): String =
            MusicPluginEngine::class.java.classLoader?.getResourceAsStream("musicfree/$name.js")
                ?.bufferedReader()?.use { it.readText() }.orEmpty()

        /** Starts a request and returns its id; every outcome, also a bad request, arrives through [finished]. */
        private fun send(requestJson: String): String {
            val id = ++lastId
            try {
                start(id, requestJson)
            } catch (e: Exception) {
                note("请求未发出：${e.message ?: e}")
                answer(id, failureJson(e))
            }
            return id.toString()
        }

        private fun start(id: Int, requestJson: String) {
            val req = JSONObject(requestJson)
            val method = req.optString("method", "GET").uppercase()
            val remaining = (deadline - System.currentTimeMillis()).coerceAtLeast(1L)
            val timeout = req.optLong("timeout", 15_000L).coerceIn(1_000L, 30_000L).coerceAtMost(remaining)
            val builder = Request.Builder().url(req.getString("url"))
            var contentType: String? = null
            var hasUserAgent = false
            req.optJSONObject("headers")?.let { h ->
                h.keys().forEach { name ->
                    val value = h.opt(name)?.toString() ?: return@forEach
                    if (name.equals("content-type", ignoreCase = true)) contentType = value
                    if (name.equals("user-agent", ignoreCase = true)) hasUserAgent = true
                    builder.header(name, value)
                }
            }
            if (!hasUserAgent) builder.header("User-Agent", USER_AGENT)
            val binary = req.optBoolean("binary", false)
            val ranged = req.optJSONObject("headers")?.keys()?.asSequence()?.any { it.equals("range", ignoreCase = true) } == true
            val body = if (req.isNull("body")) null else req.optString("body")
            val requestBody = when {
                method == "GET" || method == "HEAD" -> null
                else -> (body ?: "").toRequestBody(contentType?.toMediaTypeOrNull())
            }
            builder.method(method, requestBody)
            // `maxRedirects: 0` / fetch's `redirect: 'manual'`: the plugin wants the 3xx itself, to read `location`.
            val follow = req.optBoolean("follow", true)
            val client = HttpClients.forPin("").newBuilder().callTimeout(timeout, TimeUnit.MILLISECONDS)
                .followRedirects(follow).followSslRedirects(follow).build()
            val label = "$method ${builder.build().url.let { "${it.host}${it.encodedPath}" }}"
            note("→ $label")
            val call = client.newCall(builder.build())
            calls[id] = call
            call.enqueue(
                object : Callback {
                    override fun onFailure(call: Call, e: IOException) {
                        note("$label → ${e.message}")
                        answer(id, failureJson(e))
                    }

                    override fun onResponse(call: Call, response: Response) {
                        note("$label → HTTP ${response.code}")
                        val json = try {
                            response.use { responseJson(it, binary, ranged) }
                        } catch (e: Exception) {
                            failureJson(e)
                        } catch (e: OutOfMemoryError) {
                            JSONObject().put("error", "响应数据过大").toString()
                        }
                        answer(id, json)
                    }
                },
            )
        }

        private fun responseJson(response: Response, binary: Boolean, ranged: Boolean): String {
            val headers = JSONObject()
            for (name in response.headers.names()) headers.put(name.lowercase(), response.headers.values(name).joinToString(", "))
            val answer = JSONObject()
                .put("status", response.code)
                .put("url", response.request.url.toString())
                .put("headers", headers)
            // `responseType: 'arraybuffer'`: the bytes themselves (Base64), not text: decoding a media file's first
            // bytes as UTF-8 destroys them, and the plugins' file-type checks (ID3 / fLaC / MPEG frame) read them.
            if (binary) answer.put("bodyB64", readBytesCapped(response, ranged)) else answer.put("body", readCapped(response))
            return answer.toString()
        }

        /**
         * The body's bytes as Base64. An answer to a `Range` request is cut at [MAX_RANGE_BODY_BYTES] (see there); any
         * other answer is capped like [readCapped].
         */
        private fun readBytesCapped(response: Response, ranged: Boolean): String {
            val body = response.body ?: return ""
            val limit = if (ranged) MAX_RANGE_BODY_BYTES else MAX_BODY_BYTES
            if (!ranged && body.contentLength() > MAX_BODY_BYTES) throw IOException("响应数据过大")
            val source = body.source()
            source.request(limit + 1)
            if (!ranged && source.buffer.size > MAX_BODY_BYTES) throw IOException("响应数据过大")
            val bytes = source.buffer.readByteArray(minOf(source.buffer.size, limit))
            return Base64.encodeToString(bytes, Base64.NO_WRAP)
        }

        /**
         * The body as text, at most [MAX_BODY_BYTES]: it is copied into a JSON string and again into the script, so a
         * huge answer (a media file, a mislinked page) would use several times its size in memory and end in an
         * OutOfMemoryError. Such an answer fails the request instead.
         */
        private fun readCapped(response: Response): String {
            val body = response.body ?: return ""
            if (body.contentLength() > MAX_BODY_BYTES) throw IOException("响应数据过大")
            val source = body.source()
            source.request(MAX_BODY_BYTES + 1)
            if (source.buffer.size > MAX_BODY_BYTES) throw IOException("响应数据过大")
            return body.string()
        }

        private fun hex(bytes: ByteArray): String {
            val sb = StringBuilder(bytes.size * 2)
            for (b in bytes) {
                val v = b.toInt() and 0xff
                sb.append("0123456789abcdef"[v shr 4]).append("0123456789abcdef"[v and 15])
            }
            return sb.toString()
        }

        private fun unhex(text: String): ByteArray {
            val clean = text.trim()
            if (clean.length % 2 != 0) return ByteArray(0)
            return ByteArray(clean.length / 2) { i -> clean.substring(i * 2, i * 2 + 2).toInt(16).toByte() }
        }
    }

    private val PRELUDE = MusicFreeBridge.PRELUDE
}


/** Android side of the shared [MusicCatalog] API. */
object AndroidMusicCatalogApi : MusicCatalogApi {
    override suspend fun search(source: AudioSource, query: String, page: Int): CatalogPage {
        val found = MusicPluginEngine.search(source, query, page)
        return CatalogPage(found.songs, found.isEnd)
    }

    override suspend fun topLists(source: AudioSource): List<PluginSheet>? = MusicPluginEngine.topLists(source)
    override suspend fun recommendSheets(source: AudioSource): List<PluginSheet>? = MusicPluginEngine.recommendSheets(source)

    override suspend fun recommendTags(source: AudioSource): List<PluginTag>? =
        MusicPluginEngine.recommendTags(source)

    override suspend fun recommendSheetsByTag(source: AudioSource, tag: PluginTag): List<PluginSheet>? =
        MusicPluginEngine.recommendSheetsByTag(source, tag)

    override suspend fun sheetSongs(sheet: PluginSheet, page: Int): CatalogPage {
        val found = MusicPluginEngine.sheetSongs(sheet, page)
        return CatalogPage(found.songs, found.isEnd)
    }

    override suspend fun artistSheet(source: AudioSource, name: String): PluginSheet =
        MusicPluginEngine.artistSheet(source, name)

    override suspend fun presetArtist(source: AudioSource, name: String): PluginSheet =
        MusicPluginEngine.presetArtist(source, name)

    override suspend fun presetArtists(source: AudioSource, names: List<String>): List<PluginSheet> =
        MusicPluginEngine.presetArtists(source, names)

    override fun cachedArtist(source: AudioSource, name: String): PluginSheet? =
        MusicPluginEngine.cachedArtist(source, name)

    override suspend fun albumSheet(source: AudioSource, title: String, artist: String?): PluginSheet? =
        MusicPluginEngine.albumSheet(source, title, artist)

    override fun namedArtistSheet(source: AudioSource, name: String): PluginSheet =
        MusicPluginEngine.namedArtistSheet(source, name)
}
