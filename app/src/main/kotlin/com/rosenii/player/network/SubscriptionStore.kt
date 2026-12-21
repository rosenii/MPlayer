package com.rosenii.player.network

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue

/** Persists the subscriptions of the Network page's 订阅源 tab, with their parsed sites and lives. */
class SubscriptionStore(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences("network_subscriptions", Context.MODE_PRIVATE)

    fun load(): List<Subscription> {
        val json = prefs.getString(KEY, null) ?: return emptyList()
        return runCatching { SubscriptionJson.decode(json) }.getOrDefault(emptyList())
    }

    fun save(list: List<Subscription>) {
        prefs.edit().putString(KEY, SubscriptionJson.encode(list)).apply()
        ConfigNetwork.apply(list)
        revision++
    }

    companion object {
        private const val KEY = "subscriptions"

        /**
         * Bumped on every [save]. The 网络 page and the music page each hold their own copy of the list, so a copy
         * that sees the revision move reloads it (see [com.rosenii.player.ui.pages.NetworkPageState.syncSubscriptions]).
         */
        var revision by mutableIntStateOf(0)
            private set
    }
}
