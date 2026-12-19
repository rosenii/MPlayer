package com.rosenii.player.network

import okhttp3.MediaType
import okhttp3.MediaType.Companion.toMediaTypeOrNull
import okhttp3.OkHttpClient
import okhttp3.RequestBody
import okio.BufferedSink
import okio.source
import java.io.InputStream
import java.util.concurrent.TimeUnit

/** One file or directory of a remote source. */
data class RemoteEntry(
    val name: String,
    /** Decoded path relative to the source root, without a leading slash ("" is the root). */
    val path: String,
    val isDirectory: Boolean,
    val sizeBytes: Long = 0L,
    val modifiedMs: Long = 0L,
    val mimeType: String? = null,
    /** Directly playable URL, when the protocol has one. */
    val url: String? = null,
)

enum class RemoteMediaKind { Video, Audio }

/** Video/audio classification by MIME type first, file extension second; null for anything else. */
val RemoteEntry.mediaKind: RemoteMediaKind?
    get() {
        if (isDirectory) return null
        val mime = mimeType?.lowercase()
        if (mime != null) {
            if (mime.startsWith("video/")) return RemoteMediaKind.Video
            if (mime.startsWith("audio/")) return RemoteMediaKind.Audio
        }
        val ext = name.substringAfterLast('.', "").lowercase()
        return when (ext) {
            in VIDEO_EXTENSIONS -> RemoteMediaKind.Video
            in AUDIO_EXTENSIONS -> RemoteMediaKind.Audio
            else -> null
        }
    }

/** Pictures ("图像和写真"): by MIME type first, file extension second. They are viewed, not played, and never hidden as "non-media". */
val RemoteEntry.isImage: Boolean
    get() {
        if (isDirectory) return false
        if (mimeType?.lowercase()?.startsWith("image/") == true) return true
        return name.substringAfterLast('.', "").lowercase() in IMAGE_EXTENSIONS
    }

private val IMAGE_EXTENSIONS = setOf(
    "jpg", "jpeg", "png", "gif", "webp", "bmp", "heic", "heif", "avif", "jfif", "tif", "tiff",
)

private val VIDEO_EXTENSIONS = setOf(
    "mp4", "m4v", "mkv", "webm", "avi", "mov", "wmv", "flv", "ts", "m2ts", "mts",
    "mpg", "mpeg", "vob", "3gp", "rmvb", "rm", "ogv", "m3u8", "mpd",
)
private val AUDIO_EXTENSIONS = setOf(
    "mp3", "flac", "wav", "aac", "m4a", "ogg", "oga", "opus", "wma", "ape", "alac", "aiff", "aif", "mka",
)

class RemoteException(
    val reason: Reason,
    message: String? = null,
    cause: Throwable? = null,
) : Exception(message, cause) {
    enum class Reason {
        InvalidAddress, Unauthorized, Forbidden, NotFound, Network, Server, InvalidResponse, Certificate,

        /** A VOD site of a kind this app cannot run (script spiders, jars that do not load, sites that need parsing). */
        Unsupported,

        /** The account has two-factor authentication and needs a current code: see [RemoteProvider.submitSecret]. */
        OtpRequired,

        /** The directory is protected by its own password: see [RemoteProvider.submitSecret]. */
        PasswordRequired,
    }
}

/**
 * A browsable remote file source. The shared remote browser page only talks to this interface, so a
 * new protocol (WebDAV, OpenList, SMB and FTP exist; Emby…) just implements it and is returned from
 * [createRemoteProvider].
 */
interface RemoteProvider {
    /** Lists the direct children of [path] (relative to the source root, "" for the root). */
    suspend fun list(path: String): List<RemoteEntry>

    /** URL handed to the player for [entry]. Protocols that need an API call to get it override this. */
    suspend fun playbackUrl(entry: RemoteEntry): String =
        entry.url ?: throw RemoteException(RemoteException.Reason.InvalidResponse, "No playable URL")

    /**
     * A playable URL that is already known, so tapping a row can open the player from that row without
     * waiting for a network round trip. Null when [playbackUrl] must be asked first.
     */
    fun immediatePlaybackUrl(entry: RemoteEntry): String? = null

    /** Throws a [RemoteException] when the source can't be reached or rejects the credentials. Cheap: no listing. */
    suspend fun checkConnection() {
        list("")
    }

    /**
     * Human-readable name of [path] when it is not path-shaped (Emby uses opaque item ids). The remote
     * browser falls back to the last path segment while this returns null.
     */
    suspend fun title(path: String): String? = null

    /**
     * The certificate the server presents, offered to the user after a [RemoteException.Reason.Certificate]
     * failure so they can trust it. Null for protocols that have no TLS certificate to show.
     */
    suspend fun inspectCertificate(): ServerCertificate? = null

    /**
     * Hands the provider what the user typed after a [RemoteException.Reason.OtpRequired] (a two-factor code)
     * or [RemoteException.Reason.PasswordRequired] (the password of the directory [path]) failure.
     * The caller then retries the request. Kept in memory for the lifetime of the provider only.
     */
    fun submitSecret(reason: RemoteException.Reason, secret: String, path: String) {}

    /** Whether [upload] is implemented (WebDAV and OpenList); the remote browser only offers "Add" then. */
    val supportsUpload: Boolean get() = false

    /**
     * Uploads one file into the directory [directory] (relative to the source root, "" for the root) under
     * [name], replacing a file of the same name. [sizeBytes] is the exact length. [open] may be called more than
     * once (authentication or a redirect can make the request be sent again), each call returning a fresh stream.
     */
    suspend fun upload(directory: String, name: String, mimeType: String?, sizeBytes: Long, open: () -> InputStream) {
        throw RemoteException(RemoteException.Reason.Unsupported)
    }

    /** Creates the directory [name] inside [directory] (relative to the source root, "" for the root). */
    suspend fun createFolder(directory: String, name: String) {
        throw RemoteException(RemoteException.Reason.Unsupported)
    }
}

/** A request body that streams [open] (re-openable, never buffered in memory). */
internal fun streamingBody(mimeType: String?, sizeBytes: Long, open: () -> InputStream): RequestBody =
    object : RequestBody() {
        override fun contentType(): MediaType? =
            (mimeType ?: "application/octet-stream").toMediaTypeOrNull() ?: "application/octet-stream".toMediaTypeOrNull()

        override fun contentLength(): Long = sizeBytes

        override fun writeTo(sink: BufferedSink) {
            open().use { sink.writeAll(it.source()) }
        }
    }

/** [client] with timeouts that suit a large upload: the server may take minutes to answer after the last byte. */
internal fun OkHttpClient.forUpload(): OkHttpClient = newBuilder()
    .writeTimeout(2, TimeUnit.MINUTES)
    .readTimeout(10, TimeUnit.MINUTES)
    .build()

/** Returns the provider for [source], or null when its type is not supported yet. */
fun createRemoteProvider(source: NetworkSource): RemoteProvider? = when (source.type) {
    NetworkSourceType.WebDav -> try {
        WebDavProvider(
            WebDavEndpoint.parse(
                source.address,
                source.username,
                source.password,
                source.trustedCertSha256,
                source.rootPath,
            ),
        )
    } catch (e: RemoteException) {
        FailedProvider(e)
    }

    NetworkSourceType.OpenList -> try {
        OpenListProvider(
            OpenListEndpoint.parse(
                source.address,
                source.username,
                source.password,
                source.trustedCertSha256,
                source.rootPath,
            ),
        )
    } catch (e: RemoteException) {
        FailedProvider(e)
    }

    NetworkSourceType.Smb -> try {
        SmbProvider(SmbEndpoint.parse(source.address, source.username, source.password, source.rootPath))
    } catch (e: RemoteException) {
        FailedProvider(e)
    }

    NetworkSourceType.Ftp -> try {
        FtpProvider(
            FtpEndpoint.parse(
                source.address,
                source.username,
                source.password,
                source.trustedCertSha256,
                source.rootPath,
            ),
        )
    } catch (e: RemoteException) {
        FailedProvider(e)
    }

    NetworkSourceType.Emby -> try {
        EmbyProvider(
            EmbyEndpoint.parse(
                source.address,
                source.username,
                source.password,
                source.trustedCertSha256,
            ),
        )
    } catch (e: RemoteException) {
        FailedProvider(e)
    }

    else -> null
}

/** Shows a configuration error (for example an invalid address) through the normal error UI. */
private class FailedProvider(private val error: RemoteException) : RemoteProvider {
    override suspend fun list(path: String): List<RemoteEntry> = throw error
}

/** Case-insensitive "natural" order, so "Episode 2" sorts before "Episode 10". */
val NaturalNameComparator = Comparator<String> { a, b ->
    var i = 0
    var j = 0
    while (i < a.length && j < b.length) {
        val ca = a[i]
        val cb = b[j]
        if (ca.isDigit() && cb.isDigit()) {
            var ie = i
            while (ie < a.length && a[ie].isDigit()) ie++
            var je = j
            while (je < b.length && b[je].isDigit()) je++
            val na = a.substring(i, ie).trimStart('0')
            val nb = b.substring(j, je).trimStart('0')
            if (na.length != nb.length) return@Comparator na.length - nb.length
            val c = na.compareTo(nb)
            if (c != 0) return@Comparator c
            i = ie
            j = je
        } else {
            val c = ca.lowercaseChar().compareTo(cb.lowercaseChar())
            if (c != 0) return@Comparator c
            i++
            j++
        }
    }
    (a.length - i) - (b.length - j)
}
