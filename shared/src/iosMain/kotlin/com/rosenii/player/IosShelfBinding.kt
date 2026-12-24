package com.rosenii.player

import com.rosenii.player.network.ShelfBinding

/** iOS persistence of one Discover shelf row's bound sites and active one, in the app's settings store. */
internal class IosShelfBinding(private val store: KeyValueStore, private val name: String) : ShelfBinding {
    private val boundKey = "discover_binding.$name.bound"
    private val activeKey = "discover_binding.$name.active"

    override fun bound(): Set<String> =
        store.getString(boundKey, "").orEmpty().split('\n').filter { it.isNotBlank() }.toSet()

    override fun active(): String? = store.getString(activeKey, null)?.takeIf { it.isNotBlank() }

    override fun save(bound: Set<String>, active: String?) {
        store.edit()
            .putString(boundKey, bound.joinToString("\n"))
            .putString(activeKey, active.orEmpty())
            .apply()
    }
}
