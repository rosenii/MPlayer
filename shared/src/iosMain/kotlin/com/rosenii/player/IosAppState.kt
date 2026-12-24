package com.rosenii.player

import com.rosenii.player.library.urlOrigin
import com.rosenii.player.library.isReplayableStream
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
import com.rosenii.player.library.LocalMedia
import com.rosenii.player.library.LocalMediaTypes
import com.rosenii.player.library.FavoriteItem
import com.rosenii.player.library.HiddenMedia
import com.rosenii.player.library.PrivateHideStore
import com.rosenii.player.library.FavoriteKind
import com.rosenii.player.library.MediaEntry
import com.rosenii.player.library.MediaFolder
import com.rosenii.player.library.MediaLibrary
import com.rosenii.player.library.RecentPlay
import com.rosenii.player.library.LocalRecent
import com.rosenii.player.library.LocalRecents
import com.rosenii.player.library.PlaybackHistory
import com.rosenii.player.library.MediaStorage
import com.rosenii.player.library.formatFileSize
import com.rosenii.player.ui.LayoutSettings
import com.rosenii.player.ui.HomePages
import com.rosenii.player.ui.ThemeMode
import com.rosenii.player.player.ChannelMode
import com.rosenii.player.player.PREF_CHANNEL_MODE
import com.rosenii.player.player.SubtitleStyle
import com.rosenii.player.player.VideoColor
import platform.Foundation.NSDate
import platform.Foundation.NSUserDefaults
import platform.Foundation.timeIntervalSince1970

internal fun nowMs(): Long = (NSDate().timeIntervalSince1970 * 1000.0).toLong()

class IosToast(val text: String)

private const val SEARCH_QUEUE_LOADED = 1
private const val SEARCH_QUEUE_NEW_LIST = 2

/** All mutable app state of the iOS build: persisted preferences, the imported library, and the playback queue. */
@Stable
class IosAppState(
    val store: KeyValueStore,
    val playback: PlayerController,
    val collections: IosCollections,
) {
    val network = IosNetworkStore(store)

    var themeMode by mutableIntStateOf(store.getInt(KEY_THEME_MODE, ThemeMode.System))
        private set

    var language by mutableStateOf(AppLanguage.fromTag(store.getString(KEY_LANGUAGE, null)))
        private set

    var layout by mutableStateOf(LayoutSettings.read(store))
        private set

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
    var homePages by mutableStateOf(HomePages.read(store))
        private set

    /** Music page's bound VOD sites, keyed `<subscription id>|<site toggleId>`, persisted like Android's binding. */
    var boundSiteKeys by mutableStateOf(readBoundSites())
        private set

    val proUnlocked: Boolean get() = misc.proUnlocked
    val activeHome: LibraryKind? get() = homePages.active

    var playbackSettings by mutableStateOf(IosPlaybackSettings.read(store))
        private set

    private val privateHide = PrivateHideStore(store)
    var hidden by mutableStateOf(privateHide.read())
        private set

    private var scanned by mutableStateOf(MediaStorage.scan(store, playbackSettings.filterShortAudio))

    /** What the app lists: everything imported except what the private space hides. */
    val library: List<LocalMedia> by derivedStateOf { scanned.filterNot { hidden.contains(it.folder, it.fileName) } }

    /** The hidden files, for the private space page. */
    val privateMedia: List<LocalMedia> by derivedStateOf { scanned.filter { hidden.contains(it.folder, it.fileName) } }

    fun hideMedia(media: LocalMedia) = updateHidden(hidden.hideFile(media.folder, media.fileName))

    fun hideFolder(folder: String) {
        if (folder.isEmpty()) {
            // The root holds later imports too, so only what is in it now is hidden.
            updateHidden(library.filter { it.folder.isEmpty() }.fold(hidden) { all, media -> all.hideFile("", media.fileName) })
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
        val paths = privateMedia.mapTo(HashSet()) { it.path }
        val queued = playback.queue.indices.filter { playback.queue[it].localPath in paths }.toSet()
        if (queued.isNotEmpty()) playback.removeTracks(queued)
    }

    internal val localRecents = LocalRecents(store)
    /** Where VOD videos stopped; kept apart from [localRecents], which lists imported files only. */
    private val vodHistory = PlaybackHistory(store, storeKey = "vod_resume")

    fun vodPosition(key: String): Long = if (playbackSettings.resumePlayback) vodHistory.positionFor(key) else 0L
    var recents by mutableStateOf(localRecents.read())
        private set

    /** Played network addresses, for the Play history page. Imported files stay in [localRecents]. */
    internal val streamHistory = PlaybackHistory(store, storeKey = "stream_history")

    private fun PlayerItem.streamAddress(): String? = url.takeIf {
        localFileName == null &&
            isReplayableStream(it, live != null, lanRequest != null, metaKey != null || pluginLyric != null || resolve != null)
    }

    /** A queue item for an address from [streamHistory]; a WebDAV account is looked up again, never stored there. */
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
                homePages = HomePages(pages = listOf(legacy), current = null)
                homePages.write(store)
            }
        }
        // A build between the first custom-home attempt and this fix could persist an active embedded Home that
        // crashes at launch on a fresh process. Reset the active tab once; the regular Home is always safe, and the
        // user can pick a custom Home again from Settings / the navigation-bar long press.
        if (!store.getBoolean(KEY_HOME_CURRENT_RESET, false)) {
            if (homePages.current != null) {
                homePages = homePages.select(null)
                homePages.write(store)
            }
            store.edit().putBoolean(KEY_HOME_CURRENT_RESET, true).apply()
        }
        playback.settings = playbackSettings
        playback.onPosition = { track, positionMs, durationMs ->
            val resumeKey = track.resumeKey
            // 0 is reported before the saved position has been sought, and must not erase it.
            if (resumeKey != null && positionMs > 0L && durationMs > 0L) {
                val finished = positionMs >= durationMs - 3_000L
                vodHistory.record(
                    RecentPlay(resumeKey, track.title, true, durationMs, if (finished) 0L else positionMs, nowMs()),
                )
            }
            val name = track.localFileName
            if (name != null) {
                localRecents.record(name, positionMs, durationMs, nowMs(), LocalMediaTypes.isVideo(name) == true)
                recents = localRecents.read()
            }
            val address = track.streamAddress()
            // As above: 0 comes before the saved position has been sought.
            if (address != null && positionMs > 0L) {
                val finished = durationMs > 0L && positionMs >= durationMs - 3_000L
                streamHistory.record(
                    RecentPlay(
                        uri = address,
                        title = track.title,
                        isVideo = track.isVideo,
                        durationMs = durationMs.coerceAtLeast(0L),
                        positionMs = if (finished) 0L else positionMs,
                        updatedAt = nowMs(),
                        artist = track.artist,
                    ),
                )
            }
        }
        playback.onListen = { track, durationMs ->
            val name = track.localFileName
            if (name != null) {
                localRecents.addListen(name, nowMs())
                recents = localRecents.read()
            }
            track.streamAddress()?.let { streamHistory.addValidListen(it, track.title, track.artist, nowMs()) }
        }
    }

    fun setThemeMode(mode: Int) {
        themeMode = mode
        store.edit().putInt(KEY_THEME_MODE, mode).apply()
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
        layout = next
        LayoutSettings.write(store, next)
    }

    fun updateMisc(next: IosMiscSettings) {
        misc = next
        IosMiscSettings.write(store, next)
    }

    /** Settings → 布局 → 自定义首页: make [kind] the Home tab (or regular Home for null). */
    fun pickHomePage(kind: LibraryKind?) {
        val next = if (kind == null) homePages.select(null) else homePages.set(kind)
        homePages = next
        next.write(store)
        updateMisc(misc.copy(homePage = kind?.name.orEmpty()))
    }

    /** Library More menu: add/remove [kind] from the Home choices. */
    fun toggleHomePage(kind: LibraryKind) {
        val next = if (kind in homePages.pages) homePages.unset(kind) else homePages.set(kind)
        homePages = next
        next.write(store)
        updateMisc(misc.copy(homePage = next.current?.name.orEmpty()))
    }

    /** Bottom navigation long-press: switch the active Home page without changing the list. */
    fun selectHomePage(kind: LibraryKind?) {
        val next = homePages.select(kind)
        homePages = next
        next.write(store)
        updateMisc(misc.copy(homePage = next.current?.name.orEmpty()))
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
        if (filterChanged) reloadLibrary()
    }

    fun reloadLibrary() {
        scanned = MediaStorage.scan(store, playbackSettings.filterShortAudio)
    }

    fun updateRecents() {
        recents = localRecents.read()
    }

    fun toggleFavorite(media: LocalMedia) {
        collections.toggleFavorite(media.fileName)
    }

    /** Starts [media] inside [source]; when [fromStart] is true the saved position is ignored. */
    fun play(media: LocalMedia, source: List<LocalMedia> = emptyList(), explicitStartMs: Long? = null, fromStart: Boolean = false) {
        val queue = source.ifEmpty { listOf(media) }
        val queueClean = queue.filter { LocalMediaTypes.isVideo(it.fileName) != null }
        val index = queueClean.indexOfFirst { it.fileName == media.fileName }.coerceAtLeast(0)
        val saved = recents.firstOrNull { it.fileName == media.fileName }?.positionMs ?: 0L
        val startMs = when {
            fromStart -> 0L
            explicitStartMs != null -> if (playbackSettings.resumePlayback) explicitStartMs else 0L
            playbackSettings.resumePlayback -> saved
            else -> 0L
        }
        val isVideo = queueClean.getOrNull(index)?.toIosTrack()?.isVideo == true
        audioOnly = false
        playback.loadPlayMode(store, music = !isVideo)
        playback.setSpeed(startSpeed(isVideo))
        // Remembered positions are for video only: music always starts from the beginning, as on Android.
        playback.playQueue(queueClean.map { it.toIosTrack() }, index, if (isVideo) startMs else 0L)
    }

    /**
     * A tapped library item: a video plays among the videos of its folder (Android's localVideoPlaylist), whatever
     * list it was tapped in; a song plays in [musicQueue]. "Play all" and playlists keep their own queue via [play].
     */
    fun open(media: LocalMedia, musicQueue: List<LocalMedia> = emptyList(), explicitStartMs: Long? = null) {
        val queue = if (media.isVideo) {
            folderSiblings(library.filter { it.isVideo }, media, { it.folder }, { it.fileName })
        } else {
            musicQueue
        }
        play(media, queue, explicitStartMs)
    }

    private fun startSpeed(isVideo: Boolean): Float =
        if (isVideo) com.rosenii.player.ui.GestureSettings.read(store).defaultSpeed else playbackSettings.defaultSpeed

    /** A short message shown over the whole app (the Android toast). A new instance restarts its timer. */
    var toast by mutableStateOf<IosToast?>(null)

    /** The tapped search result that is still being resolved; a newer tap cancels it. */
    var searchPlayJob: kotlinx.coroutines.Job? = null

    /** Plays a tapped search result as Settings → 搜索结果加入播放列表 says; [followers] are the other loaded results. */
    fun playSearchResult(track: PlayerItem, followers: List<PlayerItem>) {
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

    fun playQueue(tracks: List<PlayerItem>, index: Int, startMs: Long = 0L) {
        if (tracks.isEmpty()) return
        audioOnly = false
        val isVideo = tracks.getOrNull(index)?.isVideo == true
        playback.loadPlayMode(store, music = !isVideo)
        playback.setSpeed(startSpeed(isVideo))
        playback.playQueue(tracks, index, startMs)
    }

    fun playStream(url: String, title: String, isVideo: Boolean) {
        audioOnly = false
        playback.loadPlayMode(store, music = !isVideo)
        playback.setSpeed(startSpeed(isVideo))
        playback.playQueue(listOf(remoteIosTrack(url, title, isVideo)), 0)
    }

    fun mediaFor(fileNames: List<String>): List<LocalMedia> {
        val byName = library.associateBy { it.fileName }
        return fileNames.mapNotNull { byName[it] }
    }

    fun track(media: LocalMedia, source: List<LocalMedia> = emptyList(), explicitStartMs: Long? = null): Pair<List<PlayerItem>, Int> {
        val queue = source.ifEmpty { listOf(media) }
        val index = queue.indexOfFirst { it.fileName == media.fileName }.coerceAtLeast(0)
        return queue.map { it.toIosTrack() } to index
    }

    fun deleteMedia(media: LocalMedia) {
        if (playback.currentTrack?.localFileName == media.fileName) playback.stop()
        MediaStorage.delete(media)
        collections.removeFile(media.fileName)
        localRecents.remove(media.fileName)
        recents = localRecents.read()
        reloadLibrary()
    }

    /** Null when the name is taken or cannot be written; otherwise the new display name. */
    fun renameMedia(media: LocalMedia, requested: String): String? {
        if (playback.currentTrack?.localFileName == media.fileName) playback.stop()
        val newName = MediaStorage.rename(media, requested) ?: return null
        if (newName == media.fileName) return newName
        collections.renameFile(media.fileName, newName)
        localRecents.rename(media.fileName, newName)
        recents = localRecents.read()
        reloadLibrary()
        return newName
    }

    fun deleteAllMedia() {
        playback.stop()
        library.forEach { MediaStorage.delete(it) }
        collections.clearAll()
        localRecents.clear()
        recents = emptyList()
        reloadLibrary()
    }

    fun favoriteTracks(): List<LocalMedia> {
        val byName = library.associateBy { it.fileName }
        return collections.favorites.mapNotNull { byName[it.fileName] }
    }

    val totalBytes: Long get() = library.sumOf { it.sizeBytes }

    val libraryStats: String get() = "${library.size} · ${formatFileSize(totalBytes)}"

    private companion object {
        const val KEY_THEME_MODE = "theme_mode"
        const val KEY_LANGUAGE = "language"
        const val KEY_MUSIC_BOUND = "ios_music_bound_sites_v1"
        const val KEY_HOME_CURRENT_RESET = "ios_home_current_reset_v1"
    }
}

/** Converts the iOS imported files into the shared library model used by the Android/iOS HomePage UI. */
internal fun LocalMedia.toMediaEntry(): MediaEntry = MediaEntry(
    id = fileName.hashCode().toLong(),
    uri = path,
    fileName = fileName,
    title = title,
    artist = artist,
    album = album,
    durationMs = durationMs,
    dateAddedMs = addedAtMs,
    sizeBytes = sizeBytes,
    mimeType = null,
    folderPath = folder,
    folderName = folderName,
    isVideo = isVideo,
)

fun IosAppState.toSharedLibrary(): MediaLibrary {
    val entries = library.map { it.toMediaEntry() }
    val folders = library.groupBy { it.folder }.map { (path, items) ->
        MediaFolder(path = path, name = items.first().folderName, items = items.map { it.toMediaEntry() })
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
    return recents.mapNotNull { recent ->
        val media = byName[recent.fileName] ?: return@mapNotNull null
        RecentPlay(
            uri = media.path,
            title = media.title,
            isVideo = media.isVideo,
            durationMs = if (recent.durationMs > 0L) recent.durationMs else media.durationMs,
            positionMs = recent.positionMs,
            updatedAt = recent.playedAtMs,
            artist = media.artist,
            listenCount = recent.listenCount,
        )
    }
}

fun IosAppState.sharedFavorites(): List<FavoriteItem> {
    val byName = library.associateBy { it.fileName }
    val hiddenNames = privateMedia.mapTo(HashSet()) { it.fileName }
    val shown = collections.favorites.filter { it.fileName in byName || it.fileName !in hiddenNames }
    return collections.titles + shown.map { favorite ->
        val media = byName[favorite.fileName]
        FavoriteItem(
            kind = FavoriteKind.LocalMedia,
            name = media?.title ?: favorite.fileName.substringBeforeLast('.', favorite.fileName),
            target = media?.path ?: favorite.fileName,
            isVideo = media?.isVideo ?: false,
            addedAt = favorite.addedAtMs,
        )
    }
}
