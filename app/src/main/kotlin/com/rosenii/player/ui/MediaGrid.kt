package com.rosenii.player.ui

import androidx.compose.ui.Alignment
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.rosenii.player.library.MediaEntry
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.CardDefaults
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.theme.MiuixTheme

private const val GRID_COLUMNS = 2
private val GridArtworkHeight = 96.dp

/** Adds a media list in the layout chosen in Settings (single-column rows or two-column cards). */
fun LazyListScope.mediaItems(
    entries: List<MediaEntry>,
    layout: FileLayout,
    onClick: (MediaEntry) -> Unit,
    onLongClick: ((MediaEntry) -> Unit)? = null,
    descriptionOf: ((MediaEntry) -> String)? = null,
    selectedUris: Set<String>? = null,
    showPlayNext: Boolean = true,
) {
    when (layout) {
        FileLayout.List -> items(entries, key = { it.uri }) { entry ->
            MediaRowCard(
                entry = entry,
                onClick = { onClick(entry) },
                onLongClick = onLongClick?.let { { it(entry) } },
                description = descriptionOf?.invoke(entry),
                selected = selectedUris?.let { entry.uri in it },
                showPlayNext = showPlayNext,
            )
        }

        FileLayout.Grid -> items(
            items = entries.chunked(GRID_COLUMNS),
            key = { chunk -> chunk.joinToString("|") { it.uri } },
        ) { chunk ->
            MediaGridRow(
                entries = chunk,
                onClick = onClick,
                onLongClick = onLongClick,
                descriptionOf = descriptionOf,
                selectedUris = selectedUris,
                showPlayNext = showPlayNext,
            )
        }
    }
}

@Composable
fun MediaGridRow(
    entries: List<MediaEntry>,
    onClick: (MediaEntry) -> Unit,
    onLongClick: ((MediaEntry) -> Unit)? = null,
    descriptionOf: ((MediaEntry) -> String)? = null,
    selectedUris: Set<String>? = null,
    showPlayNext: Boolean = true,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = PageHorizontalPadding)
            .padding(bottom = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        entries.forEach { entry ->
            MediaGridCard(
                entry = entry,
                onClick = { onClick(entry) },
                onLongClick = onLongClick?.let { { it(entry) } },
                description = descriptionOf?.invoke(entry),
                selected = selectedUris?.let { entry.uri in it },
                showPlayNext = showPlayNext,
                modifier = Modifier.weight(1f),
            )
        }
        if (entries.size < GRID_COLUMNS) {
            Spacer(modifier = Modifier.weight(1f))
        }
    }
}

@Composable
fun MediaGridCard(
    entry: MediaEntry,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    onLongClick: (() -> Unit)? = null,
    description: String? = null,
    selected: Boolean? = null,
    showPlayNext: Boolean = true,
) {
    var cardBounds by remember { mutableStateOf<Rect?>(null) }
    val reportSource = LocalPlayerOpenSource.current
    Card(
        modifier = modifier.onGloballyPositioned { cardBounds = it.boundsInRoot() },
        onClick = {
            if (selected == null) {
                cardBounds?.let { reportSource(PlayerOpenSource(it, CardDefaults.CornerRadius)) }
            }
            onClick()
        },
        onLongPress = onLongClick,
    ) {
        Column(modifier = Modifier.padding(8.dp)) {
            MediaArtwork(
                uri = entry.uri,
                isVideo = entry.isVideo,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(GridArtworkHeight),
                cornerRadius = 10.dp,
                iconSize = 32.dp,
            )
            Row(
                modifier = Modifier.padding(top = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = entry.title,
                        color = MiuixTheme.colorScheme.onBackground,
                        fontSize = MiuixTheme.textStyles.headline1.fontSize,
                        fontWeight = FontWeight.Medium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = description ?: mediaDescription(entry),
                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                        fontSize = MiuixTheme.textStyles.body2.fontSize,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                EntryTrailing(entry, selected, showPlayNext, onToggle = onClick, modifier = Modifier.padding(start = 6.dp))
            }
        }
    }
}
