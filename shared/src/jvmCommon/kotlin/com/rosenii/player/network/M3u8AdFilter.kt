package com.rosenii.player.network

import okhttp3.HttpUrl
import okhttp3.Interceptor
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import java.io.IOException

/**
 * Cuts ads out of HLS playlists, the way TVBox does with `rules` and `ads`. Applied to every playlist that goes
 * through the shared HTTP client (so ExoPlayer gets the clean one):
 *  - a segment whose `#EXTINF` line matches a `regex` of a rule whose host matches the playlist's host is dropped
 *    (the regex is not matched against the segment URL: a pattern such as `12.33` would remove real segments);
 *  - a segment hosted on one of the `ads` hosts is dropped.
 * Only complete (VOD) playlists are touched, and a playlist that would end up without segments is left as it is.
 */
object M3u8AdFilter {
    private const val MAX_BYTES = 2L * 1024 * 1024

    val interceptor: Interceptor = Interceptor { chain ->
        val request = chain.request()
        val response = chain.proceed(request)
        try {
            filter(request, response)
        } catch (e: IOException) {
            throw e
        } catch (_: RuntimeException) {
            // Never let the filter break playback: the playlist as sent is better than none.
            response
        }
    }

    private fun filter(request: Request, response: Response): Response {
        if (request.method != "GET" || response.code != 200 || request.header("Range") != null) return response
        val regexes = WebRules.playlistRegexFor(request.url.host)
        if (regexes.isEmpty() && !AdHosts.isActive()) return response
        val encoding = response.header("Content-Encoding")
        if (encoding != null && !encoding.equals("identity", ignoreCase = true)) return response
        val type = response.header("Content-Type").orEmpty().lowercase()
        if (!request.url.encodedPath.lowercase().endsWith(".m3u8") && !type.contains("mpegurl")) return response
        val body = response.body
        if (body.contentLength() > MAX_BYTES) return response
        // peekBody leaves the original body readable, so the response goes on unchanged when nothing is cut.
        val peeked = response.peekBody(MAX_BYTES + 1)
        if (peeked.contentLength() > MAX_BYTES) return response
        val rewritten = rewrite(peeked.string(), request.url, regexes) ?: return response
        val clean = rewritten.toResponseBody(body.contentType())
        body.close()
        return response.newBuilder().removeHeader("Content-Length").body(clean).build()
    }

    private fun isSegmentTag(line: String): Boolean =
        line.startsWith("#EXTINF") || line.startsWith("#EXT-X-BYTERANGE") || line.startsWith("#EXT-X-PROGRAM-DATE-TIME")

    /** The playlist without its ad segments; null when there is nothing to cut (or it is not a complete media playlist). */
    internal fun rewrite(text: String, base: HttpUrl, regexes: List<Regex>): String? {
        val head = text.trimStart('\uFEFF', ' ', '\n', '\r', '\t')
        if (!head.startsWith("#EXTM3U") || !text.contains("#EXTINF")) return null
        if (!text.contains("#EXT-X-ENDLIST") && !text.contains("#EXT-X-PLAYLIST-TYPE:VOD")) return null
        val out = ArrayList<String>()
        val pending = ArrayList<String>()
        var segments = 0
        var removed = 0
        for (line in text.lines()) {
            val t = line.trim()
            when {
                t.isEmpty() -> out += line
                t.startsWith("#") -> when {
                    isSegmentTag(t) -> pending += line
                    // A cut ad usually leaves two discontinuity marks side by side: one is enough.
                    t == "#EXT-X-DISCONTINUITY" && out.lastOrNull { it.isNotBlank() }?.trim() == t -> Unit
                    else -> out += line
                }

                else -> {
                    segments++
                    val duration = pending.firstOrNull { it.startsWith("#EXTINF") }.orEmpty()
                    val ad = regexes.any { it.containsMatchIn(duration) } ||
                        (AdHosts.isActive() && base.resolve(t)?.host?.let(AdHosts::blocks) == true)
                    if (ad) {
                        removed++
                    } else {
                        out += pending
                        out += line
                    }
                    pending.clear()
                }
            }
        }
        if (removed == 0 || removed == segments) return null
        out += pending
        return out.joinToString("\n")
    }
}
