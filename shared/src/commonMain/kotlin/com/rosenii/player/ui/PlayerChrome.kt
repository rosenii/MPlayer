package com.rosenii.player.ui

import androidx.compose.runtime.compositionLocalOf
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Fill
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.rosenii.player.resources.Res
import com.rosenii.player.resources.music_next
import com.rosenii.player.resources.music_previous
import com.rosenii.player.resources.player_back
import com.rosenii.player.resources.player_more
import com.rosenii.player.resources.player_pause
import com.rosenii.player.resources.player_play
import com.rosenii.player.resources.player_seek_back
import com.rosenii.player.resources.player_seek_forward
import org.jetbrains.compose.resources.stringResource
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.InfiniteProgressIndicator
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.blur.Backdrop
import top.yukonga.miuix.kmp.glass.GlassIconButton
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.Back
import top.yukonga.miuix.kmp.icon.symbol.ChevronBackward
import top.yukonga.miuix.kmp.icon.symbol.ChevronForward
import top.yukonga.miuix.kmp.icon.symbol.More
import top.yukonga.miuix.kmp.icon.symbol.Pause
import top.yukonga.miuix.kmp.icon.symbol.Play
import top.yukonga.miuix.kmp.material.GlassMaterial
import top.yukonga.miuix.kmp.material.GlassShadow
import top.yukonga.miuix.kmp.material.GlassStyle
import top.yukonga.miuix.kmp.material.GlassShadows
import top.yukonga.miuix.kmp.symbol.toImageVector
import top.yukonga.miuix.kmp.theme.MiuixTheme

/** For a platform that hides the system bars with the controls: room that stays the same while they are hidden. */
val LocalPlayerChromeInsets = compositionLocalOf<WindowInsets?> { null }

/** Player control sizes shared by the Android and iOS player screens. */
val PlayerChromeButtonSize: Dp = 40.dp
val PlayerChromeIconSize: Dp = 22.dp
val PlayerSeekButtonSize: Dp = 54.dp
val PlayerPlayButtonSize: Dp = 70.dp
val PlayerPlayIconSize: Dp = 36.dp

/** A glass icon button, or (with [solid]) the blur-free fallback that Android uses over a SurfaceView. */
@Composable
fun PlayerGlassButton(
    onClick: () -> Unit,
    backdrop: Backdrop?,
    size: Dp = PlayerChromeButtonSize,
    style: GlassStyle = AppGlass.style(true),
    modifier: Modifier = Modifier,
    material: GlassMaterial? = null,
    shadow: GlassShadow? = AppGlass.shadow(GlassShadows.Float),
    content: @Composable () -> Unit,
) {
    GlassIconButton(
        onClick = onClick,
        backdrop = backdrop,
        size = size,
        style = style,
        material = material,
        shadow = shadow,
        modifier = modifier,
        stroke = AppGlass.buttonStroke(),
        shape = AppGlass.shape(size / 2),
        content = content,
    )
}

/** A round glass button holding one Miuix symbol, matching Android's player [ControlButton]. */
@Composable
fun PlayerSymbolButton(
    icon: top.yukonga.miuix.kmp.symbol.VariableSymbol,
    description: String,
    backdrop: Backdrop?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    tint: Color = Color.White,
    style: GlassStyle = AppGlass.style(true),
    material: GlassMaterial? = null,
    size: Dp = PlayerChromeButtonSize,
    iconSize: Dp = PlayerChromeIconSize,
) {
    PlayerGlassButton(
        onClick = onClick,
        backdrop = backdrop,
        size = size,
        style = style,
        material = material,
        modifier = modifier,
    ) {
        Icon(
            imageVector = icon.toImageVector(),
            contentDescription = description,
            tint = tint,
            modifier = Modifier.size(iconSize),
        )
    }
}

/** Replay-style "10" icon: an open circular arrow with an arrowhead, mirrored for backwards. */
@Composable
fun PlayerSeekIcon(forward: Boolean, description: String) {
    Box(modifier = Modifier.size(32.dp), contentAlignment = Alignment.Center) {
        Canvas(modifier = Modifier.fillMaxSize().graphicsLayer { scaleX = if (forward) 1f else -1f }) {
            val strokeWidth = 2.dp.toPx()
            val inset = strokeWidth + 1.dp.toPx()
            val arcSize = Size(size.width - inset * 2, size.height - inset * 2)
            drawArc(
                color = Color.White,
                startAngle = -60f,
                sweepAngle = 300f,
                useCenter = false,
                topLeft = Offset(inset, inset),
                size = arcSize,
                style = Stroke(width = strokeWidth, cap = StrokeCap.Round),
            )
            val radius = arcSize.width / 2
            val center = Offset(size.width / 2, size.height / 2)
            val tip = Offset(center.x - radius * 0.5f, center.y - radius * 0.866f)
            val dir = Offset(0.866f, -0.5f)
            val normal = Offset(0.5f, 0.866f)
            val head = 4.dp.toPx()
            val path = Path().apply {
                moveTo(tip.x + dir.x * head, tip.y + dir.y * head)
                lineTo(tip.x + normal.x * head * 0.9f, tip.y + normal.y * head * 0.9f)
                lineTo(tip.x - normal.x * head * 0.9f, tip.y - normal.y * head * 0.9f)
                close()
            }
            drawPath(path, Color.White, style = Fill)
        }
        Text(text = "10", color = Color.White, fontSize = 10.sp, fontWeight = FontWeight.Bold)
    }
}

/**
 * The video player control layer of both builds: dark gradient, glass top bar, centre transport and progress
 * bar. Platform-only buttons and panels come in through the slots.
 */
@Composable
fun SharedVideoControls(
    title: String,
    isPlaying: Boolean,
    isLoading: Boolean,
    error: String?,
    positionMs: Long,
    durationMs: Long,
    knownDuration: Boolean,
    dragFraction: Float?,
    controlsVisible: Boolean,
    onScrub: (Float) -> Unit,
    onScrubFinished: () -> Unit,
    onSeekBy: (Long) -> Unit,
    onTogglePlay: () -> Unit,
    onBack: () -> Unit,
    onMore: () -> Unit,
    modifier: Modifier = Modifier,
    backdrop: Backdrop? = null,
    skipIntroLabel: String? = null,
    skipOutroLabel: String? = null,
    onSkipIntro: (() -> Unit)? = null,
    onSkipOutro: (() -> Unit)? = null,
    actions: @Composable RowScope.() -> Unit = {},
    /** Anchor modifiers for a glass menu that grows out of the More button. */
    moreModifier: Modifier = Modifier,
    moreContentModifier: Modifier = Modifier,
    /** Blur-free buttons, for a video surface the glass cannot sample (Android's SurfaceView). */
    solidButtons: Boolean = false,
    /** Replaces the plain title, e.g. with a playlist toggle and media badges. */
    titleContent: (@Composable ColumnScope.() -> Unit)? = null,
    /** Replaces both ±10 s buttons beside play / pause (previous / next item, or nothing for live). */
    sideButton: (@Composable (forward: Boolean) -> Unit)? = null,
    /** Content just above the progress bar. */
    aboveProgress: @Composable ColumnScope.() -> Unit = {},
    showProgress: Boolean = true,
    bufferedFraction: Float = 0f,
    /** Button row under the progress bar. */
    bottomActions: (@Composable RowScope.() -> Unit)? = null,
    /** Panels positioned over the whole control layer. */
    overlay: @Composable BoxScope.() -> Unit = {},
) {
    val style = AppGlass.style(true)
    AnimatedVisibility(
        visible = controlsVisible,
        enter = fadeIn(),
        exit = fadeOut(),
        modifier = modifier.fillMaxSize(),
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        0f to Color.Black.copy(alpha = 0.5f),
                        0.3f to Color.Transparent,
                        0.7f to Color.Transparent,
                        1f to Color.Black.copy(alpha = 0.55f),
                    ),
                )
                .windowInsetsPadding(LocalPlayerChromeInsets.current ?: WindowInsets.safeDrawing)
                .padding(horizontal = 16.dp, vertical = 8.dp),
        ) {
            Row(
                modifier = Modifier.align(Alignment.TopStart).fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                PlayerIconButton(solidButtons, onBack, backdrop, PlayerChromeButtonSize, style) {
                    Icon(
                        imageVector = MiuixIcons.Symbol.Back.toImageVector(),
                        contentDescription = stringResource(Res.string.player_back),
                        tint = Color.White,
                        modifier = Modifier.size(PlayerChromeIconSize),
                    )
                }
                Column(
                    modifier = Modifier.weight(1f).padding(horizontal = 12.dp),
                    verticalArrangement = Arrangement.Center,
                ) {
                    if (titleContent != null) {
                        titleContent()
                    } else {
                        Text(text = title, color = Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
                actions()
                PlayerIconButton(solidButtons, onMore, backdrop, PlayerChromeButtonSize, style, modifier = moreModifier) {
                    Icon(
                        imageVector = MiuixIcons.Symbol.More.toImageVector(),
                        contentDescription = stringResource(Res.string.player_more),
                        tint = Color.White,
                        modifier = moreContentModifier.size(PlayerChromeIconSize),
                    )
                }
            }

            Row(
                modifier = Modifier.align(Alignment.Center),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(32.dp),
            ) {
                val seekButton: @Composable (Boolean) -> Unit = sideButton ?: { forward ->
                    PlayerIconButton(
                        solid = solidButtons,
                        onClick = { onSeekBy(if (forward) 10_000L else -10_000L) },
                        backdrop = backdrop,
                        size = PlayerSeekButtonSize,
                        style = style,
                    ) {
                        PlayerSeekIcon(
                            forward = forward,
                            description = stringResource(if (forward) Res.string.player_seek_forward else Res.string.player_seek_back),
                        )
                    }
                }
                seekButton(false)
                if (isLoading) {
                    Box(modifier = Modifier.size(PlayerPlayButtonSize), contentAlignment = Alignment.Center) {
                        InfiniteProgressIndicator(color = Color.White, size = 40.dp, strokeWidth = 3.dp, orbitingDotSize = 4.dp)
                    }
                } else {
                    PlayerIconButton(solidButtons, onTogglePlay, backdrop, PlayerPlayButtonSize, style) {
                        Icon(
                            imageVector = (if (isPlaying) MiuixIcons.Symbol.Pause else MiuixIcons.Symbol.Play).toImageVector(),
                            contentDescription = stringResource(if (isPlaying) Res.string.player_pause else Res.string.player_play),
                            tint = Color.White,
                            modifier = Modifier.size(PlayerPlayIconSize),
                        )
                    }
                }
                seekButton(true)
            }

            Column(modifier = Modifier.align(Alignment.BottomCenter).fillMaxWidth()) {
                if (error != null) {
                    Text(
                        text = error,
                        color = Color(0xFFFF7676),
                        fontSize = 13.sp,
                        modifier = Modifier.padding(bottom = 6.dp),
                    )
                }
                aboveProgress()
                if (skipIntroLabel != null && onSkipIntro != null || skipOutroLabel != null && onSkipOutro != null) {
                    Row(modifier = Modifier.padding(bottom = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (skipIntroLabel != null && onSkipIntro != null) PlayerTextChip(skipIntroLabel, onSkipIntro)
                        if (skipOutroLabel != null && onSkipOutro != null) PlayerTextChip(skipOutroLabel, onSkipOutro)
                    }
                }
                if (showProgress) {
                    Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        val shown = if (dragFraction != null && knownDuration) (dragFraction * durationMs).toLong() else positionMs
                        val canSeek = knownDuration && durationMs > 0L
                        Text(text = formatTime(shown), color = Color.White, fontSize = 12.sp)
                        GlassSlider(
                            fraction = dragFraction ?: if (canSeek) positionMs.toFloat() / durationMs else 0f,
                            bufferedFraction = bufferedFraction,
                            enabled = canSeek,
                            backdrop = backdrop,
                            style = style,
                            onFractionChange = onScrub,
                            onFractionChangeFinished = onScrubFinished,
                            modifier = Modifier.weight(1f).padding(horizontal = 12.dp),
                        )
                        Text(
                            text = if (knownDuration) formatTime(durationMs) else "--:--",
                            color = Color.White,
                            fontSize = 12.sp,
                        )
                    }
                }
                if (bottomActions != null) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        content = bottomActions,
                    )
                }
            }
            overlay()
        }
    }
}

@Composable
private fun PlayerTextChip(text: String, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(50))
            .background(Color.Black.copy(alpha = 0.5f))
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 8.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(text = text, color = Color.White, fontSize = 13.sp)
    }
}

/** The three round transport buttons of the music player (previous / play-pause / next), shared by both builds. */
@Composable
fun SharedMusicTransport(
    isPlaying: Boolean,
    isLoading: Boolean,
    onPrevious: () -> Unit,
    onTogglePlay: () -> Unit,
    onNext: () -> Unit,
    modifier: Modifier = Modifier,
    backdrop: Backdrop? = null,
    tint: Color = MiuixTheme.colorScheme.onSurface,
) {
    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceEvenly,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        PlayerGlassButton(onClick = onPrevious, backdrop = backdrop, size = 44.dp) {
            Icon(
                imageVector = MiuixIcons.Symbol.ChevronBackward.toImageVector(),
                contentDescription = stringResource(Res.string.music_previous),
                tint = tint,
                modifier = Modifier.size(PlayerChromeIconSize),
            )
        }
        if (isLoading) {
            Box(modifier = Modifier.size(64.dp), contentAlignment = Alignment.Center) {
                InfiniteProgressIndicator(color = tint, size = 32.dp, strokeWidth = 3.dp, orbitingDotSize = 4.dp)
            }
        } else {
            PlayerGlassButton(onClick = onTogglePlay, backdrop = backdrop, size = 64.dp) {
                Icon(
                    imageVector = (if (isPlaying) MiuixIcons.Symbol.Pause else MiuixIcons.Symbol.Play).toImageVector(),
                    contentDescription = stringResource(if (isPlaying) Res.string.player_pause else Res.string.player_play),
                    tint = tint,
                    modifier = Modifier.size(30.dp),
                )
            }
        }
        PlayerGlassButton(onClick = onNext, backdrop = backdrop, size = 44.dp) {
            Icon(
                imageVector = MiuixIcons.Symbol.ChevronForward.toImageVector(),
                contentDescription = stringResource(Res.string.music_next),
                tint = tint,
                modifier = Modifier.size(PlayerChromeIconSize),
            )
        }
    }
}

/** Shared player button sizes (formerly defined in Android's PlayerScreen.kt). */
val ButtonSize: Dp = 40.dp
val ButtonIconSize: Dp = 22.dp

/** A glass icon button, or (with [solid]) the same button in Miuix's blur-free fallback style. */
@Composable
fun PlayerIconButton(
    solid: Boolean,
    onClick: () -> Unit,
    backdrop: Backdrop?,
    size: Dp,
    style: GlassStyle,
    modifier: Modifier = Modifier,
    material: GlassMaterial? = null,
    shadow: GlassShadow? = AppGlass.shadow(GlassShadows.Float),
    content: @Composable () -> Unit,
) {
    GlassIconButton(
        onClick = onClick,
        backdrop = if (solid) null else backdrop,
        size = size,
        style = style,
        material = material,
        shadow = shadow,
        modifier = modifier,
        content = content,
        stroke = AppGlass.buttonStroke(),
        shape = AppGlass.shape(size / 2),
    )
}

/** A round glass button holding one Miuix symbol. */
@Composable
fun ControlButton(
    icon: top.yukonga.miuix.kmp.symbol.VariableSymbol,
    description: String,
    backdrop: Backdrop?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    iconModifier: Modifier = Modifier,
    tint: Color = Color.White,
    style: GlassStyle = AppGlass.style(true),
    material: GlassMaterial? = null,
    solid: Boolean = false,
) {
    PlayerIconButton(
        solid = solid,
        onClick = onClick,
        backdrop = backdrop,
        size = ButtonSize,
        style = style,
        material = material,
        shadow = AppGlass.shadow(GlassShadows.Float),
        modifier = modifier,
    ) {
        Icon(
            imageVector = icon.toImageVector(),
            contentDescription = description,
            tint = tint,
            modifier = Modifier.size(ButtonIconSize).then(iconModifier),
        )
    }
}
