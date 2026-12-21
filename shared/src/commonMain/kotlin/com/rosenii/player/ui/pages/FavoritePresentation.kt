package com.rosenii.player.ui.pages

import androidx.compose.runtime.Composable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Dp
import com.rosenii.player.library.FavoriteItem
import com.rosenii.player.library.FavoriteKind
import com.rosenii.player.library.MediaEntry
import com.rosenii.player.library.MediaLibrary
import com.rosenii.player.resources.Res
import com.rosenii.player.resources.*
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource

/** Platform renderer for network-sourced favorite artwork; Android supplies URL/cover-cache loading. */
interface FavoriteArtworkRenderer {
    @Composable
    fun Render(item: FavoriteItem, modifier: Modifier, cornerRadius: Dp, iconSize: Dp)
}

val LocalFavoriteArtwork = staticCompositionLocalOf<FavoriteArtworkRenderer?> { null }

/** A favorite resolved against the current library, so local files show their real duration/artist. */
data class ResolvedFavorite(
    val item: FavoriteItem,
    val media: MediaEntry?,
    val description: String?,
    val folderSummary: String?,
)

@Composable
fun resolveFavorite(item: FavoriteItem, library: MediaLibrary): ResolvedFavorite = when (item.kind) {
    FavoriteKind.LocalFolder -> {
        val folder = library.folders.firstOrNull { it.path == item.target }
        ResolvedFavorite(
            item = item,
            media = null,
            description = null,
            folderSummary = folder?.let {
                pluralStringResource(Res.plurals.media_count_items, it.items.size, it.items.size)
            },
        )
    }

    FavoriteKind.RemoteFolder -> ResolvedFavorite(
        item = item,
        media = null,
        description = null,
        folderSummary = stringResource(Res.string.home_favorite_network_folder),
    )

    FavoriteKind.VodSite -> ResolvedFavorite(
        item = item,
        media = null,
        description = null,
        folderSummary = stringResource(Res.string.network_subtab_sites),
    )

    FavoriteKind.VodLive -> ResolvedFavorite(
        item = item,
        media = null,
        description = null,
        folderSummary = stringResource(Res.string.network_subtab_iptv),
    )

    FavoriteKind.EmbyTitle, FavoriteKind.VodTitle -> ResolvedFavorite(
        item = item,
        media = favoriteMediaEntry(item, "title:${item.key}").copy(title = item.name, fileName = item.name),
        description = stringResource(Res.string.media_type_video),
        folderSummary = null,
    )

    FavoriteKind.LocalMedia -> {
        val entry = library.items.firstOrNull { it.uri == item.target } ?: favoriteMediaEntry(item, item.target)
        ResolvedFavorite(item = item, media = entry, description = null, folderSummary = null)
    }

    FavoriteKind.DiscoverSheet, FavoriteKind.DiscoverArtist -> ResolvedFavorite(
        item = item,
        media = favoriteMediaEntry(item, "discover:${item.key}").copy(title = item.name, fileName = item.name, artist = item.artist),
        description = stringResource(
            when {
                item.kind == FavoriteKind.DiscoverArtist -> Res.string.discover_artist
                item.target.startsWith("t:") -> Res.string.discover_chart
                item.target.startsWith("a:") -> Res.string.discover_album
                else -> Res.string.discover_playlist
            },
        ),
        folderSummary = null,
    )

    FavoriteKind.NetworkSong -> ResolvedFavorite(
        item = item,
        media = favoriteMediaEntry(item, "netfav:${item.key}").copy(artist = item.artist, folderName = item.name),
        description = null,
        folderSummary = null,
    )

    FavoriteKind.RemoteFile -> ResolvedFavorite(
        item = item,
        media = favoriteMediaEntry(item, item.thumbnailUri ?: item.target),
        description = stringResource(if (item.isVideo) Res.string.media_type_video else Res.string.media_type_music),
        folderSummary = null,
    )
}

/** The cover of a favorited site song or title poster, rendered by the platform (Android: URL/cover cache, iOS: image loader). */
@Composable
fun favoriteArtwork(item: FavoriteItem): (@Composable (Modifier, androidx.compose.ui.unit.Dp, androidx.compose.ui.unit.Dp) -> Unit)? =
    if (item.kind == FavoriteKind.NetworkSong || item.kind == FavoriteKind.EmbyTitle || item.kind == FavoriteKind.VodTitle ||
        item.kind == FavoriteKind.DiscoverSheet || item.kind == FavoriteKind.DiscoverArtist
    ) {
        val renderer = LocalFavoriteArtwork.current ?: return null
        { modifier, cornerRadius, iconSize ->
            renderer.Render(item, modifier, cornerRadius, iconSize)
        }
    } else {
        null
    }

/** Placeholder entry for a favorite the library does not currently list (offline, deleted or no permission). */
private fun favoriteMediaEntry(item: FavoriteItem, uri: String) = MediaEntry(
    id = 0L,
    uri = uri,
    fileName = item.name,
    title = item.name.substringBeforeLast('.', item.name),
    artist = null,
    album = null,
    durationMs = 0L,
    dateAddedMs = 0L,
    sizeBytes = 0L,
    mimeType = null,
    folderPath = "",
    folderName = "",
    isVideo = item.isVideo,
)

