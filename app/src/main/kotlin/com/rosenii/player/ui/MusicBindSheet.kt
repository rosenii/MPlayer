package com.rosenii.player.ui

import android.widget.Toast
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.unit.dp
import com.rosenii.player.R
import com.rosenii.player.network.SubscriptionStore
import com.rosenii.player.network.VodAggregate
import com.rosenii.player.network.VodSiteEntry
import com.rosenii.player.network.bindKey
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import top.yukonga.miuix.kmp.basic.BasicComponent
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.Checkbox
import top.yukonga.miuix.kmp.basic.InfiniteProgressIndicator
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.blur.Backdrop
import top.yukonga.miuix.kmp.glass.GlassBottomSheet
import top.yukonga.miuix.kmp.glass.GlassDropdownPreference
import top.yukonga.miuix.kmp.theme.MiuixTheme

/** The sites of one subscription, as listed in the group menu of [MusicBindSheet]. */
private data class SiteGroup(val id: Long, val name: String, val sites: List<VodSiteEntry>)

/**
 * 绑定音乐站点: a glass bottom sheet. The first row is the subscription (订阅源) menu; below it the sites of the
 * chosen subscription, several of which can be ticked (ticks are kept while switching subscription), and the
 * button at the bottom binds everything ticked. Binding nothing clears the binding.
 */
@Composable
fun MusicBindSheet(
    show: Boolean,
    onDismiss: () -> Unit,
    backdrop: Backdrop,
    boundKeys: Set<String>,
    onConfirm: (Set<String>) -> Unit,
) {
    val context = LocalContext.current
    var sites by remember { mutableStateOf<List<VodSiteEntry>?>(null) }
    var selected by remember { mutableStateOf(emptySet<String>()) }
    var groupIndex by remember { mutableIntStateOf(0) }

    // Read afresh every time the sheet opens, so subscriptions edited meanwhile show up.
    LaunchedEffect(show) {
        if (!show) return@LaunchedEffect
        sites = null
        val loaded = withContext(Dispatchers.IO) { VodAggregate.sites(SubscriptionStore(context).load()) }
        val available = loaded.mapTo(HashSet()) { it.bindKey }
        selected = boundKeys.filterTo(LinkedHashSet()) { it in available }
        // Start on the first subscription that already has a bound site.
        val groups = loaded.groupBy { it.subscriptionId }.values
        groupIndex = groups.indexOfFirst { group -> group.any { it.bindKey in selected } }.coerceAtLeast(0)
        sites = loaded
    }

    val groups = remember(sites) {
        sites.orEmpty().groupBy { it.subscriptionId }.map { (id, list) -> SiteGroup(id, list.first().source, list) }
    }
    val current = groups.getOrNull(groupIndex.coerceIn(0, (groups.size - 1).coerceAtLeast(0)))

    GlassBottomSheet(
        show = show,
        onDismissRequest = onDismiss,
        backdrop = backdrop,
        title = stringResource(R.string.music_bind_title),
    ) {
        Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp).padding(bottom = 24.dp)) {
            when {
                sites == null -> Box(
                    modifier = Modifier.fillMaxWidth().padding(vertical = 32.dp),
                    contentAlignment = Alignment.Center,
                ) { InfiniteProgressIndicator() }

                current == null -> Text(
                    text = stringResource(R.string.music_bind_empty),
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    fontSize = MiuixTheme.textStyles.body2.fontSize,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 24.dp),
                )

                else -> {
                    Card {
                        GlassDropdownPreference(
                            title = stringResource(R.string.music_bind_group),
                            items = groups.map { it.name },
                            selectedIndex = groups.indexOf(current),
                            onSelectedIndexChange = { groupIndex = it },
                            backdrop = backdrop,
                        )
                    }
                    Spacer(Modifier.height(12.dp))
                    Column(modifier = Modifier.heightIn(max = 320.dp).verticalScroll(rememberScrollState())) {
                        Card {
                            current.sites.forEach { site ->
                                val checked = site.bindKey in selected
                                val toggle = {
                                    selected = if (checked) selected - site.bindKey else selected + site.bindKey
                                }
                                BasicComponent(
                                    title = site.name,
                                    endActions = {
                                        Checkbox(
                                            state = if (checked) ToggleableState.On else ToggleableState.Off,
                                            onClick = { toggle() },
                                        )
                                    },
                                    onClick = { toggle() },
                                )
                            }
                        }
                    }
                    Spacer(Modifier.height(16.dp))
                    TextButton(
                        text = stringResource(R.string.music_bind_button, selected.size),
                        onClick = {
                            Toast.makeText(
                                context,
                                if (selected.isEmpty()) {
                                    context.getString(R.string.music_bind_cleared)
                                } else {
                                    context.getString(R.string.music_bind_done, selected.size)
                                },
                                Toast.LENGTH_SHORT,
                            ).show()
                            onConfirm(selected)
                        },
                        colors = ButtonDefaults.textButtonColorsPrimary(),
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
        }
    }
}
