package com.rosenii.player.network

/** One entry of a VOD configuration's `sites` array. [raw] keeps the whole JSON object for later playback work. */
data class VodSite(
    val key: String,
    val name: String,
    val type: Int,
    val api: String,
    val raw: String,
)

/** One entry of a VOD configuration's `lives` array (an IPTV list). */
data class VodLive(
    val name: String,
    val url: String,
    val type: Int,
    val raw: String,
)

/** One MusicFree plugin of a music-source subscription: [url] is where its script lives (blank for pasted script text). */
data class MusicPlugin(
    val name: String,
    val url: String,
    val version: String = "",
)

/** What a subscription URL / file contained. */
data class VodConfig(
    val spider: String?,
    val sites: List<VodSite>,
    val lives: List<VodLive>,
    /** MusicFree plugins (music-source subscription); empty for VOD / IPTV configurations. */
    val plugins: List<MusicPlugin> = emptyList(),
    /**
     * The configuration's network-wide settings as a JSON object with the arrays `doh`, `ads`, `rules` and `headers`
     * (only those it has); null when it has none. Applied app-wide by [ConfigNetwork].
     */
    val settings: String? = null,
)

/**
 * One subscription. [address] is either a URL or the JSON text itself (read from a file or pasted);
 * [sites] and [lives] are what the last successful parse found in it.
 */
data class Subscription(
    val id: Long,
    val name: String,
    val address: String,
    val spider: String? = null,
    val sites: List<VodSite> = emptyList(),
    val lives: List<VodLive> = emptyList(),
    /** Off: the subscription is not loaded and its sites / IPTV lists are left out everywhere. */
    val enabled: Boolean = true,
    /** [toggleId]s of the sites / IPTV lists the user switched off inside this subscription. */
    val disabledSites: Set<String> = emptySet(),
    val disabledLives: Set<String> = emptySet(),
    /** MusicFree plugins the last successful parse found: a subscription with some is a 音源订阅. */
    val plugins: List<MusicPlugin> = emptyList(),
    /** Added as a music-source subscription: listed under 音源订阅 even before its address has been parsed. */
    val audio: Boolean = false,
    /** [MusicPlugin.pluginKey]s of the plugins the user switched off inside this subscription. */
    val disabledPlugins: Set<String> = emptySet(),
    /** The configuration's network-wide settings (`doh`, `ads`, `rules`, `headers`) as a JSON object, see [ConfigNetwork]. */
    val settings: String? = null,
) {
    fun withConfig(config: VodConfig) = copy(spider = config.spider,
        sites = config.sites,
        lives = config.lives,
        plugins = config.plugins,
        audio = config.plugins.isNotEmpty(),
        settings = config.settings)

    fun withSite(site: VodSite, on: Boolean) = copy(disabledSites = if (on) disabledSites - site.toggleId else disabledSites + site.toggleId)

    fun withLive(live: VodLive, on: Boolean) = copy(disabledLives = if (on) disabledLives - live.toggleId else disabledLives + live.toggleId)

    fun withPlugin(plugin: MusicPlugin, on: Boolean) = copy(disabledPlugins = if (on) disabledPlugins - plugin.pluginKey else disabledPlugins + plugin.pluginKey)
}

/** Identity of a plugin inside its subscription, for the per-item switches. */
val MusicPlugin.pluginKey: String get() = url.ifBlank { name }

/** True for a music-source subscription (MusicFree plugins), as opposed to a VOD / IPTV one. */
val Subscription.isAudio: Boolean get() = audio || plugins.isNotEmpty()

/** Identity of a site / IPTV list inside its subscription, for the per-item switches. */
val VodSite.toggleId: String get() = key.ifBlank { name }
val VodLive.toggleId: String get() = url.ifBlank { name }

