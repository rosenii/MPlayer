package com.rosenii.player.network

import kotlinx.coroutines.Dispatchers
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

/**
 * Emby / Jellyfin through its HTTP API: sign in with `/Users/AuthenticateByName`, list libraries with
 * `/Users/{uid}/Views`, list an item's children with `/Users/{uid}/Items?ParentId=…`, and play the
 * original file with `/Videos/{id}/stream?static=true` or `/Audio/{id}/stream?static=true`.
 *
 * The access token is never put into a URL: it is sent as `X-Emby-Token` on API calls and, for playback,
 * added by [NetworkAuthRegistry.embyTokenInterceptor]. Paths are opaque item-id chains ("view/series/…"),
 * so they survive restarts and can be stored in favorites; [title] resolves their display names.
 */
class EmbyProvider(private val endpoint: EmbyEndpoint) : RemoteProvider {
    private val client = HttpClients.forPin(endpoint.certSha256)
    private val itemNames = ConcurrentHashMap<String, String>()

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
        const val EMBY_TOKEN_HEADER = "X-Emby-Token"
        const val EMBY_AUTHORIZATION_HEADER = "X-Emby-Authorization"
        val JSON = "application/json; charset=utf-8".toMediaType()

        const val INCLUDE_TYPES = "Folder,CollectionFolder,UserView,Movie,Series,Season,Episode,Video," +
            "MusicVideo,Trailer,MusicAlbum,MusicArtist,Audio,AudioBook,BoxSet,Playlist"

        const val FIELDS = "Name,Path,MediaSources,MediaType,Container,Type,DateCreated,Size," +
            "IndexNumber,ParentIndexNumber,SeriesName,Album,Artist"

        val FOLDER_TYPES = setOf(
            "Folder", "CollectionFolder", "UserView", "Series", "Season", "MusicAlbum", "MusicArtist",
            "BoxSet", "Playlist", "PhotoAlbum", "Collection",
        )
        val VIDEO_TYPES = setOf("Movie", "Episode", "Video", "MusicVideo", "Trailer", "Recording")
        val AUDIO_TYPES = setOf("Audio", "AudioBook")
    }
}
