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
import java.io.File
import java.io.IOException
import java.util.TreeSet

/** Default build: the music cache is Media3's SimpleCache. */
internal fun musicAudioStore(context: Context, maxBytes: () -> Long, onRemoved: (String) -> Unit): MusicAudioStore =
    SimpleCacheStore(context, maxBytes, onRemoved)

fun musicCacheSources(context: Context, upstream: DataSource.Factory): DataSource.Factory =
    CachingFactory(context, upstream)

private class SimpleCacheStore(
    private val context: Context,
    private val maxBytes: () -> Long,
    private val onRemoved: (String) -> Unit,
) : MusicAudioStore {
    private val evictor = ResizableLruEvictor(0L)
    private var opened: SimpleCache? = null

    private val dir get() = File(context.cacheDir, "net_music")

    @Synchronized
    fun cache(): SimpleCache {
        evictor.maxBytes = maxBytes()
        opened?.let { return it }
        evictor.onKeyEmptied = onRemoved
        return SimpleCache(dir, evictor, StandaloneDatabaseProvider(context)).also { opened = it }
    }

    override fun entries(): List<MusicAudioStore.Entry> {
        if (maxBytes() <= 0L) return emptyList()
        val c = cache()
        return c.keys.toList().mapNotNull { key ->
            val spans = c.getCachedSpans(key)
            if (spans.isEmpty()) return@mapNotNull null
            MusicAudioStore.Entry(key, spans.sumOf { it.length }, isFull(key), spans.maxOf { it.lastTouchTimestamp })
        }
    }

    override fun isFull(key: String): Boolean {
        val c = cache()
        val length = ContentMetadata.getContentLength(c.getContentMetadata(key))
        return length > 0L && c.isCached(key, 0L, length)
    }

    override fun remove(key: String) {
        cache().removeResource(key)
        onRemoved(key)
    }

    override fun clear() {
        val c = synchronized(this) { opened }
        when {
            c == null && maxBytes() <= 0L -> dir.deleteRecursively()
            else -> cache().let { open -> open.keys.toList().forEach { runCatching { open.removeResource(it) } } }
        }
    }

    override fun trim() {
        val c = synchronized(this) { opened } ?: return
        evictor.maxBytes = maxBytes()
        evictor.trim(c)
    }
}

/** Wraps [upstream]: songs marked by [keyFor] go through the cache while it is on, everything else is untouched. */
private class CachingFactory(private val context: Context, private val upstream: DataSource.Factory) : DataSource.Factory {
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
        val useCache = key != null && key.startsWith(NetworkMusicCache.KEY_PREFIX) && NetworkMusicCache.limitBytes(context) > 0L
        val source = if (useCache) {
            cached ?: CacheDataSource.Factory()
                .setCache((NetworkMusicCache.audioStore(context) as SimpleCacheStore).cache())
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
