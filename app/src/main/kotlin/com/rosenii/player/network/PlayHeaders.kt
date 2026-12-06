package com.rosenii.player.network

import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.Interceptor
import java.util.Collections

/**
 * Request headers a VOD site asked for (its `header` setting, the `header` of a play answer, or the
 * `url|Referer=…` form), kept per host so that browsing and playback send them, HLS segments included.
 *
 * Playback goes through the same OkHttp client as browsing (see [HttpClients]), so one interceptor covers both.
 * A registered header replaces the one the request carries (a site's `User-Agent` must win over the player's).
 */
object PlayHeaders {
    private const val MAX_HOSTS = 64

    /** Headers the HTTP stack owns; a subscription must not set them. */
    private val FORBIDDEN = setOf("host", "content-length", "transfer-encoding", "connection", "range", "accept-encoding")
    private val NAME = Regex("[A-Za-z0-9_-]+")

    private val byHost: MutableMap<String, Map<String, String>> = Collections.synchronizedMap(
        object : LinkedHashMap<String, Map<String, String>>(16, 0.75f, true) {
            override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Map<String, String>>?): Boolean =
                size > MAX_HOSTS
        },
    )

    /** Drops header names / values OkHttp would reject (it throws on them) and the ones the HTTP stack owns. */
    fun clean(headers: Map<String, String>): Map<String, String> {
        val out = LinkedHashMap<String, String>()
        for ((name, value) in headers) {
            val n = name.trim()
            val v = value.trim()
            if (n.isEmpty() || !NAME.matches(n) || n.lowercase() in FORBIDDEN) continue
            if (v.any { it == '\r' || it == '\n' || it == '\u0000' }) continue
            out[n] = v
        }
        return out
    }

    /** Remembers [headers] for the host of [url]; nothing happens for a URL without a host or no headers. */
    fun register(url: String, headers: Map<String, String>) {
        val cleaned = clean(headers)
        if (cleaned.isEmpty()) return
        val host = url.toHttpUrlOrNull()?.host ?: return
        byHost[host] = cleaned
    }

    val interceptor: Interceptor = Interceptor { chain ->
        val request = chain.request()
        val extra = byHost[request.url.host]
        if (extra.isNullOrEmpty()) {
            chain.proceed(request)
        } else {
            val builder = request.newBuilder()
            extra.forEach { (name, value) -> builder.header(name, value) }
            chain.proceed(builder.build())
        }
    }
}
