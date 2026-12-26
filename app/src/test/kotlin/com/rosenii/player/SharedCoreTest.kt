package com.rosenii.player

import com.rosenii.player.library.AppCollectionsState
import com.rosenii.player.library.AudioFileProbe
import com.rosenii.player.library.AudioFileSource
import com.rosenii.player.library.AudioFacts
import com.rosenii.player.library.AudioProbeInfo
import com.rosenii.player.library.AppHistoryState
import com.rosenii.player.library.FavoriteItem
import com.rosenii.player.library.FavoriteKind
import com.rosenii.player.library.FavoritesStore
import com.rosenii.player.library.PlaybackHistory
import com.rosenii.player.library.PlaylistStorage
import com.rosenii.player.library.PlaylistStore
import com.rosenii.player.library.RecentPlay
import com.rosenii.player.network.EmbyCacheCodec
import com.rosenii.player.network.ConfigHeaders
import com.rosenii.player.network.EmbyDetail
import com.rosenii.player.network.EmbyHome
import com.rosenii.player.network.EmbyItem
import com.rosenii.player.network.EmbySection
import com.rosenii.player.network.MusicFreeClient
import com.rosenii.player.network.MusicFreeInvocation
import com.rosenii.player.network.MusicFreeRuntime
import com.rosenii.player.network.Subscription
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
import com.rosenii.player.player.SongTags
import com.rosenii.player.ui.Route
import com.rosenii.player.ui.pinyinIndexLetter
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.put
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import java.io.ByteArrayOutputStream
import kotlinx.coroutines.runBlocking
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
    override fun publishNowPlaying(
        title: String,
        artist: String,
        album: String?,
        artworkUrl: String?,
        localPath: String?,
        durationMs: Long,
        positionMs: Long,
        rate: Float,
    ) = Unit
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

    @Test
    fun aggregateMusicItemWithoutSrcIsSearchedBeforeResolving() = runBlocking {
        val calls = ArrayList<String>()
        val runtime = MusicFreeRuntime { _, method, args ->
            calls += method
            when (method) {
                "search" -> buildJsonArray {
                    add(
                        buildJsonObject {
                            put("id", "1329840961")
                            put("title", "想你和我们的以后")
                            put("artist", "某人")
                            put("_src", buildJsonObject { put("netease", buildJsonObject { put("id", "1329840961") }) })
                        },
                    )
                }

                MusicFreeInvocation.RESOLVE_MEDIA -> {
                    // A bare platform item must never reach getMediaSource: an aggregating plugin would fail and
                    // cache the failure for a minute, which would also reject the real search hit afterwards.
                    assertTrue(args[0].jsonObject["_src"] is JsonObject)
                    buildJsonObject { put("url", "https://example.invalid/song.mp3") }
                }

                else -> error("unexpected method $method")
            }
        }
        val client = MusicFreeClient(runtime) { error("offline") }
        val source = MusicFreeClient.Source(
            "1:plugin",
            "module.exports = { getMediaSource: async (item) => ({ url: item._src ? 'ok' : '' }), search: async () => [] }",
        )
        val item = buildJsonObject {
            put("id", "1329840961")
            put("title", "想你和我们的以后")
            put("artist", "某人")
        }
        val media = client.media(source, item, listOf("standard"))
        assertEquals("https://example.invalid/song.mp3", media?.url)
        assertEquals(listOf("search", MusicFreeInvocation.RESOLVE_MEDIA), calls)
    }

    @Test
    fun failedDirectResolutionFallsBackToSearchHit() = runBlocking {
        val calls = ArrayList<String>()
        var direct = true
        val runtime = MusicFreeRuntime { _, method, args ->
            calls += method
            when (method) {
                "search" -> buildJsonArray {
                    add(buildJsonObject { put("id", "2"); put("title", "Song"); put("artist", "Artist") })
                }

                MusicFreeInvocation.RESOLVE_MEDIA -> {
                    if (direct) {
                        direct = false
                        error("no stream")
                    }
                    assertEquals("2", args[0].jsonObject["id"].toString().trim('"'))
                    buildJsonObject { put("url", "https://example.invalid/fallback.mp3") }
                }

                else -> error("unexpected method $method")
            }
        }
        val client = MusicFreeClient(runtime) { error("offline") }
        val source = MusicFreeClient.Source("1:direct", "module.exports = { getMediaSource: async () => null }")
        val item = buildJsonObject { put("id", "1"); put("title", "Song"); put("artist", "Artist") }
        val media = client.media(source, item, listOf("standard"))
        assertEquals("https://example.invalid/fallback.mp3", media?.url)
        assertEquals(
            listOf(MusicFreeInvocation.RESOLVE_MEDIA, "search", MusicFreeInvocation.RESOLVE_MEDIA),
            calls,
        )
    }

    @Test
    fun deferredStoresKeepChangesMadeBeforeTheirLoadFinishes() {
        val store = MemoryStore()
        val favorites = FavoritesStore(store, "fav", deferLoad = true)
        val added = FavoriteItem(kind = FavoriteKind.LocalMedia, name = "New", target = "new")
        favorites.add(added)
        assertTrue(store.contains("fav").not())
        val stored = FavoriteItem(kind = FavoriteKind.LocalMedia, name = "Stored", target = "stored")
        favorites.adoptLoaded(listOf(stored))
        assertTrue(favorites.isFavorite(added.key))
        assertTrue(favorites.isFavorite(stored.key))
        assertTrue(store.contains("fav"))

        val history = PlaybackHistory(store, storeKey = "history", deferLoad = true)
        history.markOpened("new", "New", null, now = 2_000L)
        history.adoptLoaded(
            listOf(
                RecentPlay(
                    uri = "old",
                    title = "Old",
                    isVideo = false,
                    durationMs = 10_000L,
                    positionMs = 3_000L,
                    updatedAt = 1_000L,
                ),
            ),
        )
        assertEquals(3_000L, history.positionFor("old"))
        assertTrue(history.entries.any { it.uri == "new" })
        assertTrue(store.contains("history"))
    }

    @Test
    fun nextOnlineTrackIsResolvedWhileTheCurrentOnePlays() = runBlocking {
        val engine = FakeEngine()
        val controller = PlayerController(engine, FakeSystem(), CoroutineScope(Dispatchers.Unconfined))
        val first = track("first")
        var resolveCalls = 0
        val second = track("second").copy(
            resolve = {
                resolveCalls++
                "https://example.invalid/second-resolved"
            },
        )
        controller.playQueue(listOf(first, second), 0)
        assertEquals(1, resolveCalls)
        controller.next()
        assertEquals(1, resolveCalls)
        assertTrue(engine.loaded.contains("https://example.invalid/second-resolved"))
        controller.release()
    }

    @Test
    fun iosOnlineSongIsRecordedInListeningHistory() {
        val history = AppHistoryState.ios(MemoryStore())
        val favorite = FavoriteItem(
            kind = FavoriteKind.NetworkSong,
            name = "Song",
            target = "42",
            siteKey = "audio:1:plugin",
            artist = "Artist",
            extra = "{\"id\":\"42\"}",
        )
        val track = PlayerItem(
            id = "audiosrc:1:plugin:42",
            url = "https://stream.example/song",
            title = "Song",
            artist = "Artist",
            isVideo = false,
            metaKey = "net:audiosrc:1:plugin:42",
            favoriteItem = favorite,
        )
        history.recordPosition(track, 0L, 180_000L, 1_000L)
        val entry = history.streamEntries.single()
        assertEquals("online:${favorite.key}", entry.uri)
        assertEquals("audio:1:plugin", entry.siteKey)
        assertEquals("42", entry.itemId)
        assertEquals(favorite.extra, entry.extra)
        history.recordListen(track, 2_000L)
        assertEquals(1, history.streamEntries.single().listenCount)
    }

    @Test
    fun networkQualityFallbackStartsAtPreferredAndEndsAtNearest() {
        assertEquals("high", SettingsKeys.qualityAt(2))
        assertEquals("standard", SettingsKeys.qualityAt(99))
        assertEquals(
            listOf("high", "standard", "super", "low", "lossless"),
            SettingsKeys.qualityFallbackOrder("high"),
        )
    }

    @Test
    fun subscriptionConfigHeadersApplyPerHost() {
        ConfigHeaders.set(
            listOf(
                Subscription(
                    id = 1L,
                    name = "test",
                    address = "https://example.invalid/config.json",
                    enabled = true,
                    settings = """{"headers":[{"host":"media.example.com","header":{"User-Agent":"UA","Referer":"https://example.com/"}}]}""",
                ),
            ),
        )
        assertEquals("UA", ConfigHeaders.headersForHost("media.example.com")["User-Agent"])
        assertEquals("https://example.com/", ConfigHeaders.headersForUrl("https://media.example.com/a.m3u8")["Referer"])
        assertTrue(ConfigHeaders.headersForHost("other.example.com").isEmpty())
    }

    @Test
    fun flacHeaderAndTagsProduceHiResAndSongInfo() {
        val streamInfo = ByteArray(34)
        // 96000 Hz, 2 channels, 24 bit.
        streamInfo[10] = 0x17
        streamInfo[11] = 0x70
        streamInfo[12] = 0x03
        streamInfo[13] = 0x70
        val comments = buildList {
            add("ALBUMARTIST=Album Artist")
            add("DATE=2024")
            add("COMPOSER=Composer")
            add("GENRE=Jazz")
        }
        val vendor = "test".encodeToByteArray()
        val block = ByteArrayOutputStream().apply {
            write(le32Bytes(vendor.size))
            write(vendor)
            write(le32Bytes(comments.size))
            comments.forEach {
                val bytes = it.encodeToByteArray()
                write(le32Bytes(bytes.size))
                write(bytes)
            }
        }.toByteArray()
        val file = ByteArrayOutputStream().apply {
            write("fLaC".encodeToByteArray())
            write(byteArrayOf(0x00, 0x00, 0x00, 34))
            write(streamInfo)
            write(byteArrayOf(0x84.toByte(), (block.size shr 16).toByte(), (block.size shr 8).toByte(), block.size.toByte()))
            write(block)
        }.toByteArray()
        val info = AudioFileProbe.probe(BytesSource(file), "song.flac", 30_000_000L, 180_000L)
        assertEquals(24, info.bitDepth)
        assertEquals(com.rosenii.player.ui.AudioQuality.HR, info.quality)
        assertEquals("Album Artist", info.albumArtist)
        assertEquals("2024", info.released)
        assertEquals("Composer", info.composer)
        assertEquals("Jazz", info.genre)
    }

    @Test
    fun id3TagsProduceLossyQualityAndInfo() {
        fun frame(id: String, text: String): ByteArray {
            val payload = byteArrayOf(3) + text.encodeToByteArray()
            return id.encodeToByteArray() + be32Bytes(payload.size) + byteArrayOf(0, 0) + payload
        }
        val body = frame("TPE2", "Album Artist") + frame("TDRC", "2023") +
            frame("TEXT", "Lyricist") + frame("TCON", "Rock")
        val size = body.size
        val header = "ID3".encodeToByteArray() + byteArrayOf(3, 0, 0) +
            byteArrayOf(((size shr 21) and 0x7F).toByte(), ((size shr 14) and 0x7F).toByte(),
                ((size shr 7) and 0x7F).toByte(), (size and 0x7F).toByte())
        val info = AudioFileProbe.probe(BytesSource(header + body), "song.mp3", 8_000_000L, 200_000L)
        assertEquals(320, info.bitrateKbps)
        assertEquals(com.rosenii.player.ui.AudioQuality.HQ, info.quality)
        assertEquals("Album Artist", info.albumArtist)
        assertEquals("Lyricist", info.lyricist)
        assertEquals("Rock", info.genre)
    }

    @Test
    fun embeddedCoverDoesNotCountTowardsMp3Bitrate() {
        // 192 kbit/s for 200 s plus a 3 MB tag: the file average alone would read as HQ.
        val tagSize = 3_000_000
        val header = "ID3".encodeToByteArray() + byteArrayOf(3, 0, 0) +
            byteArrayOf(((tagSize shr 21) and 0x7F).toByte(), ((tagSize shr 14) and 0x7F).toByte(),
                ((tagSize shr 7) and 0x7F).toByte(), (tagSize and 0x7F).toByte())
        val data = header + ByteArray(tagSize)
        val info = AudioFileProbe.probe(BytesSource(data), "song.mp3", 10L + tagSize + 4_800_000L, 200_000L)
        assertEquals(192, info.bitrateKbps)
        assertEquals(null, info.quality)
    }

    @Test
    fun flacBehindAnId3TagKeepsItsDepth() {
        val streamInfo = ByteArray(34)
        streamInfo[10] = 0x17
        streamInfo[11] = 0x70
        streamInfo[12] = 0x03
        streamInfo[13] = 0x70
        val data = "ID3".encodeToByteArray() + byteArrayOf(3, 0, 0, 0, 0, 0, 16) + ByteArray(16) +
            "fLaC".encodeToByteArray() + byteArrayOf(0x80.toByte(), 0, 0, 34) + streamInfo
        val info = AudioFileProbe.probe(BytesSource(data), "song.flac", 30_000_000L, 180_000L)
        assertEquals(24, info.bitDepth)
        assertEquals(com.rosenii.player.ui.AudioQuality.HR, info.quality)
    }

    @Test
    fun aacUsesItsDeclaredBitrate() {
        fun box(type: String, body: ByteArray) = be32Bytes(8 + body.size) + type.encodeToByteArray() + body
        // ES descriptor > decoder config: object type, stream type, buffer size, max and average bitrate.
        val config = byteArrayOf(0x40, 0x15, 0, 0, 0) + be32Bytes(256_000) + be32Bytes(192_000)
        val es = byteArrayOf(0, 1, 0, 0x04, config.size.toByte()) + config
        val esds = box("esds", byteArrayOf(0, 0, 0, 0, 0x03, es.size.toByte()) + es)
        val stsd = box("stsd", byteArrayOf(0, 0, 0, 0, 0, 0, 0, 1) + box("mp4a", ByteArray(28) + esds))
        val moov = box("moov", box("trak", box("mdia", box("minf", box("stbl", stsd)))))
        val data = box("ftyp", ByteArray(8)) + moov
        val info = AudioFileProbe.probe(BytesSource(data), "song.m4a", 9_000_000L, 200_000L)
        assertEquals(192, info.bitrateKbps)
        assertEquals(null, info.quality)
    }

    @Test
    fun playerFactsWinOverTheFileInSongDetails() {
        val stream = AudioFileProbe.details(null, AudioFacts("audio/flac", 96_000, 2, 0, 24), "a", 0L, 0L)
        assertEquals(com.rosenii.player.ui.AudioQuality.HR, stream.quality)
        val file = AudioProbeInfo(bitDepth = 16, bitrateKbps = 128, sampleRate = 44_100)
        val lossy = AudioFileProbe.details(file, AudioFacts("audio/mpeg", bitrate = 320_000), "a.mp3", 1L, 1L)
        assertEquals(320, lossy.bitrateKbps)
        assertEquals(com.rosenii.player.ui.AudioQuality.HQ, lossy.quality)
    }

    @Test
    fun engineTagsFillOnlyWhatTheQueueItemLacks() {
        val engine = FakeEngine()
        val controller = PlayerController(engine, FakeSystem(), CoroutineScope(Dispatchers.Unconfined))
        controller.playQueue(listOf(track("a").copy(artist = "Search result")), 0)
        engine.listener?.onSongTags(SongTags(artist = "Tag", composer = "Composer", releaseDate = "20240501"))
        assertEquals("Search result", controller.currentTrack?.artist)
        assertEquals("Composer", controller.currentTrack?.composer)
        assertEquals("20240501", controller.currentTrack?.releaseDate)
    }

    private class BytesSource(private val data: ByteArray) : AudioFileSource {
        override fun read(offset: Long, length: Int): ByteArray? {
            if (offset < 0 || offset >= data.size) return null
            val start = offset.toInt()
            val end = (start + length).coerceAtMost(data.size)
            return data.copyOfRange(start, end)
        }
    }

    private fun le32Bytes(value: Int) = byteArrayOf(
        value.toByte(), (value shr 8).toByte(), (value shr 16).toByte(), (value shr 24).toByte(),
    )

    private fun be32Bytes(value: Int) = byteArrayOf(
        (value shr 24).toByte(), (value shr 16).toByte(), (value shr 8).toByte(), value.toByte(),
    )

    @Test
    fun pinyinIndexUsesInitialOfHanAndLatinTitles() {
        assertEquals("Z", pinyinIndexLetter("周杰伦"))
        assertEquals("A", pinyinIndexLetter("爱情"))
        assertEquals("#", pinyinIndexLetter("123"))
        assertEquals("A", pinyinIndexLetter("abc"))
    }

    @Test
    fun sessionLruDropsTheLeastRecentlyUsed() {
        val cache = com.rosenii.player.ui.SessionLru<String>(2)
        cache.put("a", "1")
        cache.put("b", "2")
        cache.get("a")
        cache.put("c", "3")
        assertEquals("1", cache.get("a"))
        assertEquals(null, cache.get("b"))
        assertEquals("3", cache.get("c"))
    }

    @Test
    fun songMetaRequestsSearchOnceAndReportOnlyWhenAsked() = runBlocking {
        val gate = kotlinx.coroutines.CompletableDeferred<Unit>()
        var searches = 0
        val tried = mutableListOf<String>()
        val notices = mutableListOf<com.rosenii.player.network.SongMetaNotice>()
        val found = com.rosenii.player.network.SongMetaOutcome(com.rosenii.player.network.SongMetaReason.Ok, lyrics = true)
        val job = kotlinx.coroutines.Job()
        val requests = com.rosenii.player.network.SongMetaRequests(
            scope = CoroutineScope(coroutineContext + job),
            fetch = { searches++; gate.await(); found },
            markTried = { tried += it },
            notify = { notices += it },
        )
        val song = com.rosenii.player.network.SongMetaRequest("k", "title", null, 0L, needLyrics = true, needCover = false)
        requests.start(song, auto = true)
        requests.start(song, auto = false)
        kotlinx.coroutines.yield()
        gate.complete(Unit)
        job.complete()
        job.join()
        assertEquals(1, searches)
        assertEquals(listOf("k"), tried)
        assertEquals(
            listOf(
                com.rosenii.player.network.SongMetaNotice.Running,
                com.rosenii.player.network.SongMetaNotice.Finished(found),
            ),
            notices,
        )
    }

    @Test
    fun onlyRemoteWebStreamsCanBeDownloaded() {
        assertEquals("https://a/b.mp3", com.rosenii.player.network.downloadableAddress("https://a/b.mp3", false, false))
        assertEquals(null, com.rosenii.player.network.downloadableAddress("https://a/b.mp3", true, false))
        assertEquals(null, com.rosenii.player.network.downloadableAddress("https://a/b.mp3", false, true))
        assertEquals(null, com.rosenii.player.network.downloadableAddress("content://media/1", false, false))
        assertEquals(null, com.rosenii.player.network.downloadableAddress(null, false, false))
    }

    @Test
    fun songDownloadRunsOnceAndCanBeRetriedAfterAFailure() = runBlocking {
        val song = com.rosenii.player.ui.SongDownload("https://a/b.mp3", "b")
        val results = mutableListOf<Boolean>()
        var calls = 0
        fun start(ok: Boolean) = com.rosenii.player.ui.SongDownloads.start(
            scope = this,
            key = "test-song",
            song = song,
            saver = { calls++; kotlinx.coroutines.yield(); ok },
            onStarted = {},
            onFinished = { results += it },
        )
        start(false)
        start(false)
        kotlinx.coroutines.delay(50)
        start(true)
        kotlinx.coroutines.delay(50)
        start(true)
        assertEquals(2, calls)
        assertEquals(listOf(false, true), results)
        assertEquals(com.rosenii.player.ui.DownloadState.Done, com.rosenii.player.ui.SongDownloads.statusOf("test-song"))
    }

    @Test
    fun qualityMenuKeepsTheLevelUntilTheSwitchSucceeds() = runBlocking {
        val switcher = com.rosenii.player.ui.QualitySwitcher(this, "standard")
        var failures = 0
        fun select(result: Boolean?) {
            switcher.toggle()
            switcher.select("high", { kotlinx.coroutines.yield(); result }, { failures++ })
        }
        select(false)
        kotlinx.coroutines.delay(50)
        assertEquals("standard", switcher.level)
        assertEquals(true, switcher.open)
        assertEquals(1, failures)
        switcher.dismiss()
        select(null)
        kotlinx.coroutines.delay(50)
        assertEquals("standard", switcher.level)
        assertEquals(1, failures)
        switcher.dismiss()
        select(true)
        kotlinx.coroutines.delay(50)
        assertEquals("high", switcher.level)
        assertEquals(false, switcher.open)
        assertEquals(false, switcher.busy)
    }
}
