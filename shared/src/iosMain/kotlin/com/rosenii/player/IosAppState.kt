package com.rosenii.player

import com.rosenii.player.ui.queueEntries
import com.rosenii.player.ui.QueueEntry
import com.rosenii.player.ui.ViewPage
import com.rosenii.player.ui.musicQueue
import com.rosenii.player.library.urlOrigin
import com.rosenii.player.library.AppCollectionsState
import com.rosenii.player.library.AppHistoryState
import com.rosenii.player.ui.folderSiblings
import com.rosenii.player.player.PlayerController
import com.rosenii.player.player.PlayerItem
import com.rosenii.player.player.PREF_SKIP_INTRO_OUTRO
import com.rosenii.player.player.SkipSettings
import androidx.compose.runtime.Stable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.rosenii.player.library.LibraryKind
import com.rosenii.player.network.AudioSources
import com.rosenii.player.network.AudioSource
import com.rosenii.player.network.AUDIO_SITE_PREFIX
import com.rosenii.player.network.MusicCatalog
import com.rosenii.player.network.AudioSong
import com.rosenii.player.network.PluginMedia
import com.rosenii.player.network.audioSongFromFavorite
import com.rosenii.player.network.audioSongOf
import com.rosenii.player.network.audioSiteKeyOf
import com.rosenii.player.network.isMusicAudioSiteKey
import com.rosenii.player.network.musicAudioSourceOf
import com.rosenii.player.network.MusicFreeClient
import com.rosenii.player.network.SONG_MATCH_MAX_SOURCES
import com.rosenii.player.network.SongMetaFetcher
import com.rosenii.player.network.SongMetaTried
import com.rosenii.player.network.audioSongs
import com.rosenii.player.network.EmbyItem
import com.rosenii.player.network.VodAggregate
import com.rosenii.player.network.VodLabels
import com.rosenii.player.network.VodProvider
import com.rosenii.player.network.bindKey
import kotlinx.coroutines.CancellationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import com.rosenii.player.library.LocalMediaTypes
import com.rosenii.player.library.FavoriteItem
import com.rosenii.player.library.HiddenMedia
import com.rosenii.player.library.PrivateHideStore
import com.rosenii.player.library.FavoriteKind
import com.rosenii.player.library.MediaEntry
import com.rosenii.player.library.MediaFolder
import com.rosenii.player.library.MediaLibrary
import com.rosenii.player.library.RecentPlay
import com.rosenii.player.library.MediaStorage
import com.rosenii.player.library.MediaLibraryController
import com.rosenii.player.library.toMediaLibrary
import com.rosenii.player.library.formatFileSize
import com.rosenii.player.ui.LayoutSettings
import com.rosenii.player.ui.HomePages
import com.rosenii.player.ui.AppRouteStack
import com.rosenii.player.ui.ThemeMode
import com.rosenii.player.player.ChannelMode
import com.rosenii.player.player.PREF_CHANNEL_MODE
import com.rosenii.player.player.SubtitleStyle
import com.rosenii.player.player.VideoColor
import platform.Foundation.NSDate
import platform.Foundation.NSUserDefaults
import platform.Foundation.timeIntervalSince1970

internal fun nowMs(): Long = (NSDate().timeIntervalSince1970 * 1000.0).toLong()

/** One music-source call; null when the plugin cannot do it or fails, cancellation still propagates. */
private suspend fun <T> safePluginCall(block: suspend () -> T): T? = try {
    block()
} catch (e: CancellationException) {
    throw e
} catch (_: Exception) {
    null
}

/** Cover image bytes of a fetched song; null on any failure or when the answer is too large. */
private suspend fun fetchCoverBytes(url: String): ByteArray? = try {
    val response = iosHttp(
        url = url,
        headers = mapOf(
            "User-Agent" to
                "Mozilla/5.0 (Linux; Android 14; Pixel 8) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/124.0.0.0 Mobile Safari/537.36",
        ),
        timeoutSeconds = 30.0,
    )
    if (response.status !in 200..299) {
        null
    } else {
        response.data?.takeIf { it.length.toLong() <= 8L * 1024 * 1024 }?.toByteArray()
    }
} catch (e: CancellationException) {
    throw e
} catch (_: Exception) {
    null
}

class IosToast(val text: String)

private const val SEARCH_QUEUE_LOADED = 1
private const val SEARCH_QUEUE_NEW_LIST = 2

/** All mutable app state of the iOS build: persisted preferences, the imported library, and the playback queue. */
@Stable
class IosAppState(
    val store: KeyValueStore,
    val playback: PlayerController,
    val collections: AppCollectionsState,
    val routes: AppRouteStack,
) {
    val network = IosNetworkStore(store)

    init {
        applyIosAudioEffects(store)
        com.rosenii.player.player.MpvUserConfig.load(store)
    }

    /** Bumped whenever fetched lyrics / covers were stored, so the player reloads them. */
    private var songMetaVersionState by mutableIntStateOf(0)
    val songMetaVersion: Int get() = songMetaVersionState

    /** Cover & lyrics search in the music sources: matching and limits are shared, the plugin calls are iOS's. */
    val songMetaFetcher: SongMetaFetcher by lazy {
        SongMetaFetcher(
            cache = iosSongMeta,
            tried = SongMetaTried(store),
            nowMs = ::nowMs,
            sources = { AudioSources.list(network.subscriptions.entries).take(SONG_MATCH_MAX_SOURCES) },
            search = { source, query ->
                safePluginCall {
                    val client = network.musicClient
                    val loaded = client.load(source)
                    client.search(loaded, query, 1).audioSongs(source)
                } ?: emptyList()
            },
            lyric = { source, raw ->
                safePluginCall {
                    val item = Json.parseToJsonElement(raw) as? JsonObject ?: return@safePluginCall null
                    val client = network.musicClient
                    client.lyric(client.load(source), item)
                }
            },
            artwork = { source, raw ->
                safePluginCall {
                    val item = Json.parseToJsonElement(raw) as? JsonObject ?: return@safePluginCall null
                    val client = network.musicClient
                    client.artwork(client.load(source), item)
                }
            },
            download = { url -> fetchCoverBytes(url) },
            onStored = { songMetaVersionState++ },
        )
    }

    /** Theme, layout and the custom Home pages, shared with Android's root state. */
    val preferences: AppPreferences by lazy { AppPreferences(store) }

    val themeMode: Int get() = preferences.themeMode

    var language by mutableStateOf(AppLanguage.fromTag(store.getString(KEY_LANGUAGE, null)))
        private set

    val layout: LayoutSettings get() = preferences.layout

    // Before anything below reads a setting.
    init {
        migrateIosSettingsKeys(store)
        // Apply the saved player settings through the shared controller, same meaning as on Android.
        playback.setChannelMode(store.getInt(PREF_CHANNEL_MODE, ChannelMode.AUTO).coerceIn(0, 2))
        playback.setVideoColor(VideoColor.read(store))
        playback.setSubtitleStyle(SubtitleStyle.read(store))
        playback.setSkipIntroOutro(store.getBoolean(PREF_SKIP_INTRO_OUTRO, false))
        playback.setSkipSettings(SkipSettings.read(store))
        playback.loadPlayMode(store, music = true)
    }

    /** The rest of the Settings rows (M Pro, search/music choices, home page …), persisted like Android's. */
    var misc by mutableStateOf(IosMiscSettings.read(store))
        private set

    /** Pages the user made the app's Home, and which one is active; shared model with Android. */
    val homePages: HomePages get() = preferences.homePages

    /** Music page's bound VOD sites, keyed `<subscription id>|<site toggleId>`, persisted like Android's binding. */
    var boundSiteKeys by mutableStateOf(readBoundSites())
        private set

    val proUnlocked: Boolean get() = misc.proUnlocked
    val activeHome: LibraryKind? get() = homePages.active
    /** The Emby source shown while Emby is the Home page; -1 when none was chosen yet. */
    val homeEmbySource: Long get() = preferences.homeEmbySource

    fun updateHomeEmbySource(id: Long) = preferences.updateHomeEmbySource(id)

    var playbackSettings by mutableStateOf(IosPlaybackSettings.read(store))
        private set

    private val privateHide = PrivateHideStore(store)
    var hidden by mutableStateOf(privateHide.read())
        private set

    /** Photos assets hidden in the private space (`ph://…` addresses); Photos has no folder to move them out of. */
    var hiddenPhotos by mutableStateOf(readHiddenPhotos())
        private set

    fun setPhotoHidden(uri: String, hidden: Boolean) {
        val next = if (hidden) hiddenPhotos + uri else hiddenPhotos - uri
        hiddenPhotos = next
        store.edit().putString(KEY_HIDDEN_PHOTOS, next.joinToString("\n")).apply()
    }

    private fun readHiddenPhotos(): Set<String> =
        store.getString(KEY_HIDDEN_PHOTOS, null).orEmpty().split('\n').filter { it.isNotEmpty() }.toSet()

    /** The imported files, scanned by the platform and held in the shared media-library state. */
    val mediaLibrary = MediaLibraryController { filter ->
        MediaStorage.scan(store, filter).toMediaLibrary()
    }

    val libraryLoading: Boolean get() = mediaLibrary.loading

    /** What the app lists: everything imported except what the private space hides. */
    val library: List<MediaEntry> by derivedStateOf {
        mediaLibrary.library.items.filterNot { hidden.contains(it.folderPath, it.fileName) }
    }

    /** The hidden files, for the private space page. */
    val privateMedia: List<MediaEntry> by derivedStateOf {
        mediaLibrary.library.items.filter { hidden.contains(it.folderPath, it.fileName) }
    }

    fun hideMedia(media: MediaEntry) = updateHidden(hidden.hideFile(media.folderPath, media.fileName))

    fun hideFolder(folder: String) {
        if (folder.isEmpty()) {
            // The root holds later imports too, so only what is in it now is hidden.
            updateHidden(library.filter { it.folderPath.isEmpty() }.fold(hidden) { all, media -> all.hideFile("", media.fileName) })
        } else {
            updateHidden(hidden.hideFolder(folder))
        }
    }

    fun unhideFile(path: String) = updateHidden(hidden.unhideFile(path))

    fun unhideFolder(folder: String) = updateHidden(hidden.unhideFolder(folder))

    private fun updateHidden(next: HiddenMedia) {
        privateHide.write(next)
        hidden = next
        // A hidden item also leaves the queue, so the player and the lock screen stop showing it.
        val paths = privateMedia.mapTo(HashSet()) { it.uri }
        val queued = playback.queue.indices.filter { playback.queue[it].localPath in paths }.toSet()
        if (queued.isNotEmpty()) playback.removeTracks(queued)
    }

    /** The app-level history: imported files, streams and VOD resume positions in their shared stores. */
    val history = AppHistoryState.ios(store)

    /** The shared root state, owned by this iOS state object. */
    val root: AppRootState by lazy {
        AppRootState(preferences, routes, mediaLibrary, collections, history, ::nowMs)
    }

    val playbackState: AppPlaybackState get() = root.playback

    fun vodPosition(key: String): Long = if (playbackSettings.resumePlayback) history.positionForVod(key) else 0L

    /** A queue item for an address from the stream history; a WebDAV account is looked up again, never stored there. */
    internal fun historyTrack(url: String, title: String, isVideo: Boolean, artist: String?): PlayerItem {
        val track = remoteIosTrack(url, title, isVideo, artist)
        val source = network.sources.firstOrNull {
            it.type == IosNetworkType.WebDav && (it.username.isNotEmpty() || it.password.isNotEmpty()) &&
                urlOrigin(it.address) == urlOrigin(url)
        } ?: return track
        return track.copy(headers = listOf("Authorization: " + basicAuth(source.username, source.password)))
    }

    /** Which list the Media tab shows. */
    var browseKind by mutableStateOf(LibraryKind.Videos)

    /** Video is rendered as audio only ("Listen only"). Reset whenever a new queue starts. */
    var audioOnly by mutableStateOf(false)

    init {
        // Older iOS builds stored only the current home page (ios_home_page) while custom Home did not work; keep
        // the page in the long-press list but do not open the app on an untested embedded page automatically.
        if (homePages.pages.isEmpty() && misc.homePage.isNotBlank()) {
            val supported = setOf(LibraryKind.Music, LibraryKind.Videos, LibraryKind.Folders)
            val legacy = LibraryKind.entries.firstOrNull { it.name == misc.homePage && it in supported }
            if (legacy != null) {
                preferences.updateHomePages(HomePages(pages = listOf(legacy), current = null))
            }
        }
        // A build between the first custom-home attempt and this fix could persist an active embedded Home that
        // crashes at launch on a fresh process. Reset the active tab once; the regular Home is always safe, and the
        // user can pick a custom Home again from Settings / the navigation-bar long press.
        if (!store.getBoolean(KEY_HOME_CURRENT_RESET, false)) {
            if (homePages.current != null) {
                preferences.selectHomePage(null)
            }
            store.edit().putBoolean(KEY_HOME_CURRENT_RESET, true).apply()
        }
        playback.settings = playbackSettings
        // Switching to another video in the player playlist / next / previous resumes where it was left, as on
        // Android's switchPlaylistVideo. Music always starts from the beginning; a position at the very end is ignored.
        playback.startPositionFor = { track ->
            if (!track.isVideo || track.live != null || !playbackSettings.resumePlayback) {
                0L
            } else {
                val remembered = when {
                    track.resumeKey != null -> history.positionForVod(track.resumeKey)
                    track.localFileName != null -> history.localPosition(track.localFileName)
                    else -> history.positionForStream(track.url)
                }
                val duration = track.durationMs
                if (remembered <= 0L || (duration > 0L && remembered >= duration - 5_000L)) 0L else remembered
            }
        }
        // History recording is hooked to the controller by the shared playback state.
        playbackState.attach(playback)
    }

    fun setThemeMode(mode: Int) {
        preferences.updateThemeMode(mode)
    }

    fun setLanguage(next: AppLanguage) {
        language = next
        store.edit().putString(KEY_LANGUAGE, next.tag).apply()
        // iOS picks the app language at launch, so Settings notes that the change applies next time.
        val defaults = NSUserDefaults.standardUserDefaults
        if (next == AppLanguage.System) {
            defaults.removeObjectForKey("AppleLanguages")
        } else {
            val tag = when (next) {
                AppLanguage.SimplifiedChinese -> "zh-Hans-CN"
                AppLanguage.TraditionalChinese -> "zh-Hant-TW"
                else -> next.tag
            }
            defaults.setObject(listOf(tag), "AppleLanguages")
        }
    }

    fun updateLayout(next: LayoutSettings) {
        preferences.updateLayout(next)
    }

    fun updateMisc(next: IosMiscSettings) {
        val cacheChanged = next.netMusicCacheMb != misc.netMusicCacheMb
        misc = next
        IosMiscSettings.write(store, next)
        if (cacheChanged) IosMusicCache.applyLimitMb(next.netMusicCacheMb)
    }

    /** Settings → 布局 → 自定义首页: make [kind] the Home tab (or regular Home for null). */
    fun pickHomePage(kind: LibraryKind?) {
        preferences.updateHomePages(if (kind == null) preferences.homePages.select(null) else preferences.homePages.set(kind))
        updateMisc(misc.copy(homePage = kind?.name.orEmpty()))
    }

    /** Library More menu: add/remove [kind] from the Home choices. */
    fun toggleHomePage(kind: LibraryKind) {
        preferences.toggleHomePage(kind)
        updateMisc(misc.copy(homePage = preferences.homePages.current?.name.orEmpty()))
    }

    /** Bottom navigation long-press: switch the active Home page without changing the list. */
    fun selectHomePage(kind: LibraryKind?) {
        preferences.selectHomePage(kind)
        updateMisc(misc.copy(homePage = preferences.homePages.current?.name.orEmpty()))
    }

    fun updateBoundSites(keys: Set<String>) {
        boundSiteKeys = keys
        store.edit().putString(KEY_MUSIC_BOUND, keys.joinToString("\n")).apply()
    }

    private fun readBoundSites(): Set<String> =
        store.getString(KEY_MUSIC_BOUND, "").orEmpty().split('\n').mapNotNull { it.takeIf(String::isNotBlank) }.toSet()

    fun updatePlaybackSettings(next: IosPlaybackSettings) {
        val filterChanged = next.filterShortAudio != playbackSettings.filterShortAudio
        playbackSettings = next
        playback.settings = next
        IosPlaybackSettings.write(store, next)
        playback.setSkipSettings(SkipSettings.read(store))
        if (filterChanged) {
            mediaLibrary.filterShortAudio = next.filterShortAudio
            reloadLibrary()
        }
    }

    fun reloadLibrary() {
        mediaLibrary.refresh()
    }

    fun toggleFavorite(media: MediaEntry) {
        collections.toggleFavorite(media.fileName)
    }

    /** Starts [media] inside [source]; when [fromStart] is true the saved position is ignored. */
    fun play(media: MediaEntry, source: List<MediaEntry> = emptyList(), explicitStartMs: Long? = null, fromStart: Boolean = false) {
        val queue = source.ifEmpty { listOf(media) }
        val queueClean = queue.filter { LocalMediaTypes.isVideo(it.fileName) != null }
        // By address first: two folders may hold files of the same name.
        val index = queueClean.indexOfFirst { it.uri == media.uri }.takeIf { it >= 0 }
            ?: queueClean.indexOfFirst { it.fileName == media.fileName }.coerceAtLeast(0)
        val saved = history.localPosition(media.fileName)
        val startMs = when {
            fromStart -> 0L
            explicitStartMs != null -> if (playbackSettings.resumePlayback) explicitStartMs else 0L
            playbackSettings.resumePlayback -> saved
            else -> 0L
        }
        val tapped = queueClean.getOrNull(index)?.toIosTrack()
        if (!fromStart && tapped != null && playback.continueIfLoaded(tapped)) return
        val isVideo = tapped?.isVideo == true
        audioOnly = false
        playback.loadPlayMode(store, music = !isVideo)
        playback.setSpeed(startSpeed(isVideo))
        // Remembered positions are for video only: music always starts from the beginning, as on Android.
        playback.playQueue(queueClean.map { it.toIosTrack() }, index, if (isVideo) startMs else 0L)
    }

    /**
     * A tapped library item: a video plays among the videos of its folder (Android's localVideoPlaylist), whatever
     * list it was tapped in; a song plays in [musicQueue], or among every local song in the Music page's order
     * when none is given. "Play all" and playlists keep their own queue via [play].
     */
    fun open(media: MediaEntry, musicQueue: List<MediaEntry> = emptyList(), explicitStartMs: Long? = null) {
        val queue = if (media.isVideo) {
            folderSiblings(library.filter { it.isVideo }, media, { it.folderPath }, { it.fileName })
        } else {
            musicQueue.ifEmpty { allMusicQueue(media) }
        }
        play(media, queue, explicitStartMs)
    }

    /** Every local song in the Music page's order; empty when [media] is not one of them. */
    private fun allMusicQueue(media: MediaEntry): List<MediaEntry> {
        val songs = library.filter { !it.isVideo }
        if (songs.none { it.uri == media.uri }) return emptyList()
        // The history knows a local file by its name.
        val playedAt = history.entries.associate { it.uri to it.updatedAt }
        val opened = songs.associate { it.uri to (playedAt[it.fileName] ?: 0L) }
        return songs.musicQueue(layout.view(ViewPage.Music), opened)
    }

    private fun startSpeed(isVideo: Boolean): Float =
        if (isVideo) com.rosenii.player.ui.GestureSettings.read(store).defaultSpeed else playbackSettings.defaultSpeed

    /** A short message shown over the whole app (the Android toast). A new instance restarts its timer. */
    var toast by mutableStateOf<IosToast?>(null)

    /** The tapped search result that is still being resolved; a newer tap cancels it. */
    var searchPlayJob: kotlinx.coroutines.Job? = null

    /** Plays a tapped search result as Settings → 搜索结果加入播放列表 says; [followers] are the other loaded results. */
    fun playSearchResult(track: PlayerItem, followers: List<PlayerItem>) {
        if (misc.searchQueueMode == SEARCH_QUEUE_NEW_LIST && playback.continueIfLoaded(track)) return
        audioOnly = false
        playback.loadPlayMode(store, music = !track.isVideo)
        playback.setSpeed(playbackSettings.defaultSpeed)
        when (misc.searchQueueMode) {
            SEARCH_QUEUE_NEW_LIST -> playback.playQueue(listOf(track) + followers, 0)
            SEARCH_QUEUE_LOADED -> {
                playback.playJoined(track)
                val known = playback.queue.mapTo(HashSet()) { it.id }
                playback.append(followers.filter { known.add(it.id) })
            }
            else -> playback.playJoined(track)
        }
    }

    /** The play queue as rows. A local song's cover is read from its file, so only other songs are looked up. */
    fun queueRows(tracks: List<PlayerItem>): List<QueueEntry> =
        queueEntries(tracks, uriOf = { it.localPath ?: it.songMetaKey?.let { key -> SONG_META_COVER + key } }) { track -> if (track.localPath == null) queueCover(track) else null }

    /** The cover of a queued network song that has none yet, asked of its music source; the stream is not resolved. */
    private suspend fun queueCover(track: PlayerItem): String? {
        val item = track.favoriteItem ?: return null
        item.thumbnailUri?.trim()?.takeIf { it.isNotEmpty() }?.let { return if (it.startsWith("//")) "https:$it" else it }
        if (!isMusicAudioSiteKey(item.siteKey)) return null
        val source = musicAudioSourceOf(item.siteKey, AudioSources.list(network.subscriptions.entries)) ?: return null
        val song = audioSongFromFavorite(source, item.target, item.name, item.artist, null, item.extra)
        val raw = Json.parseToJsonElement(song.raw) as? JsonObject ?: return null
        return safePluginCall {
            val client = network.musicClient
            client.artwork(client.load(source), raw)
        }
    }

    /** A queued song of a music source as a player item, resolved when it is played (playlists / favorites). */
    fun networkFavoriteTrack(item: FavoriteItem): PlayerItem? {
        if (item.kind != FavoriteKind.NetworkSong) return null
        if (!isMusicAudioSiteKey(item.siteKey)) return siteFavoriteTrack(item)
        val sources = AudioSources.list(network.subscriptions.entries)
        val preferred = musicAudioSourceOf(item.siteKey, sources)
        val preferredSong = preferred?.let { source ->
            runCatching {
                audioSongFromFavorite(source, item.target, item.name, item.artist, item.thumbnailUri, item.extra)
            }.getOrNull()
        }
        val preferredRaw = preferredSong?.let {
            runCatching { Json.parseToJsonElement(it.raw) as? JsonObject }.getOrNull()
        }
        val client = network.musicClient
        val quality = SettingsKeys.qualityAt(misc.netMusicQuality)
        val cacheKey = IosMusicCache.keyOf(item.siteKey, item.target, quality)
        return remoteIosTrack(item.key, item.name, false, item.artist ?: preferredSong?.artist).copy(
            id = item.key,
            favoriteItem = item,
            album = preferredSong?.album,
            durationMs = preferredSong?.durationMs ?: 0L,
            artworkUrl = item.thumbnailUri ?: preferredSong?.coverUrl,
            metaKey = "net:${item.key}",
            pluginSiteKey = item.siteKey,
            pluginLyric = if (preferred != null && preferredRaw != null) {
                { safePluginCall { client.lyric(client.load(preferred), preferredRaw) } }
            } else {
                null
            },
            pluginComments = if (preferred != null && preferredRaw != null) {
                { page -> safePluginCall { client.comments(client.load(preferred), preferredRaw, page) } }
            } else {
                null
            },
            pluginArtist = if (preferred != null) {
                { name -> safePluginCall { MusicCatalog.artistSheet(preferred, name) } }
            } else {
                null
            },
            resolve = {
                IosMusicCache.cachedUrl(cacheKey) ?: run {
                    val resolved = resolveFavoriteMedia(item) ?: error("No music source could resolve this song")
                    val media = resolved.second
                    val song = resolved.first
                    IosMusicCache.startCaching(
                        cacheKey,
                        item.name,
                        item.artist ?: song.artist,
                        media,
                        item.siteKey,
                        item.target,
                        quality,
                        song.raw,
                        item.thumbnailUri ?: song.coverUrl,
                    )
                    media.url
                }
            },
            resolveQuality = quality@{ level ->
                val resolved = resolveFavoriteMedia(item, level) ?: return@quality null
                val (song, media) = resolved
                val cacheKeyAtLevel = IosMusicCache.keyOf(item.siteKey, item.target, level)
                IosMusicCache.startCaching(
                    cacheKeyAtLevel,
                    item.name,
                    item.artist ?: song.artist,
                    media,
                    item.siteKey,
                    item.target,
                    level,
                    song.raw,
                    item.thumbnailUri ?: song.coverUrl,
                )
                pluginTrack(
                    source = song.source,
                    song = song,
                    favorite = item,
                    artworkUrl = item.thumbnailUri ?: song.coverUrl,
                    idOverride = item.key,
                    metaKeyOverride = "net:${item.key}",
                    urlOverride = media.url,
                    headersOverride = media.headers.map { "${it.key}: ${it.value}" },
                    resolved = true,
                )
            },
        )
    }

    /** A favorited song of a bound VOD music site: resolved through that site when it is played. */
    private fun siteFavoriteTrack(item: FavoriteItem): PlayerItem? {
        if (VodAggregate.sites(network.subscriptions.entries).none { it.bindKey == item.siteKey }) return null
        val songItem = EmbyItem(
            id = item.target,
            name = item.name,
            type = "Series",
            isFolder = true,
            mediaType = null,
            overview = null,
            genres = emptyList(),
            productionYear = 0,
            runtimeMs = 0L,
            officialRating = item.artist,
            communityRating = 0f,
            imageTag = item.thumbnailUri,
            backdropTag = null,
            parentId = null,
            seriesName = null,
            seasonNumber = 0,
            episodeNumber = 0,
            played = false,
            resumeMs = 0L,
            playedPercentage = 0f,
        )
        return remoteIosTrack(item.key, item.name, false, item.artist).copy(
            id = item.key,
            favoriteItem = item,
            artworkUrl = item.thumbnailUri?.let { if (it.startsWith("//")) "https:$it" else it },
            metaKey = "net:${item.key}",
            resolve = {
                val current = VodAggregate.sites(network.subscriptions.entries)
                    .firstOrNull { it.bindKey == item.siteKey }
                    ?: error("站点已被移除或停用")
                val provider = VodProvider(IosSourcePlatform, current.site, current.spider, VodLabels("", "", "", ""))
                val target = provider.firstPlayable(songItem) ?: error("站点没有这首歌的播放线路")
                val url = provider.immediatePlaybackUrl(target) ?: provider.playbackUrl(target)
                if (!provider.isAudioUrl(url)) error("站点返回的不是音频")
                url
            },
        )
    }

    private fun normalizedTitle(text: String): String =
        text.lowercase().filter { it.isLetterOrDigit() }

    /**
     * Resolves a playlist / favorite song without binding it to one source: the source in [FavoriteItem.siteKey]
     * first, then every other enabled source searched by title and artist.
     */
    private suspend fun resolveFavoriteMedia(item: FavoriteItem, level: String? = null): Pair<AudioSong, PluginMedia>? {
        val sources = AudioSources.list(network.subscriptions.entries)
        if (sources.isEmpty()) return null
        val preferredKey = item.siteKey.removePrefix(AUDIO_SITE_PREFIX)
        val ordered = buildList {
            sources.firstOrNull { it.key == preferredKey }?.let(::add)
            sources.filterTo(this) { it.key != preferredKey }
        }
        val client = network.musicClient
        val qualities = if (level != null) listOf(level) else SettingsKeys.qualityFallbackOrder(SettingsKeys.qualityAt(misc.netMusicQuality))
        val queries = listOf(
            listOfNotNull(item.name.takeIf { it.isNotBlank() }, item.artist?.takeIf { it.isNotBlank() }).joinToString(" "),
            item.name,
        ).filter { it.isNotBlank() }.distinct()
        val wantedTitle = normalizedTitle(item.name)
        for (source in ordered) {
            val loaded = try {
                client.load(source)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                continue
            }
            if (source.key == preferredKey) {
                val song = runCatching {
                    audioSongFromFavorite(source, item.target, item.name, item.artist, item.thumbnailUri, item.extra)
                }.getOrNull()
                val raw = song?.let {
                    runCatching { Json.parseToJsonElement(it.raw) as? JsonObject }.getOrNull()
                }
                if (song != null && raw != null) {
                    val media = try {
                        client.media(loaded, raw, qualities)
                    } catch (e: CancellationException) {
                        throw e
                    } catch (_: Exception) {
                        null
                    }
                    if (media != null) return song to media
                }
            }
            for (query in queries) {
                val page = try {
                    client.search(loaded, query, 1)
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Exception) {
                    continue
                }
                val hit = page.songs.firstOrNull {
                    normalizedTitle(it.entry.title) == wantedTitle || wantedTitle.isEmpty()
                } ?: continue
                val media = try {
                    client.media(loaded, hit.raw, qualities)
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Exception) {
                    null
                }
                if (media != null) {
                    val song = audioSongOf(source, hit.raw) ?: audioSongFromFavorite(
                        source, hit.id, hit.entry.title, hit.entry.artist, hit.entry.artwork, hit.raw.toString(),
                    )
                    return song to media
                }
            }
        }
        return null
    }

    /**
     * One song of a music source with both resolve paths: its initial stream at the default quality, and the
     * in-player quality menu (`resolveQuality`) usable from Discover, playlists and favorites too, not only search.
     */
    private fun pluginTrack(
        source: AudioSource,
        song: AudioSong,
        favorite: FavoriteItem,
        artworkUrl: String?,
        idOverride: String? = null,
        metaKeyOverride: String? = null,
        urlOverride: String? = null,
        headersOverride: List<String> = emptyList(),
        resolved: Boolean = false,
    ): PlayerItem {
        val raw = runCatching { Json.parseToJsonElement(song.raw) as? JsonObject }.getOrNull()
        val client = network.musicClient
        val siteKey = audioSiteKeyOf(source)
        fun build(url: String?, headers: List<String>, isResolved: Boolean): PlayerItem =
            remoteIosTrack(url ?: song.entry.uri, song.title, false, song.artist).copy(
                id = idOverride ?: song.entry.uri,
                url = url ?: song.entry.uri,
                favoriteItem = favorite,
                headers = headers,
                album = song.album,
                durationMs = song.durationMs,
                sizeBytes = 0L,
                artworkUrl = artworkUrl,
                metaKey = metaKeyOverride ?: "net:${song.entry.uri}",
                pluginSiteKey = siteKey,
                pluginLyric = { if (raw == null) null else safePluginCall { client.lyric(client.load(source), raw) } },
                pluginComments = { page ->
                    if (raw == null) null else safePluginCall { client.comments(client.load(source), raw, page) }
                },
                pluginArtist = { name -> safePluginCall { MusicCatalog.artistSheet(source, name) } },
                resolve = if (isResolved) {
                    null
                } else {
                    {
                        val quality = SettingsKeys.qualityAt(misc.netMusicQuality)
                        val cacheKey = IosMusicCache.keyOf(siteKey, song.id, quality)
                        IosMusicCache.cachedUrl(cacheKey) ?: run {
                            val item = raw ?: error("Missing song item")
                            val media = client.media(client.load(source), item, SettingsKeys.qualityFallbackOrder(quality))
                            if (media != null) {
                                IosMusicCache.startCaching(
                                    cacheKey, song.title, song.artist, media, siteKey, song.id, quality,
                                    song.raw, artworkUrl,
                                )
                                media.url
                            } else {
                                client.resolve(client.load(source), item)
                            }
                        }
                    }
                },
                resolveQuality = quality@{ level ->
                    val cacheKey = IosMusicCache.keyOf(siteKey, song.id, level)
                    val cached = IosMusicCache.cachedUrl(cacheKey)
                    val media = if (cached == null && raw != null) {
                        try {
                            client.media(client.load(source), raw, listOf(level))
                        } catch (e: CancellationException) {
                            throw e
                        } catch (_: Exception) {
                            null
                        }
                    } else {
                        null
                    }
                    if (cached == null && media == null) {
                        null
                    } else {
                        if (media != null) {
                            IosMusicCache.startCaching(
                                cacheKey, song.title, song.artist, media, siteKey, song.id, level,
                                song.raw, artworkUrl,
                            )
                        }
                        build(
                            cached ?: media!!.url,
                            media?.headers?.map { "${it.key}: ${it.value}" }.orEmpty(),
                            true,
                        )
                    }
                },
            )
        return build(urlOverride, headersOverride, resolved)
    }

    /** A song of a music source as a player item, resolved through its plugin when it is played. */
    fun audioSongTrack(source: AudioSource, song: AudioSong): PlayerItem {
        val siteKey = audioSiteKeyOf(source)
        val favorite = FavoriteItem(
            kind = FavoriteKind.NetworkSong,
            name = song.title,
            target = song.id,
            thumbnailUri = song.coverUrl,
            siteKey = siteKey,
            artist = song.artist,
            extra = song.raw,
        )
        return pluginTrack(source, song, favorite, song.coverUrl)
    }

    /** A tapped row of a list; [restart] is for "play all", which starts over even on the song that is playing. */
    fun playQueue(tracks: List<PlayerItem>, index: Int, startMs: Long = 0L, restart: Boolean = false) {
        if (tracks.isEmpty()) return
        if (!restart && tracks.getOrNull(index)?.let(playback::continueIfLoaded) == true) return
        audioOnly = false
        val isVideo = tracks.getOrNull(index)?.isVideo == true
        playback.loadPlayMode(store, music = !isVideo)
        playback.setSpeed(startSpeed(isVideo))
        playback.playQueue(tracks, index, startMs)
    }

    fun playStream(url: String, title: String, isVideo: Boolean) {
        if (playback.continueIfLoaded(remoteIosTrack(url, title, isVideo))) return
        audioOnly = false
        playback.loadPlayMode(store, music = !isVideo)
        playback.setSpeed(startSpeed(isVideo))
        playback.playQueue(listOf(remoteIosTrack(url, title, isVideo)), 0)
    }

    fun mediaFor(fileNames: List<String>): List<MediaEntry> {
        val byName = library.associateBy { it.fileName }
        return fileNames.mapNotNull { byName[it] }
    }

    fun track(media: MediaEntry, source: List<MediaEntry> = emptyList(), explicitStartMs: Long? = null): Pair<List<PlayerItem>, Int> {
        val queue = source.ifEmpty { listOf(media) }
        val index = queue.indexOfFirst { it.fileName == media.fileName }.coerceAtLeast(0)
        return queue.map { it.toIosTrack() } to index
    }

    fun deleteMedia(media: MediaEntry) {
        if (playback.currentTrack?.localFileName == media.fileName) playback.stop()
        MediaStorage.delete(media)
        collections.removeLocalFile(media.fileName)
        history.removeLocal(media.fileName)
        reloadLibrary()
    }

    /** Null when the name is taken or cannot be written; otherwise the new display name. */
    fun renameMedia(media: MediaEntry, requested: String): String? {
        if (playback.currentTrack?.localFileName == media.fileName) playback.stop()
        val newName = MediaStorage.rename(media, requested) ?: return null
        if (newName == media.fileName) return newName
        collections.renameLocalFile(media.fileName, newName, newName)
        history.renameLocal(media.fileName, newName)
        reloadLibrary()
        return newName
    }

    fun deleteAllMedia() {
        playback.stop()
        library.forEach { MediaStorage.delete(it) }
        collections.clearLocal()
        history.clearLocal { true }
        reloadLibrary()
    }

    fun favoriteTracks(): List<MediaEntry> {
        val byName = library.associateBy { it.fileName }
        return collections.localFavoriteItems().mapNotNull { byName[it.target] }
    }

    val totalBytes: Long get() = library.sumOf { it.sizeBytes }

    val libraryStats: String get() = "${library.size} · ${formatFileSize(totalBytes)}"

    private companion object {
        const val KEY_LANGUAGE = "language"
        const val KEY_MUSIC_BOUND = "ios_music_bound_sites_v1"
        const val KEY_HOME_CURRENT_RESET = "ios_home_current_reset_v1"
        const val KEY_HIDDEN_PHOTOS = "ios_hidden_photos_v1"
    }
}

/** The iOS imported files in the shared library model used by the Android/iOS HomePage UI. */
fun IosAppState.toSharedLibrary(): MediaLibrary {
    val entries = library
    val folders = library.groupBy { it.folderPath }.map { (path, items) ->
        MediaFolder(path = path, name = items.first().folderName, items = items)
    }
    return MediaLibrary(
        items = entries,
        videos = entries.filter { it.isVideo },
        music = entries.filter { !it.isVideo },
        folders = folders,
    )
}

fun IosAppState.sharedRecent(): List<RecentPlay> {
    val byName = library.associateBy { it.fileName }
    return history.entries.mapNotNull { recent ->
        val media = byName[recent.uri] ?: return@mapNotNull null
        RecentPlay(
            uri = media.uri,
            title = media.title,
            isVideo = media.isVideo,
            durationMs = if (recent.durationMs > 0L) recent.durationMs else media.durationMs,
            positionMs = recent.positionMs,
            updatedAt = recent.updatedAt,
            artist = media.artist,
            listenCount = recent.listenCount,
        )
    }
}

fun IosAppState.sharedFavorites(): List<FavoriteItem> {
    val byName = library.associateBy { it.fileName }
    val hiddenNames = privateMedia.mapTo(HashSet()) { it.fileName }
    return collections.favoriteItems.mapNotNull { favorite ->
        if (favorite.kind == FavoriteKind.LocalFolder && favorite.target in hidden.folders) {
            null
        } else if (favorite.kind == FavoriteKind.LocalMedia) {
            if (favorite.target in hiddenNames) {
                null
            } else {
                val media = byName[favorite.target]
                FavoriteItem(
                    kind = FavoriteKind.LocalMedia,
                    name = media?.title ?: favorite.target.substringBeforeLast('.', favorite.target),
                    target = media?.uri ?: favorite.target,
                    isVideo = media?.isVideo ?: false,
                    addedAt = favorite.addedAt,
                )
            }
        } else {
            favorite
        }
    }
}
