package com.rosenii.player.ui.pages

import androidx.compose.foundation.layout.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.rosenii.player.resources.*
import com.rosenii.player.ui.PageHorizontalPadding
import org.jetbrains.compose.resources.stringResource
import top.yukonga.miuix.kmp.blur.Backdrop
import top.yukonga.miuix.kmp.glass.GlassSegmentedTabRow
import top.yukonga.miuix.kmp.glass.GlassTabRow
import top.yukonga.miuix.kmp.glass.GlassTabRowDefaults

@Composable
fun NetworkTabs(tab: Int, subTab: Int, backdrop: Backdrop, tabSurface: Float,
                selectTab: (Int) -> Unit, selectSubTab: (Int) -> Unit) {
    Column(
        modifier = Modifier
            .padding(horizontal = PageHorizontalPadding)
            .padding(top = 6.dp, bottom = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        GlassSegmentedTabRow(
            tabs = listOf(
                stringResource(Res.string.network_tab_sources),
                stringResource(Res.string.network_tab_subscriptions),
            ),
            selectedIndex = tab,
            onSelect = selectTab,
            backdrop = backdrop,
            surfaceAlpha = tabSurface,
        )
        // Second row under 订阅源: 站点 / IPTV / 订阅.
        if (tab == 1) {
            GlassTabRow(
                tabs = listOf(
                    stringResource(Res.string.network_subtab_sites),
                    stringResource(Res.string.network_subtab_iptv),
                    stringResource(Res.string.network_subtab_subscriptions),
                ),
                selectedIndex = subTab,
                onSelect = selectSubTab,
                backdrop = backdrop,
                surfaceAlpha = tabSurface,
                height = GlassTabRowDefaults.NeutralHeight,
                colors = GlassTabRowDefaults.neutralColors(),
            )
        }
    }
}
