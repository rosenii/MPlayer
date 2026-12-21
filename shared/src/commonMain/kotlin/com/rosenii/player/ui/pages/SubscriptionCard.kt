package com.rosenii.player.ui.pages

import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.rosenii.player.network.*
import com.rosenii.player.resources.*
import org.jetbrains.compose.resources.stringResource
import top.yukonga.miuix.kmp.basic.*
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.*
import top.yukonga.miuix.kmp.symbol.toImageVector
import top.yukonga.miuix.kmp.theme.MiuixTheme

/** The refresh button in a subscription card's bottom-right corner; a spinner while that subscription loads. */
@Composable
private fun SubscriptionUpdateButton(loading: Boolean, enabled: Boolean, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .size(36.dp)
            .clip(CircleShape)
            .clickable(enabled = enabled && !loading, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        if (loading) {
            InfiniteProgressIndicator(modifier = Modifier.size(20.dp))
        } else {
            Icon(
                imageVector = MiuixIcons.Symbol.Refresh.toImageVector(),
                contentDescription = stringResource(Res.string.subscription_update),
                tint = MiuixTheme.colorScheme.onSurfaceVariantSummary.copy(alpha = if (enabled) 1f else 0.4f),
                modifier = Modifier.size(20.dp),
            )
        }
    }
}

/**
 * One subscription. List / expanded: title top left, enable switch top right, update button bottom right.
 * Collapsed grid cell: type icon top left, update button and switch top right, title and summary below. Tapping the card
 * expands it downwards into its sites and IPTV lists, each with its own switch.
 */
@Composable
fun SharedSubscriptionCard(
    subscription: Subscription,
    compact: Boolean,
    description: String,
    expanded: Boolean,
    remote: Boolean,
    playlist: Boolean,
    loading: Boolean,
    onExpand: () -> Unit,
    onEdit: () -> Unit,
    onUpdate: () -> Unit,
    onEnabled: (Boolean) -> Unit,
    onSite: (VodSite, Boolean) -> Unit,
    onLive: (VodLive, Boolean) -> Unit,
    onPlugin: (MusicPlugin, Boolean) -> Unit,
    modifier: Modifier = Modifier,
    selecting: Boolean = false,
    selected: Boolean = false,
    onSelect: () -> Unit = {},
) {
    val enabled = subscription.enabled
    val summary = description.let {
        if (enabled) it else stringResource(Res.string.subscription_disabled) + " · " + it
    }
    val titleColor = MiuixTheme.colorScheme.onBackground.copy(alpha = if (enabled) 1f else 0.5f)
    // Select mode: tapping (or pressing) a card ticks it instead of expanding / editing it.
    val selectionCheckbox: @Composable () -> Unit = {
        Box(modifier = Modifier.fillMaxWidth(), contentAlignment = Alignment.CenterEnd) {
            Checkbox(
                state = if (selected) ToggleableState.On else ToggleableState.Off,
                onClick = { onSelect() },
            )
        }
    }
    Card(
        modifier = modifier,
        onClick = {
            if (selecting) onSelect()
            else onExpand()
        },
        onLongPress = {
            if (selecting) onSelect()
            else onEdit()
        },
    ) {
        Column(modifier = Modifier.fillMaxWidth().animateContentSize()) {
            if (compact) {
                // Grid cell: type icon top left, update button and switch top right, title and summary below.
                val audio = subscription.isAudio
                val iptv = !audio && (playlist ||
                    (subscription.sites.isEmpty() && subscription.lives.isNotEmpty()))
                Column(modifier = Modifier.fillMaxWidth().padding(start = 12.dp, end = 12.dp, top = 8.dp, bottom = 12.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = (if (audio) MiuixIcons.Symbol.Music1 else if (iptv) MiuixIcons.Symbol.Tv else MiuixIcons.Symbol.ShortVideo).toImageVector(),
                            contentDescription = null,
                            tint = MiuixTheme.colorScheme.onSurfaceVariantSummary.copy(alpha = if (enabled) 1f else 0.5f),
                            modifier = Modifier.padding(start = 4.dp).size(28.dp),
                        )
                        Spacer(modifier = Modifier.weight(1f))
                        if (remote) {
                            SubscriptionUpdateButton(
                                loading = loading,
                                enabled = enabled,
                                onClick = { onUpdate() },
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                        }
                        Switch(
                            checked = enabled,
                            onCheckedChange = { onEnabled(it) },
                        )
                    }
                    Spacer(modifier = Modifier.padding(top = 6.dp))
                    Text(
                        text = subscription.name,
                        color = titleColor,
                        fontSize = MiuixTheme.textStyles.headline1.fontSize,
                        fontWeight = FontWeight.Medium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = summary,
                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                        fontSize = MiuixTheme.textStyles.body2.fontSize,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(top = 2.dp),
                    )
                    if (selecting) selectionCheckbox()
                }
            } else {
            Column(modifier = Modifier.fillMaxWidth().padding(start = 16.dp, end = 12.dp, top = 8.dp, bottom = if (selecting) 8.dp else 14.dp)) {
                // Title top left, enable switch top right, update button just left of the switch.
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = subscription.name,
                        color = titleColor,
                        fontSize = MiuixTheme.textStyles.headline1.fontSize,
                        fontWeight = FontWeight.Medium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f).padding(end = 8.dp),
                    )
                    if (remote) {
                        SubscriptionUpdateButton(
                            loading = loading,
                            enabled = enabled,
                            onClick = { onUpdate() },
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                    }
                    Switch(
                        checked = enabled,
                        onCheckedChange = { onEnabled(it) },
                    )
                }
                Text(
                    text = summary,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    fontSize = MiuixTheme.textStyles.body2.fontSize,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(end = 4.dp),
                )
                if (selecting) selectionCheckbox()
            }
            }
            if (expanded) {
                if (subscription.sites.isEmpty() && subscription.lives.isEmpty() && subscription.plugins.isEmpty()) {
                    Text(
                        text = stringResource(Res.string.subscription_category_empty),
                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                        fontSize = MiuixTheme.textStyles.body2.fontSize,
                        modifier = Modifier.padding(start = 16.dp, end = 16.dp, bottom = 14.dp),
                    )
                }
                if (subscription.sites.isNotEmpty()) {
                    SubscriptionSectionLabel(stringResource(Res.string.network_subtab_sites))
                    subscription.sites.forEach { site ->
                        SubscriptionToggleRow(
                            title = site.name,
                            checked = site.toggleId !in subscription.disabledSites,
                            enabled = enabled,
                            onCheckedChange = { onSite(site, it) },
                        )
                    }
                }
                if (subscription.plugins.isNotEmpty()) {
                    SubscriptionSectionLabel(stringResource(Res.string.subscription_section_plugins))
                    subscription.plugins.forEach { plugin ->
                        SubscriptionToggleRow(
                            title = if (plugin.version.isBlank()) plugin.name else "${plugin.name} · ${plugin.version}",
                            checked = plugin.pluginKey !in subscription.disabledPlugins,
                            enabled = enabled,
                            onCheckedChange = { onPlugin(plugin, it) },
                        )
                    }
                }
                if (subscription.lives.isNotEmpty()) {
                    SubscriptionSectionLabel(stringResource(Res.string.network_subtab_iptv))
                    subscription.lives.forEach { live ->
                        SubscriptionToggleRow(
                            title = live.name,
                            checked = live.toggleId !in subscription.disabledLives,
                            enabled = enabled,
                            onCheckedChange = { onLive(live, it) },
                        )
                    }
                }
                Spacer(modifier = Modifier.padding(bottom = 8.dp))
            }
        }
    }
}

@Composable
private fun SubscriptionSectionLabel(text: String) {
    Text(
        text = text,
        color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
        fontSize = MiuixTheme.textStyles.footnote1.fontSize,
        modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 6.dp, bottom = 2.dp),
    )
}

/** One site / IPTV row inside an expanded subscription: its name and an on / off switch. */
@Composable
private fun SubscriptionToggleRow(title: String, checked: Boolean, enabled: Boolean, onCheckedChange: (Boolean) -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = title,
            color = MiuixTheme.colorScheme.onBackground.copy(alpha = if (enabled) 1f else 0.4f),
            fontSize = MiuixTheme.textStyles.body1.fontSize,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f).padding(end = 12.dp),
        )
        Switch(checked = checked, onCheckedChange = onCheckedChange, enabled = enabled)
    }
}
