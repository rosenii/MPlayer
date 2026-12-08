package com.rosenii.player.network

/** One music source (a MusicFree plugin) of the 音源订阅 group, as listed in the music search's 音源 tab. */
data class AudioSource(
    /** Unique across subscriptions: `<subscription id>:<plugin key>`. */
    val key: String,
    val name: String,
    val subscriptionName: String,
    val plugin: MusicPlugin,
)

object AudioSources {
    /** The plugins of every enabled music-source subscription, in subscription order; switched-off plugins are left out. */
    fun list(subscriptions: List<Subscription>): List<AudioSource> = buildList {
        for (subscription in subscriptions.sortedBy { it.id }) {
            if (!subscription.enabled) continue
            for (plugin in subscription.plugins) {
                if (plugin.pluginKey in subscription.disabledPlugins) continue
                add(AudioSource("${subscription.id}:${plugin.pluginKey}", plugin.name, subscription.name, plugin))
            }
        }
    }
}
