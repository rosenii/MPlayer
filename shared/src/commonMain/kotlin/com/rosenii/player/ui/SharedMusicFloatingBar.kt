package com.rosenii.player.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import org.jetbrains.compose.resources.stringResource
import com.rosenii.player.resources.*
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.glass.GlassIconButton
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.Music1
import top.yukonga.miuix.kmp.icon.symbol.Search
import top.yukonga.miuix.kmp.symbol.toImageVector
import top.yukonga.miuix.kmp.blur.Backdrop
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.basic.Text

/** Shared music-home floating strip; platform supplies only current title and actions. */
@Composable
fun SharedMusicFloatingBar(title: String, artist: String?, backdrop: Backdrop?,
                           onOpenPlayer: () -> Unit, onSearch: () -> Unit, onPlaylists: () -> Unit,
                           modifier: Modifier = Modifier) {
    Row(modifier.fillMaxWidth().padding(horizontal = navigationGutter()).padding(bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        GlassIconButton(onClick = onOpenPlayer, backdrop = backdrop) {
            Icon(MiuixIcons.Symbol.Music1.toImageVector(), null,
                tint = MiuixTheme.colorScheme.primary, modifier = Modifier.size(28.dp))
        }
        Column(Modifier.weight(1f).padding(horizontal = 8.dp)) {
            Text(title, maxLines = 1)
            if (!artist.isNullOrBlank()) Text(artist, maxLines = 1)
        }
        TextButton(text = stringResource(Res.string.playlists_title), onClick = onPlaylists)
        GlassIconButton(onClick = onSearch, backdrop = backdrop) {
            Icon(MiuixIcons.Symbol.Search.toImageVector(), stringResource(Res.string.search_label), modifier = Modifier.size(24.dp))
        }
    }
}
