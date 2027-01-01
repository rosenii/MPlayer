package com.rosenii.player.desktop

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.rosenii.player.DesktopStore
import com.rosenii.player.ui.pages.liveFavorite
import com.rosenii.player.ui.pages.siteFavorite
import com.rosenii.player.network.toggleId
import com.rosenii.player.network.VodAggregate
import com.rosenii.player.network.Subscription
import com.rosenii.player.library.FavoriteItem
import com.rosenii.player.library.FavoriteKind
import com.rosenii.player.library.HiddenMedia
import com.rosenii.player.library.MediaEntry
import com.rosenii.player.library.MediaLibrary
import com.rosenii.player.library.Playlist
import java.io.File

// Hidden files are kept as file URIs, hidden folders as absolute paths.
private fun HiddenMedia.hidesFolder(path: String) = folders.any { path == it || path.startsWith(it + File.separator) }

internal fun HiddenMedia.hidesUri(uri: String): Boolean =
    uri in files || folders.any { uri.startsWith(File(it).toURI().toString().trimEnd('/') + "/") }

internal fun HiddenMedia.hidesFavorite(item: FavoriteItem): Boolean = when (item.kind) {
    FavoriteKind.LocalMedia -> hidesUri(item.target)
    FavoriteKind.LocalFolder -> hidesFolder(item.target)
    FavoriteKind.VodSite, FavoriteKind.VodLive -> item.key in HiddenSites.keys
    // A favorite title goes with its site (siteKey is the site's name).
    FavoriteKind.VodTitle -> HiddenSites.items.any { it.kind == FavoriteKind.VodSite && it.target == item.siteKey }
    else -> false
}

internal fun MediaLibrary.without(hidden: HiddenMedia): MediaLibrary {
    if (hidden.files.isEmpty() && hidden.folders.isEmpty()) return this
    fun shown(entry: MediaEntry) = entry.uri !in hidden.files && !hidden.hidesFolder(entry.folderPath)
    return copy(
        items = items.filter(::shown),
        videos = videos.filter(::shown),
        music = music.filter(::shown),
        images = images.filter(::shown),
        folders = folders.mapNotNull { folder ->
            folder.items.filter(::shown).takeIf { it.isNotEmpty() }?.let { folder.copy(items = it) }
        },
    )
}

internal fun Playlist.without(hidden: HiddenMedia): Playlist = copy(songs = songs.filterNot(hidden::hidesFavorite))

/** A hidden video site or live list. */
internal data class HiddenSite(val key: String, val kind: FavoriteKind, val target: String, val name: String) {
    fun item() = FavoriteItem(kind = kind, name = name, target = target)
}

/** Sites and live lists in the private space, one tab-separated line each. */
internal object HiddenSites {
    private const val KEY = "private_hidden_sites"

    var items by mutableStateOf(read())
        private set

    val keys: Set<String> get() = items.mapTo(HashSet()) { it.key }

    fun set(item: FavoriteItem, hidden: Boolean) {
        val others = items.filterNot { it.key == item.key }
        save(if (hidden) others + HiddenSite(item.key, item.kind, item.target, item.name) else others)
    }

    fun remove(key: String) = save(items.filterNot { it.key == key })

    private fun save(next: List<HiddenSite>) {
        items = next
        val text = next.joinToString("\n") { site ->
            listOf(site.key, site.kind.name, site.target, site.name).joinToString("\t") { it.replace('\t', ' ').replace('\n', ' ') }
        }
        DesktopStore.edit().putString(KEY, text).apply()
    }

    private fun read(): List<HiddenSite> = DesktopStore.getString(KEY, null).orEmpty().split('\n').mapNotNull { line ->
        val parts = line.split('\t')
        val kind = FavoriteKind.entries.firstOrNull { it.name == parts.getOrNull(1) }
        if (parts.size == 4 && kind != null) HiddenSite(parts[0], kind, parts[2], parts[3]) else null
    }
}

/**
 * The subscriptions with the private space's sites and live lists switched off, for pages that list everything.
 * Names are assigned before filtering, so the remaining sites keep theirs.
 */
internal fun List<Subscription>.withoutHiddenSites(): List<Subscription> {
    val keys = HiddenSites.keys
    if (keys.isEmpty()) return this
    val sites = VodAggregate.sites(this).filter { siteFavorite(it).key in keys }
    val lives = VodAggregate.lives(this).filter { liveFavorite(it).key in keys }
    return map { subscription ->
        var result = subscription
        sites.filter { it.subscriptionId == subscription.id }.forEach { result = result.withSite(it.site, false) }
        lives.filter { it.subscriptionId == subscription.id }.forEach { result = result.withLive(it.live, false) }
        result
    }
}
