package com.rosenii.player.ui.pages

import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.rosenii.player.resources.Res
import com.rosenii.player.resources.aggregate_load_more
import com.rosenii.player.resources.aggregate_select_site
import com.rosenii.player.ui.AppGlass
import org.jetbrains.compose.resources.stringResource
import top.yukonga.miuix.kmp.basic.DropdownEntry
import top.yukonga.miuix.kmp.basic.DropdownItem
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.blur.Backdrop
import top.yukonga.miuix.kmp.glass.GlassIconButton
import top.yukonga.miuix.kmp.glass.GlassIconDropdownMenu
import top.yukonga.miuix.kmp.glass.GlassPopupAnchor
import top.yukonga.miuix.kmp.glass.GlassTopAppBarDefaults
import top.yukonga.miuix.kmp.glass.glassPopupAnchor
import top.yukonga.miuix.kmp.glass.glassPopupAnchorContent
import top.yukonga.miuix.kmp.theme.MiuixTheme

/** The「选择站点」capsule and its picker menu, shared by the 聚合 cards and the home page of a site / IPTV list. */

/** One site (or IPTV list) in the picker: [key] is the site's unique name, or `name|url` of an IPTV list. */
@Immutable
class AggregateChoice(val key: String, val name: String)

/** The sites of one subscription, as a first-level entry of the picker menu. */
@Immutable
class AggregateGroup(val id: Long, val name: String, val choices: List<AggregateChoice>)

/** What a site's home page needs to offer the picker: the groups, the site it shows and what choosing one does. */
@Immutable
class SiteSwitcher(
    val groups: List<AggregateGroup>,
    val selectedKey: String?,
    val onSelect: (AggregateChoice) -> Unit,
)

/** The same capsule as a glass button, for the top bar of a site's home page (right of the back button). */
@Composable
fun SelectSiteTopBarButton(label: String, onClick: () -> Unit, anchor: GlassPopupAnchor, modifier: Modifier = Modifier) {
    val size = GlassTopAppBarDefaults.ButtonSize
    GlassIconButton(
        onClick = onClick,
        modifier = modifier
            .width((label.length * 14 + 32).dp.coerceIn(size + 24.dp, 168.dp))
            .height(size)
            .glassPopupAnchor(anchor, cornerRadius = size / 2, floating = true),
    ) {
        Text(
            text = label,
            color = MiuixTheme.colorScheme.onSurface,
            fontSize = 14.sp,
            fontWeight = FontWeight.Medium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(horizontal = 14.dp).glassPopupAnchorContent(anchor),
        )
    }
}

// ---- Menu ----------------------------------------------------------------------------------------

/** Groups shown at first, and added by each「点击加载更多」. */
private const val GROUP_PAGE = 30

/**
 * The picker menu: the first 30 subscriptions as rows, the last row「点击加载更多」adds the next 30; a subscription opens a
 * second-level menu with its sites. Must sit in the same root box as the capsule that anchors it.
 */
@Composable
fun BoxScope.AggregateMenu(
    show: Boolean,
    onDismissRequest: () -> Unit,
    anchor: GlassPopupAnchor,
    backdrop: Backdrop,
    groups: List<AggregateGroup>,
    selectedKey: String?,
    onSelect: (AggregateChoice) -> Unit,
    /** The text of the capsule the menu unfolds from: the chosen site's name. */
    label: String? = null,
) {
    var limit by remember { mutableIntStateOf(GROUP_PAGE) }
    LaunchedEffect(show) { if (!show) limit = GROUP_PAGE }
    // The rows are remembered, so they must call the latest callbacks rather than the ones of the first composition.
    val dismiss by rememberUpdatedState(onDismissRequest)
    val select by rememberUpdatedState(onSelect)
    val moreLabel = stringResource(Res.string.aggregate_load_more)
    val anchorLabel = label ?: stringResource(Res.string.aggregate_select_site)
    val entries = remember(groups, selectedKey, limit, moreLabel) {
        val rows = buildList {
            groups.filter { it.choices.isNotEmpty() }.take(limit).forEach { group ->
                add(
                    DropdownItem(
                        text = group.name,
                        summary = group.choices.size.toString(),
                        selected = group.choices.any { it.key == selectedKey },
                        children = group.choices.map { choice ->
                            DropdownItem(
                                text = choice.name,
                                selected = choice.key == selectedKey,
                                onClick = {
                                    dismiss()
                                    select(choice)
                                },
                            )
                        },
                    ),
                )
            }
            if (groups.count { it.choices.isNotEmpty() } > limit) {
                // Stays open (collapseOnSelection is off): the menu just grows by the next page.
                add(DropdownItem(text = moreLabel, onClick = { limit += GROUP_PAGE }))
            }
        }
        listOf(DropdownEntry(rows))
    }
    GlassIconDropdownMenu(
        visuals = AppGlass.popupVisuals(),
        show = show,
        onDismissRequest = onDismissRequest,
        anchor = anchor,
        anchorContent = {
            Text(text = anchorLabel, color = MiuixTheme.colorScheme.onSurface, fontSize = 14.sp, fontWeight = FontWeight.Medium, maxLines = 1)
        },
        entries = entries,
        backdrop = backdrop,
        collapseOnSelection = false,
    )
}
