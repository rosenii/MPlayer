package com.rosenii.player.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.rosenii.player.resources.Res
import com.rosenii.player.resources.live_badge
import com.rosenii.player.resources.live_channels
import com.rosenii.player.resources.live_source
import com.rosenii.player.resources.music_next
import com.rosenii.player.resources.music_previous
import com.rosenii.player.resources.player_audio_only
import com.rosenii.player.resources.player_exit_fullscreen
import com.rosenii.player.resources.player_playlist
import com.rosenii.player.resources.player_rotate
import com.rosenii.player.resources.player_volume
import org.jetbrains.compose.resources.stringResource
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.blur.Backdrop
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.glass.glassPanel
import top.yukonga.miuix.kmp.glass.GlassPopupAnchor
import top.yukonga.miuix.kmp.glass.glassPopupAnchor
import top.yukonga.miuix.kmp.glass.glassPopupAnchorContent
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.Earphones
import top.yukonga.miuix.kmp.icon.symbol.ExpandList
import top.yukonga.miuix.kmp.icon.symbol.FullScreen
import top.yukonga.miuix.kmp.icon.symbol.PlaybackSpeed
import top.yukonga.miuix.kmp.icon.symbol.Playlist
import top.yukonga.miuix.kmp.icon.symbol.VolumeOff
import top.yukonga.miuix.kmp.icon.symbol.VolumeUp
import top.yukonga.miuix.kmp.material.GlassShadows
import top.yukonga.miuix.kmp.symbol.SymbolWeights
import top.yukonga.miuix.kmp.symbol.toImageVector
import top.yukonga.miuix.kmp.theme.MiuixTheme

/*
 * Parts of the video player controls that both builds place into [SharedVideoControls]. They were Android's
 * PlayerScreen code; each platform only passes its state and actions in.
 */

/** The title; with a playlist, a tap on it or on its icon opens the playlist. */
@Composable
fun VideoTitleRow(title: String, hasPlaylist: Boolean, playlistAnchor: GlassPopupAnchor, onPlaylist: () -> Unit) {
    Row(
        modifier = Modifier.then(
            if (hasPlaylist) Modifier.clip(RoundedCornerShape(14.dp)).clickable(onClick = onPlaylist) else Modifier,
        ),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = title,
            color = Color.White,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f, fill = false),
        )
        if (hasPlaylist) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier.size(28.dp).glassPopupAnchor(playlistAnchor, cornerRadius = 14.dp, floating = true),
            ) {
                Icon(
                    imageVector = MiuixIcons.Symbol.ExpandList.toImageVector(),
                    contentDescription = stringResource(Res.string.player_playlist),
                    tint = Color.White,
                    modifier = Modifier.size(20.dp).glassPopupAnchorContent(playlistAnchor),
                )
            }
        }
    }
}

/** "Listen only" (absent without a video track) and, for live streams, the channel list. */
@Composable
fun RowScope.VideoTopActions(
    backdrop: Backdrop?,
    solid: Boolean,
    listenOnly: Boolean,
    onListenOnly: (() -> Unit)?,
    onChannels: (() -> Unit)?,
) {
    if (onListenOnly != null) {
        ControlButton(
            solid = solid,
            icon = MiuixIcons.Symbol.Earphones,
            description = stringResource(Res.string.player_audio_only),
            backdrop = backdrop,
            tint = if (listenOnly) MiuixTheme.colorScheme.primary else Color.White,
            onClick = onListenOnly,
        )
    }
    if (onChannels != null) {
        Spacer(Modifier.width(8.dp))
        ControlButton(
            solid = solid,
            icon = MiuixIcons.Symbol.Playlist,
            description = stringResource(Res.string.live_channels),
            backdrop = backdrop,
            onClick = onChannels,
        )
    }
    Spacer(Modifier.width(8.dp))
}

/** Previous / next video, shown instead of the 10 s buttons when the playlist has several entries. */
@Composable
fun PlaylistSideButton(forward: Boolean, enabled: Boolean, backdrop: Backdrop?, solid: Boolean, onClick: () -> Unit) {
    PlayerIconButton(
        solid = solid,
        onClick = onClick,
        backdrop = backdrop,
        size = PlayerSeekButtonSize,
        style = AppGlass.style(true),
    ) {
        Icon(
            // Same glyph as the music player: the "next" symbol, mirrored for previous.
            imageVector = MiuixIcons.Symbol.PlaybackSpeed.toImageVector(weight = SymbolWeights.Demibold),
            contentDescription = stringResource(if (forward) Res.string.music_next else Res.string.music_previous),
            tint = Color.White.copy(alpha = if (enabled) 1f else 0.35f),
            modifier = Modifier.size(28.dp).graphicsLayer(scaleX = if (forward) 1f else -1f),
        )
    }
}

/**
 * The button row under the progress bar: volume, then [leading] on the left; speed, [trailing] and the rotate
 * button on the right. [speed] is null where the speed cannot be changed (live).
 */
@Composable
fun RowScope.VideoBottomActions(
    backdrop: Backdrop?,
    solid: Boolean,
    volume: Float,
    onVolumeClick: () -> Unit,
    speed: Float?,
    speedAnchor: GlassPopupAnchor,
    onSpeedClick: () -> Unit,
    landscape: Boolean,
    onRotate: () -> Unit,
    leading: @Composable RowScope.() -> Unit = {},
    trailing: @Composable RowScope.() -> Unit = {},
) {
    ControlButton(
        solid = solid,
        icon = if (volume <= 0f) MiuixIcons.Symbol.VolumeOff else MiuixIcons.Symbol.VolumeUp,
        description = stringResource(Res.string.player_volume),
        backdrop = backdrop,
        onClick = onVolumeClick,
    )
    leading()
    Spacer(Modifier.weight(1f))
    if (speed != null) {
        PlayerIconButton(
            solid = solid,
            onClick = onSpeedClick,
            backdrop = backdrop,
            size = ButtonSize,
            style = AppGlass.style(true),
            modifier = Modifier.glassPopupAnchor(speedAnchor, cornerRadius = ButtonSize / 2, floating = true),
        ) {
            Text(
                text = playerSpeedLabel(speed),
                color = Color.White,
                fontSize = 13.sp,
                fontWeight = FontWeight.Medium,
                modifier = Modifier.glassPopupAnchorContent(speedAnchor),
            )
        }
    }
    trailing()
    Spacer(Modifier.width(8.dp))
    PlayerIconButton(
        solid = solid,
        onClick = onRotate,
        backdrop = backdrop,
        size = ButtonSize,
        style = AppGlass.style(true),
    ) {
        if (landscape) {
            ExitFullScreenIcon(description = stringResource(Res.string.player_exit_fullscreen))
        } else {
            Icon(
                imageVector = MiuixIcons.Symbol.FullScreen.toImageVector(),
                contentDescription = stringResource(Res.string.player_rotate),
                tint = Color.White,
                modifier = Modifier.size(ButtonIconSize),
            )
        }
    }
}

/** The volume slider that opens above the volume button. */
@Composable
fun BoxScope.VideoVolumePanel(show: Boolean, volume: Float, backdrop: Backdrop?, onVolumeChange: (Float) -> Unit) {
    val style = AppGlass.style(true)
    AnimatedVisibility(
        visible = show,
        enter = fadeIn(),
        exit = fadeOut(),
        // 40 dp is the height of the progress row.
        modifier = Modifier.align(Alignment.BottomStart).padding(bottom = 40.dp + ButtonSize + 4.dp),
    ) {
        val panelShape = AppGlass.shape(ButtonSize / 2)
        Row(
            modifier = Modifier
                .width(200.dp)
                .height(ButtonSize)
                .glassPanel(
                    backdrop = backdrop,
                    shape = panelShape,
                    style = style,
                    shadow = AppGlass.shadow(GlassShadows.Float),
                    fallback = Modifier.background(Color.White.copy(alpha = 0.16f), panelShape),
                )
                .padding(horizontal = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                imageVector = (if (volume <= 0f) MiuixIcons.Symbol.VolumeOff else MiuixIcons.Symbol.VolumeUp).toImageVector(),
                contentDescription = null,
                tint = Color.White,
                modifier = Modifier.size(ButtonIconSize),
            )
            GlassSlider(
                fraction = volume,
                backdrop = backdrop,
                style = style,
                onFractionChange = onVolumeChange,
                onFractionChangeFinished = {},
                thickness = 6.dp,
                draggingThickness = 12.dp,
                modifier = Modifier.weight(1f).padding(start = 12.dp),
            )
        }
    }
}

/** Replaces the progress bar of a live channel: a red dot and "直播", the channel's group and the source in use. */
@Composable
fun LiveBadgeRow(group: String, sourceIndex: Int, sourceCount: Int) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(modifier = Modifier.size(8.dp).clip(CircleShape).background(Color(0xFFFF3B30)))
        Text(
            text = stringResource(Res.string.live_badge),
            color = Color.White,
            fontSize = 13.sp,
            fontWeight = FontWeight.Medium,
            modifier = Modifier.padding(start = 6.dp),
        )
        val detail = buildList {
            if (group.isNotBlank()) add(group)
            if (sourceCount > 1) add(stringResource(Res.string.live_source, sourceIndex + 1, sourceCount))
        }.joinToString(" · ")
        if (detail.isNotEmpty()) {
            Text(
                text = detail,
                color = Color.White.copy(alpha = 0.7f),
                fontSize = 12.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(start = 10.dp),
            )
        }
    }
}

/** "Exit full screen": four corner brackets pointing inwards (Miuix has no such symbol). */
@Composable
fun ExitFullScreenIcon(description: String) {
    Canvas(
        modifier = Modifier
            .size(ButtonIconSize)
            .semantics { contentDescription = description },
    ) {
        val u = size.width / 24f
        val stroke = Stroke(width = 2.2f * u, cap = StrokeCap.Round, join = StrokeJoin.Round)
        fun corner(x1: Float, y1: Float, x2: Float, y2: Float, x3: Float, y3: Float) {
            val path = Path().apply {
                moveTo(x1 * u, y1 * u)
                lineTo(x2 * u, y2 * u)
                lineTo(x3 * u, y3 * u)
            }
            drawPath(path, Color.White, style = stroke)
        }
        corner(3f, 9f, 9f, 9f, 9f, 3f)
        corner(15f, 3f, 15f, 9f, 21f, 9f)
        corner(3f, 15f, 9f, 15f, 9f, 21f)
        corner(15f, 21f, 15f, 15f, 21f, 15f)
    }
}
