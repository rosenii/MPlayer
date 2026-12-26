package com.rosenii.player

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.Dp
import com.rosenii.player.library.FavoriteItem
import com.rosenii.player.ui.CoverPlaceholder
import com.rosenii.player.ui.RemoteImage
import com.rosenii.player.ui.pages.FavoriteArtworkRenderer
import top.yukonga.miuix.kmp.theme.MiuixTheme

/** iOS renderer for favorites' covers: the same remote image loader the other cards use. */
object IosFavoriteArtwork : FavoriteArtworkRenderer {
    @Composable
    override fun Render(item: FavoriteItem, modifier: Modifier, cornerRadius: Dp, iconSize: Dp) {
        val url = item.thumbnailUri?.trim()?.let { if (it.startsWith("//")) "https:$it" else it }
            ?.takeIf { it.startsWith("http://", ignoreCase = true) || it.startsWith("https://", ignoreCase = true) }
        if (url != null) {
            RemoteImage(url = url, modifier = modifier, cornerRadius = cornerRadius)
        } else {
            Box(
                modifier = modifier
                    .clip(RoundedCornerShape(cornerRadius))
                    .background(MiuixTheme.colorScheme.secondaryContainer),
            ) {
                CoverPlaceholder(Modifier.fillMaxSize())
            }
        }
    }
}
