package com.rosenii.player.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.rosenii.player.R
import com.rosenii.player.library.Playlist
import com.rosenii.player.ui.pages.PlaylistCover
import top.yukonga.miuix.kmp.basic.BasicComponent
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.blur.Backdrop
import top.yukonga.miuix.kmp.glass.GlassBottomSheet
import top.yukonga.miuix.kmp.theme.MiuixTheme

/**
 * 加入到歌单 (the music player's More menu): a glass bottom sheet listing the playlists; tapping one adds the song
 * that is playing. A playlist that already holds the song ([holdsSong]) says so and is not picked again.
 */
@Composable
fun PlaylistPickSheet(
    show: Boolean,
    onDismiss: () -> Unit,
    backdrop: Backdrop,
    playlists: List<Playlist>,
    holdsSong: (Playlist) -> Boolean,
    onPick: (Playlist) -> Unit,
) {
    GlassBottomSheet(
        material = AppGlass.sheetMaterial(), stroke = AppGlass.sheetStroke(),
        show = show,
        onDismissRequest = onDismiss,
        backdrop = backdrop,
        title = stringResource(R.string.playlists_pick_title),
    ) {
        Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp).padding(bottom = 24.dp)) {
            if (playlists.isEmpty()) {
                Box(modifier = Modifier.fillMaxWidth().padding(vertical = 32.dp), contentAlignment = Alignment.Center) {
                    Text(
                        text = stringResource(R.string.playlists_pick_empty),
                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                        fontSize = MiuixTheme.textStyles.body2.fontSize,
                    )
                }
            } else {
                Card {
                    LazyColumn(modifier = Modifier.fillMaxWidth().heightIn(max = 360.dp)) {
                        items(playlists, key = { it.id }) { playlist ->
                            val already = holdsSong(playlist)
                            BasicComponent(
                                title = playlist.name,
                                summary = if (already) {
                                    stringResource(R.string.playlists_add_already)
                                } else {
                                    pluralStringResource(R.plurals.media_count_music, playlist.songs.size, playlist.songs.size)
                                },
                                startAction = {
                                    PlaylistCover(
                                        playlist = playlist,
                                        modifier = Modifier.padding(end = 12.dp).size(48.dp),
                                        cornerRadius = 8.dp,
                                    )
                                },
                                onClick = { if (!already) onPick(playlist) },
                            )
                        }
                    }
                }
            }
        }
    }
}
