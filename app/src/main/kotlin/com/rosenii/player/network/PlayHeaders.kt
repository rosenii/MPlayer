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
    private const val MAX_LIVE_HOSTS = 2048

    /** Headers the HTTP stack owns; a subscription must not set them. */
    private val FORBIDDEN = setOf("host", "content-length", "transfer-encoding", "connection", "range", "accept-encoding")
    private val NAME = Regex("[A-Za-z0-9_-]+")

    private val byHost: MutableMap<String, Map<String, String>> = Collections.synchronizedMap(
        object : LinkedHashMap<String, Map<String, String>>(16, 0.75f, true) {
            override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Map<String, String>>?): Boolean =
                size > MAX_HOSTS
        },
    )

    /**
     * Headers of the IPTV list that is being played, per stream host. Kept apart from [byHost] (and much larger)
     * because a list has a different host for nearly every channel and must not push a site's headers out.
     */
    private val liveByHost: MutableMap<String, Map<String, String>> = Collections.synchronizedMap(
        object : LinkedHashMap<String, Map<String, String>>(16, 0.75f, true) {
            override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Map<String, String>>?): Boolean =
                size > MAX_LIVE_HOSTS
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

    /** Remembers [headers] for a bare [host] (the form a configuration's top-level `headers` uses). */
    fun registerHost(host: String, headers: Map<String, String>) {
        val h = host.trim().lowercase().removePrefix("http://").removePrefix("https://").substringBefore('/')
        if (h.isEmpty()) return
        register("https://$h/", headers)
    }

    /** Remembers an IPTV list's [headers] (its `ua` / `referer` / `header`) for the host of every stream in [urls]. */
    fun registerLive(urls: Collection<String>, headers: Map<String, String>) {
        val cleaned = clean(headers)
        if (cleaned.isEmpty()) return
        for (url in urls) {
            val host = url.toHttpUrlOrNull()?.host ?: continue
            liveByHost[host] = cleaned
        }
    }

    /** True when requests to [host] carry headers a subscription registered (a cast renderer cannot send those itself). */
    fun hasFor(host: String): Boolean = byHost[host] != null || liveByHost[host] != null

    val interceptor: Interceptor = Interceptor { chain ->
        val request = chain.request()
        val host = request.url.host
        val extra = byHost[host] ?: liveByHost[host]
        // A `rules` mirror (`a=b`) sends the requests of host a to host b.
        val mirror = WebRules.mirrorOf(host)
        if (extra.isNullOrEmpty() && mirror == null) {
            chain.proceed(request)
        } else {
            val builder = request.newBuilder()
            extra?.forEach { (name, value) -> builder.header(name, value) }
            if (mirror != null) builder.url(request.url.newBuilder().host(mirror).build())
            chain.proceed(builder.build())
        }
    }
}
