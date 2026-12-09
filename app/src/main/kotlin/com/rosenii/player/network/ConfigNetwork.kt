package com.rosenii.player.network

import org.json.JSONArray
import org.json.JSONObject

/** One entry of a configuration's `doh` list: a DNS-over-HTTPS server and, optionally, its bootstrap addresses. */
data class DohServer(val name: String, val url: String, val ips: List<String>)

/**
 * The parts of a TVBox configuration that apply to the whole app rather than to one site, taken from every
 * enabled subscription and re-applied whenever the subscriptions change ([SubscriptionStore.save]) and at start-up:
 *  - `doh`     → [ConfigDns] (name resolution; the system resolver answers when no server does);
 *  - `ads`     → [AdHosts] (hosts that are blocked while sniffing a page and whose segments are cut out of HLS playlists);
 *  - `rules`   → [WebRules] (sniffing regex / scripts, host mirrors, HLS ad filter);
 *  - `headers` → [PlayHeaders] (per-host request headers).
 * Not supported on purpose: the `proxy` rule's hosts without `=` (they need a proxy server, which this app has not),
 * and the TVBox UI items `wallpaper` / `logo` (this app has no counterpart).
 */
object ConfigNetwork {
    private const val MAX_DOH = 4

    fun apply(subscriptions: List<Subscription>) {
        val rules = JSONArray()
        val headers = JSONArray()
        val ads = LinkedHashSet<String>()
        val doh = LinkedHashMap<String, DohServer>()
        for (subscription in subscriptions.sortedBy { it.id }) {
            if (!subscription.enabled) continue
            val settings = subscription.settings?.let { runCatching { JSONObject(it) }.getOrNull() }
                ?: legacySettings(subscription) ?: continue
            settings.optJSONArray("rules")?.let { appendAll(rules, it) }
            settings.optJSONArray("headers")?.let { appendAll(headers, it) }
            settings.optJSONArray("ads")?.let { array ->
                for (i in 0 until array.length()) array.optString(i).trim().takeIf { it.isNotEmpty() }?.let(ads::add)
            }
            settings.optJSONArray("doh")?.let { array ->
                for (i in 0 until array.length()) dohFrom(array.optJSONObject(i))?.let { doh.putIfAbsent(it.url, it) }
            }
        }
        WebRules.set(rules)
        AdHosts.set(ads)
        ConfigDns.set(doh.values.take(MAX_DOH))
        registerHeaders(headers)
    }

    /** Subscriptions saved by older versions kept `rules` / `headers` inside each site's raw JSON. */
    private fun legacySettings(subscription: Subscription): JSONObject? {
        val raw = subscription.sites.firstOrNull()?.raw?.let { runCatching { JSONObject(it) }.getOrNull() } ?: return null
        val out = JSONObject()
        raw.optJSONArray(VodConfigParser.RULES_KEY)?.let { out.put("rules", it) }
        raw.optJSONArray(VodConfigParser.HEADERS_KEY)?.let { out.put("headers", it) }
        return out.takeIf { it.length() > 0 }
    }

    private fun appendAll(target: JSONArray, source: JSONArray) {
        for (i in 0 until source.length()) target.put(source.get(i))
    }

    private fun dohFrom(o: JSONObject?): DohServer? {
        o ?: return null
        val url = o.optString("url").trim()
        if (!url.startsWith("https://")) return null
        val ips = o.optJSONArray("ips")?.let { a -> (0 until a.length()).map { a.optString(it).trim() } }.orEmpty()
            .filter { it.isNotEmpty() }
        return DohServer(o.optString("name").trim().ifEmpty { url }, url, ips)
    }

    /** The top-level `headers`: `[{"host": "…", "header": {"User-Agent": "…"}}]` (`hosts` as an array works too). */
    private fun registerHeaders(array: JSONArray) {
        for (i in 0 until array.length()) {
            val o = array.optJSONObject(i) ?: continue
            val source = when (val h = o.opt("header")) {
                is JSONObject -> h
                is String -> runCatching { JSONObject(h) }.getOrNull()
                else -> null
            } ?: continue
            val values = LinkedHashMap<String, String>()
            for (key in source.keys()) values[key] = source.optString(key)
            val headers = PlayHeaders.clean(values)
            if (headers.isEmpty()) continue
            val hosts = o.optJSONArray("hosts")?.let { h -> (0 until h.length()).map { h.optString(it) } }
                ?: listOf(o.optString("host"))
            hosts.forEach { PlayHeaders.registerHost(it, headers) }
        }
    }
}

/** The configuration's `ads`: host names (a subdomain counts), or patterns when an entry has regular-expression characters. */
object AdHosts {
    private val PATTERN_CHARS = Regex("[*^$\\[\\](){}|\\\\+?]")

    @Volatile
    private var plain: List<String> = emptyList()

    @Volatile
    private var patterns: List<Regex> = emptyList()

    fun set(entries: Collection<String>) {
        val hosts = ArrayList<String>()
        val regexes = ArrayList<Regex>()
        for (entry in entries) {
            val e = entry.trim().lowercase().substringAfter("://").substringBefore('/').trim()
            if (e.isEmpty()) continue
            if (PATTERN_CHARS.containsMatchIn(e)) {
                runCatching { Regex(e, RegexOption.IGNORE_CASE) }.getOrNull()?.let(regexes::add)
            } else {
                hosts += e
            }
        }
        plain = hosts
        patterns = regexes
    }

    fun isActive(): Boolean = plain.isNotEmpty() || patterns.isNotEmpty()

    fun blocks(host: String): Boolean {
        if (host.isEmpty() || !isActive()) return false
        val h = host.lowercase()
        return plain.any { h == it || h.endsWith(".$it") } || patterns.any { it.containsMatchIn(h) }
    }
}
