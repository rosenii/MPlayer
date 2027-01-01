package com.rosenii.player.desktop

import com.rosenii.player.DesktopStore
import com.rosenii.player.SettingsKeys
import com.rosenii.player.library.FavoriteItem
import com.rosenii.player.library.SongMetaCache
import com.rosenii.player.network.AUDIO_SITE_PREFIX
import com.rosenii.player.network.AudioSource
import com.rosenii.player.network.AudioSources
import com.rosenii.player.network.CommentPage
import com.rosenii.player.network.HttpClients
import com.rosenii.player.network.MusicFreeClient
import com.rosenii.player.network.PlayHeaders
import com.rosenii.player.network.PlaylistHttp
import com.rosenii.player.network.PlaylistImporter
import com.rosenii.player.network.PluginMusicCatalogApi
import com.rosenii.player.network.PlaylistPage
import com.rosenii.player.network.PluginMedia
import com.rosenii.player.network.SongMetaFetcher
import com.rosenii.player.network.SongMetaTried
import com.rosenii.player.network.Subscription
import com.rosenii.player.network.audioSongFromFavorite
import com.rosenii.player.network.audioSongOf
import com.rosenii.player.network.playlistSourceLabel
import com.rosenii.player.player.PlayerItem
import com.rosenii.player.ui.pages.PlaylistImportResult
import com.rosenii.player.ui.pages.PlaylistImportService
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runInterruptible
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import okhttp3.Request

private suspend fun fetch(url: String, headers: Map<String, String>, maxBytes: Long): PlaylistPage? =
    runInterruptible(Dispatchers.IO) {
        val request = Request.Builder().url(url).header("User-Agent", PLUGIN_USER_AGENT)
        headers.forEach { (name, value) -> request.header(name, value) }
        HttpClients.forPin("").newCall(request.build()).execute().use { response ->
            val source = response.body?.source()
            if (!response.isSuccessful || source == null || source.request(maxBytes + 1)) null
            else PlaylistPage(response.request.url.toString(), response.body!!.string())
        }
    }

private val musicClient = MusicFreeClient(DesktopMusicFree) { url ->
    fetch(url, emptyMap(), 4_194_304)?.body ?: error("下载插件失败")
}

/** Charts, playlists and artists of the music sources, for the Discover pages. */
internal val desktopMusicCatalog = PluginMusicCatalogApi(musicClient)

/**
 * Lyrics and covers for songs that have none, found by name in the music sources (the shared [SongMetaFetcher]).
 */
internal fun desktopSongMetaFetcher(subscriptions: () -> List<Subscription>) = SongMetaFetcher(
    cache = SongMetaCache(DirectoryMetaFiles()),
    tried = SongMetaTried(DesktopStore),
    nowMs = { System.currentTimeMillis() },
    sources = { AudioSources.list(subscriptions()) },
    search = { source, query ->
        musicClient.search(musicClient.load(source), query, 1).songs.mapNotNull { audioSongOf(source, it.raw) }
    },
    lyric = { source, raw -> musicClient.lyric(musicClient.load(source), Json.parseToJsonElement(raw).jsonObject) },
    artwork = { source, raw -> musicClient.artwork(musicClient.load(source), Json.parseToJsonElement(raw).jsonObject) },
    download = ::coverBytes,
    onStored = { desktopSongMetaVersion++ },
)

/** Playlist links, read by the enabled music sources through the shared [PlaylistImporter]. */
internal class DesktopPlaylistImport(
    private val subscriptions: () -> List<Subscription>,
    defaultName: String,
) : PlaylistImportService {
    private val importer = PlaylistImporter(
        http = object : PlaylistHttp {
            override suspend fun get(url: String, headers: Map<String, String>, maxBytes: Long): PlaylistPage? = try {
                fetch(url, headers, maxBytes)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                null
            }
        },
        defaultName = defaultName,
        sources = { AudioSources.list(subscriptions()) },
        importSheet = { source, address ->
            try {
                musicClient.importSheet(musicClient.load(source), address)?.mapNotNull { audioSongOf(source, it.raw) }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                null
            }
        },
    )

    override fun sourceLabel(sourceUrl: String): String? = playlistSourceLabel(sourceUrl)

    override suspend fun import(input: String): PlaylistImportResult =
        withContext(Dispatchers.Default) { importer.import(input) }
}

/** The stream of an online song: its own source first, then the others by title and artist. */
private suspend fun resolveSong(item: FavoriteItem, sources: List<AudioSource>, qualities: List<String>): PluginMedia {
    check(sources.isNotEmpty()) { "没有可用的音源订阅" }
    val preferred = item.siteKey.removePrefix(AUDIO_SITE_PREFIX)
    var failure: Exception? = null
    for (source in sources.sortedByDescending { it.key == preferred }) {
        try {
            val song = audioSongFromFavorite(source, item.target, item.name, item.artist, item.thumbnailUri, item.extra)
            val media = musicClient.media(
                musicClient.load(source),
                Json.parseToJsonElement(song.raw).jsonObject,
                qualities,
                searchFirst = source.key != preferred,
            )
            if (media != null) return media
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            failure = e
        }
    }
    throw failure ?: IllegalStateException("音源没有返回链接")
}

/** The plugin's own lyrics, from the source the song came from. */
private suspend fun lyricOf(item: FavoriteItem, sources: List<AudioSource>): String? {
    val source = sources.firstOrNull { it.key == item.siteKey.removePrefix(AUDIO_SITE_PREFIX) } ?: return null
    return try {
        val song = audioSongFromFavorite(source, item.target, item.name, item.artist, item.thumbnailUri, item.extra)
        musicClient.lyric(musicClient.load(source), Json.parseToJsonElement(song.raw).jsonObject)
    } catch (e: CancellationException) {
        throw e
    } catch (_: Exception) {
        null
    }
}

/**
 * One page of the comments on a song, from the source it came from; null when that source is gone or has none.
 * A failing plugin throws, so the sheet says loading failed.
 */
private suspend fun commentsOf(item: FavoriteItem, sources: List<AudioSource>, page: Int): CommentPage? {
    val source = sources.firstOrNull { it.key == item.siteKey.removePrefix(AUDIO_SITE_PREFIX) } ?: return null
    val song = audioSongFromFavorite(source, item.target, item.name, item.artist, item.thumbnailUri, item.extra)
    return musicClient.comments(musicClient.load(source), Json.parseToJsonElement(song.raw).jsonObject, page)
}

/** 设置 → 网络音乐默认音质, stored as the level's name. */
internal fun preferredNetQuality(): String =
    DesktopStore.getString(SettingsKeys.NET_MUSIC_QUALITY, null)?.takeIf { it in SettingsKeys.QUALITY_LEVELS }
        ?: SettingsKeys.DEFAULT_QUALITY

/** The quality level a queued online song was asked for. */
internal fun PlayerItem.onlineLevel(): String = cacheKey?.substringAfterLast('|', "standard") ?: "standard"

/** An online song as a queue item; its address is only asked for when its turn comes. */
internal fun onlineTrack(item: FavoriteItem, subscriptions: () -> List<Subscription>): PlayerItem {
    fun track(level: String, stream: suspend () -> String) = PlayerItem(
        id = item.key,
        url = "lazy:${item.key}",
        title = item.name,
        artist = item.artist,
        isVideo = false,
        artworkUrl = item.thumbnailUri?.let { if (it.startsWith("//")) "https:$it" else it },
        favoriteItem = item,
        // Each level is its own file in the music cache.
        cacheKey = "${item.key}|$level",
        pluginLyric = { lyricOf(item, AudioSources.list(subscriptions())) },
        pluginComments = { page -> commentsOf(item, AudioSources.list(subscriptions()), page) },
        resolve = stream,
    )
    suspend fun stream(qualities: List<String>): String {
        val media = resolveSong(item, AudioSources.list(subscriptions()), qualities)
        PlayHeaders.register(media.url, media.headers)
        return media.url
    }
    val preferred = preferredNetQuality()
    return track(preferred) { stream(SettingsKeys.qualityFallbackOrder(preferred)) }.copy(
        resolveQuality = { level ->
            // Asked for now, so that a failure leaves the playing stream alone.
            val url = stream(listOf(level))
            track(level) { url }.copy(resolveQuality = onlineTrack(item, subscriptions).resolveQuality)
        },
    )
}

/** The bytes of an online cover; null when it cannot be had. */
internal suspend fun coverBytes(url: String): ByteArray? = runInterruptible(Dispatchers.IO) {
    runCatching {
        val request = Request.Builder().url(url).header("User-Agent", PLUGIN_USER_AGENT).build()
        HttpClients.forPin("").newCall(request).execute().use { response ->
            val source = response.body?.source()
            if (!response.isSuccessful || source == null || source.request(8L * 1024 * 1024 + 1)) null
            else source.readByteArray()
        }
    }.getOrNull()
}
