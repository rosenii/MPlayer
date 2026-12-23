package com.rosenii.player.network

/** What both platforms decide the same way before sending a link to a DLNA renderer. */
object CastRules {
    const val HLS_MIME = "application/vnd.apple.mpegurl"

    fun isLoopback(host: String): Boolean =
        host == "localhost" || host == "0.0.0.0" || host == "::1" || host.startsWith("127.")

    /** The host of an http(s) address, lower case, without user info, port or IPv6 brackets; null otherwise. */
    fun hostOf(url: String): String? {
        val scheme = url.substringBefore("://", "").lowercase()
        if (scheme != "http" && scheme != "https") return null
        val authority = url.substringAfter("://").takeWhile { it != '/' && it != '?' && it != '#' }.substringAfterLast('@')
        val host = if (authority.startsWith("[")) authority.drop(1).substringBefore(']') else authority.substringBefore(':')
        return host.lowercase().ifEmpty { null }
    }

    /**
     * True when the renderer certainly cannot open the link by itself, so the phone relays it from the start.
     * Everything else is tried directly first and relayed when the renderer does not start.
     */
    fun needsRelay(
        host: String,
        needsHeaders: Boolean = false,
        mirrored: Boolean = false,
        authenticated: Boolean = false,
        filteredPlaylist: Boolean = false,
    ): Boolean = isLoopback(host) || needsHeaders || mirrored || authenticated || filteredPlaylist

    /** The MIME type for a file extension, null when unknown. */
    fun mimeByExtension(extension: String): String? = when (extension.lowercase()) {
        "mp3" -> "audio/mpeg"
        "flac" -> "audio/flac"
        "m4a" -> "audio/mp4"
        "aac" -> "audio/aac"
        "wav" -> "audio/wav"
        "ogg", "oga", "opus" -> "audio/ogg"
        "wma" -> "audio/x-ms-wma"
        "ape" -> "audio/x-ape"
        "mp4", "m4v", "m4s" -> "video/mp4"
        "mkv" -> "video/x-matroska"
        "webm" -> "video/webm"
        "avi" -> "video/x-msvideo"
        "mov" -> "video/quicktime"
        "ts" -> "video/mp2t"
        "flv" -> "video/x-flv"
        "mpg", "mpeg" -> "video/mpeg"
        "wmv" -> "video/x-ms-wmv"
        "3gp" -> "video/3gpp"
        "m3u8" -> HLS_MIME
        else -> null
    }

    /** From the extension of the last path segment, else a generic video / audio type. */
    fun mimeForUrl(url: String, audio: Boolean): String {
        val name = url.substringBefore('?').substringBefore('#').substringAfterLast('/')
        return mimeByExtension(name.substringAfterLast('.', "")) ?: if (audio) "audio/mpeg" else "video/mp4"
    }
}
