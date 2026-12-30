package com.rosenii.player.ui.pages

import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.rosenii.player.network.NetworkSourceType
import com.rosenii.player.resources.Res
import com.rosenii.player.resources.*
import top.yukonga.miuix.kmp.icon.symbol.More
import com.rosenii.player.ui.AppGlass
import org.jetbrains.compose.resources.stringResource
import top.yukonga.miuix.kmp.basic.DropdownEntry
import top.yukonga.miuix.kmp.basic.DropdownItem
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.blur.Backdrop
import top.yukonga.miuix.kmp.glass.*
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.Add
import top.yukonga.miuix.kmp.symbol.toImageVector
import top.yukonga.miuix.kmp.theme.MiuixTheme

@Composable
fun NetworkAddButton(anchor: GlassPopupAnchor, onClick: () -> Unit) {
    GlassIconButton(
        onClick = onClick,
        modifier = Modifier.glassPopupAnchor(
            anchor = anchor,
            cornerRadius = GlassTopAppBarDefaults.ButtonSize / 2,
            floating = true,
        ),
    ) {
        Icon(
            imageVector = MiuixIcons.Symbol.Add.toImageVector(),
            contentDescription = stringResource(Res.string.network_add),
            modifier = Modifier
                .size(28.dp)
                .glassPopupAnchorContent(anchor),
            tint = MiuixTheme.colorScheme.onSurface,
        )
    }
}

@Composable
fun BoxScope.NetworkAddMenu(anchor: GlassPopupAnchor, backdrop: Backdrop, show: Boolean,
                            types: List<NetworkSourceType>, onDismiss: () -> Unit, onChoose: (NetworkSourceType) -> Unit,
                            onScan: () -> Unit) {
    val scanLabel = stringResource(Res.string.nas_scan)
    val addEntries = remember(types, onChoose, scanLabel, onScan) {
        listOf(
            DropdownEntry(
                types.map { type ->
                    DropdownItem(
                        text = type.label,
                        icon = { modifier ->
                            SourceTypeIcon(type, MiuixTheme.colorScheme.onSurface, modifier)
                        },
                        onClick = { onChoose(type) },
                    )
                },
            ),
            DropdownEntry(listOf(DropdownItem(text = scanLabel, onClick = onScan))),
        )
    }
    GlassIconDropdownMenu(
        visuals = AppGlass.popupVisuals(),
        show = show,
        onDismissRequest = onDismiss,
        anchor = anchor,
        anchorContent = {
            Icon(
                imageVector = MiuixIcons.Symbol.Add.toImageVector(),
                contentDescription = null,
                tint = MiuixTheme.colorScheme.onSurface,
                modifier = Modifier.size(26.dp),
            )
        },
        entries = addEntries,
        backdrop = backdrop,
        collapseOnSelection = true,
    )
}

@Composable
fun NetworkMoreButton(anchor: GlassPopupAnchor, onClick: () -> Unit) {
    GlassIconButton(
        onClick = onClick,
        modifier = Modifier.glassPopupAnchor(
            anchor = anchor,
            cornerRadius = GlassTopAppBarDefaults.ButtonSize / 2,
            floating = true,
        ),
    ) {
        Icon(
            imageVector = MiuixIcons.Symbol.More.toImageVector(),
            contentDescription = stringResource(Res.string.network_more),
            modifier = Modifier
                .size(28.dp)
                .glassPopupAnchorContent(anchor),
            tint = MiuixTheme.colorScheme.onSurface,
        )
    }
}

@Composable
fun BoxScope.NetworkMoreMenu(anchor: GlassPopupAnchor, backdrop: Backdrop, show: Boolean,
    tab: Int, selectionMode: Boolean, hideInvalid: Boolean, groupSites: Boolean, hideNonMedia: Boolean,
    dismiss: () -> Unit, toggleHideInvalid: () -> Unit, toggleGroupSites: () -> Unit,
    toggleHideNonMedia: () -> Unit, toggleSelectionMode: () -> Unit, refresh: () -> Unit,
    allowSelect: Boolean = true,
) {
    val selectLabel = stringResource(Res.string.network_select)
    val refreshLabel = stringResource(Res.string.network_refresh)
    val hideInvalidLabel = stringResource(Res.string.subscription_hide_invalid)
    val groupSitesLabel = stringResource(Res.string.subscription_group_sites)
    val hideNonMediaLabel = stringResource(Res.string.network_hide_non_media)
    val moreEntries = run {
        listOfNotNull(
            if (tab != 1) null else DropdownEntry(
                listOf(
                    DropdownItem(
                        text = hideInvalidLabel,
                        selected = hideInvalid,
                        onClick = { toggleHideInvalid() },
                    ),
                    DropdownItem(
                        text = groupSitesLabel,
                        selected = groupSites,
                        onClick = { toggleGroupSites() },
                    ),
                ),
            ),
            if (tab == 1) null else DropdownEntry(
                listOf(
                    DropdownItem(
                        text = hideNonMediaLabel,
                        selected = hideNonMedia,
                        onClick = { toggleHideNonMedia() },
                    ),
                ),
            ),
            DropdownEntry(
                listOfNotNull(
                    if (!allowSelect) null else DropdownItem(
                        text = selectLabel,
                        selected = selectionMode,
                        onClick = {
                            toggleSelectionMode()
                            dismiss()
                        },
                    ),
                    DropdownItem(
                        text = refreshLabel,
                        onClick = { refresh() },
                    ),
                ),
            ),
        )
    }
    GlassIconDropdownMenu(
        visuals = AppGlass.popupVisuals(),
        show = show,
        onDismissRequest = { dismiss() },
        anchor = anchor,
        anchorContent = {
            Icon(
                imageVector = MiuixIcons.Symbol.More.toImageVector(),
                contentDescription = null,
                tint = MiuixTheme.colorScheme.onSurface,
                modifier = Modifier.size(26.dp),
            )
        },
        entries = moreEntries,
        backdrop = backdrop,
        collapseOnSelection = true,
    )
}
