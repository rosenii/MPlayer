package com.rosenii.player.ui.pages

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.rosenii.player.network.NetworkSource
import com.rosenii.player.network.NetworkSourceType
import com.rosenii.player.resources.*
import com.rosenii.player.ui.FileLayout
import com.rosenii.player.ui.PageHorizontalPadding
import com.rosenii.player.ui.Route
import org.jetbrains.compose.resources.*
import top.yukonga.miuix.kmp.basic.*
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.*
import top.yukonga.miuix.kmp.nav.transition.navTransitionSource
import top.yukonga.miuix.kmp.symbol.VariableSymbol
import top.yukonga.miuix.kmp.symbol.toImageVector
import top.yukonga.miuix.kmp.theme.MiuixTheme

private fun NetworkSourceType.iconRes(): DrawableResource? = when (this) {
    NetworkSourceType.OpenList -> Res.drawable.ic_source_openlist
    NetworkSourceType.Emby -> Res.drawable.ic_source_emby
    else -> null
}

private fun NetworkSourceType.symbol(): VariableSymbol? = when (this) {
    NetworkSourceType.WebDav -> MiuixIcons.Symbol.CloudFill
    NetworkSourceType.Smb -> MiuixIcons.Symbol.Computer
    NetworkSourceType.Ftp -> MiuixIcons.Symbol.Router
    NetworkSourceType.Synology -> MiuixIcons.Symbol.Computer
    else -> null
}

/** Result of the last connection check of a source; a source without an entry has not been checked yet. */
enum class SourceStatus { Connected, Failed }

@Composable
fun SourceTypeIcon(
    type: NetworkSourceType,
    tint: Color,
    modifier: Modifier = Modifier,
    logoSize: androidx.compose.ui.unit.Dp = 28.dp,
) {
    val res = type.iconRes()
    val symbol = type.symbol()
    // WebDAV is always drawn in the theme's blue, like the full-colour OpenList and Emby logos.
    val iconTint = if (type == NetworkSourceType.WebDav) MiuixTheme.colorScheme.primary else tint
    if (res != null) {
        Image(
            painter = painterResource(res),
            contentDescription = null,
            modifier = modifier.size(logoSize),
        )
    } else if (symbol != null) {
        Icon(
            imageVector = symbol.toImageVector(),
            contentDescription = null,
            tint = iconTint,
            modifier = modifier,
        )
    }
}

/** Green when the last connection check succeeded, red when it failed. */
@Composable
internal fun StatusDot(status: SourceStatus, modifier: Modifier = Modifier) {
    val connected = status == SourceStatus.Connected
    val description = stringResource(
        if (connected) Res.string.network_status_connected else Res.string.network_status_failed,
    )
    Box(
        modifier = modifier
            .size(8.dp)
            .clip(CircleShape)
            .background(if (connected) Color(0xFF34C759) else Color(0xFFFF3B30))
            .semantics { contentDescription = description },
    )
}

@Composable
private fun networkSourceModifier(source: NetworkSource): Modifier =
    if (source.type.isBrowsable) {
        Modifier.navTransitionSource(
            route = Route.Remote(source.id),
            cornerRadius = CardDefaults.CornerRadius,
            // A plain round rect: miuix-nav cannot capture its own squircle outline (not convex since miuix b2c4c115).
            shape = RoundedCornerShape(CardDefaults.CornerRadius),
            containerColor = MiuixTheme.colorScheme.surfaceContainer,
            sourceKey = "network-source-${source.id}",
        )
    } else {
        Modifier
    }

@Composable
private fun NetworkSourceRow(
    source: NetworkSource,
    status: SourceStatus?,
    selectionMode: Boolean,
    selected: Boolean,
    onToggleSelection: () -> Unit,
) {
    val showDot = !selectionMode && status != null && source.type.isBrowsable
    Box(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            SourceTypeIcon(source.type, MiuixTheme.colorScheme.primary, Modifier.padding(end = 16.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = source.name,
                    color = MiuixTheme.colorScheme.onSurface,
                    fontSize = MiuixTheme.textStyles.headline1.fontSize,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(end = if (showDot) 12.dp else 0.dp),
                )
                // A long address is cut off with an ellipsis instead of wrapping onto more lines.
                Text(
                    text = stringResource(Res.string.network_summary, source.type.label, source.address),
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    fontSize = MiuixTheme.textStyles.body2.fontSize,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (selectionMode) {
                Checkbox(
                    state = if (selected) ToggleableState.On else ToggleableState.Off,
                    onClick = onToggleSelection,
                    modifier = Modifier.padding(start = 8.dp),
                )
            } else if (!source.type.isBrowsable) {
                Text(
                    text = stringResource(Res.string.network_status_unsupported),
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    fontSize = MiuixTheme.textStyles.body2.fontSize,
                    modifier = Modifier.padding(start = 8.dp),
                )
            }
        }
        if (showDot && status != null) {
            StatusDot(status, Modifier.align(Alignment.TopEnd).padding(top = 12.dp, end = 14.dp))
        }
    }
}

@Composable
private fun NetworkGridCard(
    source: NetworkSource,
    status: SourceStatus?,
    selectionMode: Boolean,
    selected: Boolean,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    onToggleSelection: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Card(
        modifier = modifier.then(networkSourceModifier(source)),
        onClick = onClick,
        onLongPress = onLongClick,
    ) {
        Box(modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(12.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    SourceTypeIcon(source.type, MiuixTheme.colorScheme.primary, Modifier.size(32.dp), logoSize = 32.dp)
                    Spacer(modifier = Modifier.weight(1f))
                    if (selectionMode) {
                        Checkbox(
                            state = if (selected) ToggleableState.On else ToggleableState.Off,
                            onClick = onToggleSelection,
                        )
                    } else if (!source.type.isBrowsable) {
                        Text(
                            text = stringResource(Res.string.network_status_unsupported),
                            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                            fontSize = MiuixTheme.textStyles.body2.fontSize,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
                Text(
                    text = source.name,
                    color = MiuixTheme.colorScheme.onBackground,
                    fontSize = MiuixTheme.textStyles.headline1.fontSize,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(top = 10.dp),
                )
                Text(
                    text = stringResource(Res.string.network_summary, source.type.label, source.address),
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    fontSize = MiuixTheme.textStyles.body2.fontSize,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (!selectionMode && status != null && source.type.isBrowsable) {
                StatusDot(status, Modifier.align(Alignment.TopEnd).padding(top = 14.dp, end = 14.dp))
            }
        }
    }
}

fun LazyListScope.networkSourceItems(
    shownSources: List<NetworkSource>, layout: FileLayout,
    openSource: (NetworkSource) -> Unit, openEdit: (NetworkSource) -> Unit,
    refreshing: Boolean = false, statuses: Map<Long, SourceStatus> = emptyMap(),
    selectionMode: Boolean = false, selectedIds: Set<Long> = emptySet(), toggleSelection: (Long) -> Unit = {}, columns: Int = 2,
) {
    item(key = "network-title") { SmallTitle(text = stringResource(Res.string.network_title)) }
    if (refreshing) {
        item(key = "network-refreshing") {
            Card(modifier = Modifier.padding(horizontal = PageHorizontalPadding).padding(bottom = 8.dp)) {
                BasicComponent(
                    title = stringResource(Res.string.network_refreshing),
                    endActions = { InfiniteProgressIndicator() },
                )
            }
        }
    }
    if (shownSources.isEmpty()) {
        item(key = "network-empty") {
            Card(modifier = Modifier.padding(horizontal = PageHorizontalPadding).padding(bottom = 8.dp)) {
                BasicComponent(
                    title = stringResource(Res.string.network_empty),
                    summary = stringResource(Res.string.network_empty_summary),
                )
            }
        }
    } else if (layout == FileLayout.Grid) {
        items(
            items = shownSources.chunked(columns),
            key = { chunk -> "network-${chunk.joinToString("|") { it.id.toString() }}" },
        ) { chunk ->
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = PageHorizontalPadding)
                    .padding(bottom = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                chunk.forEach { source ->
                    NetworkGridCard(
                        source = source,
                        status = statuses[source.id],
                        selectionMode = selectionMode,
                        selected = source.id in selectedIds,
                        onClick = { openSource(source) },
                        onLongClick = { openEdit(source) },
                        onToggleSelection = { toggleSelection(source.id) },
                        modifier = Modifier.weight(1f),
                    )
                }
                repeat(columns - chunk.size) {
                    Spacer(modifier = Modifier.weight(1f))
                }
            }
        }
    } else {
        items(shownSources, key = { it.id }) { source ->
            Card(
                modifier = Modifier
                    .padding(horizontal = PageHorizontalPadding)
                    .padding(bottom = 8.dp)
                    .then(networkSourceModifier(source)),
                onClick = { openSource(source) },
                onLongPress = { openEdit(source) },
            ) {
                NetworkSourceRow(
                    source = source,
                    status = statuses[source.id],
                    selectionMode = selectionMode,
                    selected = source.id in selectedIds,
                    onToggleSelection = { toggleSelection(source.id) },
                )
            }
        }
    }
}
