package com.rosenii.player.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.Composable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Immutable
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.clip
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.CardDefaults
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.Folder
import top.yukonga.miuix.kmp.nav.core.NavKey
import top.yukonga.miuix.kmp.nav.transition.navTransitionSource
import top.yukonga.miuix.kmp.preference.ArrowPreference
import top.yukonga.miuix.kmp.symbol.toImageVector
import top.yukonga.miuix.kmp.theme.MiuixTheme

private const val FOLDER_GRID_COLUMNS = 2
private val FolderArtworkHeight = 96.dp

/** A folder in a list; [key] must be unique within the list. */
@Immutable
data class FolderItem(
    val key: String,
    val name: String,
    val summary: String? = null,
)

/** Adds folders in the layout chosen in Settings, using the same cards as Media > Folders. */
fun LazyListScope.folderItems(
    folders: List<FolderItem>,
    layout: FileLayout,
    onClick: (FolderItem) -> Unit,
    onLongClick: ((FolderItem) -> Unit)? = null,
    sourceRoute: ((FolderItem) -> NavKey?)? = null,
    sourceKey: ((FolderItem) -> String?)? = null,
) {
    when (layout) {
        FileLayout.List -> items(folders, key = { "folder-${it.key}" }) { folder ->
            FolderRowCard(
                name = folder.name,
                summary = folder.summary,
                onClick = { onClick(folder) },
                onLongClick = onLongClick?.let { { it(folder) } },
                sourceRoute = sourceRoute?.invoke(folder),
                sourceKey = sourceKey?.invoke(folder),
            )
        }

        FileLayout.Grid -> items(
            items = folders.chunked(FOLDER_GRID_COLUMNS),
            key = { chunk -> "folders-${chunk.joinToString("|") { it.key }}" },
        ) { chunk ->
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = PageHorizontalPadding)
                    .padding(bottom = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                chunk.forEach { folder ->
                    FolderGridCard(
                        name = folder.name,
                        summary = folder.summary,
                        onClick = { onClick(folder) },
                        onLongClick = onLongClick?.let { { it(folder) } },
                        modifier = Modifier.weight(1f),
                        sourceRoute = sourceRoute?.invoke(folder),
                        sourceKey = sourceKey?.invoke(folder),
                    )
                }
                if (chunk.size < FOLDER_GRID_COLUMNS) {
                    Spacer(modifier = Modifier.weight(1f))
                }
            }
        }
    }
}

@Composable
fun FolderRowCard(
    name: String,
    summary: String?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    onLongClick: (() -> Unit)? = null,
    sourceRoute: NavKey? = null,
    sourceKey: String? = null,
) {
    val source = navSource(sourceRoute, sourceKey)
    Card(
        modifier = modifier
            .padding(horizontal = PageHorizontalPadding)
            .padding(bottom = 8.dp)
            .then(source),
        onClick = onClick,
        onLongPress = onLongClick,
    ) {
        ArrowPreference(
            title = name,
            summary = summary,
            startAction = {
                Icon(
                    imageVector = MiuixIcons.Symbol.Folder.toImageVector(),
                    contentDescription = null,
                    tint = MiuixTheme.colorScheme.onBackground,
                    modifier = Modifier.padding(end = 16.dp),
                )
            },
            // The card owns tap and long-press, so both gestures come from one detector.
            onClick = null,
        )
    }
}

/**
 * Same outer metrics as [MediaGridCard] (8 dp padding, 96 dp artwork slot, headline + summary lines),
 * so folders and media files have identical heights when they share a grid row.
 */
@Composable
fun FolderGridCard(
    name: String,
    summary: String?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    onLongClick: (() -> Unit)? = null,
    sourceRoute: NavKey? = null,
    sourceKey: String? = null,
) {
    val source = navSource(sourceRoute, sourceKey)
    Card(
        modifier = modifier.then(source),
        onClick = onClick,
        onLongPress = onLongClick,
    ) {
        Column(modifier = Modifier.padding(8.dp)) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(FolderArtworkHeight)
                    .clip(RoundedCornerShape(10.dp))
                    .background(MiuixTheme.colorScheme.primary.copy(alpha = 0.1f)),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = MiuixIcons.Symbol.Folder.toImageVector(),
                    contentDescription = null,
                    tint = MiuixTheme.colorScheme.primary,
                    modifier = Modifier.size(40.dp),
                )
            }
            Text(
                text = name,
                color = MiuixTheme.colorScheme.onBackground,
                fontSize = MiuixTheme.textStyles.headline1.fontSize,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(top = 8.dp),
            )
            // Always one summary line (blank if none) so the height matches a media card.
            Text(
                text = summary ?: " ",
                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                fontSize = MiuixTheme.textStyles.body2.fontSize,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

/** Binds a folder card to the nav page it opens; the page then expands from (and back into) this card. */
@Composable
private fun navSource(route: NavKey?, key: String?): Modifier =
    if (route == null) {
        Modifier
    } else {
        Modifier.navTransitionSource(
            route = route,
            cornerRadius = CardDefaults.CornerRadius,
            // A plain round rect: miuix-nav cannot capture its own squircle outline (not convex since miuix b2c4c115).
            shape = RoundedCornerShape(CardDefaults.CornerRadius),
            containerColor = MiuixTheme.colorScheme.surfaceContainer,
            sourceKey = key,
        )
    }
