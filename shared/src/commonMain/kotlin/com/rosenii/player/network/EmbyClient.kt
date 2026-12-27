@file:OptIn(ExperimentalAtomicApi::class)

package com.rosenii.player.network

import com.rosenii.player.SharedBuildInfo
import com.rosenii.player.library.epochMillis
import kotlin.concurrent.atomics.AtomicReference
import kotlin.concurrent.atomics.ExperimentalAtomicApi
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/** Status and body of one HTTP answer; [body] may be null when the status is not 2xx. */
class EmbyHttpResponse(val status: Int, val body: String?)

/**
 * The HTTP stack of a platform: a POST when [json] is not null, otherwise a GET. Throws [RemoteException]
 * (Network / Certificate) when there is no answer.
 */
fun interface EmbyHttp {
    suspend fun request(url: String, json: String?, headers: Map<String, String>): EmbyHttpResponse
}

class EmbySession(val userId: String, val token: String)

/** One direct child of a folder, with the file facts a plain list shows. */
class EmbyListEntry(val item: EmbyItem, val sizeBytes: Long, val modifiedMs: Long)

/** Intro and credits positions an Emby server marked on a video, in milliseconds. Any of them may be missing. */
data class SkipMarkers(val introStartMs: Long?, val introEndMs: Long?, val creditsStartMs: Long?) {
    val hasIntro: Boolean get() = introEndMs != null
    val isEmpty: Boolean get() = introEndMs == null && creditsStartMs == null
}

/** Accepts http(s)://, emby:// and embys:// addresses; a bare host:port means http. */
fun normalizeEmbyAddress(address: String): String {
    val text = address.trim()
    return when {
        text.startsWith("embys://", ignoreCase = true) -> "https://" + text.substring(8)
        text.startsWith("emby://", ignoreCase = true) -> "http://" + text.substring(7)
        "://" !in text -> "http://$text"
        else -> text
    }
}

/** Process-wide memo of the big-cover pick: empty after a cold start, so the cover is re-picked once per launch. */
object EmbyFeaturedPick {
    private val picks = AtomicReference(emptyMap<String, List<EmbyItem>>())
    fun get(key: String): List<EmbyItem>? = picks.load()[key]
    fun put(key: String, items: List<EmbyItem>) = picks.change { it + (key to items) }
    fun clear(key: String) = picks.change { it - key }
}

/**
 * Login state by session, process-wide. Emby access tokens are long-lived; logging in again for every
 * directory would be slow and can trip server rate limits.
 */
private object EmbySessions {
    private val sessions = AtomicReference(emptyMap<String, EmbySession>())

    /** A folder title and its listing may be requested at the same time; sign in only once. */
    val loginMutex = Mutex()

    fun get(key: String): EmbySession? = sessions.load()[key]
    fun set(key: String, session: EmbySession) = sessions.change { it + (key to session) }
    fun clear(key: String) = sessions.change { it - key }
}

private inline fun <T> AtomicReference<T>.change(transform: (T) -> T) {
    while (true) {
        val old = load()
        if (compareAndSet(old, transform(old))) return
    }
}

/**
 * Emby / Jellyfin through its HTTP API, shared by all platforms: sign in with `/Users/AuthenticateByName`,
 * list libraries with `/Users/{uid}/Views` and an item's children with `/Users/{uid}/Items?ParentId=…`.
 * The token is sent as `X-Emby-Token`; how the player authorizes a stream is up to the platform ([playUrl]).
 */
abstract class EmbyClient(
    /** Server address, possibly with a reverse-proxy path; a trailing slash is ignored. */
    base: String,
    private val username: String,
    private val password: String,
    /** Stable key for the persistent page / image cache (address + account, no password). */
    override val cacheKey: String,
    private val device: String,
    private val deviceId: String,
    private val http: EmbyHttp,
) : EmbyBackend {
    private val base = base.trimEnd('/')
    private val sessionKey = "${this.base}|$username|${password.hashCode()}"

    /** Called whenever a session is used, and with "" when its token is dropped. */
    protected open fun onToken(token: String) {}

    /** Called for every item read from the server. */
    protected open fun onItem(id: String, name: String) {}

    /** `<base>/<segments>?<query>`, each part percent-encoded. */
    private fun url(vararg segments: String, query: List<Pair<String, String>> = emptyList()): String =
        base + segments.joinToString("") { "/" + encode(it) } +
            if (query.isEmpty()) "" else query.joinToString("&", "?") { "${it.first}=${encode(it.second)}" }

    // ---- Home / library / detail ------------------------------------------------------------

    /** The native Emby home: hero candidates, libraries and a latest shelf for each library. */
    override suspend fun home(): EmbyHome {
        val libraries = views()
        // Older servers may not have the Resume endpoint; a missing row must not hide the libraries.
        val resume = try {
            resume()
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            emptyList()
        }
        // Every library gets its row (loaded in parallel); empty ones are skipped.
        val sections = coroutineScope {
            libraries.map { library ->
                async {
                    val latest = try {
                        fetchLatest(library.id)
                    } catch (e: CancellationException) {
                        throw e
                    } catch (_: Exception) {
                        emptyList()
                    }
                    if (latest.isEmpty()) null else EmbySection(library, latest)
                }
            }.mapNotNull { it.await() }
        }
        val logoFeatured = try {
            fetchFeatured(libraries)
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            emptyList()
        }
        val featured = logoFeatured.ifEmpty {
            val heroTypes = setOf("Movie", "Series", "Episode", "Video", "MusicVideo", "BoxSet")
            (resume + sections.flatMap { it.items })
                .distinctBy { it.id }
                .filter { it.backdropTag != null || it.imageTag != null }
                .filter { it.mediaType.equals("Video", ignoreCase = true) || it.type in heroTypes }
                .take(10)
        }
        return EmbyHome(featured = featured, libraries = libraries, sections = sections)
    }

    /** Direct children of a library, folder, series, season or album, for the native poster grid. */
    override suspend fun children(parentId: String): List<EmbyItem> = fetchChildren(parentId, INCLUDE_TYPES)

    override suspend fun childrenPage(parentId: String, page: Int): List<EmbyItem> =
        if (pagedChildren) {
            parseItems(childrenJson(parentId, INCLUDE_TYPES, page))
        } else {
            super.childrenPage(parentId, page)
        }

    /** The direct children of a folder with their size and date, in server order. */
    suspend fun entries(parentId: String): List<EmbyListEntry> =
        childrenJson(parentId, INCLUDE_TYPES).mapNotNull { json ->
            val item = parseEmbyItem(json, forceFolder = false) ?: return@mapNotNull null
            EmbyListEntry(item, itemSize(json), parseOpenListTime(json.text("DateCreated").orEmpty()))
        }

    /** The user's libraries (Movies, TV Shows, Music, …), each a folder. */
    suspend fun views(): List<EmbyItem> = parseItems(
        items("Views", query = listOf("Fields" to "Name,CollectionType,ImageTags,BackdropImageTags,PrimaryImageAspectRatio")),
        forceFolder = true,
    )

    /** The server's Continue Watching row. */
    suspend fun resume(): List<EmbyItem> = parseItems(
        items("Items", "Resume", query = listOf("Limit" to "12", "MediaTypes" to "Video,Audio") + CARD_FIELDS),
    )

    /** The name of one item, or null when the server gives none. */
    suspend fun itemName(id: String): String? =
        userJson("Items", id, query = listOf("Fields" to "Name")).text("Name")

    /** Server-side search over the whole library (`SearchTerm`), titles of movies, series, albums and the like. */
    override suspend fun search(query: String): List<EmbyItem> = searchPage(query, 1)

    override suspend fun searchPage(query: String, page: Int): List<EmbyItem> {
        val term = query.trim()
        if (term.isEmpty()) return emptyList()
        val params = listOf(
            "SearchTerm" to term,
            "Recursive" to "true",
            "IncludeItemTypes" to SEARCH_TYPES,
            "StartIndex" to ((page - 1) * PAGE_SIZE).toString(),
            "Limit" to PAGE_SIZE.toString(),
        ) + CARD_FIELDS
        return parseItems(items("Items", query = params))
    }

    /** One item plus the children, seasons and episodes/tracks the detail page should list. */
    override suspend fun detail(id: String): EmbyDetail? {
        val json = userJson("Items", id, query = CARD_FIELDS)
        val item = parseEmbyItem(json, forceFolder = false) ?: return null
        val media = if (item.isPlayable) parseMediaInfo(json) else null
        val children = if (item.isFolder) {
            fetchChildren(item.id, childTypesFor(item))
        } else {
            emptyList()
        }
        val seasons = if (item.type == "Series") {
            children.filter { it.type == "Season" }.ifEmpty { children }
        } else {
            emptyList()
        }
        val selectedSeason = when {
            item.type == "Series" -> seasons.firstOrNull()
            item.type == "Season" -> item
            else -> null
        }
        val episodes = when {
            item.type == "Series" -> selectedSeason?.let { season ->
                try {
                    fetchChildren(season.id, "Episode")
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Exception) {
                    emptyList()
                }
            }.orEmpty()

            item.type == "Season" -> children
            item.type == "MusicAlbum" -> children
            else -> emptyList()
        }
        return EmbyDetail(
            item = item,
            children = children,
            seasons = seasons,
            episodes = episodes,
            selectedSeason = selectedSeason,
            media = media,
        )
    }

    /** Resolves the first playable episode/track under a folder; null when there is none. */
    override suspend fun firstPlayable(item: EmbyItem): EmbyItem? {
        if (item.isPlayable) return item
        if (!item.isFolder) return null
        var current = item
        repeat(3) {
            val children = fetchChildren(current.id, childTypesFor(current))
            children.firstOrNull { it.isPlayable }?.let { return it }
            current = children.firstOrNull { it.isFolder } ?: return null
        }
        return null
    }

    /** Image URL, or null when the item has no artwork of that kind. */
    override fun imageUrl(item: EmbyItem, type: EmbyImageType, maxWidth: Int): String? {
        val tag = when (type) {
            EmbyImageType.Primary -> item.imageTag
            EmbyImageType.Backdrop -> item.backdropTag
            EmbyImageType.Logo -> item.logoTag
        } ?: return null
        val owner = if (type == EmbyImageType.Logo) item.logoItemId ?: item.id else item.id
        return url(
            "Items", owner, "Images", type.apiValue,
            query = listOf("maxWidth" to maxWidth.toString(), "tag" to tag, "quality" to "90"),
        )
    }

    // ---- Playback ---------------------------------------------------------------------------

    /** Direct-play URL of the original file, without credentials. */
    fun streamUrl(id: String, audio: Boolean): String =
        url(if (audio) "Audio" else "Videos", id, "stream", query = listOf("static" to "true"))

    protected open fun playUrl(item: EmbyItem, session: EmbySession): String =
        streamUrl(item.id, item.mediaType.equals("Audio", ignoreCase = true) || item.type in AUDIO_TYPES)

    override suspend fun playbackUrl(item: EmbyItem): String = playUrl(item, session())

    /** Opens the player from a card immediately after browsing signed in. */
    override fun immediatePlaybackUrl(item: EmbyItem): String? = signedIn()?.let { playUrl(item, it) }

    /** Chapter markers (IntroStart / IntroEnd / CreditsStart) of a video; null when there are none. */
    suspend fun skipMarkers(itemId: String): SkipMarkers? =
        parseSkipMarkers(userJson("Items", query = listOf("Ids" to itemId, "Fields" to "Chapters")))

    // ---- Playback reporting (Continue Watching) ---------------------------------------------

    suspend fun reportPlaying(itemId: String, positionMs: Long, playSessionId: String) =
        report(null, itemId, positionMs, paused = false, playSessionId = playSessionId)

    suspend fun reportProgress(itemId: String, positionMs: Long, paused: Boolean, playSessionId: String) =
        report("Progress", itemId, positionMs, paused = paused, playSessionId = playSessionId)

    suspend fun reportStopped(itemId: String, positionMs: Long, playSessionId: String) =
        report("Stopped", itemId, positionMs, paused = false, playSessionId = playSessionId)

    private suspend fun report(kind: String?, itemId: String, positionMs: Long, paused: Boolean, playSessionId: String) {
        val body = buildJsonObject {
            put("ItemId", itemId)
            put("MediaSourceId", itemId)
            put("PositionTicks", positionMs.coerceAtLeast(0L) * TICKS_PER_MS)
            put("IsPaused", paused)
            put("CanSeek", true)
            put("PlayMethod", "DirectPlay")
            put("PlaySessionId", playSessionId)
        }.toString()
        val segments = listOfNotNull("Sessions", "Playing", kind).toTypedArray()
        authed { url(*segments) to body }
    }

    // ---- Session and requests ---------------------------------------------------------------

    /** True when a session exists, without any network access. */
    protected fun signedInNow(): Boolean = signedIn() != null

    private fun signedIn(): EmbySession? = EmbySessions.get(sessionKey)?.also { onToken(it.token) }

    /** The current session, logging in first if needed. */
    suspend fun session(): EmbySession =
        signedIn() ?: EmbySessions.loginMutex.withLock { signedIn() ?: login() }

    private suspend fun login(): EmbySession {
        if (username.isBlank()) {
            throw RemoteException(RemoteException.Reason.Unauthorized, "Emby username is required")
        }
        val payload = buildJsonObject {
            put("Username", username)
            put("Pw", password)
        }.toString()
        val response = http.request(url("Users", "AuthenticateByName"), payload, headers(token = null))
        if (response.status == 401 || response.status == 403) {
            throw RemoteException(RemoteException.Reason.Unauthorized)
        }
        val json = parse(response)
        val token = json.text("AccessToken")
        val userId = (json["User"] as? JsonObject)?.text("Id")
        if (token == null || userId == null) {
            throw RemoteException(RemoteException.Reason.InvalidResponse, "No Emby access token")
        }
        val session = EmbySession(userId = userId, token = token)
        EmbySessions.set(sessionKey, session)
        onToken(token)
        return session
    }

    private fun headers(token: String?): Map<String, String> = buildMap {
        put(
            "X-Emby-Authorization",
            "MediaBrowser Client=\"MPlayer\", Device=\"$device\", DeviceId=\"$deviceId\", Version=\"${SharedBuildInfo.APP_VERSION}\"",
        )
        if (token != null) put("X-Emby-Token", token)
    }

    /**
     * Runs an authenticated request (URL to POST body, null for GET), signing in first and retrying once if the
     * server rejects an expired token. Emby answers 401 both for a missing token and for bad credentials.
     */
    private suspend fun authed(build: (EmbySession) -> Pair<String, String?>): JsonObject {
        var retried = false
        while (true) {
            val session = session()
            val (url, body) = build(session)
            val response = http.request(url, body, headers(session.token))
            if (response.status == 401 && !retried) {
                EmbySessions.clear(sessionKey)
                onToken("")
                retried = true
                continue
            }
            return parse(response)
        }
    }

    /** GET `/Users/{uid}/<segments>`. */
    private suspend fun userJson(vararg segments: String, query: List<Pair<String, String>>): JsonObject =
        authed { url("Users", it.userId, *segments, query = query) to null }

    private suspend fun items(vararg segments: String, query: List<Pair<String, String>>): List<JsonObject> =
        userJson(*segments, query = query).objects("Items")

    private fun parse(response: EmbyHttpResponse): JsonObject {
        when (response.status) {
            in 200..299 -> Unit
            401 -> throw RemoteException(RemoteException.Reason.Unauthorized)
            403 -> throw RemoteException(RemoteException.Reason.Forbidden)
            404 -> throw RemoteException(RemoteException.Reason.NotFound)
            400 -> throw RemoteException(RemoteException.Reason.InvalidResponse, "HTTP 400")
            else -> throw RemoteException(RemoteException.Reason.Server, "HTTP ${response.status}")
        }
        val text = response.body.orEmpty()
        if (text.isBlank()) return JsonObject(emptyMap())
        return try {
            Json.parseToJsonElement(text) as? JsonObject
        } catch (e: IllegalArgumentException) {
            throw RemoteException(RemoteException.Reason.InvalidResponse, e.message, e)
        } ?: throw RemoteException(RemoteException.Reason.InvalidResponse)
    }

    // ---- Featured ---------------------------------------------------------------------------

    /**
     * The 10 big-cover items: well rated, recent and with a title logo, spread over all libraries (round-robin by
     * score so one library can't take every slot). Picked once per cold start; later home loads in the same
     * process reuse the pick so the cover doesn't change while the app is in use (see [EmbyFeaturedPick]).
     */
    private suspend fun fetchFeatured(libraries: List<EmbyItem>): List<EmbyItem> {
        EmbyFeaturedPick.get(cacheKey)?.let { return it }
        val perLibrary = coroutineScope {
            libraries.map { library ->
                async {
                    try {
                        fetchLogoPool(library.id)
                    } catch (e: CancellationException) {
                        throw e
                    } catch (_: Exception) {
                        emptyList()
                    }
                }
            }.map { it.await() }
        }
        val year = currentYear()
        // Rating dominates; every year of age costs 0.3, so a 8.0 from this year beats a 8.6 from five years ago.
        fun score(item: EmbyItem): Float {
            val age = if (item.productionYear > 0) (year - item.productionYear).coerceAtLeast(0) else 10
            return item.communityRating - 0.3f * age
        }
        val seen = HashSet<String>()
        val queues = perLibrary.map { pool ->
            val usable = pool
                .filter { it.logoTag != null && (it.backdropTag != null || it.imageTag != null) }
                .filter { it.communityRating >= MIN_FEATURED_RATING }
                .sortedByDescending(::score)
            ArrayDeque(usable)
        }
        val picked = ArrayList<EmbyItem>(FEATURED_COUNT)
        while (picked.size < FEATURED_COUNT && queues.any { it.isNotEmpty() }) {
            for (queue in queues) {
                while (queue.isNotEmpty()) {
                    val next = queue.removeFirst()
                    if (seen.add(next.id)) {
                        picked.add(next)
                        break
                    }
                }
                if (picked.size >= FEATURED_COUNT) break
            }
        }
        if (picked.isNotEmpty()) EmbyFeaturedPick.put(cacheKey, picked)
        return picked
    }

    /** Recently released Movie / Series of a library that have a logo; ranking happens in [fetchFeatured]. */
    /** Recently released Movie / Series of a library that have a logo; ranking happens in [fetchFeatured]. */
    private suspend fun fetchLogoPool(parentId: String): List<EmbyItem> = parseItems(
        items(
            "Items",
            query = listOf(
                "ParentId" to parentId,
                "Recursive" to "true",
                "IncludeItemTypes" to "Movie,Series",
                "ImageTypes" to "Logo",
                "SortBy" to "PremiereDate,DateCreated",
                "SortOrder" to "Descending",
                "Limit" to "80",
            ) + CARD_FIELDS,
        ),
    )

    private suspend fun fetchLatest(parentId: String): List<EmbyItem> = parseItems(
        items(
            "Items",
            query = listOf(
                "ParentId" to parentId,
                "Recursive" to "true",
                "IncludeItemTypes" to "Movie,Series,MusicAlbum,Audio,Video,BoxSet",
                "SortBy" to "DateCreated",
                "SortOrder" to "Descending",
                "Limit" to "12",
            ) + CARD_FIELDS,
        ),
    )

    private suspend fun childrenJson(parentId: String, includeTypes: String, page: Int? = null): List<JsonObject> {
        val paging = if (page == null) {
            emptyList()
        } else {
            listOf("StartIndex" to ((page - 1) * PAGE_SIZE).toString(), "Limit" to PAGE_SIZE.toString())
        }
        return items(
            "Items",
            query = listOf(
                "ParentId" to parentId,
                "Recursive" to "false",
                "IncludeItemTypes" to includeTypes,
                "SortBy" to "SortName",
                "SortOrder" to "Ascending",
            ) + CARD_FIELDS + paging,
        )
    }

    private suspend fun fetchChildren(parentId: String, includeTypes: String): List<EmbyItem> =
        parseItems(childrenJson(parentId, includeTypes))

    // ---- Parsing ----------------------------------------------------------------------------

    /** Streams of the first media source (video, audio and subtitle tracks) plus the file name and size. */
    private fun parseMediaInfo(item: JsonObject): EmbyMediaInfo? {
        val source = item.objects("MediaSources").firstOrNull()
        val array = source?.objects("MediaStreams")?.takeIf { it.isNotEmpty() } ?: item.objects("MediaStreams")
        val streams = buildList {
            for (s in array) {
                val type = s.text("Type").orEmpty()
                if (type != "Video" && type != "Audio" && type != "Subtitle") continue
                add(
                    EmbyStream(
                        type = type,
                        title = s.text("DisplayTitle") ?: s.text("Title"),
                        language = s.text("DisplayLanguage") ?: s.text("Language"),
                        codec = s.text("Codec"),
                        profile = s.text("Profile"),
                        level = s.number("Level"),
                        width = s.intOf("Width"),
                        height = s.intOf("Height"),
                        aspectRatio = s.text("AspectRatio"),
                        interlaced = s.text("IsInterlaced")?.toBooleanStrictOrNull(),
                        frameRate = (s.float("RealFrameRate") ?: s.float("AverageFrameRate") ?: 0f),
                        bitRate = s.long("BitRate"),
                        videoRange = s.text("VideoRange"),
                        colorPrimaries = s.text("ColorPrimaries"),
                        colorSpace = s.text("ColorSpace"),
                        colorTransfer = s.text("ColorTransfer"),
                        bitDepth = s.intOf("BitDepth"),
                        pixelFormat = s.text("PixelFormat"),
                        refFrames = s.intOf("RefFrames"),
                        channelLayout = s.text("ChannelLayout"),
                        channels = s.intOf("Channels"),
                        sampleRate = s.intOf("SampleRate"),
                        isDefault = s.flag("IsDefault"),
                        isForced = s.flag("IsForced"),
                        isExternal = s.flag("IsExternal"),
                    ),
                )
            }
        }
        if (streams.isEmpty()) return null
        val path = source?.text("Path") ?: item.text("Path")
        return EmbyMediaInfo(
            fileName = path?.substringAfterLast('/')?.substringAfterLast('\\')?.takeIf { it.isNotBlank() },
            sizeBytes = itemSize(item),
            streams = streams,
        )
    }

    private fun parseItems(items: List<JsonObject>, forceFolder: Boolean = false): List<EmbyItem> =
        items.mapNotNull { parseEmbyItem(it, forceFolder) }

    private fun parseEmbyItem(item: JsonObject, forceFolder: Boolean): EmbyItem? {
        val id = item.text("Id") ?: return null
        val name = item.text("Name") ?: id
        val type = item.text("Type").orEmpty()
        val images = item["ImageTags"] as? JsonObject
        val ownLogoTag = images?.text("Logo")
        val parentLogoItem = item.text("ParentLogoItemId")
        val logoTag = ownLogoTag ?: item.text("ParentLogoImageTag").takeIf { parentLogoItem != null }
        val userData = item["UserData"] as? JsonObject
        onItem(id, name)
        return EmbyItem(
            id = id,
            name = name,
            type = type,
            isFolder = forceFolder || item.flag("IsFolder") || type in FOLDER_TYPES,
            mediaType = item.text("MediaType"),
            overview = item.text("Overview"),
            genres = item.strings("Genres"),
            productionYear = item.intOf("ProductionYear"),
            runtimeMs = (item.long("RunTimeTicks") / TICKS_PER_MS).coerceAtLeast(0L),
            officialRating = item.text("OfficialRating"),
            communityRating = item.float("CommunityRating") ?: 0f,
            imageTag = images?.text("Primary"),
            backdropTag = item.strings("BackdropImageTags").firstOrNull(),
            parentId = item.text("ParentId"),
            seriesName = item.text("SeriesName") ?: item.text("Album"),
            seasonNumber = item.intOf("ParentIndexNumber"),
            episodeNumber = item.intOf("IndexNumber"),
            played = userData?.flag("Played") ?: false,
            resumeMs = ((userData?.long("PlaybackPositionTicks") ?: 0L) / TICKS_PER_MS).coerceAtLeast(0L),
            playedPercentage = userData?.float("PlayedPercentage") ?: 0f,
            logoTag = logoTag,
            logoItemId = if (ownLogoTag == null && logoTag != null) parentLogoItem else null,
        )
    }

    private fun childTypesFor(item: EmbyItem): String = when (item.type) {
        "Series" -> "Season"
        "Season" -> "Episode"
        "MusicAlbum" -> "Audio"
        "MusicArtist" -> "MusicAlbum"
        "BoxSet" -> "Movie,Series"
        else -> INCLUDE_TYPES
    }

    private fun itemSize(item: JsonObject): Long {
        val direct = item.long("Size")
        if (direct > 0L) return direct
        return item.objects("MediaSources").firstOrNull()?.long("Size") ?: 0L
    }

    companion object {
        const val PAGE_SIZE = 60

        private const val FEATURED_COUNT = 10
        private const val MIN_FEATURED_RATING = 6.5f

        private const val SEARCH_TYPES = "Movie,Series,BoxSet,Video,MusicVideo,MusicAlbum,MusicArtist,Audio,AudioBook"

        private const val INCLUDE_TYPES = "Folder,CollectionFolder,UserView,Movie,Series,Season,Episode,Video," +
            "MusicVideo,Trailer,MusicAlbum,MusicArtist,Audio,AudioBook,BoxSet,Playlist"

        private const val FIELDS = "Name,Path,MediaSources,MediaType,Container,Type,DateCreated,Size," +
            "IndexNumber,ParentIndexNumber,SeriesName,Album,Artist,Overview,ProductionYear," +
            "CommunityRating,OfficialRating,Genres,ImageTags,BackdropImageTags,RunTimeTicks,UserData"

        private val FOLDER_TYPES = setOf(
            "Folder", "CollectionFolder", "UserView", "Series", "Season", "MusicAlbum", "MusicArtist",
            "BoxSet", "Playlist", "PhotoAlbum", "Collection",
        )
        private val AUDIO_TYPES = setOf("Audio", "AudioBook")

        private val CARD_FIELDS = listOf(
            "Fields" to FIELDS,
            "ImageTypeLimit" to "1",
            "EnableImageTypes" to "Primary,Backdrop,Logo",
        )
    }
}

private const val TICKS_PER_MS = 10_000L

/** Markers in an `/Items?Ids=…&Fields=Chapters` answer. */
fun parseSkipMarkers(body: String): SkipMarkers? =
    (runCatching { Json.parseToJsonElement(body) }.getOrNull() as? JsonObject)?.let(::parseSkipMarkers)

private fun parseSkipMarkers(response: JsonObject): SkipMarkers? {
    val item = response.objects("Items").firstOrNull() ?: return null
    var introStart: Long? = null
    var introEnd: Long? = null
    var credits: Long? = null
    for (chapter in item.objects("Chapters")) {
        val ms = chapter.text("StartPositionTicks")?.toLongOrNull()?.takeIf { it >= 0 }?.div(TICKS_PER_MS) ?: continue
        when (chapter.text("MarkerType")) {
            "IntroStart" -> introStart = ms
            "IntroEnd" -> introEnd = ms
            "CreditsStart" -> credits = ms
        }
    }
    return SkipMarkers(introStart, introEnd, credits).takeUnless { it.isEmpty }
}

/** The calendar year of now, in UTC; the featured score only needs it roughly. */
private fun currentYear(): Int = 1970 + (epochMillis() / 31_556_952_000L).toInt()

/** Percent-encodes everything but the RFC 3986 unreserved characters, as UTF-8. */
private fun encode(text: String): String = buildString(text.length) {
    for (byte in text.encodeToByteArray()) {
        val code = byte.toInt() and 0xFF
        val ch = code.toChar()
        if (ch in 'a'..'z' || ch in 'A'..'Z' || ch in '0'..'9' || ch in "-._~") {
            append(ch)
        } else {
            append('%').append(code.toString(16).uppercase().padStart(2, '0'))
        }
    }
}

/** A string, number or boolean field as text; null when missing, JSON null or blank. */
private fun JsonObject.text(key: String): String? =
    (get(key) as? JsonPrimitive)?.takeIf { it !is JsonNull }?.content?.takeIf { it.isNotBlank() }

private fun JsonObject.intOf(key: String): Int = text(key)?.toDoubleOrNull()?.toInt() ?: 0

private fun JsonObject.long(key: String): Long = text(key)?.let { it.toLongOrNull() ?: it.toDoubleOrNull()?.toLong() } ?: 0L

private fun JsonObject.float(key: String): Float? = text(key)?.toFloatOrNull()?.takeUnless { it.isNaN() }

private fun JsonObject.flag(key: String): Boolean = text(key) == "true"

/** A numeric field as text without a trailing ".0" (Emby sends the H.264 level as 40 or 4.0). */
private fun JsonObject.number(key: String): String? = text(key)?.removeSuffix(".0")

private fun JsonObject.objects(key: String): List<JsonObject> =
    (get(key) as? JsonArray)?.filterIsInstance<JsonObject>().orEmpty()

private fun JsonObject.strings(key: String): List<String> =
    (get(key) as? JsonArray)?.mapNotNull { (it as? JsonPrimitive)?.takeIf { v -> v !is JsonNull }?.content?.takeIf { v -> v.isNotBlank() } }.orEmpty()
