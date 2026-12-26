package com.rosenii.player.network

import android.content.Context
import android.net.Uri
import android.os.SystemClock
import com.rosenii.player.R
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import java.util.Collections
import java.util.concurrent.ConcurrentHashMap

/**
 * A song of a playlist / search result / favorites list that is put into the play queue WITHOUT being resolved.
 *
 * Resolving a song (asking its music source plugin or VOD site for a stream address) takes from a few hundred ms to
 * seconds. Doing that for every song of a long list before / while it is queued is what made a new queue load slowly
 * and lose the songs whose lookup failed or timed out. So the queue only holds a cheap placeholder address
 * (`mplayer-lazy://song/<site>/<id>`) per song, which costs nothing, and the playback service resolves it to the real
 * stream ([resolveBlocking], called from its data source) at the moment the player actually opens it, i.e. when the
 * song is about to play (or is preloaded right before it plays).
 *
 * A placeholder keeps its identity (site + song id), so the favorite / download / lyrics / cover features, the play
 * history and the queue's "same song" checks keep working through [SearchSongs.find].
 */
object LazySong {
    const val SCHEME = "mplayer-lazy"
    private const val AUTHORITY = "song"
    private const val MAX_INFOS = 20_000
    private const val MAX_STREAMS = 2_000
    private const val RESOLVE_TIMEOUT_MS = 45_000L
    private const val LIST_TTL_MS = 30_000L
    /** Stream addresses are often signed and expire, so an early lookup is only good for this long. */
    private const val PREFETCH_TTL_MS = 10 * 60_000L

    /**
     * Why a placeholder could not be turned into a stream; the player reports it and the service skips the song.
     * A [java.io.FileNotFoundException] on purpose: ExoPlayer retries a failed load a few times with growing pauses,
     * except for this kind of error, and asking a dead source three more times only delays the skip to the next song.
     */
    class ResolveException(message: String, cause: Throwable? = null) : java.io.FileNotFoundException(message) {
        /** The placeholder that failed: the player reports the error against the song that is playing, which may be another one. */
        var uri: String = ""

        init {
            if (cause != null) initCause(cause)
        }
    }

    /** How many placeholders have been resolved so far; the service uses it to tell a run of dead songs from a lost connection. */
    @Volatile
    var resolvedCount = 0
        private set

    private val infos: MutableMap<String, SearchSongInfo> = Collections.synchronizedMap(
        object : LinkedHashMap<String, SearchSongInfo>(64, 0.75f, true) {
            override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, SearchSongInfo>?): Boolean = size > MAX_INFOS
        },
    )

    /** The stream address a placeholder was last resolved to (for casting / downloading the song that is playing). */
    private val streams: MutableMap<String, String> = Collections.synchronizedMap(
        object : LinkedHashMap<String, String>(16, 0.75f, true) {
            override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, String>?): Boolean = size > MAX_STREAMS
        },
    )

    fun isLazy(uri: String?): Boolean = uri != null && uri.startsWith("$SCHEME:")

    fun isLazy(uri: Uri?): Boolean = uri?.scheme == SCHEME

    /** The placeholder address of the song [info] describes; remembers [info] for it. Cheap: no I/O, no network. */
    fun uriFor(info: SearchSongInfo): Uri {
        val uri = Uri.Builder()
            .scheme(SCHEME)
            .authority(AUTHORITY)
            .appendPath(info.siteKey)
            .appendPath(info.itemId.ifEmpty { "-" })
            .build()
        infos[uri.toString()] = info
        return uri
    }

    /** What is known of a placeholder's song; null for an address that is not one (or was forgotten). */
    fun infoOf(uri: String?): SearchSongInfo? = if (isLazy(uri)) infos[uri] else null

    /** The real stream of a placeholder once it has been resolved; any other address (or an unresolved one) as it is. */
    fun streamOf(uri: String): String = if (isLazy(uri)) streams[uri] ?: uri else uri

    fun streamOf(uri: Uri?): Uri? = if (uri != null && isLazy(uri)) streams[uri.toString()]?.let(Uri::parse) ?: uri else uri

    // ---- Resolving ---------------------------------------------------------------------------------

    private class Early(val startedAt: Long, val media: Deferred<PluginMedia>) {
        fun fresh(): Boolean = SystemClock.elapsedRealtime() - startedAt < PREFETCH_TTL_MS
    }

    private val prefetchScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val early = ConcurrentHashMap<String, Early>()

    /**
     * Starts resolving the placeholder [uri] ahead of time, while the current song still plays. The next
     * [resolveBlocking] of it takes the result (once); a failed lookup is simply done again there.
     */
    fun prefetch(context: Context, uri: String) {
        if (!isLazy(uri)) return
        early.values.removeAll { !it.fresh() }
        if (early.containsKey(uri)) return
        val info = SearchSongs.find(uri) ?: return
        val app = context.applicationContext
        early[uri] = Early(
            SystemClock.elapsedRealtime(),
            prefetchScope.async { withTimeout(RESOLVE_TIMEOUT_MS) { resolve(app, info) } },
        )
    }

    /**
     * The stream address of the placeholder [uri]. Blocks the calling (loading) thread until the song's plugin / site
     * answers, which is what ExoPlayer's loader thread is for. Throws [ResolveException] when it cannot be resolved.
     */
    @Throws(ResolveException::class)
    fun resolveBlocking(context: Context, uri: String): String {
        val info = SearchSongs.find(uri) ?: throw ResolveException("歌曲信息已丢失，无法解析").also { it.uri = uri }
        val app = context.applicationContext
        val ahead = early.remove(uri)?.takeIf { it.fresh() }
        val media = try {
            runBlocking(Dispatchers.IO) {
                withTimeout(RESOLVE_TIMEOUT_MS) {
                    ahead?.let { runCatching { it.media.await() }.getOrNull() } ?: resolve(app, info)
                }
            }
        } catch (e: ResolveException) {
            e.uri = uri
            throw e
        } catch (e: kotlinx.coroutines.TimeoutCancellationException) {
            throw ResolveException("解析超时：${info.title}", e).also { it.uri = uri }
        } catch (e: Exception) {
            throw ResolveException(e.message?.takeIf { it.isNotBlank() } ?: "解析失败：${info.title}", e).also { it.uri = uri }
        }
        resolvedCount++
        streams[uri] = media.url
        // The signed address changes on every play, so the registry keeps both: the placeholder (queue, history,
        // notification) and the stream (anything that only knows the address).
        SearchSongs.register(uri, info)
        return media.url
    }

    @Volatile
    private var listCache: Triple<Long, List<AudioSource>, List<VodSiteEntry>>? = null

    /** The music sources and VOD sites of the subscriptions; kept for a moment, as a queue resolves its songs one by one. */
    private fun lists(context: Context): Pair<List<AudioSource>, List<VodSiteEntry>> {
        val now = System.currentTimeMillis()
        listCache?.let { (at, audio, vod) -> if (now - at < LIST_TTL_MS) return audio to vod }
        val subs = SubscriptionStore(context).load()
        val audio = runCatching { AudioSources.list(subs) }.getOrDefault(emptyList())
        val vod = runCatching { VodAggregate.sites(subs) }.getOrDefault(emptyList())
        listCache = Triple(now, audio, vod)
        return audio to vod
    }

    private val vodProviders = HashMap<String, EmbyBackend>()

    private fun providerFor(context: Context, entry: VodSiteEntry): EmbyBackend = synchronized(vodProviders) {
        vodProviders.getOrPut(entry.bindKey + "|" + entry.site.api) {
            VodProvider(
                context,
                entry.site,
                entry.spider,
                VodLabels(
                    latest = context.getString(R.string.vod_latest),
                    director = context.getString(R.string.vod_director),
                    actor = context.getString(R.string.vod_actor),
                    area = context.getString(R.string.vod_area),
                ),
            )
        }
    }

    /** The title a VOD music site's search result stands for (its first play line is the song); resolved only when played. */
    private fun siteTitle(info: SearchSongInfo) = EmbyItem(
        id = info.itemId,
        name = info.title,
        type = "Series",
        isFolder = true,
        mediaType = null,
        overview = null,
        genres = emptyList(),
        productionYear = 0,
        runtimeMs = 0L,
        officialRating = info.artist,
        communityRating = 0f,
        imageTag = info.coverUrl,
        backdropTag = null,
        parentId = null,
        seriesName = null,
        seasonNumber = 0,
        episodeNumber = 0,
        played = false,
        resumeMs = 0L,
        playedPercentage = 0f,
    )

    private suspend fun resolve(context: Context, info: SearchSongInfo): PluginMedia {
        val level = NetMusicQuality.level(context)
        val plugin = MusicPluginEngine.isAudioSiteKey(info.siteKey)
        val cacheKey = NetworkMusicCache.keyForItem(info.siteKey, info.itemId, level)
        // A song that is completely in the network music cache replays from it: no plugin / site is asked (works offline).
        NetworkMusicCache.cachedStream(context, cacheKey)?.let { cached ->
            // Repair entries cached before their metadata was saved, so the cache page has a real title / cover.
            NetworkMusicCache.writeInfo(context, cacheKey, info, info.title, info.artist)
            PlayHeaders.register(cached.url, cached.headers)
            return cached
        }
        val (audio, vod) = lists(context)
        if (plugin) {
            val resolved = MusicPluginEngine.resolveFavorite(
                siteKey = info.siteKey,
                itemId = info.itemId,
                title = info.title,
                artist = info.artist,
                coverUrl = info.coverUrl,
                extra = info.extra,
                sources = audio,
                quality = null,
                preferred = level,
            ) ?: throw ResolveException("音源已被移除或停用：${info.title}")
            val media = resolved.media
            NetworkMusicCache.rememberStream(context, cacheKey, media)
            PlayHeaders.register(media.url, media.headers)
            val resolvedInfo = info.copy(siteName = resolved.source.name, quality = level)
            NetworkMusicCache.writeInfo(context, cacheKey, resolvedInfo, resolvedInfo.title, resolvedInfo.artist)
            SearchSongs.register(media.url, resolvedInfo)
            NetSongMeta.prefetch(context, resolvedInfo)
            return media
        }
        val site = vod.firstOrNull { it.bindKey == info.siteKey }
            ?: throw ResolveException("站点已被移除或停用：${info.title}")
        val provider = providerFor(context, site)
        val target = provider.firstPlayable(siteTitle(info))
            ?: throw ResolveException("站点没有这首歌的播放线路：${info.title}")
        val url = provider.immediatePlaybackUrl(target) ?: provider.playbackUrl(target)
        if (!provider.isAudioUrl(url)) throw ResolveException("站点返回的不是音频：${info.title}")
        val media = PluginMedia(url, emptyMap())
        val resolved = info.copy(siteName = site.name)
        SearchSongs.register(url, resolved)
        NetworkMusicCache.keyForSong(resolved)?.let { key ->
            NetworkMusicCache.rememberStream(context, key, media)
            NetworkMusicCache.writeInfo(context, key, resolved, resolved.title, resolved.artist)
            NetSongMeta.prefetch(context, resolved)
        }
        return media
    }
}
