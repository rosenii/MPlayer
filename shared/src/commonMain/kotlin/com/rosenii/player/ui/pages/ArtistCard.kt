package com.rosenii.player.ui.pages

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.rosenii.player.network.PluginSheet
import com.rosenii.player.resources.Res
import com.rosenii.player.resources.media_count_music
import com.rosenii.player.ui.RemoteImage
import org.jetbrains.compose.resources.pluralStringResource
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.theme.MiuixTheme

@Composable
fun ArtistCard(artist: PluginSheet, width: Dp, onClick: () -> Unit) {
    Column(modifier = Modifier.width(width).clickable(onClick = onClick)) {
        RemoteImage(
            url = artist.coverUrl,
            modifier = Modifier.width(width).aspectRatio(1f),
            cornerRadius = 14.dp,
        )
        val works = artist.worksNum.coerceIn(0L, Int.MAX_VALUE.toLong()).toInt()
        Text(
            text = artist.title,
            color = MiuixTheme.colorScheme.onSurface,
            fontSize = 14.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.clickable(onClick = onClick),
        )
        Text(
            text = if (works > 0) pluralStringResource(Res.plurals.media_count_music, works, works) else " ",
            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
            fontSize = 12.sp,
        )
    }
}
