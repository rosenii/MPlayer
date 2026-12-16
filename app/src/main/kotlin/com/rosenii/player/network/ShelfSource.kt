package com.rosenii.player.network

import android.content.Context

/** Something bound to a Discover row: a VOD site, or (广播电台 only) an IPTV list or a music source. */
sealed interface ShelfSource {
    val key: String
    val name: String

    data class Site(val entry: VodSiteEntry) : ShelfSource {
        override val key: String get() = entry.bindKey
        override val name: String get() = entry.name
    }

    data class Iptv(val entry: VodLiveEntry) : ShelfSource {
        override val key: String get() = "iptv|${entry.subscriptionId}|${entry.live.toggleId}"
        override val name: String get() = entry.name
    }

    data class Audio(val source: AudioSource) : ShelfSource {
        override val key: String get() = "audio|${source.key}"
        override val name: String get() = source.name
    }
}

/** Everything bindable that exists and is switched on: sites, then IPTV lists, then music sources. */
fun allShelfSources(context: Context): List<ShelfSource> {
    val subscriptions = SubscriptionStore(context).load()
    return VodAggregate.sites(subscriptions).map { ShelfSource.Site(it) } +
        VodAggregate.lives(subscriptions).map { ShelfSource.Iptv(it) } +
        AudioSources.list(subscriptions).map { ShelfSource.Audio(it) }
}
