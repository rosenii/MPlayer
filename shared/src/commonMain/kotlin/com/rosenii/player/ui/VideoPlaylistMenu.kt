package com.rosenii.player.ui

import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import top.yukonga.miuix.kmp.basic.DropdownEntry
import top.yukonga.miuix.kmp.basic.DropdownItem
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.blur.Backdrop
import top.yukonga.miuix.kmp.glass.GlassIconDropdownMenu
import top.yukonga.miuix.kmp.glass.GlassPopupAnchor
import top.yukonga.miuix.kmp.glass.GlassPopupVisuals
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.ExpandList
import top.yukonga.miuix.kmp.symbol.toImageVector

/** The video playlist: a glass dropdown anchored on the icon after the title, with the playing video selected. */
@Composable
fun BoxScope.VideoPlaylistMenu(
    show: Boolean,
    playlist: VideoPlaylist?,
    onDismissRequest: () -> Unit,
    onSelect: (PlaylistEntry) -> Unit,
    anchor: GlassPopupAnchor,
    backdrop: Backdrop?,
    visuals: GlassPopupVisuals,
) {
    GlassIconDropdownMenu(
        show = show && playlist != null,
        onDismissRequest = onDismissRequest,
        anchor = anchor,
        anchorContent = {
            Icon(
                imageVector = MiuixIcons.Symbol.ExpandList.toImageVector(),
                contentDescription = null,
                tint = Color.White,
                modifier = Modifier.size(20.dp),
            )
        },
        entries = listOf(
            DropdownEntry(
                playlist?.entries.orEmpty().map { entry ->
                    DropdownItem(
                        text = entry.title,
                        selected = entry.key == playlist?.currentKey,
                        onClick = { onSelect(entry) },
                    )
                },
            ),
        ),
        backdrop = backdrop,
        visuals = visuals,
        collapseOnSelection = true,
    )
}
