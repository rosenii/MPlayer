package com.rosenii.player.network

import android.content.Context

/** Android loader of the bindable Discover rows (the model and the subscription-based builder are shared). */
fun allShelfSources(context: Context): List<ShelfSource> =
    allShelfSources(SubscriptionStore(context).load())
