package com.rosenii.player.network

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import org.json.JSONException
import org.json.JSONObject
import java.io.IOException
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.TimeZone
import java.util.concurrent.ConcurrentHashMap
import kotlin.coroutines.cancellation.CancellationException

/**
 * A parsed Emby server address plus its sign-in credentials. The base may contain a reverse-proxy
 * path (for example `https://host/emby`); every API URL is appended below it.
 */
class EmbyEndpoint private constructor(
    val base: HttpUrl,
    val username: String,
    val password: String,
    /** SHA-256 fingerprint of the server certificate the user trusts; blank when none. */
    val certSha256: String,
) {
    /** Emby requires a stable device id per client installation/session. */
    val deviceId: String = "MPlayer-" + ("$base|$username".hashCode().toString(16))

    /** Reuses one login while the address and account stay the same. */
    val sessionKey: String = "$base|$username|${password.hashCode()}"

    fun apiUrl(vararg segments: String): HttpUrl =
        base.newBuilder().apply { segments.forEach { addPathSegment(it) } }.build()

    companion object {
        /** The address without credentials/query/fragment, for [NetworkAuthRegistry] certificate pinning. */
        fun baseUrl(address: String): HttpUrl = parseUrl(address)
            .newBuilder()
            .username("")
            .password("")
            .query(null)
            .fragment(null)
            .build()

        /** Accepts http(s)://, emby:// and embys:// addresses; a bare host:port means http. */
        fun parse(
            address: String,
            username: String,
            password: String,
            trustedCertSha256: String = "",
        ): EmbyEndpoint {
            val parsed = parseUrl(address)
            val user = username.ifBlank { parsed.username }
            val pass = if (username.isBlank()) parsed.password else password
            val base = parsed.newBuilder()
                .username("")
                .password("")
                .query(null)
                .fragment(null)
                .build()
            return EmbyEndpoint(base, user, pass, CertFingerprint.normalize(trustedCertSha256))
        }

        private fun parseUrl(address: String): HttpUrl {
            val text = address.trim()
            val normalized = when {
                text.startsWith("embys://", ignoreCase = true) -> "https://" + text.substring(8)
                text.startsWith("emby://", ignoreCase = true) -> "http://" + text.substring(7)
                "://" !in text -> "http://$text"
                else -> text
            }
            return normalized.toHttpUrlOrNull()
                ?: throw RemoteException(RemoteException.Reason.InvalidAddress, address)
        }
    }
}

private class EmbySession(val userId: String, val token: String)

/**
 * Login state by session, process-wide. Emby access tokens are long-lived; logging in again for every
 * directory would be slow and can trip server rate limits.
 */
private object EmbySessions {
    private val sessions = ConcurrentHashMap<String, EmbySession>()

    /** The browser may request a folder title and its listing at the same time; sign in only once. */
    val loginMutex = Mutex()

    fun get(key: String): EmbySession? = sessions[key]

    fun set(key: String, base: HttpUrl, session: EmbySession) {
        sessions[key] = session
        // The playback path is plain HTTP(S): its OkHttp interceptor need the token too.
        NetworkAuthRegistry.setEmbyToken(base, session.token)
    }

    fun clear(key: String, base: HttpUrl) {
        sessions.remove(key)
        NetworkAuthRegistry.setEmbyToken(base, "")
    }
}

/** Which Emby image endpoint to load. */
enum class EmbyImageType(val apiValue: String) {
    Primary("Primary"),
    Backdrop("Backdrop"),
    Logo("Logo"),
}

/** One Emby library item with the metadata the native browser cards need. */
data class EmbyItem(
    val id: String,
    val name: String,
    val type: String,
    val isFolder: Boolean,
    val mediaType: String?,
    val overview: String?,
    val genres: List<String>,
    val productionYear: Int,
    val runtimeMs: Long,
    val officialRating: String?,
    val communityRating: Float,
    val imageTag: String?,
    val backdropTag: String?,
    val parentId: String?,
    val seriesName: String?,
    val seasonNumber: Int,
    val episodeNumber: Int,
    val played: Boolean,
    val resumeMs: Long,
    val playedPercentage: Float,
    val logoTag: String? = null,
    /** Item that owns the logo when it is inherited (a season or episode shows its series' logo). */
    val logoItemId: String? = null,
    /** Direct stream URL carried by the item itself (VOD episodes); Emby items build theirs from the id. */
    val playUrl: String? = null,
) {
    /** True when the item can be handed to the player directly. */
    val isPlayable: Boolean
        get() = !isFolder && (
            mediaType.equals("Audio", ignoreCase = true) ||
                mediaType.equals("Video", ignoreCase = true) ||
                type in PLAYABLE_TYPES
            )

    /** "S01E02 Name" for episodes, otherwise [name]. */
    val displayTitle: String
        get() = when {
            type.equals("Episode", ignoreCase = true) && seasonNumber > 0 && episodeNumber > 0 ->
                "S%02dE%02d %s".format(seasonNumber, episodeNumber, name)

            type.equals("Episode", ignoreCase = true) && episodeNumber > 0 ->
                "E%02d %s".format(episodeNumber, name)

            else -> name
        }

    private companion object {
        val PLAYABLE_TYPES = setOf("Movie", "Episode", "Video", "MusicVideo", "Trailer", "Recording", "Audio", "AudioBook")
    }
}

/** Process-wide memo of the big-cover pick: empty after a cold start, so the cover is re-picked once per launch. */
object EmbyFeaturedPick {
    private val picks = ConcurrentHashMap<String, List<EmbyItem>>()
    fun get(key: String): List<EmbyItem>? = picks[key]
    fun put(key: String, items: List<EmbyItem>) { picks[key] = items }
    fun clear(key: String) { picks.remove(key) }
}

/** A home shelf for one library. */
data class EmbySection(val library: EmbyItem, val items: List<EmbyItem>)

/** What the native Emby home needs: hero candidates, libraries and one shelf per library. */
data class EmbyHome(
    val featured: List<EmbyItem>,
    val libraries: List<EmbyItem>,
    val sections: List<EmbySection>,
)

/** One video, audio or subtitle stream of the file behind a playable item; unknown values are null / 0. */
data class EmbyStream(
    /** "Video", "Audio" or "Subtitle". */
    val type: String,
    val title: String? = null,
    val language: String? = null,
    val codec: String? = null,
    val profile: String? = null,
    val level: String? = null,
    val width: Int = 0,
    val height: Int = 0,
    val aspectRatio: String? = null,
    val interlaced: Boolean? = null,
    val frameRate: Float = 0f,
    val bitRate: Long = 0L,
    val videoRange: String? = null,
    val colorPrimaries: String? = null,
    val colorSpace: String? = null,
    val colorTransfer: String? = null,
    val bitDepth: Int = 0,
    val pixelFormat: String? = null,
    val refFrames: Int = 0,
    val channelLayout: String? = null,
    val channels: Int = 0,
    val sampleRate: Int = 0,
    val isDefault: Boolean = false,
    val isForced: Boolean = false,
    val isExternal: Boolean = false,
)

/** The file behind a playable item: its name, size and streams. */
data class EmbyMediaInfo(
    val fileName: String?,
    val sizeBytes: Long,
    val streams: List<EmbyStream>,
)

/** One item plus its direct children, the series seasons and the episodes/tracks to show. */
data class EmbyDetail(
    val item: EmbyItem,
    val children: List<EmbyItem>,
    val seasons: List<EmbyItem>,
    val episodes: List<EmbyItem>,
    val selectedSeason: EmbyItem?,
    /** Audio / video / subtitle info of a playable item; null for folders or when the server sent none. */
    val media: EmbyMediaInfo? = null,
)

/**
 * Emby / Jellyfin through its HTTP API: sign in with `/Users/AuthenticateByName`, list libraries with
 * `/Users/{uid}/Views`, list an item's children with `/Users/{uid}/Items?ParentId=…`, and play the
 * original file with `/Videos/{id}/stream?static=true` or `/Audio/{id}/stream?static=true`.
 *
 * The access token is never put into a URL: it is sent as `X-Emby-Token` on API calls and, for playback,
 * added by [NetworkAuthRegistry.embyTokenInterceptor]. Paths are opaque item-id chains ("view/series/…"),
 * so they survive restarts and can be stored in favorites; [title] resolves their display names.
 */
class EmbyProvider(private val endpoint: EmbyEndpoint) : RemoteProvider, EmbyBackend {
    private val client = HttpClients.forPin(endpoint.certSha256)
    private val itemNames = ConcurrentHashMap<String, String>()

    /** Stable key for the persistent page/image cache (address + account, no password). */
    override val cacheKey: String = "${endpoint.base}|${endpoint.username}"

    override suspend fun inspectCertificate(): ServerCertificate? {
        if (!endpoint.base.isHttps) return null
        return fetchServerCertificate(endpoint.base.host, endpoint.base.port)
    }

    /** Signing in and reading the library list: verifies address, credentials and permissions. */
    override suspend fun checkConnection() {
        views()
    }

    override suspend fun title(path: String): String? {
        if (path.isBlank()) return null
        val id = path.substringAfterLast('/')
        itemNames[id]?.let { return it }
        return try {
            val json = authedJson { session ->
                get(
                    endpoint.apiUrl("Users", session.userId, "Items", id)
                        .newBuilder()
                        .addQueryParameter("Fields", "Name")
                        .build(),
                    session,
                )
            }
            json.optString("Name").takeIf { it.isNotBlank() }
                ?.also { itemNames[id] = it }
        } catch (e: CancellationException) {
            throw e
        } catch (ignored: Exception) {
            null
        }
    }

    override suspend fun list(path: String): List<RemoteEntry> =
        if (path.isBlank()) views() else items(path)

    // ---- Native Emby home / library / detail ------------------------------------------------

    /** The native Emby home: hero candidates, libraries and a latest shelf for each library. */
    override suspend fun home(): EmbyHome {
        val libraries = fetchViewsItems()
        // Older servers may not have the Resume endpoint; a missing row must not hide the libraries.
        val resume = try {
            fetchResume()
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

    /** Server-side search over the whole library (`SearchTerm`), titles of movies, series, albums and the like. */
    override suspend fun search(query: String): List<EmbyItem> {
        val term = query.trim()
        if (term.isEmpty()) return emptyList()
        val json = authedJson { session ->
            val url = endpoint.apiUrl("Users", session.userId, "Items")
                .newBuilder()
                .addQueryParameter("SearchTerm", term)
                .addQueryParameter("Recursive", "true")
                .addQueryParameter("IncludeItemTypes", SEARCH_TYPES)
                .addQueryParameter("Limit", "60")
                .addQueryParameter("Fields", FIELDS)
                .addQueryParameter("ImageTypeLimit", "1")
                .addQueryParameter("EnableImageTypes", "Primary,Backdrop,Logo")
                .build()
            get(url, session)
        }
        return parseItems(json.optJSONArray("Items"), forceFolder = false)
    }

    /** One item plus the children, seasons and episodes/tracks the detail page should list. */
    override suspend fun detail(id: String): EmbyDetail? {
        val json = fetchItemJson(id) ?: return null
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
        return endpoint.apiUrl("Items", owner, "Images", type.apiValue)
            .newBuilder()
            .addQueryParameter("maxWidth", maxWidth.toString())
            .addQueryParameter("tag", tag)
            .addQueryParameter("quality", "90")
            .build()
            .toString()
    }

    /** Raw image bytes through the source's pinned HTTP client (which adds the Emby token). */
    override suspend fun imageBytes(url: String): ByteArray? {
        val request = Request.Builder().url(url).build()
        val response = execute(request)
        if (!response.isSuccessful) {
            response.close()
            return null
        }
        return response.use { reply ->
            withContext(Dispatchers.IO) {
                try {
                    reply.body?.bytes()
                } catch (e: IOException) {
                    null
                }
            }
        }
    }

    /** Direct-play URL for an item; no network round trip and no token in the URL. */
    fun playUrl(item: EmbyItem): String {
        val kind = if (item.mediaType.equals("Audio", ignoreCase = true) || item.type in AUDIO_TYPES) {
            "Audio"
        } else {
            "Videos"
        }
        return endpoint.apiUrl(kind, item.id, "stream")
            .newBuilder()
            .addQueryParameter("static", "true")
            .build()
            .toString()
    }

    override suspend fun playbackUrl(item: EmbyItem): String {
        tokenOrLogin()
        return playUrl(item)
    }

    /** Opens the player from a card immediately after browsing signed in. */
    override fun immediatePlaybackUrl(item: EmbyItem): String? {
        val session = EmbySessions.get(endpoint.sessionKey) ?: return null
        NetworkAuthRegistry.setEmbyToken(endpoint.base, session.token)
        return playUrl(item)
    }

    // ---- Playback reporting (Continue Watching) ---------------------------------------------

    suspend fun reportPlaying(itemId: String, positionMs: Long, playSessionId: String) {
        report("", itemId, positionMs, paused = false, playSessionId = playSessionId)
    }

    suspend fun reportProgress(itemId: String, positionMs: Long, paused: Boolean, playSessionId: String) {
        report("Progress", itemId, positionMs, paused = paused, playSessionId = playSessionId)
    }

    suspend fun reportStopped(itemId: String, positionMs: Long, playSessionId: String) {
        report("Stopped", itemId, positionMs, paused = false, playSessionId = playSessionId)
    }

    private suspend fun report(
        kind: String,
        itemId: String,
        positionMs: Long,
        paused: Boolean,
        playSessionId: String,
    ) {
        val body = JSONObject()
            .put("ItemId", itemId)
            .put("MediaSourceId", itemId)
            .put("PositionTicks", (positionMs.coerceAtLeast(0L)) * 10_000L)
            .put("IsPaused", paused)
            .put("CanSeek", true)
            .put("PlayMethod", "DirectPlay")
            .put("PlaySessionId", playSessionId)
        val segments = if (kind.isBlank()) {
            arrayOf("Sessions", "Playing")
        } else {
            arrayOf("Sessions", "Playing", kind)
        }
        authedPostJson(segments, body)
    }

    private suspend fun authedPostJson(segments: Array<String>, body: JSONObject): JSONObject {
        var retried = false
        while (true) {
            val session = tokenOrLogin()
            val request = Request.Builder()
                .url(endpoint.apiUrl(*segments))
                .post(body.toString().toRequestBody(JSON))
                .header(EMBY_TOKEN_HEADER, session.token)
                .header(EMBY_AUTHORIZATION_HEADER, embyAuthorization())
                .build()
            val response = execute(request)
            if (response.code == 401 && !retried) {
                response.close()
                invalidate()
                retried = true
                continue
            }
            return responseJson(response)
        }
    }

    /**
     * Hero candidates: from every library take the newest titles that have a logo image, then keep the
     * ten with the highest community rating.
     */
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
        val year = java.util.Calendar.getInstance().get(java.util.Calendar.YEAR)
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
    private suspend fun fetchLogoPool(parentId: String): List<EmbyItem> {
        val json = authedJson { session ->
            get(
                endpoint.apiUrl("Users", session.userId, "Items")
                    .newBuilder()
                    .addQueryParameter("ParentId", parentId)
                    .addQueryParameter("Recursive", "true")
                    .addQueryParameter("IncludeItemTypes", "Movie,Series")
                    .addQueryParameter("ImageTypes", "Logo")
                    .addQueryParameter("SortBy", "PremiereDate,DateCreated")
                    .addQueryParameter("SortOrder", "Descending")
                    .addQueryParameter("Limit", "80")
                    .addQueryParameter("Fields", FIELDS)
                    .addQueryParameter("ImageTypeLimit", "1")
                    .addQueryParameter("EnableImageTypes", "Primary,Backdrop,Logo")
                    .build(),
                session,
            )
        }
        return parseItems(json.optJSONArray("Items"), forceFolder = false)
    }

    private suspend fun fetchLatest(parentId: String): List<EmbyItem> {
        val json = authedJson { session ->
            get(
                endpoint.apiUrl("Users", session.userId, "Items")
                    .newBuilder()
                    .addQueryParameter("ParentId", parentId)
                    .addQueryParameter("Recursive", "true")
                    .addQueryParameter("IncludeItemTypes", "Movie,Series,MusicAlbum,Audio,Video,BoxSet")
                    .addQueryParameter("SortBy", "DateCreated")
                    .addQueryParameter("SortOrder", "Descending")
                    .addQueryParameter("Limit", "12")
                    .addQueryParameter("Fields", FIELDS)
                    .addQueryParameter("ImageTypeLimit", "1")
                    .addQueryParameter("EnableImageTypes", "Primary,Backdrop,Logo")
                    .build(),
                session,
            )
        }
        return parseItems(json.optJSONArray("Items"), forceFolder = false)
    }

    private suspend fun fetchViewsItems(): List<EmbyItem> {
        val json = authedJson { session ->
            get(
                endpoint.apiUrl("Users", session.userId, "Views")
                    .newBuilder()
                    .addQueryParameter("Fields", "Name,CollectionType,ImageTags,BackdropImageTags,PrimaryImageAspectRatio")
                    .build(),
                session,
            )
        }
        return parseItems(json.optJSONArray("Items"), forceFolder = true)
    }

    private suspend fun fetchResume(): List<EmbyItem> {
        val json = authedJson { session ->
            get(
                endpoint.apiUrl("Users", session.userId, "Items", "Resume")
                    .newBuilder()
                    .addQueryParameter("Limit", "12")
                    .addQueryParameter("MediaTypes", "Video,Audio")
                    .addQueryParameter("Fields", FIELDS)
                    .addQueryParameter("ImageTypeLimit", "1")
                    .addQueryParameter("EnableImageTypes", "Primary,Backdrop,Logo")
                    .build(),
                session,
            )
        }
        return parseItems(json.optJSONArray("Items"), forceFolder = false)
    }

    private suspend fun fetchChildren(parentId: String, includeTypes: String): List<EmbyItem> {
        val json = authedJson { session ->
            val url = endpoint.apiUrl("Users", session.userId, "Items")
                .newBuilder()
                .addQueryParameter("ParentId", parentId)
                .addQueryParameter("Recursive", "false")
                .addQueryParameter("IncludeItemTypes", includeTypes)
                .addQueryParameter("SortBy", "SortName")
                .addQueryParameter("SortOrder", "Ascending")
                .addQueryParameter("Fields", FIELDS)
                .addQueryParameter("ImageTypeLimit", "1")
                .addQueryParameter("EnableImageTypes", "Primary,Backdrop,Logo")
                .build()
            get(url, session)
        }
        return parseItems(json.optJSONArray("Items"), forceFolder = false)
    }

    private suspend fun fetchItem(id: String): EmbyItem? =
        fetchItemJson(id)?.let { parseEmbyItem(it, forceFolder = false) }

    private suspend fun fetchItemJson(id: String): JSONObject? {
        val json = authedJson { session ->
            get(
                endpoint.apiUrl("Users", session.userId, "Items", id)
                    .newBuilder()
                    .addQueryParameter("Fields", FIELDS)
                    .addQueryParameter("ImageTypeLimit", "1")
                    .addQueryParameter("EnableImageTypes", "Primary,Backdrop,Logo")
                    .build(),
                session,
            )
        }
        return json
    }

    /** Streams of the first media source (video, audio and subtitle tracks) plus the file name and size. */
    private fun parseMediaInfo(item: JSONObject): EmbyMediaInfo? {
        val source = item.optJSONArray("MediaSources")?.optJSONObject(0)
        val array = source?.optJSONArray("MediaStreams") ?: item.optJSONArray("MediaStreams") ?: return null
        val streams = buildList {
            for (i in 0 until array.length()) {
                val s = array.optJSONObject(i) ?: continue
                val type = s.optString("Type")
                if (type != "Video" && type != "Audio" && type != "Subtitle") continue
                add(
                    EmbyStream(
                        type = type,
                        title = s.text("DisplayTitle") ?: s.text("Title"),
                        language = s.text("DisplayLanguage") ?: s.text("Language"),
                        codec = s.text("Codec"),
                        profile = s.text("Profile"),
                        level = s.number("Level"),
                        width = s.optInt("Width", 0),
                        height = s.optInt("Height", 0),
                        aspectRatio = s.text("AspectRatio"),
                        interlaced = if (s.has("IsInterlaced") && !s.isNull("IsInterlaced")) s.optBoolean("IsInterlaced") else null,
                        frameRate = s.optDouble("RealFrameRate", s.optDouble("AverageFrameRate", 0.0)).toFloat()
                            .let { if (it.isNaN()) 0f else it },
                        bitRate = s.optLong("BitRate", 0L),
                        videoRange = s.text("VideoRange"),
                        colorPrimaries = s.text("ColorPrimaries"),
                        colorSpace = s.text("ColorSpace"),
                        colorTransfer = s.text("ColorTransfer"),
                        bitDepth = s.optInt("BitDepth", 0),
                        pixelFormat = s.text("PixelFormat"),
                        refFrames = s.optInt("RefFrames", 0),
                        channelLayout = s.text("ChannelLayout"),
                        channels = s.optInt("Channels", 0),
                        sampleRate = s.optInt("SampleRate", 0),
                        isDefault = s.optBoolean("IsDefault", false),
                        isForced = s.optBoolean("IsForced", false),
                        isExternal = s.optBoolean("IsExternal", false),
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

    private fun JSONObject.text(key: String): String? =
        if (isNull(key)) null else optString(key).takeIf { it.isNotBlank() }

    /** A numeric field as text without a trailing ".0" (Emby sends the H.264 level as 40 or 4.0). */
    private fun JSONObject.number(key: String): String? {
        if (isNull(key)) return null
        val value = opt(key) as? Number ?: return text(key)
        val d = value.toDouble()
        return if (d == Math.floor(d)) d.toLong().toString() else d.toString()
    }

    private fun parseItems(items: org.json.JSONArray?, forceFolder: Boolean): List<EmbyItem> {
        if (items == null) return emptyList()
        val result = ArrayList<EmbyItem>(items.length())
        for (i in 0 until items.length()) {
            val item = items.optJSONObject(i) ?: continue
            val parsed = parseEmbyItem(item, forceFolder) ?: continue
            result += parsed
        }
        return result
    }

    private fun parseEmbyItem(item: JSONObject, forceFolder: Boolean): EmbyItem? {
        val id = item.optString("Id").takeIf { it.isNotBlank() } ?: return null
        val name = item.optString("Name").ifBlank { id }
        val type = item.optString("Type")
        val mediaType = item.optString("MediaType").takeIf { it.isNotBlank() }
        val folder = forceFolder || item.optBoolean("IsFolder", false) || type in FOLDER_TYPES
        val imageTag = item.optJSONObject("ImageTags")?.optString("Primary")?.takeIf { it.isNotBlank() }
        val ownLogoTag = item.optJSONObject("ImageTags")?.optString("Logo")?.takeIf { it.isNotBlank() }
        val parentLogoTag = item.optString("ParentLogoImageTag").takeIf { it.isNotBlank() }
        val parentLogoItem = item.optString("ParentLogoItemId").takeIf { it.isNotBlank() }
        val logoTag = ownLogoTag ?: parentLogoTag.takeIf { parentLogoItem != null }
        val logoItemId = if (ownLogoTag == null && logoTag != null) parentLogoItem else null
        val backdrops = item.optJSONArray("BackdropImageTags")
        val backdropTag = if (backdrops != null && backdrops.length() > 0) {
            backdrops.optString(0).takeIf { it.isNotBlank() }
        } else {
            null
        }
        val userData = item.optJSONObject("UserData")
        val runtimeTicks = item.optLong("RunTimeTicks", 0L)
        val genresArray = item.optJSONArray("Genres")
        val genres = if (genresArray == null) emptyList() else buildList {
            for (i in 0 until genresArray.length()) {
                genresArray.optString(i).takeIf { it.isNotBlank() }?.let(::add)
            }
        }
        val resumeTicks = userData?.optLong("PlaybackPositionTicks", 0L) ?: 0L
        itemNames[id] = name
        return EmbyItem(
            id = id,
            name = name,
            type = type,
            isFolder = folder,
            mediaType = mediaType,
            overview = item.optString("Overview").takeIf { it.isNotBlank() },
            genres = genres,
            productionYear = item.optInt("ProductionYear", 0),
            runtimeMs = (runtimeTicks / 10_000L).coerceAtLeast(0L),
            officialRating = item.optString("OfficialRating").takeIf { it.isNotBlank() },
            communityRating = item.optDouble("CommunityRating", 0.0).toFloat(),
            imageTag = imageTag,
            backdropTag = backdropTag,
            parentId = item.optString("ParentId").takeIf { it.isNotBlank() },
            seriesName = item.optString("SeriesName").takeIf { it.isNotBlank() }
                ?: item.optString("Album").takeIf { it.isNotBlank() },
            seasonNumber = item.optInt("ParentIndexNumber", 0),
            episodeNumber = item.optInt("IndexNumber", 0),
            played = userData?.optBoolean("Played", false) ?: false,
            resumeMs = (resumeTicks / 10_000L).coerceAtLeast(0L),
            playedPercentage = userData?.optDouble("PlayedPercentage", 0.0)?.toFloat() ?: 0f,
            logoTag = logoTag,
            logoItemId = logoItemId,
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

    /** The user's libraries (Movies, TV Shows, Music, …), each a browsable folder at the root. */
    private suspend fun views(): List<RemoteEntry> {
        val json = authedJson { session ->
            get(
                endpoint.apiUrl("Users", session.userId, "Views")
                    .newBuilder()
                    .addQueryParameter("Fields", "Name,CollectionType")
                    .build(),
                session,
            )
        }
        val items = json.optJSONArray("Items") ?: return emptyList()
        val result = ArrayList<RemoteEntry>(items.length())
        for (i in 0 until items.length()) {
            val item = items.optJSONObject(i) ?: continue
            val id = item.optString("Id").takeIf { it.isNotBlank() } ?: continue
            val name = item.optString("Name").ifBlank { id }
            itemNames[id] = name
            result += RemoteEntry(name = name, path = id, isDirectory = true)
        }
        return result
    }

    /** Direct children of the item at the last segment of [path]. */
    private suspend fun items(path: String): List<RemoteEntry> {
        val parentId = path.substringAfterLast('/')
        if (parentId.isBlank()) return views()
        val json = authedJson { session ->
            val url = endpoint.apiUrl("Users", session.userId, "Items")
                .newBuilder()
                .addQueryParameter("ParentId", parentId)
                .addQueryParameter("Recursive", "false")
                .addQueryParameter("IncludeItemTypes", INCLUDE_TYPES)
                .addQueryParameter("SortBy", "SortName")
                .addQueryParameter("SortOrder", "Ascending")
                .addQueryParameter("Fields", FIELDS)
                .build()
            get(url, session)
        }
        val items = json.optJSONArray("Items") ?: return emptyList()
        val result = ArrayList<RemoteEntry>(items.length())
        for (i in 0 until items.length()) {
            val item = items.optJSONObject(i) ?: continue
            val id = item.optString("Id").takeIf { it.isNotBlank() } ?: continue
            val rawName = item.optString("Name").ifBlank { id }
            val type = item.optString("Type")
            val mediaType = item.optString("MediaType")
            val folder = item.optBoolean("IsFolder", false) || type in FOLDER_TYPES
            val mime = when {
                folder -> null
                mediaType.equals("Audio", ignoreCase = true) || type in AUDIO_TYPES -> "audio/*"
                mediaType.equals("Video", ignoreCase = true) || type in VIDEO_TYPES -> "video/*"
                else -> null
            }
            if (!folder && mime == null) continue
            itemNames[id] = rawName
            val childPath = if (path.isBlank()) id else "$path/$id"
            result += RemoteEntry(
                name = if (folder) rawName else displayName(item, rawName),
                path = childPath,
                isDirectory = folder,
                sizeBytes = itemSize(item),
                modifiedMs = parseIso8601(item.optString("DateCreated")),
                mimeType = mime,
                url = null,
            )
        }
        return result
    }

    override suspend fun playbackUrl(entry: RemoteEntry): String {
        // Make sure a login exists; the token itself is added as a header by the HTTP client.
        tokenOrLogin()
        return streamUrl(entry)
    }

    /** The direct-play URL needs no API call; browsing already signed in and registered the token. */
    override fun immediatePlaybackUrl(entry: RemoteEntry): String? {
        val session = EmbySessions.get(endpoint.sessionKey) ?: return null
        NetworkAuthRegistry.setEmbyToken(endpoint.base, session.token)
        return streamUrl(entry)
    }

    private fun streamUrl(entry: RemoteEntry): String {
        val id = entry.path.substringAfterLast('/')
        val kind = if (entry.mimeType?.startsWith("audio") == true) "Audio" else "Videos"
        return endpoint.apiUrl(kind, id, "stream")
            .newBuilder()
            .addQueryParameter("static", "true")
            .build()
            .toString()
    }

    /**
     * Runs an authenticated GET, signing in first and retrying once if the server rejects an expired
     * token. Emby answers 401 both for a missing token and for bad credentials.
     */
    private suspend fun authedJson(build: (EmbySession) -> Request): JSONObject {
        var retried = false
        while (true) {
            val session = tokenOrLogin()
            val response = execute(build(session))
            if (response.code == 401 && !retried) {
                response.close()
                invalidate()
                retried = true
                continue
            }
            return responseJson(response)
        }
    }

    private suspend fun tokenOrLogin(): EmbySession {
        EmbySessions.get(endpoint.sessionKey)?.let { session ->
            // The registry can be rebuilt when sources are edited; keep its playback token in sync.
            NetworkAuthRegistry.setEmbyToken(endpoint.base, session.token)
            return session
        }
        return EmbySessions.loginMutex.withLock {
            EmbySessions.get(endpoint.sessionKey)?.let { session ->
                NetworkAuthRegistry.setEmbyToken(endpoint.base, session.token)
                return@withLock session
            }
            login()
        }
    }

    private suspend fun login(): EmbySession {
        if (endpoint.username.isBlank()) {
            throw RemoteException(RemoteException.Reason.Unauthorized, "Emby username is required")
        }
        val payload = JSONObject()
            .put("Username", endpoint.username)
            .put("Pw", endpoint.password)
        val request = Request.Builder()
            .url(endpoint.apiUrl("Users", "AuthenticateByName"))
            .post(payload.toString().toRequestBody(JSON))
            .header(EMBY_AUTHORIZATION_HEADER, embyAuthorization())
            .build()
        val response = execute(request)
        if (response.code == 401 || response.code == 403) {
            response.close()
            throw RemoteException(RemoteException.Reason.Unauthorized)
        }
        val json = responseJson(response)
        val token = json.optString("AccessToken")
        val userId = json.optJSONObject("User")?.optString("Id").orEmpty()
        if (token.isBlank() || userId.isBlank()) {
            throw RemoteException(RemoteException.Reason.InvalidResponse, "No Emby access token")
        }
        val session = EmbySession(userId = userId, token = token)
        EmbySessions.set(endpoint.sessionKey, endpoint.base, session)
        return session
    }

    private fun invalidate() {
        EmbySessions.clear(endpoint.sessionKey, endpoint.base)
    }

    private fun get(url: HttpUrl, session: EmbySession): Request =
        Request.Builder()
            .url(url)
            .header(EMBY_TOKEN_HEADER, session.token)
            .header(EMBY_AUTHORIZATION_HEADER, embyAuthorization())
            .build()

    private suspend fun execute(request: Request): Response =
        try {
            client.newCall(request).await()
        } catch (e: IOException) {
            if (e.isCertificateProblem()) {
                throw RemoteException(RemoteException.Reason.Certificate, e.message, e)
            }
            throw RemoteException(RemoteException.Reason.Network, e.message, e)
        }

    private suspend fun responseJson(response: Response): JSONObject = response.use { reply ->
        if (!reply.isSuccessful) throw failure(reply.code)
        val text = withContext(Dispatchers.IO) {
            try {
                reply.body?.string().orEmpty()
            } catch (e: IOException) {
                throw RemoteException(RemoteException.Reason.Network, e.message, e)
            }
        }
        if (text.isBlank()) return@use JSONObject()
        try {
            JSONObject(text)
        } catch (e: JSONException) {
            throw RemoteException(RemoteException.Reason.InvalidResponse, e.message, e)
        }
    }

    private fun failure(code: Int): RemoteException = when (code) {
        401 -> RemoteException(RemoteException.Reason.Unauthorized)
        403 -> RemoteException(RemoteException.Reason.Forbidden)
        404 -> RemoteException(RemoteException.Reason.NotFound)
        400 -> RemoteException(RemoteException.Reason.InvalidResponse, "HTTP 400")
        else -> RemoteException(RemoteException.Reason.Server, "HTTP $code")
    }

    private fun embyAuthorization(): String =
        "MediaBrowser Client=\"MPlayer\", Device=\"Android\", DeviceId=\"${endpoint.deviceId}\", Version=\"0.1.0\""

    private fun itemSize(item: JSONObject): Long {
        val direct = item.optLong("Size", 0L)
        if (direct > 0L) return direct
        val sources = item.optJSONArray("MediaSources") ?: return 0L
        if (sources.length() == 0) return 0L
        return sources.optJSONObject(0)?.optLong("Size", 0L) ?: 0L
    }

    /** "S01E02 Title" for episodes; the plain item name otherwise. */
    private fun displayName(item: JSONObject, name: String): String {
        if (!item.optString("Type").equals("Episode", ignoreCase = true)) return name
        val season = item.optInt("ParentIndexNumber", 0)
        val episode = item.optInt("IndexNumber", 0)
        return when {
            season > 0 && episode > 0 -> "S%02dE%02d %s".format(Locale.US, season, episode, name)
            episode > 0 -> "E%02d %s".format(Locale.US, episode, name)
            else -> name
        }
    }

    /** ISO 8601 as Emby writes it ("2024-05-01T10:22:33.1234567Z" or with "+08:00"); 0 when unreadable. */
    private fun parseIso8601(text: String): Long {
        if (text.length < 19) return 0L
        return runCatching {
            val format = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss", Locale.US).apply {
                timeZone = TimeZone.getTimeZone("UTC")
            }
            val seconds = format.parse(text.substring(0, 19))?.time ?: return 0L
            var i = 19
            var millis = 0L
            if (i < text.length && text[i] == '.') {
                val start = ++i
                while (i < text.length && text[i].isDigit()) i++
                millis = text.substring(start, i).take(3).padEnd(3, '0').toLong()
            }
            var offsetMs = 0L
            if (i < text.length && (text[i] == '+' || text[i] == '-')) {
                val sign = if (text[i] == '-') -1L else 1L
                val digits = text.substring(i + 1).filter { it.isDigit() }
                if (digits.length >= 2) {
                    val hours = digits.substring(0, 2).toLong()
                    val minutes = if (digits.length >= 4) digits.substring(2, 4).toLong() else 0L
                    offsetMs = sign * (hours * 3_600_000L + minutes * 60_000L)
                }
            }
            seconds + millis - offsetMs
        }.getOrDefault(0L)
    }

    private companion object {
        const val FEATURED_COUNT = 10
        const val MIN_FEATURED_RATING = 6.5f
        const val EMBY_TOKEN_HEADER = "X-Emby-Token"
        const val EMBY_AUTHORIZATION_HEADER = "X-Emby-Authorization"
        val JSON = "application/json; charset=utf-8".toMediaType()

        const val SEARCH_TYPES = "Movie,Series,BoxSet,Video,MusicVideo,MusicAlbum,MusicArtist,Audio,AudioBook"

        const val INCLUDE_TYPES = "Folder,CollectionFolder,UserView,Movie,Series,Season,Episode,Video," +
            "MusicVideo,Trailer,MusicAlbum,MusicArtist,Audio,AudioBook,BoxSet,Playlist"

        const val FIELDS = "Name,Path,MediaSources,MediaType,Container,Type,DateCreated,Size," +
            "IndexNumber,ParentIndexNumber,SeriesName,Album,Artist,Overview,ProductionYear," +
            "CommunityRating,OfficialRating,Genres,ImageTags,BackdropImageTags,RunTimeTicks,UserData"

        val FOLDER_TYPES = setOf(
            "Folder", "CollectionFolder", "UserView", "Series", "Season", "MusicAlbum", "MusicArtist",
            "BoxSet", "Playlist", "PhotoAlbum", "Collection",
        )
        val VIDEO_TYPES = setOf("Movie", "Episode", "Video", "MusicVideo", "Trailer", "Recording")
        val AUDIO_TYPES = setOf("Audio", "AudioBook")
    }
}
