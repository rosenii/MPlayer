@file:OptIn(UnstableApi::class)

package com.rosenii.player.network

import android.content.Context
import android.net.Uri
import androidx.media3.common.C
import androidx.media3.common.util.UnstableApi
import androidx.media3.database.StandaloneDatabaseProvider
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.TransferListener
import androidx.media3.datasource.cache.Cache
import androidx.media3.datasource.cache.CacheDataSource
import androidx.media3.datasource.cache.CacheEvictor
import androidx.media3.datasource.cache.CacheSpan
import androidx.media3.datasource.cache.ContentMetadata
import androidx.media3.datasource.cache.SimpleCache
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.security.MessageDigest
import java.util.TreeSet

/**
 * Disk cache for songs streamed from the network (Settings → Music playback → Network music cache). Only
 * http(s) songs the player marked as music are cached (see [EXTRA] and [keyFor]); videos and local files never are.
 * The size limit can be changed while the app runs: the least recently played songs are dropped first.
 *
 * A song of a music source (MusicFree plugin) is keyed by what it is (source, song id, quality level: [songKey]), never
 * by its stream address: a plugin hands out a different host / path / signature on every resolve, so an address-based
 * key never hit on a replay. Its lyrics, its cover and the address it last resolved to are kept next to the audio
 * ([readLyrics], [readCover], [cachedStream]) and are dropped together with it, so a cached song replays complete
 * (and without asking its plugin again) even offline.
 */
object NetworkMusicCache {
    const val PREF_MB = "net_music_cache_mb"

    /** Extra of a queue item's request metadata that marks it as a network song. */
    const val EXTRA = "net_music"

    private const val KEY_PREFIX = "netmusic:"
    private const val DIR = "net_music"
    private const val META_DIR = "net_music_meta"
    private const val MAX_META_SONGS = 600
    private const val BYTES_PER_MB = 1024L * 1024L

    /** The choices of Settings, in MB; 0 = no cache. */
    val OPTIONS_MB = listOf(0, 100, 200, 500, 1000)

    private val AUDIO_EXTENSION = Regex("\\.(mp3|m4a|aac|flac|wav|ogg|opus|wma|ape)$", RegexOption.IGNORE_CASE)

    private val evictor = ResizableLruEvictor(0L)

    @Volatile
    private var limitBytes = -1L
    private var cache: SimpleCache? = null

    private fun prefs(context: Context) =
        context.applicationContext.getSharedPreferences("settings", Context.MODE_PRIVATE)

    fun limitMb(context: Context): Int = prefs(context).getInt(PREF_MB, 0).takeIf { it in OPTIONS_MB } ?: 0

    private fun limitBytes(context: Context): Long {
        var value = limitBytes
        if (value < 0L) {
            value = limitMb(context) * BYTES_PER_MB
            limitBytes = value
        }
        return value
    }

    /** Saves and applies a new limit at once: a smaller one drops the oldest songs, "off" empties the cache. */
    fun setLimitMb(context: Context, mb: Int) {
        val app = context.applicationContext
        prefs(app).edit().putInt(PREF_MB, mb).apply()
        val bytes = mb * BYTES_PER_MB
        limitBytes = bytes
        evictor.maxBytes = bytes
        Thread({
            try {
                val c = synchronized(this) { cache }
                when {
                    mb == 0 && c != null -> clear(c)
                    mb == 0 -> File(app.cacheDir, DIR).deleteRecursively()
                    c != null -> evictor.trim(c)
                }
                if (mb == 0) metaDir(app).deleteRecursively()
            } catch (_: Exception) {
            }
        }, "net-music-cache").start()
    }

    private fun clear(c: Cache) {
        for (key in c.keys.toList()) runCatching { c.removeResource(key) }
    }

    private fun metaDir(context: Context) = File(context.applicationContext.cacheDir, META_DIR)

    @Synchronized
    private fun cacheFor(context: Context): SimpleCache {
        cache?.let { return it }
        val app = context.applicationContext
        evictor.maxBytes = limitBytes(app)
        // The extras of a song (lyrics, cover, address) go when its last audio span does.
        evictor.onKeyEmptied = { key -> deleteMeta(app, key) }
        return SimpleCache(File(app.cacheDir, DIR), evictor, StandaloneDatabaseProvider(app)).also { cache = it }
    }

    /** Query parameters that only sign / time-stamp a stream address: they differ on every resolve of the same song. */
    private val VOLATILE_PARAMS = setOf(
        "sign", "signature", "sig", "token", "t", "ts", "time", "timestamp", "expires", "expire", "expiry", "e",
        "auth", "auth_key", "authkey", "nonce", "rand", "random", "_", "hdnts", "wssecret", "wstime", "upsig", "vkey",
        "ossaccesskeyid", "policy",
    )
    private val VOLATILE_PREFIXES = listOf("x-amz-", "x-oss-", "x-goog-")

    private fun isVolatile(name: String): Boolean {
        val n = name.lowercase()
        return n in VOLATILE_PARAMS || VOLATILE_PREFIXES.any { n.startsWith(it) }
    }

    /**
     * The cache key of a network song, or null for anything that is not http(s). A song with an audio extension is
     * keyed by host and path; any other address by host, path and its query without the signing / time-stamp
     * parameters. Either way a changing signature / token does not make it a new song each time it is played.
     */
    fun keyFor(uri: Uri): String? {
        val scheme = uri.scheme?.lowercase()
        if (scheme != "http" && scheme != "https") return null
        val path = uri.encodedPath.orEmpty()
        val base = KEY_PREFIX + scheme + "://" + uri.encodedAuthority + path
        if (AUDIO_EXTENSION.containsMatchIn(path)) return base
        val query = runCatching {
            uri.queryParameterNames
                .filterNot(::isVolatile)
                .sorted()
                .flatMap { name -> uri.getQueryParameters(name).map { "$name=$it" } }
                .joinToString("&")
        }.getOrNull() ?: return KEY_PREFIX + uri.toString()
        return if (query.isEmpty()) base else "$base?$query"
    }

    /**
     * The cache key of a song of a music source: the source, the song and the quality level it was asked for. Stable
     * across plays, unlike the stream address the plugin resolves it to.
     */
    fun songKey(siteKey: String, itemId: String, quality: String): String =
        "${KEY_PREFIX}song:$siteKey:$itemId:$quality"

    /** The "quality" part of the key of a song of a VOD music site (they have a single stream, no levels). */
    const val SITE_QUALITY = "site"

    /**
     * The key a favorite / history song is cached under, from what it is alone (no stream address needed, so it can be
     * looked up offline): a music-source song at [level], a VOD-site song at its only level.
     */
    fun keyForItem(siteKey: String, itemId: String, level: String): String =
        songKey(siteKey, itemId, if (MusicPluginEngine.isAudioSiteKey(siteKey)) level else SITE_QUALITY)

    /**
     * [keyForItem] of [info]; null when the song cannot be identified (no site / id, or a music-source song whose level is
     * unknown): those are keyed by address.
     */
    fun keyForSong(info: SearchSongInfo): String? = when {
        info.siteKey.isBlank() || info.itemId.isBlank() -> null
        MusicPluginEngine.isAudioSiteKey(info.siteKey) -> if (info.quality.isNotEmpty()) songKey(info.siteKey, info.itemId, info.quality) else null
        else -> songKey(info.siteKey, info.itemId, SITE_QUALITY)
    }

    /** The key a stream address is cached under: its song's key when the address belongs to a registered music-source song, else [keyFor]. */
    fun keyForStream(uri: Uri): String? =
        SearchSongs.find(uri.toString())?.let(::keyForSong) ?: keyFor(uri)

    // ---- Extras kept next to the audio: lyrics, cover, last stream address -------------------------

    private fun hashOf(key: String): String =
        MessageDigest.getInstance("SHA-1").digest(key.toByteArray()).joinToString("") { "%02x".format(it) }

    private fun metaFile(context: Context, key: String, ext: String) = File(metaDir(context), hashOf(key) + "." + ext)

    private fun readMeta(context: Context, key: String, ext: String): ByteArray? = runCatching {
        val f = metaFile(context, key, ext)
        if (!f.isFile || f.length() == 0L) {
            null
        } else {
            f.setLastModified(System.currentTimeMillis())
            f.readBytes()
        }
    }.getOrNull()

    /** Writes only while the cache is on, through a temp file so a half-written one is never read. */
    private fun writeMeta(context: Context, key: String, ext: String, bytes: ByteArray) {
        if (limitMb(context) == 0 || bytes.isEmpty()) return
        runCatching {
            val dir = metaDir(context).also { it.mkdirs() }
            val target = metaFile(context, key, ext)
            val temp = File(dir, target.name + ".tmp")
            temp.writeBytes(bytes)
            if (!temp.renameTo(target)) {
                target.delete()
                temp.renameTo(target)
            }
            pruneMeta(dir)
        }
    }

    private fun deleteMeta(context: Context, key: String) {
        val stem = hashOf(key)
        metaDir(context).listFiles()?.forEach { if (it.name.substringBefore('.') == stem) it.delete() }
    }

    /** Extras are written before (or without) their audio, so they get a count limit of their own: the least recently used songs go first. */
    private fun pruneMeta(dir: File) {
        val files = dir.listFiles() ?: return
        val songs = files.groupBy { it.name.substringBefore('.') }
        if (songs.size <= MAX_META_SONGS) return
        songs.values
            .sortedBy { group -> group.maxOf { it.lastModified() } }
            .take(songs.size - MAX_META_SONGS)
            .forEach { group -> group.forEach { it.delete() } }
    }

    fun readLyrics(context: Context, key: String): String? =
        readMeta(context, key, "lrc")?.toString(Charsets.UTF_8)?.takeIf { it.isNotBlank() }

    fun writeLyrics(context: Context, key: String, text: String) = writeMeta(context, key, "lrc", text.toByteArray())

    fun readCover(context: Context, key: String): ByteArray? = readMeta(context, key, "cover")

    fun writeCover(context: Context, key: String, bytes: ByteArray) = writeMeta(context, key, "cover", bytes)

    /** Remembers the address (and request headers) a song was resolved to, to replay it without asking the plugin again. */
    fun rememberStream(context: Context, key: String, media: PluginMedia) {
        val json = JSONObject().put("url", media.url).put("headers", JSONObject(media.headers as Map<*, *>))
        writeMeta(context, key, "stream", json.toString().toByteArray())
    }

    /** True when every byte of the song under [key] is in the cache. Blocking disk work: call it off the main thread. */
    fun isFullyCached(context: Context, key: String): Boolean {
        if (limitMb(context) == 0) return false
        return runCatching {
            val c = cacheFor(context)
            val length = ContentMetadata.getContentLength(c.getContentMetadata(key))
            length > 0L && c.isCached(key, 0L, length)
        }.getOrDefault(false)
    }

    /**
     * The stream of a song that is completely cached: its last resolved address, only handed out when no byte of the
     * audio has to come from the network (so it may be an expired address, which is never opened). Null otherwise,
     * and the song is resolved by its plugin as usual. Blocking disk work: call it off the main thread.
     */
    fun cachedStream(context: Context, key: String): PluginMedia? {
        if (!isFullyCached(context, key)) return null
        val json = readMeta(context, key, "stream")?.let { runCatching { JSONObject(it.toString(Charsets.UTF_8)) }.getOrNull() }
            ?: return null
        val url = json.optString("url").takeIf { it.isNotBlank() } ?: return null
        val headers = LinkedHashMap<String, String>()
        json.optJSONObject("headers")?.let { h -> h.keys().forEach { k -> headers[k] = h.optString(k) } }
        return PluginMedia(url, headers)
    }

    /** How many songs are in the cache right now. Blocking disk work: call it off the main thread. */
    fun songCount(context: Context): Int {
        if (limitMb(context) == 0) return 0
        val c = cacheFor(context)
        return c.keys.toList().count { key -> c.getCachedSpans(key).isNotEmpty() }
    }

    /** Removes every cached song (the limit stays as it is). Blocking disk work: call it off the main thread. */
    fun clearAll(context: Context) {
        if (limitMb(context) == 0) {
            File(context.applicationContext.cacheDir, DIR).deleteRecursively()
        } else {
            clear(cacheFor(context))
        }
        metaDir(context).deleteRecursively()
    }

    // ---- Listing / editing (Settings → Cache & downloads → Cache) ------------------------------------

    /** One song of the cache as the "Cache" tab shows it. */
    data class CachedSong(
        val key: String,
        val title: String,
        val artist: String,
        val bytes: Long,
        val fullyCached: Boolean,
        /** Where it can be played from again; null when that is not known. */
        val streamUrl: String?,
        val siteKey: String,
        val itemId: String,
        val quality: String,
        val extra: String,
        val coverUrl: String?,
    )

    /**
     * Remembers what a cached song is (name, artist, and what is needed to play it again). A name the user edited is
     * never overwritten. Blocking disk work.
     */
    fun writeInfo(context: Context, key: String, info: SearchSongInfo?, title: String, artist: String?) {
        val existing = readInfo(context, key)
        if (existing?.optBoolean("edited") == true) return
        val json = JSONObject()
            .put("title", info?.title?.ifBlank { null } ?: title)
            .put("artist", info?.artist ?: artist ?: "")
            .put("siteKey", info?.siteKey ?: "")
            .put("itemId", info?.itemId ?: "")
            .put("quality", info?.quality ?: "")
            .put("extra", info?.extra ?: "")
            .put("coverUrl", info?.coverUrl ?: "")
        writeMeta(context, key, "info", json.toString().toByteArray())
    }

    private fun readInfo(context: Context, key: String): JSONObject? =
        readMeta(context, key, "info")?.let { runCatching { JSONObject(it.toString(Charsets.UTF_8)) }.getOrNull() }

    /** Renames a cached song (the name and artist the list shows). */
    fun updateInfo(context: Context, key: String, title: String, artist: String) {
        val json = (readInfo(context, key) ?: JSONObject())
            .put("title", title).put("artist", artist).put("edited", true)
        writeMeta(context, key, "info", json.toString().toByteArray())
    }

    /** Every song that has audio in the cache, most recently used first. Blocking disk work. */
    fun list(context: Context): List<CachedSong> {
        if (limitMb(context) == 0) return emptyList()
        val c = cacheFor(context)
        return c.keys.toList().mapNotNull { key ->
            val spans = c.getCachedSpans(key)
            if (spans.isEmpty()) return@mapNotNull null
            val bytes = spans.sumOf { it.length }
            val total = ContentMetadata.getContentLength(c.getContentMetadata(key))
            val full = total > 0L && c.isCached(key, 0L, total)
            val stream = readMeta(context, key, "stream")
                ?.let { runCatching { JSONObject(it.toString(Charsets.UTF_8)).optString("url") }.getOrNull() }
                ?.takeIf { it.isNotBlank() }
                ?: key.removePrefix(KEY_PREFIX).takeIf { it.startsWith("http") }
            val info = readInfo(context, key)
            val registered = if (info == null && stream != null) SearchSongs.find(stream) else null
            val fallback = if (key.startsWith("${KEY_PREFIX}song:")) {
                // Old entries may lack `.info`: never show the plugin URL / quality as the song title.
                val rest = key.removePrefix("${KEY_PREFIX}song:")
                val itemId = rest.substringBeforeLast(':', rest).substringAfterLast(':')
                itemId.ifBlank { "未知歌曲" }
            } else {
                key.removePrefix(KEY_PREFIX).substringAfterLast('/').substringBefore('?').ifBlank { key }
            }
            val coverFile = metaFile(context, key, "cover").takeIf { it.isFile }?.let { Uri.fromFile(it).toString() }
            CachedSong(
                key = key,
                title = info?.optString("title").orEmpty()
                    .ifBlank { registered?.title.orEmpty() }
                    .ifBlank { runCatching { Uri.decode(fallback) }.getOrDefault(fallback) },
                artist = info?.optString("artist").orEmpty().ifBlank { registered?.artist.orEmpty() },
                bytes = bytes,
                fullyCached = full,
                streamUrl = stream,
                siteKey = info?.optString("siteKey").orEmpty().ifBlank { registered?.siteKey.orEmpty() },
                itemId = info?.optString("itemId").orEmpty().ifBlank { registered?.itemId.orEmpty() },
                quality = info?.optString("quality").orEmpty().ifBlank { registered?.quality.orEmpty() },
                extra = info?.optString("extra").orEmpty().ifBlank { registered?.extra.orEmpty() },
                coverUrl = info?.optString("coverUrl")?.takeIf { it.isNotBlank() }
                    ?: registered?.coverUrl
                    ?: coverFile,
            ) to spans.maxOf { it.lastTouchTimestamp }
        }.sortedByDescending { it.second }.map { it.first }
    }

    /** Drops one song (audio and extras) from the cache. Blocking disk work. */
    fun remove(context: Context, key: String) {
        runCatching { cacheFor(context).removeResource(key) }
        deleteMeta(context, key)
    }

    /** Wraps [upstream]: songs marked by [keyFor] go through the cache while it is on, everything else is untouched. */
    class Factory(private val context: Context, private val upstream: DataSource.Factory) : DataSource.Factory {
        override fun createDataSource(): DataSource = Routing(context.applicationContext, upstream)
    }

    private class Routing(private val context: Context, private val upstream: DataSource.Factory) : DataSource {
        private val plain = upstream.createDataSource()
        private var cached: DataSource? = null
        private val listeners = ArrayList<TransferListener>()
        private var active: DataSource? = null

        override fun addTransferListener(transferListener: TransferListener) {
            listeners += transferListener
            plain.addTransferListener(transferListener)
            cached?.addTransferListener(transferListener)
        }

        override fun open(dataSpec: DataSpec): Long {
            check(active == null) { "Already open" }
            val key = dataSpec.key
            val useCache = key != null && key.startsWith(KEY_PREFIX) && limitBytes(context) > 0L
            val source = if (useCache) {
                cached ?: CacheDataSource.Factory()
                    .setCache(cacheFor(context))
                    .setUpstreamDataSourceFactory(upstream)
                    .setFlags(CacheDataSource.FLAG_IGNORE_CACHE_ON_ERROR)
                    .createDataSource()
                    .also { created ->
                        cached = created
                        listeners.forEach(created::addTransferListener)
                    }
            } else {
                plain
            }
            active = source
            return source.open(dataSpec)
        }

        override fun read(buffer: ByteArray, offset: Int, length: Int): Int =
            active?.read(buffer, offset, length) ?: throw IOException("Data source is not open")

        override fun getUri(): Uri? = active?.uri

        override fun getResponseHeaders(): Map<String, List<String>> = active?.responseHeaders ?: emptyMap()

        override fun close() {
            try {
                active?.close()
            } finally {
                active = null
            }
        }
    }
}

/** Least-recently-used eviction like ExoPlayer's own, but with a limit that can change while the cache is open. */
private class ResizableLruEvictor(@Volatile var maxBytes: Long) : CacheEvictor {
    /** Called when the last span of a key is gone (the song left the cache). */
    @Volatile
    var onKeyEmptied: ((String) -> Unit)? = null

    private val spans = TreeSet<CacheSpan>(
        Comparator { a, b ->
            val diff = a.lastTouchTimestamp - b.lastTouchTimestamp
            if (diff == 0L) a.compareTo(b) else if (diff < 0L) -1 else 1
        },
    )
    private var currentSize = 0L

    override fun requiresCacheSpanTouches(): Boolean = true

    override fun onCacheInitialized() {}

    override fun onStartFile(cache: Cache, key: String, position: Long, length: Long) {
        if (length != C.LENGTH_UNSET.toLong()) evict(cache, length)
    }

    override fun onSpanAdded(cache: Cache, span: CacheSpan) {
        spans.add(span)
        currentSize += span.length
        evict(cache, 0L)
    }

    override fun onSpanRemoved(cache: Cache, span: CacheSpan) {
        forget(span)
        if (cache.getCachedSpans(span.key).isEmpty()) onKeyEmptied?.invoke(span.key)
    }

    override fun onSpanTouched(cache: Cache, oldSpan: CacheSpan, newSpan: CacheSpan) {
        forget(oldSpan)
        onSpanAdded(cache, newSpan)
    }

    private fun forget(span: CacheSpan) {
        spans.remove(span)
        currentSize -= span.length
    }

    /** Applies a lowered limit to what is already cached. */
    fun trim(cache: Cache) = evict(cache, 0L)

    private fun evict(cache: Cache, requiredSpace: Long) {
        while (currentSize + requiredSpace > maxBytes && spans.isNotEmpty()) {
            try {
                cache.removeSpan(spans.first())
            } catch (_: Cache.CacheException) {
                // Removed concurrently; the listener callback keeps the bookkeeping right.
            }
        }
    }
}
