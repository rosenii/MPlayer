package com.rosenii.player.ui

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.Dp
import com.rosenii.player.library.FavoriteItem
import com.rosenii.player.library.FavoriteKind
import com.rosenii.player.ui.pages.FavoriteArtworkRenderer

/** Android renderer for favorite cover addresses: uses the existing cover cache and lazy music-site cover lookup. */
object AndroidFavoriteArtwork : FavoriteArtworkRenderer {
    @Composable
    override fun Render(item: FavoriteItem, modifier: Modifier, cornerRadius: Dp, iconSize: Dp) {
        val context = LocalContext.current
        CoverUrlImage(
            url = item.thumbnailUri,
            resolveKey = "lazy:${item.key}",
            resolveUrl = if (item.kind == FavoriteKind.NetworkSong && item.thumbnailUri == null &&
                com.rosenii.player.network.MusicPluginEngine.isAudioSiteKey(item.siteKey)
            ) {
                {
                    com.rosenii.player.network.NetSongMeta.lazyCoverUrl(
                        context, item.siteKey, item.target, item.name, item.artist, item.extra,
                    )
                }
            } else {
                null
            },
            modifier = modifier,
            cornerRadius = cornerRadius,
            iconSize = iconSize,
            // A site song's cover found by "Get cover & lyrics" is kept on disk under the song's identity.
            fetchedCoverKey = if (item.kind == FavoriteKind.NetworkSong) "net:${item.siteKey}:${item.target}" else null,
        )
    }
}
