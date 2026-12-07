package com.rosenii.player.network

import org.json.JSONArray

/**
 * The configuration's top-level `rules` (TVBox): per host pattern,
 *  - `regex`: a request URL on that host that matches one of them is the video stream (web sniffing);
 *  - `script`: JavaScript run in the sniffing page of that host (clicks a play button / confirm dialog);
 *  - `proxy` rule (`hosts` entries): `a=b` sends requests for host a to host b (a mirror). Entries without `=`
 *    name hosts that need a real proxy server, which this app does not have, so they are ignored.
 * A host pattern matches when the host contains it or it is a regular expression that finds a match in the host.
 */
object WebRules {
    private class Rule(val name: String, val hosts: List<String>, val regex: List<Regex>, val scripts: List<String>)

    @Volatile
    private var rules: List<Rule> = emptyList()

    @Volatile
    private var mirrors: Map<String, String> = emptyMap()

    /** Replaces the active rules; an empty / missing array keeps the ones already set. */
    fun set(array: JSONArray?) {
        if (array == null || array.length() == 0) return
        val list = ArrayList<Rule>()
        val map = LinkedHashMap<String, String>()
        for (i in 0 until array.length()) {
            val o = array.optJSONObject(i) ?: continue
            val hosts = strings(o.optJSONArray("hosts"))
            if (o.optString("name").equals("proxy", ignoreCase = true)) {
                for (h in hosts) {
                    val eq = h.indexOf('=')
                    if (eq > 0) map[h.substring(0, eq).trim().lowercase()] = h.substring(eq + 1).trim().lowercase()
                }
                continue
            }
            val regex = strings(o.optJSONArray("regex")).mapNotNull { runCatching { Regex(it) }.getOrNull() }
            val scripts = strings(o.optJSONArray("script"))
            if (hosts.isNotEmpty() && (regex.isNotEmpty() || scripts.isNotEmpty())) {
                list += Rule(o.optString("name"), hosts, regex, scripts)
            }
        }
        rules = list
        mirrors = map
    }

    private fun strings(a: JSONArray?): List<String> =
        if (a == null) emptyList() else (0 until a.length()).map { a.optString(it).trim() }.filter { it.isNotEmpty() }

    private fun hostMatches(pattern: String, host: String): Boolean =
        host.contains(pattern, ignoreCase = true) || runCatching { Regex(pattern, RegexOption.IGNORE_CASE).containsMatchIn(host) }.getOrDefault(false)

    /** The mirror host that requests for [host] are sent to, or null. */
    fun mirrorOf(host: String): String? = mirrors[host.lowercase()]

    /** True when a sniffing rule for the host of [url] says [url] is the stream. */
    fun isStream(url: String): Boolean {
        val current = rules
        if (current.isEmpty()) return false
        val host = android.net.Uri.parse(url).host ?: return false
        return current.any { r -> r.regex.isNotEmpty() && r.hosts.any { hostMatches(it, host) } && r.regex.any { it.containsMatchIn(url) } }
    }

    /** Scripts to run in a sniffed page whose address is [pageUrl]. */
    fun scriptsFor(pageUrl: String): List<String> {
        val current = rules
        if (current.isEmpty()) return emptyList()
        val host = android.net.Uri.parse(pageUrl).host ?: return emptyList()
        return current.filter { r -> r.scripts.isNotEmpty() && r.hosts.any { hostMatches(it, host) } }.flatMap { it.scripts }
    }
}
