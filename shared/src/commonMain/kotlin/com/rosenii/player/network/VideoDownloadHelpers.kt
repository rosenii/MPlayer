package com.rosenii.player.network

/** One segment of an HLS media playlist; [ivHex] is the optional explicit IV (hex, as written in the playlist). */
data class HlsSegment(
    val url: String,
    val sequence: Long,
    val keyUrl: String? = null,
    val ivHex: String? = null,
)

/** The parts of an HLS media playlist both platform downloaders use. */
data class HlsMediaPlaylist(
    val segments: List<HlsSegment>,
    val initUrl: String?,
    val live: Boolean,
)

/** Filenames and MIME types of downloaded network videos; shared so both platforms save the same way. */
object VideoDownloadNaming {
    private val VIDEO_EXTENSION = Regex("\\.(mp4|mkv|webm|mov|avi|flv|ts|m4v|wmv|3gp)$", RegexOption.IGNORE_CASE)

    /** File extension from the address, else from the Content-Type. */
    fun extensionOf(url: String, contentType: String?): String {
        val path = url.substringBefore('?').substringBefore('#')
        VIDEO_EXTENSION.find(path)?.let { return it.groupValues[1].lowercase() }
        val type = contentType?.substringBefore(';')?.trim()?.lowercase().orEmpty()
        return when {
            "matroska" in type -> "mkv"
            "webm" in type -> "webm"
            "quicktime" in type -> "mov"
            "mp2t" in type -> "ts"
            "flv" in type -> "flv"
            else -> "mp4"
        }
    }

    fun mimeOf(extension: String): String = when (extension) {
        "mkv" -> "video/x-matroska"
        "webm" -> "video/webm"
        "mov" -> "video/quicktime"
        "ts" -> "video/mp2t"
        "flv" -> "video/x-flv"
        "avi" -> "video/x-msvideo"
        "wmv" -> "video/x-ms-wmv"
        "3gp" -> "video/3gpp"
        else -> "video/mp4"
    }

    fun safeName(name: String): String =
        name.replace(Regex("[\\\\/:*?\"<>|\\u0000-\\u001f]"), "_").trim().take(120).ifEmpty { "video" }

    fun isHlsUrl(url: String): Boolean =
        url.substringBefore('?').substringBefore('#').endsWith(".m3u8", ignoreCase = true)
}

/**
 * Parsing of HLS playlists, kept free of networking and encryption so Android (OkHttp + JCE) and iOS
 * (NSURLSession + platform crypto) only supply fetches and decryption.
 */
object HlsPlaylistParser {
    private val Bandwidth = Regex("BANDWIDTH=(\\d+)")
    private val MediaSequence = Regex("#EXT-X-MEDIA-SEQUENCE:(\\d+)")
    private val KeyMethod = Regex("METHOD=([A-Z0-9-]+)")
    private val Uri = Regex("URI=\"([^\"]+)\"")
    private val Iv = Regex("IV=0[xX]([0-9a-fA-F]+)")

    /** The URL of the best variant of a master playlist, or null when [text] is already a media playlist. */
    fun bestVariant(text: String, playlistUrl: String, resolve: (base: String, ref: String) -> String): String? {
        if (text.lineSequence().none { it.startsWith("#EXT-X-STREAM-INF") }) return null
        val lines = text.lines()
        var best = -1L
        var bestUrl: String? = null
        for (i in lines.indices) {
            if (!lines[i].startsWith("#EXT-X-STREAM-INF")) continue
            val bandwidth = Bandwidth.find(lines[i])?.groupValues?.get(1)?.toLongOrNull() ?: 0L
            val ref = lines.drop(i + 1).firstOrNull { it.isNotBlank() && !it.startsWith("#") }?.trim() ?: continue
            if (bandwidth > best) {
                best = bandwidth
                bestUrl = resolve(playlistUrl, ref)
            }
        }
        return bestUrl
    }

    /**
     * The segments and init map of a media playlist. Throws [IllegalArgumentException] for an empty playlist or an
     * encryption method other than NONE / AES-128.
     */
    fun parseMedia(text: String, playlistUrl: String, resolve: (base: String, ref: String) -> String): HlsMediaPlaylist {
        val segments = ArrayList<HlsSegment>()
        var initUrl: String? = null
        var sequence = MediaSequence.find(text)?.groupValues?.get(1)?.toLongOrNull() ?: 0L
        var keyUrl: String? = null
        var keyIv: String? = null
        for (raw in text.lines()) {
            val line = raw.trim()
            when {
                line.startsWith("#EXT-X-KEY") -> {
                    val method = KeyMethod.find(line)?.groupValues?.get(1)
                    when (method) {
                        "NONE" -> {
                            keyUrl = null
                            keyIv = null
                        }

                        "AES-128" -> {
                            keyUrl = Uri.find(line)?.groupValues?.get(1)?.let { resolve(playlistUrl, it) }
                            keyIv = Iv.find(line)?.groupValues?.get(1)
                        }

                        else -> throw IllegalArgumentException("unsupported encryption")
                    }
                }

                line.startsWith("#EXT-X-MAP") ->
                    initUrl = Uri.find(line)?.groupValues?.get(1)?.let { resolve(playlistUrl, it) }

                line.isEmpty() || line.startsWith("#") -> Unit
                else -> {
                    segments += HlsSegment(resolve(playlistUrl, line), sequence, keyUrl, keyIv)
                    sequence++
                }
            }
        }
        if (segments.isEmpty()) throw IllegalArgumentException("empty playlist")
        return HlsMediaPlaylist(segments, initUrl, live = !text.contains("#EXT-X-ENDLIST"))
    }
}

/** Cache keys of streamed network music, shared by both platforms' network music caches. */
object MusicCacheKeys {
    const val PREFIX = "netmusic:"

    /** Stable key of a song of a music source: source, song id and the quality level it was asked for. */
    fun songKey(siteKey: String, itemId: String, quality: String): String =
        "${PREFIX}song:$siteKey:$itemId:$quality"
}
