package com.rosenii.player

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import platform.Foundation.NSUserDefaults

private const val KEY = "emby_favorites"

data class IosEmbyFavorite(val sourceId: Long, val itemId: String, val name: String)

/** Favorited Emby titles. Kept apart from the file-name based collections until the stores are unified. */
object IosEmbyFavorites {
    private val defaults = NSUserDefaults.standardUserDefaults

    var items by mutableStateOf(load())
        private set

    private fun load(): List<IosEmbyFavorite> =
        defaults.stringArrayForKey(KEY).orEmpty().mapNotNull { line ->
            val parts = (line as? String)?.split('\t', limit = 3) ?: return@mapNotNull null
            val sourceId = parts[0].toLongOrNull()
            if (parts.size < 3 || sourceId == null) null else IosEmbyFavorite(sourceId, parts[1], parts[2])
        }

    fun contains(sourceId: Long, itemId: String) = items.any { it.sourceId == sourceId && it.itemId == itemId }

    fun toggle(sourceId: Long, itemId: String, name: String) {
        items = if (contains(sourceId, itemId)) {
            items.filterNot { it.sourceId == sourceId && it.itemId == itemId }
        } else {
            listOf(IosEmbyFavorite(sourceId, itemId, name.replace('\t', ' '))) + items
        }
        defaults.setObject(items.map { "${it.sourceId}\t${it.itemId}\t${it.name}" }, KEY)
    }
}
