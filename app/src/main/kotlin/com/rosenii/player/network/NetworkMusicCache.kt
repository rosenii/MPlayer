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
import androidx.media3.datasource.cache.SimpleCache
import java.io.File
import java.io.IOException
import java.util.TreeSet

/**
 * Disk cache for songs streamed from the network (Settings → Music playback → Network music cache). Only
 * http(s) songs the player marked as music are cached (see [EXTRA] and [keyFor]); videos and local files never are.
 * The size limit can be changed while the app runs: the least recently played songs are dropped first.
 */
object NetworkMusicCache {
    const val PREF_MB = "net_music_cache_mb"

    /** Extra of a queue item's request metadata that marks it as a network song. */
    const val EXTRA = "net_music"

    private const val KEY_PREFIX = "netmusic:"
    private const val DIR = "net_music"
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
            } catch (_: Exception) {
            }
        }, "net-music-cache").start()
    }

    private fun clear(c: Cache) {
        for (key in c.keys.toList()) runCatching { c.removeResource(key) }
    }

    @Synchronized
    private fun cacheFor(context: Context): SimpleCache {
        cache?.let { return it }
        val app = context.applicationContext
        evictor.maxBytes = limitBytes(app)
        return SimpleCache(File(app.cacheDir, DIR), evictor, StandaloneDatabaseProvider(app)).also { cache = it }
    }

    /**
     * The cache key of a network song, or null for anything that is not http(s). A song with an audio extension is
     * keyed by host and path, so a changing signature / token in the query does not make it a new song each time.
     */
    fun keyFor(uri: Uri): String? {
        val scheme = uri.scheme?.lowercase()
        if (scheme != "http" && scheme != "https") return null
        val path = uri.encodedPath.orEmpty()
        return if (AUDIO_EXTENSION.containsMatchIn(path)) {
            KEY_PREFIX + scheme + "://" + uri.encodedAuthority + path
        } else {
            KEY_PREFIX + uri.toString()
        }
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
        spans.remove(span)
        currentSize -= span.length
    }

    override fun onSpanTouched(cache: Cache, oldSpan: CacheSpan, newSpan: CacheSpan) {
        onSpanRemoved(cache, oldSpan)
        onSpanAdded(cache, newSpan)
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
