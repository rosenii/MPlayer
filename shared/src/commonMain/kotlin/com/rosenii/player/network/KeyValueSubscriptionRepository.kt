package com.rosenii.player.network

import com.rosenii.player.KeyValueStore
import com.rosenii.player.ui.pages.SubscriptionRepository

/** The saved subscriptions as one JSON string under [key]; each platform keeps its own file and key. */
class KeyValueSubscriptionRepository(private val store: KeyValueStore, private val key: String) : SubscriptionRepository {
    override fun load(): List<Subscription> {
        val json = store.getString(key, null) ?: return emptyList()
        return runCatching { SubscriptionJson.decode(json) }.getOrDefault(emptyList())
    }

    override fun save(list: List<Subscription>) = store.edit().putString(key, SubscriptionJson.encode(list)).apply()
}
