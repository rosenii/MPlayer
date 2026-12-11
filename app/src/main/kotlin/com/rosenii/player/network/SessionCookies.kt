package com.rosenii.player.network

import okhttp3.Cookie
import okhttp3.CookieJar
import okhttp3.HttpUrl
import okhttp3.Interceptor
import java.util.concurrent.ConcurrentHashMap

/**
 * Cookies the sites send, kept in memory for the run of the app and replayed on the next request to the same host.
 *
 * Some VOD hosts hand out a session cookie and answer a request that does not carry it with HTTP 444 (they hand the
 * cookie out in that very answer). Without a jar the player and the playlist / segment requests never carry it and
 * such a site can not be played at all. Shared by browsing and playback, see [HttpClients].
 */
object SessionCookies : CookieJar {
    private const val MAX_HOSTS = 256
    private val byHost = ConcurrentHashMap<String, MutableList<Cookie>>()

    override fun saveFromResponse(url: HttpUrl, cookies: List<Cookie>) {
        if (cookies.isEmpty()) return
        if (byHost.size > MAX_HOSTS) byHost.clear()
        val list = byHost.getOrPut(url.host) { ArrayList() }
        val now = System.currentTimeMillis()
        synchronized(list) {
            for (cookie in cookies) {
                list.removeAll { it.name == cookie.name && it.domain == cookie.domain && it.path == cookie.path }
                if (cookie.expiresAt > now) list.add(cookie)
            }
        }
    }

    override fun loadForRequest(url: HttpUrl): List<Cookie> {
        val list = byHost[url.host] ?: return emptyList()
        val now = System.currentTimeMillis()
        return synchronized(list) {
            list.removeAll { it.expiresAt <= now }
            list.filter { it.matches(url) }
        }
    }

    /**
     * A GET answered with 444 that sets a cookie is a session challenge: the cookie is in the jar by now, so the same
     * request is sent once more with it. Anything else is passed on untouched.
     */
    val retryChallenge: Interceptor = Interceptor { chain ->
        val request = chain.request()
        val response = chain.proceed(request)
        if (response.code != 444 || (request.method != "GET" && request.method != "HEAD") || response.headers("Set-Cookie").isEmpty()) {
            return@Interceptor response
        }
        response.close()
        chain.proceed(request)
    }
}
