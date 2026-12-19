package com.rosenii.player.network

import okhttp3.Dns
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.dnsoverhttps.DnsOverHttps
import java.net.InetAddress
import java.net.UnknownHostException
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit

/**
 * Name resolution of the shared HTTP client: the DNS-over-HTTPS servers of the subscriptions' `doh` list answer
 * first; the system resolver answers when there are none, when the name is a local one, or when no server could.
 * A server that fails is left alone for a while (longer each time it fails again), so a blocked one costs a delay once.
 */
object ConfigDns : Dns {
    private class Provider(val url: String, val doh: DnsOverHttps) {
        @Volatile var failures = 0
        @Volatile var retryAt = 0L
    }

    private class Cached(val addresses: List<InetAddress>, val expiresAt: Long)

    private const val MAX_TRIED = 2
    private const val CACHE_MS = 5 * 60 * 1000L
    private const val MAX_CACHE = 512
    private const val BASE_PENALTY_MS = 2 * 60 * 1000L
    private const val MAX_PENALTY_MS = 30 * 60 * 1000L

    @Volatile
    private var providers: List<Provider> = emptyList()

    private val cache = ConcurrentHashMap<String, Cached>()

    /** Resolves the DoH servers' own addresses with the system resolver (or the `ips` of the entry); never with [ConfigDns]. */
    private val bootstrapClient: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(3, TimeUnit.SECONDS)
            .readTimeout(4, TimeUnit.SECONDS)
            .callTimeout(5, TimeUnit.SECONDS)
            .build()
    }

    private var subscriptionServers: List<DohServer> = emptyList()
    private var defaultServer: DohServer? = null

    /** The enabled subscriptions' `doh` list; while it is not empty it replaces the app's own [setDefault] server. */
    @Synchronized
    fun set(servers: List<DohServer>) {
        subscriptionServers = servers
        rebuild()
    }

    /** Settings → Custom DNS: the server for every name lookup of the HTTP client when no subscription brings a `doh` list; null is the system DNS. */
    @Synchronized
    fun setDefault(server: DohServer?) {
        defaultServer = server
        rebuild()
    }

    private fun rebuild() {
        val servers = subscriptionServers.ifEmpty { listOfNotNull(defaultServer) }
        if (providers.map { it.url } == servers.map { it.url }) return
        providers = servers.mapNotNull { server ->
            val url = server.url.toHttpUrlOrNull() ?: return@mapNotNull null
            val bootstrap = server.ips.mapNotNull { ip ->
                // Only address literals: getByName must not do a lookup here.
                if (ip.all { it.isDigit() || it == '.' } || ip.contains(':')) runCatching { InetAddress.getByName(ip) }.getOrNull() else null
            }
            val builder = DnsOverHttps.Builder().client(bootstrapClient).url(url).includeIPv6(false)
            if (bootstrap.isNotEmpty()) builder.bootstrapDnsHosts(bootstrap)
            Provider(server.url, builder.build())
        }
        cache.clear()
    }

    private val LOCAL_SUFFIXES = listOf(".local", ".lan", ".home", ".internal", ".localdomain", ".home.arpa")

    /** Only public-looking names go to a DoH server: address literals, single-label and LAN names stay with the system. */
    private fun eligible(host: String): Boolean {
        if (host.isEmpty() || !host.contains('.') || host.contains(':')) return false
        if (host.all { it.isDigit() || it == '.' }) return false
        val h = host.lowercase()
        return LOCAL_SUFFIXES.none { h.endsWith(it) } && h != "localhost"
    }

    override fun lookup(hostname: String): List<InetAddress> {
        val current = providers
        if (current.isEmpty() || !eligible(hostname)) return Dns.SYSTEM.lookup(hostname)
        val key = hostname.lowercase()
        val now = System.currentTimeMillis()
        cache[key]?.takeIf { it.expiresAt > now }?.let { return it.addresses }
        for (provider in current.filter { it.retryAt <= now }.take(MAX_TRIED)) {
            try {
                val result = provider.doh.lookup(hostname)
                if (result.isNotEmpty()) {
                    provider.failures = 0
                    if (cache.size >= MAX_CACHE) cache.clear()
                    cache[key] = Cached(result, now + CACHE_MS)
                    return result
                }
            } catch (_: UnknownHostException) {
                // No such name, or one this server will not answer: the next server / the system resolver may know it.
            } catch (_: Exception) {
                val n = provider.failures + 1
                provider.failures = n
                provider.retryAt = now + minOf(MAX_PENALTY_MS, BASE_PENALTY_MS shl (n - 1).coerceAtMost(4))
            }
        }
        return Dns.SYSTEM.lookup(hostname)
    }
}
