package com.rosenii.player.ui

/**
 * The address a video can be shared as: a plain public http(s) link. Local files, LAN / loopback links and the
 * app's own streams have none. Shared by the Android and iOS video pages.
 */
fun videoShareUrl(url: String?): String? {
    val text = url?.trim().orEmpty()
    if (!text.startsWith("http://", ignoreCase = true) && !text.startsWith("https://", ignoreCase = true)) return null
    val authority = text.substringAfter("://").substringBefore('/').substringBefore('?').substringBefore('#')
    val host = (if (authority.startsWith('[')) authority.substringAfter('[').substringBefore(']')
    else authority.substringAfterLast('@').substringBefore(':')).lowercase()
    return text.takeIf { host.isNotEmpty() && host != "localhost" && !host.startsWith("127.") && host != "::1" }
}
