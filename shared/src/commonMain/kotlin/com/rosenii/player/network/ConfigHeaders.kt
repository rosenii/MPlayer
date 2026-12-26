package com.rosenii.player.network

import kotlin.concurrent.Volatile
import kotlinx.serialization.json.JsonObject

/**
 * Per-host request headers from a subscription's top-level `headers` (TVBox), shared by both platforms.
 * Android's PlayHeaders also registers these in its OkHttp interceptor; iOS merges them in IosPlayHeaders / iosHttp.
 * Older configurations that kept `__headers` inside the first site's raw JSON are read too.
 */
object ConfigHeaders {
    @Volatile
    private var byHost: Map<String, Map<String, String>> = emptyMap()

    fun set(subscriptions: List<Subscription>) {
        val out = LinkedHashMap<String, Map<String, String>>()
        for (subscription in subscriptions.filter { it.enabled }.sortedBy { it.id }) {
            val settings = subscription.settings?.let(::parseObjectOrNull)
            val legacy = if (settings == null) {
                subscription.sites.firstOrNull()?.raw?.let(::parseObjectOrNull)
            } else {
                null
            }
            val array = settings?.array("headers") ?: legacy?.array("__headers") ?: continue
            for (element in array) {
                val o = element as? JsonObject ?: continue
                val headers = readHeaders(o["header"])
                if (headers.isEmpty()) continue
                val hosts = o.array("hosts")?.map { it.asText() } ?: listOf(o.str("host"))
                for (raw in hosts) {
                    val host = normalizeHost(raw) ?: continue
                    out[host] = headers
                }
            }
        }
        byHost = out
    }

    fun headersForHost(host: String): Map<String, String> =
        byHost[host.trim().lowercase()].orEmpty()

    fun headersForUrl(url: String): Map<String, String> =
        urlHost(url)?.let(::headersForHost).orEmpty()

    private fun normalizeHost(raw: String): String? {
        val h = raw.trim().lowercase()
            .removePrefix("http://").removePrefix("https://")
            .substringBefore('/').substringBefore('?').substringBefore('#')
        return h.takeIf { it.isNotEmpty() }
    }
}

/** Applies the per-host headers of the enabled subscriptions (iOS's part of Android's ConfigNetwork). */
fun applyConfigHeaders(subscriptions: List<Subscription>) = ConfigHeaders.set(subscriptions)
