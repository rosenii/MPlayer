package com.rosenii.player

import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.rosenii.player.library.LibraryKind
import com.rosenii.player.library.LocalMedia
import com.rosenii.player.library.LocalMediaTypes
import com.rosenii.player.library.LocalRecent
import com.rosenii.player.library.LocalRecents
import com.rosenii.player.library.MediaStorage
import com.rosenii.player.library.formatFileSize
import com.rosenii.player.ui.LayoutSettings
import com.rosenii.player.ui.ThemeMode
import platform.Foundation.NSDate
import platform.Foundation.NSUserDefaults
import platform.Foundation.timeIntervalSince1970

internal fun nowMs(): Long = (NSDate().timeIntervalSince1970 * 1000.0).toLong()

/** All mutable app state of the iOS build: persisted preferences, the imported library, and the playback queue. */
@Stable
class IosAppState(
    val store: KeyValueStore,
    val playback: IosPlaybackManager,
    val collections: IosCollections,
) {
    val network = IosNetworkStore(store)

    var themeMode by mutableIntStateOf(store.getInt(KEY_THEME_MODE, ThemeMode.System))
        private set

    var language by mutableStateOf(AppLanguage.fromTag(store.getString(KEY_LANGUAGE, null)))
        private set

    var layout by mutableStateOf(LayoutSettings.read(store))
        private set

    var playbackSettings by mutableStateOf(IosPlaybackSettings.read(store))
        private set

    var library by mutableStateOf(MediaStorage.scan(store, playbackSettings.filterShortAudio))
        private set

    var recents by mutableStateOf(LocalRecents.read(store))
        private set

    /** Which list the Media tab shows. */
    var browseKind by mutableStateOf(LibraryKind.Videos)

    /** Video is rendered as audio only ("Listen only"). Reset whenever a new queue starts. */
    var audioOnly by mutableStateOf(false)

    /** Epoch millis at which playback pauses; 0 = no sleep timer. Kept here so it survives closing the player page. */
    var sleepAtMs by mutableLongStateOf(0L)

    init {
        playback.settings = playbackSettings
        playback.onPosition = { track, positionMs, durationMs ->
            val name = track.localFileName
            if (name != null) {
                LocalRecents.record(store, name, positionMs, durationMs, nowMs())
                recents = LocalRecents.read(store)
            }
        }
        playback.onListen = { track, durationMs ->
            val name = track.localFileName
            if (name != null) {
                LocalRecents.addListen(store, name, durationMs, nowMs())
                recents = LocalRecents.read(store)
            }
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

    fun updatePlaybackSettings(next: IosPlaybackSettings) {
        val filterChanged = next.filterShortAudio != playbackSettings.filterShortAudio
        playbackSettings = next
        playback.settings = next
        IosPlaybackSettings.write(store, next)
        if (filterChanged) reloadLibrary()
    }

    fun reloadLibrary() {
        library = MediaStorage.scan(store, playbackSettings.filterShortAudio)
    }

    fun updateRecents() {
        recents = LocalRecents.read(store)
    }

    fun toggleFavorite(media: LocalMedia) {
        collections.toggleFavorite(media.fileName, nowMs())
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
        audioOnly = false
        playback.setSpeed(playbackSettings.defaultSpeed)
        playback.playQueue(queueClean.map { it.toIosTrack() }, index, startMs)
    }

    fun playQueue(tracks: List<IosTrack>, index: Int, startMs: Long = 0L) {
        if (tracks.isEmpty()) return
        audioOnly = false
        playback.setSpeed(playbackSettings.defaultSpeed)
        playback.playQueue(tracks, index, startMs)
    }

    fun playStream(url: String, title: String, isVideo: Boolean) {
        audioOnly = false
        playback.setSpeed(playbackSettings.defaultSpeed)
        playback.playQueue(listOf(remoteIosTrack(url, title, isVideo)), 0)
    }

    fun mediaFor(fileNames: List<String>): List<LocalMedia> {
        val byName = library.associateBy { it.fileName }
        return fileNames.mapNotNull { byName[it] }
    }

    fun track(media: LocalMedia, source: List<LocalMedia> = emptyList(), explicitStartMs: Long? = null): Pair<List<IosTrack>, Int> {
        val queue = source.ifEmpty { listOf(media) }
        val index = queue.indexOfFirst { it.fileName == media.fileName }.coerceAtLeast(0)
        return queue.map { it.toIosTrack() } to index
    }

    fun deleteMedia(media: LocalMedia) {
        if (playback.currentTrack?.localFileName == media.fileName) playback.stop()
        MediaStorage.delete(media)
        collections.removeFile(media.fileName)
        LocalRecents.remove(store, media.fileName)
        recents = LocalRecents.read(store)
        reloadLibrary()
    }

    /** Null when the name is taken or cannot be written; otherwise the new display name. */
    fun renameMedia(media: LocalMedia, requested: String): String? {
        if (playback.currentTrack?.localFileName == media.fileName) playback.stop()
        val newName = MediaStorage.rename(media, requested) ?: return null
        if (newName == media.fileName) return newName
        collections.renameFile(media.fileName, newName)
        LocalRecents.rename(store, media.fileName, newName)
        recents = LocalRecents.read(store)
        reloadLibrary()
        return newName
    }

    fun deleteAllMedia() {
        playback.stop()
        library.forEach { MediaStorage.delete(it) }
        collections.clearAll()
        LocalRecents.clear(store)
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
    }
}
