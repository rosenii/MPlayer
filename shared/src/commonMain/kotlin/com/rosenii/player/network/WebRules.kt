package com.rosenii.player.network

import kotlin.concurrent.Volatile
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject

/**
 * The configuration's top-level `rules` (TVBox): per host pattern,
 *  - `regex`: a request URL on that host that matches one of them is the video stream (web sniffing);
 *  - `script`: JavaScript run in the sniffing page of that host (clicks a play button / confirm dialog);
 *  - `proxy` rule (`hosts` entries): `a=b` sends requests for host a to host b (a mirror). Entries without `=`
 *    name hosts that need a real proxy server, which this app does not have, so they are ignored;
 *  - `regex` is also what cuts ads out of an HLS playlist served by a matching host: a segment whose `#EXTINF` line
 *    matches is dropped (see [M3u8AdFilter]; TVBox rules such as `10.0099` are segment durations).
 * A host pattern matches when the host contains it or it is a regular expression that finds a match in the host.
 */
object WebRules {
    private class Rule(val name: String, val hosts: List<String>, val regex: List<Regex>, val scripts: List<String>)

    @Volatile
    private var rules: List<Rule> = emptyList()

    @Volatile
    private var mirrors: Map<String, String> = emptyMap()

    /** Replaces the active rules with those of the enabled subscriptions; an empty / missing array clears them. */
    fun set(json: String?) {
        val array = json?.let { runCatching { SourceJson.parseToJsonElement(it) as? JsonArray }.getOrNull() }.orEmpty()
        val list = ArrayList<Rule>()
        val map = LinkedHashMap<String, String>()
        for (o in array.filterIsInstance<JsonObject>()) {
            val hosts = strings(o.array("hosts"))
            if (o.str("name").equals("proxy", ignoreCase = true)) {
                for (h in hosts) {
                    val eq = h.indexOf('=')
                    if (eq > 0) map[h.substring(0, eq).trim().lowercase()] = h.substring(eq + 1).trim().lowercase()
                }
                continue
            }
            val regex = strings(o.array("regex")).mapNotNull { runCatching { Regex(it) }.getOrNull() }
            val scripts = strings(o.array("script"))
            if (hosts.isNotEmpty() && (regex.isNotEmpty() || scripts.isNotEmpty())) {
                list += Rule(o.str("name"), hosts, regex, scripts)
            }
        }
        rules = list
        mirrors = map
    }

    private fun strings(a: JsonArray?): List<String> = a.orEmpty().map { it.asText().trim() }.filter { it.isNotEmpty() }

    private fun hostMatches(pattern: String, host: String): Boolean =
        host.contains(pattern, ignoreCase = true) || runCatching { Regex(pattern, RegexOption.IGNORE_CASE).containsMatchIn(host) }.getOrDefault(false)

    /** The mirror host that requests for [host] are sent to, or null. */
    fun mirrorOf(host: String): String? = mirrors[host.lowercase()]

    /** The `regex` entries of every rule whose host pattern matches [host]: matched against the `#EXTINF` lines of its HLS playlists. */
    fun playlistRegexFor(host: String): List<Regex> {
        val current = rules
        if (current.isEmpty()) return emptyList()
        return current.filter { r -> r.regex.isNotEmpty() && r.hosts.any { hostMatches(it, host) } }.flatMap { it.regex }
    }

    /** True when a sniffing rule for the host of [url] says [url] is the stream. */
    fun isStream(url: String): Boolean {
        val current = rules
        if (current.isEmpty()) return false
        val host = urlHost(url) ?: return false
        return current.any { r -> r.regex.isNotEmpty() && r.hosts.any { hostMatches(it, host) } && r.regex.any { it.containsMatchIn(url) } }
    }

    /** Scripts to run in a sniffed page whose address is [pageUrl]. */
    fun scriptsFor(pageUrl: String): List<String> {
        val current = rules
        if (current.isEmpty()) return emptyList()
        val host = urlHost(pageUrl) ?: return emptyList()
        return current.filter { r -> r.scripts.isNotEmpty() && r.hosts.any { hostMatches(it, host) } }.flatMap { it.scripts }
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

/** Applies the sniffing rules and ad hosts of the enabled subscriptions (Android does this in `ConfigNetwork`). */
fun applySniffSettings(subscriptions: List<Subscription>) {
    val settings = subscriptions.filter { it.enabled }.sortedBy { it.id }
        .mapNotNull { subscription -> subscription.settings?.let(::parseObjectOrNull) }
    WebRules.set(JsonArray(settings.flatMap { it.array("rules").orEmpty() }).toString())
    AdHosts.set(settings.flatMap { it.array("ads").orEmpty() }.map { it.asText() })
    ConfigHeaders.set(subscriptions)
}

/** Tells a video stream from the other requests of a sniffed page; both platforms use it. */
object SniffRules {
    const val TIMEOUT_MS = 15_000L

    private val MEDIA = Regex("\\.(m3u8|mp4|flv|mkv|mpd|m4v|mov|webm|ts)(?=[?#&/]|$)", RegexOption.IGNORE_CASE)
    private val NOT_MEDIA = Regex("\\.(js|css|png|jpe?g|gif|webp|svg|ico|woff2?|ttf|html?|json|vtt|srt)(?=[?#]|$)", RegexOption.IGNORE_CASE)

    /** Segments of a stream already announced by its playlist are not the stream: only the playlist / file counts. */
    fun isStream(url: String): Boolean {
        val path = url.substringBefore('?').substringBefore('#')
        if (NOT_MEDIA.containsMatchIn(path)) return false
        if (path.endsWith(".ts", ignoreCase = true)) return false
        return MEDIA.containsMatchIn(url.substringBefore('#'))
    }
}
