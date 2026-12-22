package com.rosenii.player.ui.pages

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.rosenii.player.resources.*
import com.rosenii.player.resources.Res
import com.rosenii.player.ui.PageHorizontalPadding
import com.rosenii.player.ui.ShuffleIcon
import org.jetbrains.compose.resources.stringResource
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.glass.GlassIconButton
import top.yukonga.miuix.kmp.glass.GlassTopAppBarDefaults
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.Add
import top.yukonga.miuix.kmp.icon.symbol.Play
import top.yukonga.miuix.kmp.symbol.toImageVector
import top.yukonga.miuix.kmp.theme.MiuixTheme

/** The centred header of a song list: large cover, title, artists, size and the shuffle / play / add buttons. */
@Composable
fun SongListHeader(
    cover: @Composable (Modifier) -> Unit,
    title: String,
    subtitle: String,
    info: String,
    enabled: Boolean,
    onShuffle: () -> Unit,
    onPlay: () -> Unit,
    onNewQueue: () -> Unit,
) {
    val windowWidth = with(LocalDensity.current) { LocalWindowInfo.current.containerSize.width.toDp() }
    val coverSize = minOf(windowWidth, 480.dp) * 0.72f
    val onSurface = MiuixTheme.colorScheme.onBackground
    Column(
        modifier = Modifier.fillMaxWidth().padding(horizontal = PageHorizontalPadding).padding(bottom = 20.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        cover(
            Modifier
                .size(coverSize)
                .shadow(16.dp, RoundedCornerShape(20.dp))
                .border(1.dp, onSurface.copy(alpha = 0.12f), RoundedCornerShape(20.dp)),
        )
        Text(
            text = title,
            color = onSurface,
            fontSize = 24.sp,
            fontWeight = FontWeight.Bold,
            textAlign = TextAlign.Center,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(top = 20.dp),
        )
        if (subtitle.isNotEmpty()) {
            Text(
                text = subtitle,
                color = onSurface.copy(alpha = 0.8f),
                fontSize = 17.sp,
                textAlign = TextAlign.Center,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(top = 4.dp),
            )
        }
        Text(
            text = info,
            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
            fontSize = 13.sp,
            modifier = Modifier.padding(top = 4.dp),
        )
        // The side buttons are the top bar's glass buttons (same size); the play capsule between them is as tall.
        val buttonSize = GlassTopAppBarDefaults.ButtonSize
        Row(
            modifier = Modifier.fillMaxWidth().padding(top = 18.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            GlassIconButton(onClick = { if (enabled) onShuffle() }) {
                Icon(
                    imageVector = ShuffleIcon,
                    contentDescription = stringResource(Res.string.music_mode_shuffle),
                    tint = onSurface.copy(alpha = if (enabled) 1f else 0.4f),
                    modifier = Modifier.size(24.dp),
                )
            }
            Row(
                modifier = Modifier
                    .weight(1f)
                    .height(buttonSize)
                    .clip(CircleShape)
                    .background(onSurface.copy(alpha = if (enabled) 1f else 0.4f))
                    .clickable(enabled = enabled, onClick = onPlay),
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(
                    imageVector = MiuixIcons.Symbol.Play.toImageVector(),
                    contentDescription = null,
                    tint = MiuixTheme.colorScheme.surface,
                    modifier = Modifier.size(18.dp),
                )
                Text(
                    text = stringResource(Res.string.player_play),
                    color = MiuixTheme.colorScheme.surface,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Medium,
                    modifier = Modifier.padding(start = 8.dp),
                )
            }
            // The "+": a new play queue of all the songs of this page (the loaded ones), without leaving it.
            GlassIconButton(onClick = { if (enabled) onNewQueue() }) {
                Icon(
                    imageVector = MiuixIcons.Symbol.Add.toImageVector(),
                    contentDescription = stringResource(Res.string.discover_new_queue),
                    tint = onSurface.copy(alpha = if (enabled) 1f else 0.4f),
                    modifier = Modifier.size(24.dp),
                )
            }
        }
    }
}
