package com.rosenii.player.network

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import com.rosenii.player.SharedPreferencesStore
import com.rosenii.player.ui.pages.SubscriptionRepository

/** Persists the subscriptions of the Network page's 订阅源 tab, with their parsed sites and lives. */
class SubscriptionStore(context: Context) : SubscriptionRepository {
    private val repository = KeyValueSubscriptionRepository(
        SharedPreferencesStore(context.applicationContext.getSharedPreferences("network_subscriptions", Context.MODE_PRIVATE)),
        "subscriptions",
    )

    override fun load(): List<Subscription> = repository.load()

    override fun save(list: List<Subscription>) {
        repository.save(list)
        ConfigNetwork.apply(list)
        revision++
    }

    companion object {
        /**
         * Bumped on every [save]. The 网络 page and the music page each hold their own copy of the list, so a copy
         * that sees the revision move reloads it (see [com.rosenii.player.ui.pages.NetworkPageState.syncSubscriptions]).
         */
        var revision by mutableIntStateOf(0)
            private set
    }
}
