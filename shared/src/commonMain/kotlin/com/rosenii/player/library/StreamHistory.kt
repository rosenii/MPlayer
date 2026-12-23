package com.rosenii.player.library

/**
 * Whether a played address can be kept in the history and opened again later. Live channels have no position to
 * return to, SMB / FTP items need a reader request holding the account, and online songs get a new signed address
 * on every play.
 */
fun isReplayableStream(url: String, live: Boolean, lan: Boolean, onlineSong: Boolean): Boolean =
    !live && !lan && !onlineSong &&
        (url.startsWith("http://", ignoreCase = true) || url.startsWith("https://", ignoreCase = true))

/** "scheme://host:port" in lower case with the default port filled in, to match an address to its source. */
fun urlOrigin(url: String): String? {
    val full = if ("://" in url) url else "http://$url"
    val scheme = full.substringBefore("://").lowercase()
    val defaultPort = when (scheme) {
        "http" -> 80
        "https" -> 443
        else -> return null
    }
    val host = full.substringAfter("://").takeWhile { it != '/' && it != '?' && it != '#' }.substringAfterLast('@').lowercase()
    if (host.isEmpty()) return null
    val hasPort = host.substringAfterLast(']').contains(':')
    return if (hasPort) "$scheme://$host" else "$scheme://$host:$defaultPort"
}
