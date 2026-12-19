package com.rosenii.player.network

import android.content.Context
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

/**
 * Settings → Advanced → Custom DNS: the default name server of every OkHttp request of the app (browsing, playback,
 * downloads). It is a DNS-over-HTTPS server picked from [Choice] or typed in; the `doh` list of an enabled TVBox
 * subscription takes precedence over it ([ConfigDns]). [Choice.System] keeps the system resolver.
 */
object CustomDns {
    enum class Choice(val server: DohServer?) {
        System(null),
        Google(DohServer("Google", "https://dns.google/dns-query", listOf("8.8.8.8", "8.8.4.4"))),
        Cloudflare(DohServer("Cloudflare", "https://cloudflare-dns.com/dns-query", listOf("1.1.1.1", "1.0.0.1"))),
        Alibaba(DohServer("AliDNS", "https://dns.alidns.com/dns-query", listOf("223.5.5.5", "223.6.6.6"))),
        DnsPod(DohServer("DNSPod", "https://doh.pub/dns-query", listOf("1.12.12.12", "120.53.53.53"))),
        Quad9(DohServer("Quad9", "https://dns.quad9.net/dns-query", listOf("9.9.9.9", "149.112.112.112"))),
        Custom(null),
    }

    private const val PREFS = "settings"
    private const val PREF_CHOICE = "custom_dns_choice"
    private const val PREF_URL = "custom_dns_url"

    private fun prefs(context: Context) = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun choice(context: Context): Choice =
        Choice.entries.getOrNull(prefs(context).getInt(PREF_CHOICE, 0)) ?: Choice.System

    /** The address typed for [Choice.Custom] (empty when none). */
    fun customUrl(context: Context): String = prefs(context).getString(PREF_URL, "").orEmpty()

    /** Applies the saved choice; called at start-up. */
    fun init(context: Context) {
        ConfigDns.setDefault(serverOf(choice(context), customUrl(context)))
    }

    /** Saves and applies [choice] at once; [customUrl] is the already normalised address for [Choice.Custom]. */
    fun set(context: Context, choice: Choice, customUrl: String = customUrl(context)) {
        prefs(context).edit().putInt(PREF_CHOICE, choice.ordinal).putString(PREF_URL, customUrl).apply()
        ConfigDns.setDefault(serverOf(choice, customUrl))
    }

    private fun serverOf(choice: Choice, customUrl: String): DohServer? =
        if (choice == Choice.Custom) normalize(customUrl)?.let(::customServer) else choice.server

    private fun customServer(url: String): DohServer {
        val host = url.toHttpUrlOrNull()?.host.orEmpty()
        // An address literal needs no lookup of its own; a domain name is resolved by the system.
        val literal = host.isNotEmpty() && (host.all { it.isDigit() || it == '.' } || host.contains(':'))
        return DohServer(host, url, if (literal) listOf(host) else emptyList())
    }

    /**
     * The DNS-over-HTTPS address for what the user typed, or null when it is not usable: `https://…` as is, a bare
     * domain or IP gets `https://` in front. An address without a path uses `/dns-query`. Plain http is refused.
     */
    fun normalize(input: String): String? {
        val text = input.trim()
        if (text.isEmpty() || text.any { it.isWhitespace() }) return null
        if (text.startsWith("http://", ignoreCase = true)) return null
        val url = (if (text.startsWith("https://", ignoreCase = true)) text else "https://$text").toHttpUrlOrNull() ?: return null
        if (url.host.isEmpty()) return null
        return (if (url.encodedPath == "/") url.newBuilder().encodedPath("/dns-query").build() else url).toString()
    }
}
