package com.rosenii.player.ui.pages

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.rosenii.player.resources.player_back
import com.rosenii.player.resources.Res
import com.rosenii.player.resources.player_back
import com.rosenii.player.ui.PageHorizontalPadding
import org.jetbrains.compose.resources.stringResource
import top.yukonga.miuix.kmp.basic.*
import top.yukonga.miuix.kmp.blur.Backdrop
import top.yukonga.miuix.kmp.glass.GlassBottomSheet
import top.yukonga.miuix.kmp.glass.GlassSegmentedTabRow
import top.yukonga.miuix.kmp.theme.MiuixTheme

data class SharedDetailEpisode(val id: String, val title: String, val subtitle: String = "", val playable: Boolean = true)
data class SharedDetailSeason(val id: String, val title: String, val episodes: List<SharedDetailEpisode>)
data class SharedMediaDetailState(
    val title: String, val subtitle: String = "", val summary: String = "",
    val seasons: List<SharedDetailSeason> = emptyList(), val selectedSeason: Int = 0,
    val favorite: Boolean = false,
)

/** Shared Emby/VOD detail layout; providers inject normalized seasons and playback actions. */
@Composable
fun SharedMediaDetail(
    state: SharedMediaDetailState, backdrop: Backdrop, onBack: () -> Unit,
    onSeason: (Int) -> Unit, onEpisode: (SharedDetailEpisode) -> Unit,
    onFavorite: () -> Unit, onMore: () -> Unit,
) {
    val season = state.seasons.getOrNull(state.selectedSeason)
    Column(Modifier.fillMaxSize().padding(horizontal = PageHorizontalPadding)) {
        Row(Modifier.fillMaxWidth().padding(top = 8.dp), horizontalArrangement = Arrangement.SpaceBetween) {
            TextButton(text = stringResource(Res.string.player_back), onClick = onBack)
            TextButton(text = if (state.favorite) "♥" else "♡", onClick = onFavorite)
            TextButton(text = "⋯", onClick = onMore)
        }
        Text(state.title, fontSize = 22.sp, fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis)
        if (state.subtitle.isNotBlank()) Text(state.subtitle, color = MiuixTheme.colorScheme.onSurfaceVariantSummary)
        if (state.summary.isNotBlank()) Text(state.summary, color = MiuixTheme.colorScheme.onSurfaceVariantSummary, modifier = Modifier.padding(top = 8.dp))
        if (state.seasons.size > 1) {
            GlassSegmentedTabRow(
                tabs = state.seasons.map { it.title }, selectedIndex = state.selectedSeason,
                onSelect = onSeason, backdrop = backdrop, surfaceAlpha = 1f,
                modifier = Modifier.padding(top = 12.dp),
            )
        }
        LazyColumn(Modifier.fillMaxWidth().weight(1f).padding(top = 12.dp)) {
            items(season?.episodes.orEmpty(), key = { it.id }) { episode ->
                Card(Modifier.padding(bottom = 8.dp)) {
                    BasicComponent(title = episode.title, summary = episode.subtitle,
                        enabled = episode.playable, onClick = { if (episode.playable) onEpisode(episode) })
                }
            }
        }
    }
}
