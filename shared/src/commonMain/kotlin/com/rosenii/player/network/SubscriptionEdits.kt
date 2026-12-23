package com.rosenii.player.network

/** List edits of the saved subscriptions that both platforms apply the same way. Pure: callers persist the result. */
object SubscriptionEdits {
    /** The host of [address] (without credentials, path or query); the address itself when there is none. */
    fun hostName(address: String): String = address.substringAfter("://")
        .substringBefore('/').substringBefore('?').substringBefore('#').substringAfterLast('@')
        .ifBlank { address }

    /** The name of a subscription saved without one: [music] / [iptv] / [json] for pasted content, else the host. */
    fun defaultName(address: String, json: String, iptv: String, music: String): String = when {
        SubscriptionContent.remote(address) -> hostName(address)
        SubscriptionContent.musicPlugins(address) -> music
        SubscriptionContent.playlist(address) -> iptv
        SubscriptionContent.looksLikeJson(address) -> json
        else -> hostName(address)
    }

    /**
     * The subscriptions to add for a collection: one per item whose address is neither in [existing] nor repeated.
     * Ids continue after [lastId], which must cover every id ever in the list (including one being replaced).
     */
    fun fromCollection(
        existing: List<Subscription>,
        items: List<SubscriptionContent.CollectionItem>,
        lastId: Long = existing.maxOfOrNull { it.id } ?: 0L,
        audio: Boolean = false,
    ): List<Subscription> {
        val known = existing.mapTo(HashSet()) { it.address.trim() }
        var id = lastId
        return items.filter { known.add(it.address.trim()) }.map { item ->
            Subscription(++id, item.name.ifBlank { hostName(item.address) }, item.address, audio = audio)
        }
    }

    /** Switches off the sites (or, with [live], the IPTV lists) whose toggle ids are listed per subscription id. */
    fun disableChildren(
        entries: List<Subscription>,
        children: Map<Long, Collection<String>>,
        live: Boolean,
    ): List<Subscription> = entries.map { entry ->
        val ids = children[entry.id] ?: return@map entry
        if (live) entry.copy(disabledLives = entry.disabledLives + ids)
        else entry.copy(disabledSites = entry.disabledSites + ids)
    }
}
