package com.rosenii.player

import com.rosenii.player.library.AppCollectionsState
import com.rosenii.player.library.AppHistoryState
import com.rosenii.player.library.FavoriteItem
import com.rosenii.player.library.FavoriteKind
import com.rosenii.player.library.FavoritesStore
import com.rosenii.player.library.PlaybackHistory
import com.rosenii.player.library.PlaylistStorage
import com.rosenii.player.library.PlaylistStore
import com.rosenii.player.network.EmbyCacheCodec
import com.rosenii.player.network.EmbyDetail
import com.rosenii.player.network.EmbyHome
import com.rosenii.player.network.EmbyItem
import com.rosenii.player.network.EmbySection
import com.rosenii.player.player.PlayNextStep
import com.rosenii.player.player.PlayStatus
import com.rosenii.player.player.PlayerController
import com.rosenii.player.player.PlayerEngine
import com.rosenii.player.player.PlayerEngineListener
import com.rosenii.player.player.PlayerItem
import com.rosenii.player.player.PlayerMedia
import com.rosenii.player.player.PlayerSystem
import com.rosenii.player.player.QueueMode
import com.rosenii.player.player.QueueRules
import com.rosenii.player.ui.Route
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

private class MemoryStore : KeyValueStore {
    private val values = HashMap<String, Any>()

    override fun getInt(key: String, default: Int) = values[key] as? Int ?: default
    override fun getLong(key: String, default: Long) = values[key] as? Long ?: default
    override fun getFloat(key: String, default: Float) = values[key] as? Float ?: default
    override fun getBoolean(key: String, default: Boolean) = values[key] as? Boolean ?: default
    override fun getString(key: String, default: String?) = values[key] as? String ?: default
    override fun contains(key: String) = key in values

    override fun edit(): KeyValueStore.Editor = object : KeyValueStore.Editor {
        private val pending = HashMap<String, Any?>()
        override fun putInt(key: String, value: Int) = apply { pending[key] = value }
        override fun putLong(key: String, value: Long) = apply { pending[key] = value }
        override fun putFloat(key: String, value: Float) = apply { pending[key] = value }
        override fun putBoolean(key: String, value: Boolean) = apply { pending[key] = value }
        override fun putString(key: String, value: String?) = apply { pending[key] = value }
        override fun remove(key: String) = apply { pending[key] = null }
        override fun apply() {
            pending.forEach { (key, value) -> if (value == null) values.remove(key) else values[key] = value }
            pending.clear()
        }
    }
}

private class MemoryPlaylistStorage : PlaylistStorage {
    private var saved: String? = null

    override fun <T> load(parse: (String?) -> T, deliver: (T) -> Unit) = deliver(parse(saved))
    override fun save(produce: () -> String) {
        saved = produce()
    }
}

private class FakeEngine : PlayerEngine {
    override var listener: PlayerEngineListener? = null
    override val capabilities = com.rosenii.player.player.PlayerCapabilities()
    val loaded = ArrayList<String>()
    override fun load(media: PlayerMedia) {
        loaded += media.url
        listener?.onLoaded()
        listener?.onDuration(120_000L)
    }

    override fun stop() = Unit
    override fun setPaused(paused: Boolean) = Unit
    override fun seek(ms: Long) = Unit
    override fun setSpeed(speed: Float) = Unit
    override fun setVolume(volume: Float) = Unit
    override fun selectTrack(trackId: Int, subtitle: Boolean) = Unit
    override fun setSubtitleDelay(ms: Long) = Unit
    override fun setAudioDelay(ms: Long) = Unit
    override fun setChannelMode(mode: Int) = Unit
    override fun setVideoColor(color: com.rosenii.player.player.VideoColor) = Unit
    override fun setSubtitleStyle(style: com.rosenii.player.player.SubtitleStyle) = Unit
    override fun selectSubtitles(primaryTrackId: Int, secondaryTrackId: Int) = Unit
    override fun setDecoderMode(mode: Int) = Unit
    override fun addExternalSubtitle(url: String, language: String?) = Unit
}

private class FakeSystem : PlayerSystem {
    override fun activateSession() = Unit
    override fun reactivateSession() = Unit
    override fun publishNowPlaying(title: String, artist: String, durationMs: Long, positionMs: Long, rate: Float) = Unit
    override fun clearNowPlaying() = Unit
}

private fun track(id: String, video: Boolean = false) = PlayerItem(
    id = id,
    url = "https://example.invalid/$id",
    title = id,
    isVideo = video,
)

class SharedCoreTest {
    @Test
    fun queueRulesKeepMoveAndInsertWithoutDuplicates() {
        assertEquals(PlayNextStep.Keep, QueueRules.playNext(listOf("a", "b"), 0, "a"))
        assertEquals(PlayNextStep.Move(0, 1), QueueRules.playNext(listOf("a", "b", "c"), 1, "a"))
        assertEquals(PlayNextStep.Move(2, 2), QueueRules.playNext(listOf("a", "b", "c"), 1, "c"))
        assertEquals(PlayNextStep.Insert(2), QueueRules.playNext(listOf("a", "b"), 1, "c"))
        assertEquals(listOf(1, 3), QueueRules.freshIndices(listOf("a"), listOf("a", "b", "a", "c")))
    }

    @Test
    fun historyRecordsLocalStreamAndVodInTheirStores() {
        val store = MemoryStore()
        val history = AppHistoryState(
            main = PlaybackHistory(store, storeKey = "local"),
            streams = PlaybackHistory(store, storeKey = "streams"),
            vod = PlaybackHistory(store, storeKey = "vod"),
        )
        history.recordPosition(
            PlayerItem(id = "a.mp3", url = "a.mp3", title = "a.mp3", isVideo = false, localFileName = "a.mp3"),
            30_000L,
            100_000L,
            1000L,
        )
        assertEquals(30_000L, history.localPosition("a.mp3"))
        assertEquals(1, history.entries.size)

        val stream = PlayerItem(id = "https://x.test/a", url = "https://x.test/a", title = "stream", isVideo = false)
        history.recordPosition(stream, 20_000L, 100_000L, 2000L)
        assertEquals(20_000L, history.streamEntries.single().positionMs)

        val vod = PlayerItem(id = "vod", url = "https://x.test/vod", title = "vod", isVideo = true, resumeKey = "vod:1")
        history.recordPosition(vod, 98_000L, 100_000L, 3000L)
        assertEquals(0L, history.positionForVod("vod:1"))
        assertTrue(history.streamEntries.any { it.uri == "https://x.test/a" })
    }

    @Test
    fun historyCountsListenOnlyForMusic() {
        val history = AppHistoryState.android(PlaybackHistory(MemoryStore()))
        val music = PlayerItem(id = "song", url = "https://x.test/song", title = "song", isVideo = false)
        val video = PlayerItem(id = "movie", url = "https://x.test/movie", title = "movie", isVideo = true)
        history.recordListen(music, 1000L)
        history.recordListen(video, 1000L)
        assertEquals(1, history.entries.single().listenCount)
        assertEquals("song", history.entries.single().title)
    }

    @Test
    fun collectionsRenameAndRemoveLocalFileEverywhere() {
        val store = MemoryStore()
        val collections = AppCollectionsState(
            favorites = FavoritesStore(store, "fav"),
            playlists = PlaylistStore(MemoryPlaylistStorage()),
        )
        collections.toggleLocalFavorite("a.mp3", "Song", isVideo = false)
        assertTrue(collections.isLocalFavorite("a.mp3"))
        val playlist = collections.createPlaylist("List")
        collections.addSongsToPlaylist(playlist.id, listOf(collections.localFavoriteItem("a.mp3", "Song")))
        assertTrue(collections.playlistItems.single().songs.any { it.target == "a.mp3" })

        collections.renameLocalFile("a.mp3", "b.mp3", "New Song")
        assertFalse(collections.isLocalFavorite("a.mp3"))
        assertTrue(collections.isLocalFavorite("b.mp3"))
        assertEquals("b.mp3", collections.playlistItems.single().songs.single().target)
        assertEquals("New Song", collections.playlistItems.single().songs.single().name)

        collections.removeLocalFile("b.mp3")
        assertTrue(collections.favoriteItems.isEmpty())
        assertTrue(collections.playlistItems.single().songs.isEmpty())
    }

    @Test
    fun controllerOwnsQueueOrderAndModes() {
        val engine = FakeEngine()
        val controller = PlayerController(engine, FakeSystem(), CoroutineScope(Dispatchers.Unconfined))
        controller.playQueue(listOf(track("a"), track("b"), track("c")), 0)
        assertEquals(listOf("a", "b", "c"), controller.queue.map { it.id })
        assertEquals(0, controller.currentIndex)

        controller.playNext(listOf(track("d")))
        assertEquals(listOf("a", "d", "b", "c"), controller.queue.map { it.id })
        controller.append(listOf(track("b"), track("e")))
        assertEquals(listOf("a", "d", "b", "c", "e"), controller.queue.map { it.id })
        controller.moveTrack(4, 1)
        assertEquals(listOf("a", "e", "d", "b", "c"), controller.queue.map { it.id })
        controller.removeTracks(setOf(1))
        assertEquals(listOf("a", "d", "b", "c"), controller.queue.map { it.id })
        controller.playMode = QueueMode.RepeatOne
        assertEquals(QueueMode.RepeatOne, controller.playMode)
        controller.next()
        assertEquals("d", controller.currentTrack?.id)
        assertEquals(PlayStatus.Loading, controller.status)
        controller.release()
    }

    @Test
    fun embyCacheCodecRoundTripsPages() {
        val item = EmbyItem(
            id = "42",
            name = "Movie",
            type = "Movie",
            isFolder = false,
            mediaType = "Video",
            overview = "Plot",
            genres = listOf("Drama"),
            productionYear = 2024,
            runtimeMs = 5_400_000L,
            officialRating = "PG",
            communityRating = 7.5f,
            imageTag = "img",
            backdropTag = "back",
            parentId = "1",
            seriesName = null,
            seasonNumber = 1,
            episodeNumber = 2,
            played = true,
            resumeMs = 12_000L,
            playedPercentage = 0.25f,
            logoTag = "logo",
            logoItemId = "42",
            playUrl = "https://example.invalid/a.m3u8",
        )
        val home = EmbyHome(
            featured = listOf(item),
            libraries = listOf(item.copy(id = "lib", isFolder = true)),
            sections = listOf(EmbySection(item.copy(id = "lib", isFolder = true), listOf(item))),
        )
        val detail = EmbyDetail(
            item = item,
            children = listOf(item.copy(id = "child")),
            seasons = emptyList(),
            episodes = listOf(item.copy(id = "ep")),
            selectedSeason = item.copy(id = "season", type = "Season", isFolder = true),
        )
        assertEquals(item, EmbyCacheCodec.decodeItem(EmbyCacheCodec.encodeItem(item)))
        val decodedHome = EmbyCacheCodec.decodeHome(EmbyCacheCodec.encodeHome(home))
        assertEquals(home.featured.single(), decodedHome?.featured?.single())
        assertEquals(home.sections.single().library.id, decodedHome?.sections?.single()?.library?.id)
        val decodedDetail = EmbyCacheCodec.decodeDetail(EmbyCacheCodec.encodeDetail(detail))
        assertEquals(detail.item, decodedDetail?.item)
        assertEquals(detail.episodes.single(), decodedDetail?.episodes?.single())
        assertEquals(detail.selectedSeason, decodedDetail?.selectedSeason)
    }

    @Test
    fun importedPlaylistRefreshKeepsLocalSongs() {
        val store = PlaylistStore(MemoryPlaylistStorage())
        val imported = FavoriteItem(
            kind = FavoriteKind.NetworkSong,
            name = "Old Song",
            target = "1",
            siteKey = "audio:1:plugin",
            extra = "{}",
        )
        val local = FavoriteItem(kind = FavoriteKind.LocalMedia, name = "Local", target = "content://local")
        val playlist = store.add("Imported", null, listOf(imported, local), "https://music.163.com/playlist?id=1")
        val replacement = FavoriteItem(
            kind = FavoriteKind.NetworkSong,
            name = "New Song",
            target = "2",
            siteKey = "audio:2:other",
            extra = "{}",
        )
        val updated = store.refreshImported(
            playlist.id,
            "https://img.test/cover.jpg",
            listOf(replacement),
            "https://music.163.com/playlist?id=1",
        )
        assertEquals(listOf("New Song", "Local"), updated?.songs?.map { it.name })
        assertEquals("https://img.test/cover.jpg", updated?.coverUrl)
        assertEquals(playlist.id, updated?.id)
        assertEquals("Imported", updated?.name)
    }

    @Test
    fun routesSerialiseForProcessRestore() {
        val route: Route = Route.DiscoverList(
            sourceKey = "12:netease",
            topList = false,
            id = "Artist",
            artist = true,
        )
        assertEquals(route, Json.decodeFromString(Route.serializer(), Json.encodeToString(Route.serializer(), route)))
        assertEquals(
            Route.Library(com.rosenii.player.library.LibraryKind.Videos, "/folder"),
            Json.decodeFromString(
                Route.serializer(),
                Json.encodeToString(
                    Route.serializer(),
                    Route.Library(com.rosenii.player.library.LibraryKind.Videos, "/folder"),
                ),
            ),
        )
    }
}
