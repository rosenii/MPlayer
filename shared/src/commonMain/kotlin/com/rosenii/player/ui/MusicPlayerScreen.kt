package com.rosenii.player.ui

import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.rosenii.player.resources.*
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.stringResource
import top.yukonga.miuix.kmp.nav.core.NavKey
import top.yukonga.miuix.kmp.nav.transition.navTransitionSource
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.InfiniteProgressIndicator
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.blur.Backdrop
import top.yukonga.miuix.kmp.glass.GlassIconButton
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.ChevronForward
import top.yukonga.miuix.kmp.icon.symbol.Community
import top.yukonga.miuix.kmp.icon.symbol.More
import top.yukonga.miuix.kmp.icon.symbol.Music1
import top.yukonga.miuix.kmp.icon.symbol.Pause
import top.yukonga.miuix.kmp.icon.symbol.Play
import top.yukonga.miuix.kmp.icon.symbol.PlaybackSpeed
import top.yukonga.miuix.kmp.icon.symbol.Playlist
import top.yukonga.miuix.kmp.icon.symbol.QuotationMarks
import top.yukonga.miuix.kmp.icon.symbol.Timer
import top.yukonga.miuix.kmp.icon.symbol.Translate
import top.yukonga.miuix.kmp.icon.symbol.VolumeOff
import top.yukonga.miuix.kmp.icon.symbol.VolumeUp
import top.yukonga.miuix.kmp.material.GlassColorBlendMode
import top.yukonga.miuix.kmp.material.GlassColorLayer
import top.yukonga.miuix.kmp.material.GlassDefaults
import top.yukonga.miuix.kmp.material.GlassMaterial
import top.yukonga.miuix.kmp.material.GlassShadows
import top.yukonga.miuix.kmp.material.GlassStyle
import top.yukonga.miuix.kmp.symbol.SymbolWeights
import top.yukonga.miuix.kmp.symbol.toImageVector
import top.yukonga.miuix.kmp.theme.MiuixTheme

/**
 * Main screen for audio playback, moved from the Android app to :shared so both platforms draw the exact same
 * layout and only supply player state / callbacks.
 */
private val SliderHeight = 8.dp

/**
 * Mesh-like wash behind the player: a calm base plus four large, soft radial glows in the artwork's own
 * colours that drift slowly. Dark mode is deep with coloured glows, light mode is pastel and airy.
 */
@Composable
private fun MusicBackground(
    palette: List<Color>,
    edge: List<Color>,
    /** Where the artwork ends, as a fraction of the height (portrait) or of the width (landscape). */
    coverEnd: Float,
    landscape: Boolean,
    dark: Boolean,
    flow: Boolean,
    modifier: Modifier = Modifier,
) {
    // The colours right at the artwork's edge, only nudged toward the theme, so the fade has no seam.
    val edgeTuned = remember(edge, dark) {
        edge.map { if (dark) lerp(it, Color.Black, 0.30f) else lerp(it, Color.White, 0.30f) }
    }
    val blobs = remember(palette, dark) { palette.take(4).map { tuneBlob(it, dark) } }
    val baseColor = remember(blobs, dark) {
        if (dark) lerp(blobs[0], Color.Black, 0.72f) else lerp(blobs[0], Color.White, 0.55f)
    }
    // Still gradient by default; "flowing light" lets the glows orbit quickly and wide, and breathe.
    val drift by if (flow) {
        rememberInfiniteTransition(label = "musicBackground").animateFloat(
            initialValue = 0f,
            targetValue = (2 * kotlin.math.PI).toFloat(),
            animationSpec = infiniteRepeatable(tween(7_000, easing = LinearEasing)),
            label = "musicBackgroundDrift",
        )
    } else {
        remember { mutableStateOf(0f) }
    }
    // Anchor (fraction of width / height) and phase of each glow.
    val anchors = remember {
        listOf(
            floatArrayOf(0.15f, 0.18f, 0f),
            floatArrayOf(0.92f, 0.42f, 1.6f),
            floatArrayOf(0.22f, 0.72f, 3.1f),
            floatArrayOf(0.85f, 0.95f, 4.6f),
        )
    }
    Box(
        modifier = modifier.drawBehind {
            drawRect(baseColor)
            val reach = maxOf(size.width, size.height)
            // Flowing light: smaller glows (so the screen is not one flat wash) that sweep wide Lissajous-like
            // paths at their own speeds, plus two counter-moving glows in neighbouring palette colours.
            val glows = if (flow) blobs.size + 2 else blobs.size
            for (i in 0 until glows) {
                val color = if (i >= blobs.size) blobs[(i + 1) % blobs.size] else blobs[i]
                val a = anchors[i % anchors.size]
                val cx: Float
                val cy: Float
                val radius: Float
                if (flow) {
                    val extra = i >= blobs.size
                    val dir = if (extra) -1f else 1f
                    val speedX = FlowSpeedX[i]
                    val speedY = FlowSpeedY[i]
                    val phase = a[2] + if (extra) 2.4f else 0f
                    cx = size.width * (a[0] + 0.36f * kotlin.math.sin(dir * drift * speedX + phase))
                    cy = size.height * (a[1] + 0.30f * kotlin.math.cos(dir * drift * speedY + phase * 1.3f))
                    radius = reach * (0.46f + 0.05f * (i % blobs.size)) * (1f + 0.20f * kotlin.math.sin(drift * 2f + phase))
                } else {
                    cx = size.width * a[0]
                    cy = size.height * a[1]
                    radius = reach * (0.62f + 0.06f * i)
                }
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(color.copy(alpha = if (dark) 0.85f else 0.90f), color.copy(alpha = 0f)),
                        center = Offset(cx, cy),
                        radius = radius,
                    ),
                    radius = radius,
                    center = Offset(cx, cy),
                )
            }
            // Continue the artwork: its edge colours spread out from where it ends and thin out over a wide band.
            if (coverEnd > 0.02f && edgeTuned.size >= 3) {
                val along = if (landscape) size.height else size.width
                val across = if (landscape) size.width else size.height
                val end = coverEnd * across
                val avg = lerp(lerp(edgeTuned[0], edgeTuned[1], 0.5f), edgeTuned[2], 0.34f)
                val from = (end - 0.30f * across).coerceAtLeast(0f)
                val to = end + 0.50f * across
                val mid = (end - from) / (to - from)
                val stops = arrayOf(0f to avg.copy(alpha = 0f), mid to avg.copy(alpha = 0.95f), 1f to avg.copy(alpha = 0f))
                drawRect(
                    if (landscape) Brush.horizontalGradient(colorStops = stops, startX = from, endX = to)
                    else Brush.verticalGradient(colorStops = stops, startY = from, endY = to),
                )
                edgeTuned.forEachIndexed { i, color ->
                    val pos = along * (i * 0.5f / 1f * 0.8f + 0.1f)
                    val center = if (landscape) Offset(end, pos) else Offset(pos, end)
                    val radius = along * 0.62f
                    drawCircle(
                        brush = Brush.radialGradient(
                            colors = listOf(color.copy(alpha = 0.95f), color.copy(alpha = 0f)),
                            center = center,
                            radius = radius,
                        ),
                        radius = radius,
                        center = center,
                    )
                }
            }
            // Soft scrim toward the bottom keeps the controls readable.
            drawRect(
                Brush.verticalGradient(
                    listOf(Color.Transparent, (if (dark) Color.Black else Color.White).copy(alpha = if (dark) 0.35f else 0.28f)),
                ),
            )
        },
    )
}

/** Per-glow angular speed multipliers of the flowing background (integers keep the 7 s loop seamless). */
private val FlowSpeedX = intArrayOf(1, 2, 1, 3, 2, 1).map { it.toFloat() }
private val FlowSpeedY = intArrayOf(2, 1, 3, 1, 1, 2).map { it.toFloat() }

/** Text / icon colour that reads on the tuned background. */
/**
 * The stock light glass is built for a plain page: a mid-grey tint at full strength, +0.2 brightness and
 * two strong white colour layers. On the pastel colour wash of the player that reads as milky white, so in
 * the light theme the tint is pulled darker and weaker and the white layers are thinned out.
 */
fun musicGlassStyle(dark: Boolean): GlassStyle {
    val base = AppGlass.style(dark)
    if (dark) return base
    return base.copy(
        blend = base.blend.copy(brightness = 0f, saturation = 1.5f),
        inner = base.inner.copy(tint = Color(0.45f, 0.45f, 0.45f), tintStrength = 0.3f),
        reflect = base.reflect.copy(lighten = 0.5f),
    )
}

/** Null (the default thin glass) in the dark theme; a much less white thin glass in the light theme. */
fun musicGlassMaterial(dark: Boolean, blurRadius: Dp = 20.dp): GlassMaterial? = if (dark) null else GlassMaterial(
    blurRadius = blurRadius,
    first = GlassColorLayer(Color(0x14000000), GlassColorBlendMode.PlusDarker),
    second = GlassColorLayer(Color(0x33FFFFFF), GlassColorBlendMode.SoftLight),
    third = GlassColorLayer(Color(0x1AFFFFFF), GlassColorBlendMode.HardLight),
)

fun musicOnColor(dark: Boolean): Color = if (dark) Color.White else Color(0xFF1C1C1E)

/**
 * Main screen for audio playback: artwork that fades into a colour taken from it, title / artist with
 * favourite and more buttons, a seek bar, transport controls, a volume bar and a row of extra actions.
 * Pull the artwork down (or tap the handle) to close. The queue button swaps the artwork for the play queue;
 * the lyrics button folds the artwork up into the header and shows the scrolling lyrics instead.
 *
 * All state lives in the caller; this composable only draws it. The popup menus are owned by the caller
 * too, which is why the "more" and speed buttons take the anchor modifiers of their menus.
 */
@Composable
fun MusicPlayerScreen(
    title: String,
    info: TrackInfo?,
    lyrics: LyricsState,
    /** Shifts the lyric timeline: positive shows later lines sooner. */
    lyricsOffsetMs: Long = 0L,
    effects: MusicEffects = MusicEffects(),
    isPlaying: Boolean,
    /** The song is still being resolved / buffered: the play button shows a spinner instead of its glyph. */
    loading: Boolean = false,
    /** Set while the song plays on a LAN device (音乐流转): the top label then names that device. */
    castDeviceName: String? = null,
    positionMs: Long,
    durationMs: Long,
    knownDuration: Boolean,
    dragFraction: Float?,
    onSeekDrag: (Float) -> Unit,
    onSeekFinished: () -> Unit,
    onSeekTo: (Long) -> Unit,
    onTogglePlay: () -> Unit,
    hasNext: Boolean,
    onPrevious: () -> Unit,
    onNext: () -> Unit,
    volume: Float,
    onVolumeChange: (Float) -> Unit,
    onVolumeFinished: () -> Unit,
    queueSize: Int,
    /** True while the play queue is shown in place of the artwork. */
    queueMode: Boolean,
    onQueueClick: () -> Unit,
    queue: List<QueueEntry>,
    queueIndex: Int,
    onQueueItemClick: (Int) -> Unit,
    onQueueMove: (from: Int, to: Int) -> Unit,
    onQueueRemove: (List<Int>) -> Unit,
    isFavorite: Boolean,
    onToggleFavorite: (() -> Unit)?,
    /** Download of a site song: null hides the button, the status says whether it is idle / running / saved. */
    onDownload: (() -> Unit)? = null,
    downloadStatus: DownloadState? = null,
    /** Loop / shuffle mode of the queue; shown as a three-segment pill in place of the speed button while the queue is open. */
    playMode: PlayMode,
    onPlayModeChange: (PlayMode) -> Unit,
    speedText: String,
    onSpeedClick: () -> Unit,
    speedButtonModifier: Modifier,
    speedContentModifier: Modifier,
    /** Sound quality of the song; null (standard quality) hides the quality button. */
    quality: AudioQuality? = null,
    /** Label override for a network quality level (low / standard / high / super / lossless). */
    qualityLabel: String? = null,
    /** Show the button even for standard quality (labelled "Standard"): a music-source song can switch level there. */
    qualityAlways: Boolean = false,
    onQualityClick: () -> Unit = {},
    /** Popup anchor of the quality button (the quality menu expands from its centre); applied to the button / its label. */
    qualityButtonModifier: Modifier = Modifier,
    qualityContentModifier: Modifier = Modifier,
    /** The round sleep-timer button left of the quality capsule, shown while a timer runs. */
    sleepTimerVisible: Boolean = false,
    onSleepTimerClick: () -> Unit = {},
    sleepButtonModifier: Modifier = Modifier,
    sleepContentModifier: Modifier = Modifier,
    /** The round comments button left of the quality capsule (music-source songs only); with the sleep timer shown too, the quality capsule gives way. */
    commentVisible: Boolean = false,
    onCommentClick: () -> Unit = {},
    /** The round play-mode button right of the quality capsule; the whole group is centred. */
    onModeClick: () -> Unit = {},
    modeButtonModifier: Modifier = Modifier,
    modeContentModifier: Modifier = Modifier,
    onMoreClick: () -> Unit,
    moreButtonModifier: Modifier,
    moreContentModifier: Modifier,
    /** Opens the artist's works page; null when the song has none (only music-source songs do), and the name is plain text. */
    onArtistClick: (() -> Unit)? = null,
    /** The artist page this song opens; bound as the expansion source so the page unfolds from the artist name. */
    artistSourceRoute: NavKey? = null,
    backdrop: Backdrop?,
    backdropModifier: Modifier,
    darkTheme: Boolean,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val accent = remember(info?.base, darkTheme) { tuneAccent(info?.base ?: DefaultBase, darkTheme) }
    val onColor = musicOnColor(darkTheme)
    // Secondary text and the filled part of the sliders.
    val accentLight = remember(accent, darkTheme) {
        if (darkTheme) lerp(accent, Color.White, 0.62f) else lerp(accent, Color.Black, 0.55f)
    }
    val palette = info?.palette ?: remember { variantsOf(DefaultBase) }
    // Glass follows the light / dark theme (seek bar, volume bar, buttons).
    val style = remember(darkTheme) { musicGlassStyle(darkTheme) }
    val glassMaterial = remember(darkTheme) { musicGlassMaterial(darkTheme) }
    val artist = info?.artist
    val album = info?.album
    val shownPosition = dragFraction?.let { (it * durationMs).toLong() } ?: positionMs
    var lyricsMode by remember { mutableStateOf(false) }
    // The lyrics page's translate button: shows / hides the translation and transliteration lines.
    var showTranslation by remember { mutableStateOf(true) }
    val focusProgress by animateFloatAsState(
        targetValue = if (queueMode || lyricsMode) 1f else 0f,
        animationSpec = tween(380),
        label = "musicFocusMode",
    )
    // Dragging the handle moves the whole player with the finger: down past the threshold closes it,
    // up past the threshold (artwork view only) expands the play queue; otherwise it springs back.
    val scope = rememberCoroutineScope()
    val panY = remember { Animatable(0f) }
    val density = LocalDensity.current
    val panThreshold = with(density) { 96.dp.toPx() }
    // Dragging the artwork handle: down past the threshold closes the player, up opens the queue.
    val handleDrag = Modifier.pointerInput(onClose, queueMode, lyricsMode) {
        detectVerticalDragGestures(
            onDragEnd = {
                val offset = panY.value
                when {
                    // Back in place first, then close: the page shrinks into its source as one piece, instead of
                    // the transition's opaque container flashing into the gap left above a dragged page.
                    offset > panThreshold -> scope.launch {
                        panY.animateTo(0f, tween(140))
                        onClose()
                    }
                    offset < -panThreshold && !queueMode && !lyricsMode -> {
                        scope.launch { panY.animateTo(0f) }
                        onQueueClick()
                    }
                    else -> scope.launch { panY.animateTo(0f) }
                }
            },
            onDragCancel = { scope.launch { panY.animateTo(0f) } },
        ) { change, delta ->
            change.consume()
            // Pulling up is damped: the player is already full screen.
            val next = panY.value + if (delta < 0f) delta * 0.35f else delta
            scope.launch { panY.snapTo(next.coerceIn(-panThreshold * 1.5f, Float.MAX_VALUE)) }
        }
    }
    var selecting by remember { mutableStateOf(false) }
    var selectedKeys by remember { mutableStateOf<Set<String>>(emptySet()) }
    LaunchedEffect(queueMode) {
        selecting = false
        selectedKeys = emptySet()
        if (queueMode) lyricsMode = false
    }
    val trackColor = onColor.copy(alpha = if (darkTheme) 0.22f else 0.14f)

    // In the normal layout the gaps between the blocks stretch; in queue mode the list takes the free space.
    val gap: @Composable ColumnScope.(Dp) -> Unit = { size ->
        if (queueMode) Spacer(Modifier.height(size)) else Spacer(Modifier.weight(1f))
    }

    val controls: @Composable ColumnScope.(Boolean) -> Unit = controls@{ compact ->
        if (queueMode || lyricsMode) {
            // Same handle as on the artwork: tap to close the player.
            Box(modifier = Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                Box(
                    modifier = Modifier
                        .then(handleDrag)
                        .clickable(onClick = onClose)
                        .padding(horizontal = 40.dp, vertical = 12.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .width(44.dp)
                            .height(5.dp)
                            .clip(RoundedCornerShape(50))
                            .background(onColor.copy(alpha = 0.45f)),
                    )
                }
            }
        }
        // Title, artist and the round buttons (with a small artwork while the queue or lyrics are shown).
        Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            if (queueMode || lyricsMode) {
                QueueMiniArtwork(
                    artwork = info?.artwork,
                    accent = accent,
                    modifier = Modifier
                        .size(if (lyricsMode) 56.dp else 76.dp)
                        .then(if (lyricsMode) Modifier.clickable { lyricsMode = false } else Modifier),
                )
                Spacer(Modifier.width(16.dp))
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    color = onColor,
                    fontSize = if (queueMode || lyricsMode) 20.sp else 24.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = if (queueMode || lyricsMode) 1 else 2,
                    overflow = TextOverflow.Ellipsis,
                )
                if (artist != null) {
                    val artistModifier = if (onArtistClick != null) {
                        Modifier
                            .clickable(onClick = onArtistClick)
                            .then(
                                if (artistSourceRoute != null) {
                                    Modifier.navTransitionSource(
                                        route = artistSourceRoute,
                                        cornerRadius = 10.dp,
                                        containerColor = MiuixTheme.colorScheme.surfaceContainer,
                                        sourceKey = "player-artist",
                                    )
                                } else {
                                    Modifier
                                },
                            )
                    } else {
                        Modifier
                    }
                    Text(
                        text = artist,
                        color = accentLight,
                        fontSize = if (queueMode || lyricsMode) 17.sp else 18.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = artistModifier,
                    )
                }
            }
            Spacer(Modifier.width(12.dp))
            if (onDownload != null) {
                val downloading = downloadStatus == DownloadState.Downloading
                val saved = downloadStatus == DownloadState.Done
                GlassIconButton(
                    onClick = { if (!downloading && !saved) onDownload() },
                    backdrop = backdrop,
                    size = ButtonSize,
                    style = style,
                    material = glassMaterial,
                    shadow = AppGlass.shadow(GlassShadows.Float),
            stroke = AppGlass.buttonStroke(),
            shape = AppGlass.shape((ButtonSize) / 2),
        ) {
                    Icon(
                        imageVector = DownloadIcon,
                        contentDescription = stringResource(Res.string.music_download),
                        tint = when {
                            saved -> onColor
                            downloading -> onColor.copy(alpha = 0.35f)
                            else -> onColor.copy(alpha = 0.7f)
                        },
                        modifier = Modifier.size(ButtonIconSize),
                    )
                }
                Spacer(Modifier.width(10.dp))
            }
            if (onToggleFavorite != null) {
                GlassIconButton(
                    onClick = onToggleFavorite,
                    backdrop = backdrop,
                    size = ButtonSize,
                    style = style,
                    material = glassMaterial,
                    shadow = AppGlass.shadow(GlassShadows.Float),
            stroke = AppGlass.buttonStroke(),
            shape = AppGlass.shape((ButtonSize) / 2),
        ) {
                    Icon(
                        imageVector = if (isFavorite) StarFillIcon else StarOutlineIcon,
                        contentDescription = stringResource(Res.string.manage_favorite),
                        tint = if (isFavorite) onColor else onColor.copy(alpha = 0.7f),
                        modifier = Modifier.size(ButtonIconSize),
                    )
                }
                Spacer(Modifier.width(10.dp))
            }
            ControlButton(
                icon = MiuixIcons.Symbol.More,
                description = stringResource(Res.string.player_more),
                backdrop = backdrop,
                tint = onColor,
                style = style,
                material = glassMaterial,
                modifier = moreButtonModifier,
                iconModifier = moreContentModifier,
                onClick = onMoreClick,
            )
        }
        if (album != null && !compact && !queueMode && !lyricsMode) {
            Spacer(Modifier.height(6.dp))
            Text(
                text = album,
                color = accentLight.copy(alpha = 0.75f),
                fontSize = 15.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }

        if (lyricsMode) {
            Spacer(Modifier.height(if (compact) 4.dp else 12.dp))
            LyricsPanel(
                state = lyrics,
                positionMs = shownPosition + lyricsOffsetMs,
                onSeek = { onSeekTo((it - lyricsOffsetMs).coerceAtLeast(0L)) },
                onColor = onColor,
                secondaryColor = accentLight,
                playing = isPlaying,
                showTranslation = showTranslation,
                progressiveBlur = effects.lyricsBlur && LocalProUnlocked.current,
                background = backdrop,
                // Reach the screen's left / right / bottom edges (the column pads 28dp sides + nav bar).
                bleedStart = if (compact) 8.dp else 28.dp,
                bleedEnd = 28.dp,
                bleedBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding() + if (compact) 8.dp else 12.dp,
                modifier = Modifier.fillMaxWidth().weight(1f),
            )
            return@controls
        }

        if (queueMode) {
            Spacer(Modifier.height(if (compact) 6.dp else 14.dp))
            // "Play queue" with a select / done / remove action on the right.
            Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = stringResource(Res.string.music_queue),
                    color = onColor,
                    fontSize = if (compact) 18.sp else 22.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                if (selecting && selectedKeys.isNotEmpty()) {
                    Text(
                        text = stringResource(Res.string.music_queue_remove, selectedKeys.size),
                        color = accentLight,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Medium,
                        modifier = Modifier
                            .clickable {
                                val indices = queue.indices.filter { queue[it].key in selectedKeys }
                                selectedKeys = emptySet()
                                onQueueRemove(indices)
                            }
                            .padding(horizontal = 8.dp, vertical = 6.dp),
                    )
                }
                Text(
                    text = stringResource(if (selecting) Res.string.music_queue_done else Res.string.network_select),
                    color = accentLight,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Medium,
                    modifier = Modifier
                        .clickable {
                            selecting = !selecting
                            selectedKeys = emptySet()
                        }
                        .padding(horizontal = 8.dp, vertical = 6.dp),
                )
            }
            Text(
                text = if (album != null) stringResource(Res.string.music_queue_next_from, album) else stringResource(Res.string.music_queue_up_next),
                color = accentLight.copy(alpha = 0.85f),
                fontSize = 13.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(top = 2.dp, bottom = 4.dp),
            )
            MusicQueueList(
                entries = queue,
                currentIndex = queueIndex,
                selecting = selecting,
                selected = selectedKeys,
                onItemClick = onQueueItemClick,
                onToggleSelect = { key ->
                    selectedKeys = if (key in selectedKeys) selectedKeys - key else selectedKeys + key
                },
                onMove = onQueueMove,
                titleColor = onColor,
                subColor = accentLight,
                accentColor = accentLight,
                modifier = Modifier.fillMaxWidth().weight(1f),
            )
            Spacer(Modifier.height(10.dp))
        } else {
            Spacer(Modifier.weight(1f))
        }

        // One lyric line above the seek bar (opt-in); tap to open the full lyrics.
        if (effects.miniLyrics && !queueMode && lyrics is LyricsState.Ready && lyrics.synced) {
            val at = shownPosition + lyricsOffsetMs
            val line = lyrics.lines.lastOrNull { it.timeMs <= at + 120L }
            val miniPosition = rememberSmoothPosition(at, isPlaying, lyrics.hasWords)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { lyricsMode = true }
                    .padding(bottom = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Crossfade(targetState = line, animationSpec = tween(240), modifier = Modifier.weight(1f, fill = false), label = "miniLyric") { shown ->
                    if (shown == null || shown.text.isBlank()) {
                        Text(
                            text = "♪",
                            color = onColor.copy(alpha = 0.6f),
                            fontSize = 19.sp,
                            fontWeight = FontWeight.Medium,
                            letterSpacing = 2.sp,
                            maxLines = 1,
                        )
                    } else {
                        // Word-timed lyrics fill word by word here too.
                        LyricText(
                            line = shown,
                            active = true,
                            alpha = 0.6f,
                            position = miniPosition,
                            onColor = onColor,
                            fontSize = 19.sp,
                            fontWeight = FontWeight.Medium,
                            lineHeight = 26.sp,
                            textAlign = androidx.compose.ui.text.style.TextAlign.Start,
                            maxLines = 1,
                            letterSpacing = 2.sp,
                        )
                    }
                }
                Spacer(Modifier.width(8.dp))
                Icon(
                    imageVector = MiuixIcons.Symbol.ChevronForward.toImageVector(),
                    contentDescription = stringResource(Res.string.music_lyrics),
                    tint = onColor.copy(alpha = 0.5f),
                    modifier = Modifier.size(18.dp),
                )
            }
        }
        // Seek bar with elapsed / remaining time.
        PlaybackSeekBar(positionMs, durationMs, dragFraction, knownDuration, onSeekDrag, onSeekFinished,
            backdrop, style, accentLight, trackColor)
        Spacer(Modifier.height(6.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(text = formatTime(shownPosition), color = accentLight, fontSize = 13.sp)
            Box(
                modifier = Modifier.weight(1f),
                contentAlignment = Alignment.Center,
            ) {
                if (!queueMode) {
                    // Text only, no glass circle; the same-sized box keeps the popup anchor and the tap target.
                    Box(
                        modifier = speedButtonModifier
                            .size(ButtonSize)
                            .clickable(
                                interactionSource = remember { MutableInteractionSource() },
                                indication = null,
                                onClick = onSpeedClick,
                            ),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = speedText,
                            color = onColor,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Medium,
                            modifier = speedContentModifier,
                        )
                    }
                }
            }
            Text(
                text = if (knownDuration) "-" + formatTime((durationMs - shownPosition).coerceAtLeast(0L)) else "--:--",
                color = accentLight,
                fontSize = 13.sp,
            )
        }

        this.gap(10.dp)

        // Transport: previous, play / pause, next. All glass, icons at the Demibold weight.
        // Smaller glass circles; the glyphs keep the size they had inside the old, larger circles.
        val sideSize = if (compact) 48.dp else 56.dp
        val playSize = if (compact) 58.dp else 70.dp
        val sideIconSize = if (compact) 26.dp else 31.dp
        val playIconSize = if (compact) 31.dp else 39.dp
        val symbolWeight = SymbolWeights.Demibold
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceEvenly,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            GlassIconButton(
                onClick = onPrevious,
                backdrop = backdrop,
                size = sideSize,
                style = style,
                material = glassMaterial,
                shadow = AppGlass.shadow(GlassShadows.Float),
            stroke = AppGlass.buttonStroke(),
            shape = AppGlass.shape((sideSize) / 2),
        ) {
                Icon(
                    // The "next" glyph mirrored.
                    imageVector = MiuixIcons.Symbol.PlaybackSpeed.toImageVector(weight = symbolWeight),
                    contentDescription = stringResource(Res.string.music_previous),
                    tint = onColor,
                    modifier = Modifier.size(sideIconSize).graphicsLayer(scaleX = -1f),
                )
            }
            GlassIconButton(
                onClick = onTogglePlay,
                backdrop = backdrop,
                size = playSize,
                style = style,
                material = glassMaterial,
                shadow = AppGlass.shadow(GlassShadows.Float),
            stroke = AppGlass.buttonStroke(),
            shape = AppGlass.shape((playSize) / 2),
        ) {
                if (loading) {
                    InfiniteProgressIndicator(
                        color = onColor,
                        size = playIconSize,
                        strokeWidth = 3.dp,
                        orbitingDotSize = 4.dp,
                    )
                } else {
                    Icon(
                        imageVector = (if (isPlaying) MiuixIcons.Symbol.Pause else MiuixIcons.Symbol.Play)
                            .toImageVector(weight = symbolWeight),
                        contentDescription = stringResource(if (isPlaying) Res.string.player_pause else Res.string.player_play),
                        tint = onColor,
                        modifier = Modifier.size(playIconSize),
                    )
                }
            }
            GlassIconButton(
                onClick = { if (hasNext) onNext() },
                backdrop = backdrop,
                size = sideSize,
                style = style,
                material = glassMaterial,
                shadow = AppGlass.shadow(GlassShadows.Float),
            stroke = AppGlass.buttonStroke(),
            shape = AppGlass.shape((sideSize) / 2),
        ) {
                Icon(
                    imageVector = MiuixIcons.Symbol.PlaybackSpeed.toImageVector(weight = symbolWeight),
                    contentDescription = stringResource(Res.string.music_next),
                    tint = onColor.copy(alpha = if (hasNext) 1f else 0.35f),
                    modifier = Modifier.size(sideIconSize),
                )
            }
        }

        this.gap(10.dp)

        // Volume.
        Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Icon(
                imageVector = MiuixIcons.Symbol.VolumeOff.toImageVector(),
                contentDescription = null,
                tint = accentLight,
                modifier = Modifier.size(20.dp),
            )
            GlassSlider(
                fraction = volume,
                onFractionChange = onVolumeChange,
                onFractionChangeFinished = onVolumeFinished,
                backdrop = backdrop,
                style = style,
                thickness = SliderHeight,
                draggingThickness = SliderHeight + 4.dp,
                playedColor = accentLight,
                fallbackColor = trackColor,
                modifier = Modifier.weight(1f).padding(horizontal = 12.dp),
            )
            Icon(
                imageVector = MiuixIcons.Symbol.VolumeUp.toImageVector(),
                contentDescription = stringResource(Res.string.player_volume),
                tint = accentLight,
                modifier = Modifier.size(20.dp),
            )
        }

        Spacer(Modifier.height(if (compact) 6.dp else 14.dp))

        // Extra actions: lyrics stay at the bottom left, play mode (queue open) in the middle, queue at the bottom right.
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            // Bottom-left: folds the artwork up to the header and shows the lyrics.
            GlassIconButton(
                onClick = {
                    if (queueMode) onQueueClick()
                    lyricsMode = true
                },
                backdrop = backdrop,
                size = 40.dp,
                style = style,
                material = glassMaterial,
                shadow = AppGlass.shadow(GlassShadows.Float),
            stroke = AppGlass.buttonStroke(),
            shape = AppGlass.shape((40.dp) / 2),
        ) {
                Icon(
                    imageVector = MiuixIcons.Symbol.QuotationMarks.toImageVector(),
                    contentDescription = stringResource(Res.string.music_lyrics),
                    tint = onColor.copy(alpha = 0.85f),
                    modifier = Modifier.size(22.dp),
                )
            }
            // Sleep timer + comments + play mode already fill the row: the quality capsule is hidden then.
            val showQuality = (quality != null || qualityAlways) && !(sleepTimerVisible && commentVisible)
            if (!queueMode) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (sleepTimerVisible) {
                        GlassIconButton(
                            onClick = onSleepTimerClick,
                            backdrop = backdrop,
                            size = QualityCapsuleHeight,
                            style = style,
                            material = glassMaterial,
                            shadow = AppGlass.shadow(GlassShadows.Float),
                            modifier = sleepButtonModifier,
            stroke = AppGlass.buttonStroke(),
            shape = AppGlass.shape((QualityCapsuleHeight) / 2),
        ) {
                            Icon(
                                imageVector = MiuixIcons.Symbol.Timer.toImageVector(),
                                contentDescription = stringResource(Res.string.music_sleep_timer),
                                tint = onColor,
                                modifier = sleepContentModifier.size(SleepTimerIconSize),
                            )
                        }
                    }
                    if (commentVisible) {
                        if (sleepTimerVisible) Spacer(Modifier.width(SleepTimerGap))
                        GlassIconButton(
                            onClick = onCommentClick,
                            backdrop = backdrop,
                            size = QualityCapsuleHeight,
                            style = style,
                            material = glassMaterial,
                            shadow = AppGlass.shadow(GlassShadows.Float),
            stroke = AppGlass.buttonStroke(),
            shape = AppGlass.shape((QualityCapsuleHeight) / 2),
        ) {
                            Icon(
                                imageVector = MiuixIcons.Symbol.Community.toImageVector(),
                                contentDescription = stringResource(Res.string.music_comments),
                                tint = onColor,
                                modifier = Modifier.size(SleepTimerIconSize),
                            )
                        }
                    }
                    if (showQuality) {
                        if (sleepTimerVisible || commentVisible) Spacer(Modifier.width(SleepTimerGap))
                        // Bottom-centre capsule: HQ / SQ / Hi-Res of the song (standard quality only for a switchable song).
                        // Tapping it opens the quality menu, which expands from the centre of this capsule.
                        GlassIconButton(
                            onClick = onQualityClick,
                            backdrop = backdrop,
                            size = QualityCapsuleHeight,
                            style = style,
                            material = glassMaterial,
                            shadow = AppGlass.shadow(GlassShadows.Float),
                            modifier = Modifier
                                .width(if (quality == null) 58.dp else 50.dp)
                                .height(QualityCapsuleHeight)
                                .then(qualityButtonModifier),
            stroke = AppGlass.buttonStroke(),
            shape = AppGlass.shape((QualityCapsuleHeight) / 2),
        ) {
                            QualityButtonLabel(
                                quality = quality,
                                onColor = onColor,
                                modifier = qualityContentModifier,
                                labelOverride = qualityLabel,
                            )
                        }
                    }
                    // Play mode: always there, so on its own it sits exactly in the middle.
                    if (sleepTimerVisible || commentVisible || showQuality) Spacer(Modifier.width(SleepTimerGap))
                    GlassIconButton(
                        onClick = onModeClick,
                        backdrop = backdrop,
                        size = QualityCapsuleHeight,
                        style = style,
                        material = glassMaterial,
                        shadow = AppGlass.shadow(GlassShadows.Float),
                        modifier = modeButtonModifier,
            stroke = AppGlass.buttonStroke(),
            shape = AppGlass.shape((QualityCapsuleHeight) / 2),
        ) {
                        Icon(
                            imageVector = playMode.icon,
                            contentDescription = playMode.label(),
                            tint = onColor,
                            modifier = modeContentModifier.size(SleepTimerIconSize),
                        )
                    }
                }
            }
            if (queueMode) {
                PlayModeButtons(
                    mode = playMode,
                    onModeChange = onPlayModeChange,
                    onColor = onColor,
                    activeColor = accentLight,
                    backdrop = backdrop,
                    style = style,
                    material = glassMaterial,
                )
            }
            if (queueMode) {
                // Queue is open: the button is filled with the seek bar's solid colour; tap it to go back to the artwork.
                AccentToggleButton(
                    selected = true,
                    activeColor = accentLight,
                    onClick = onQueueClick,
                    backdrop = backdrop,
                    style = style,
                    material = glassMaterial,
                    icon = MiuixIcons.Symbol.Playlist.toImageVector(),
                    contentDescription = stringResource(Res.string.music_queue),
                    idleTint = onColor,
                )
            } else {
                GlassIconButton(
                    onClick = onQueueClick,
                    backdrop = backdrop,
                    size = 40.dp,
                    style = style,
                    material = glassMaterial,
                    shadow = AppGlass.shadow(GlassShadows.Float),
            stroke = AppGlass.buttonStroke(),
            shape = AppGlass.shape((40.dp) / 2),
        ) {
                    Icon(
                        imageVector = MiuixIcons.Symbol.Playlist.toImageVector(),
                        contentDescription = stringResource(Res.string.music_queue),
                        tint = onColor.copy(alpha = if (queueSize > 1) 1f else 0.4f),
                        modifier = Modifier.size(22.dp),
                    )
                }
            }
        }
    }

    // Two layers: the artwork and colour wash are recorded as the glass backdrop, the controls sit on top
    // of them (glass buttons must not sample a layer that contains themselves).
    BoxWithConstraints(
        modifier = modifier
            .fillMaxSize()
            // Clipped: the background glows reach past the player's bounds and would smear over the page that
            // shows above it while it is dragged down. The top corners round off like a sheet during the drag.
            .graphicsLayer {
                translationY = panY.value
                clip = true
                shape = if (panY.value > 0f) RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp) else RectangleShape
            }
            .background(accent),
    ) {
        if (!splitPlayer(maxWidth, maxHeight)) {
            // The artwork is a square, but never takes more than about half of a short screen.
            // It folds away while the queue or lyrics are open and the colour wash takes the whole screen.
            val coverHeight = minOf(maxWidth, maxHeight * 0.47f) * (1f - focusProgress)
            val coverEndFraction = coverHeight / maxHeight
            Box(modifier = Modifier.fillMaxSize().then(backdropModifier)) {
                MusicBackground(
                    palette = palette,
                    edge = info?.bottomEdge ?: palette.take(3),
                    coverEnd = coverEndFraction,
                    landscape = false,
                    dark = darkTheme,
                    flow = effects.flowBackground,
                    modifier = Modifier.fillMaxSize(),
                )
                MusicCover(
                    artwork = info?.artwork,
                    accent = accent,
                    horizontalFade = false,
                    onClose = onClose,
                    dragModifier = handleDrag,
                    isPlaying = isPlaying,
                    castDeviceName = castDeviceName,
                    modifier = Modifier.fillMaxWidth().height(coverHeight).alpha(1f - focusProgress),
                )
            }
            Column(modifier = Modifier.fillMaxSize()) {
                Spacer(Modifier.height(coverHeight))
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f)
                        .then(if (queueMode || lyricsMode) Modifier.statusBarsPadding() else Modifier)
                        .navigationBarsPadding()
                        .padding(start = 28.dp, end = 28.dp, top = 12.dp, bottom = 12.dp),
                ) { controls(false) }
            }
        } else {
            // Read here: inside the Row lambda the scope's maxHeight is not reachable (DSL scope rule).
            val coverSide = playerCoverWidth(maxWidth, maxHeight) * (1f - focusProgress)
            val coverEndFraction = coverSide / maxWidth
            Box(modifier = Modifier.fillMaxSize().then(backdropModifier)) {
                MusicBackground(
                    palette = palette,
                    edge = info?.rightEdge ?: palette.take(3),
                    coverEnd = coverEndFraction,
                    landscape = true,
                    dark = darkTheme,
                    flow = effects.flowBackground,
                    modifier = Modifier.fillMaxSize(),
                )
                MusicCover(
                    artwork = info?.artwork,
                    accent = accent,
                    horizontalFade = true,
                    onClose = onClose,
                    dragModifier = handleDrag,
                    isPlaying = isPlaying,
                    castDeviceName = castDeviceName,
                    modifier = Modifier.align(Alignment.CenterStart).size(coverSide).alpha(1f - focusProgress),
                )
            }
            Row(modifier = Modifier.fillMaxSize()) {
                Spacer(Modifier.width(coverSide))
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .windowInsetsPadding(WindowInsets.systemBars)
                        .padding(start = 8.dp, end = 28.dp, top = 8.dp, bottom = 8.dp),
                ) { controls(true) }
            }
        }
        if (lyricsMode) {
            // The same bottom-left button keeps the lyrics one tap away from closing.
            GlassIconButton(
                onClick = { lyricsMode = false },
                backdrop = backdrop,
                size = 44.dp,
                style = style,
                material = glassMaterial,
                shadow = AppGlass.shadow(GlassShadows.Float),
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .navigationBarsPadding()
                    .padding(start = 28.dp, bottom = 18.dp),
            stroke = AppGlass.buttonStroke(),
            shape = AppGlass.shape((44.dp) / 2),
        ) {
                Icon(
                    imageVector = MiuixIcons.Symbol.QuotationMarks.toImageVector(),
                    contentDescription = stringResource(Res.string.music_lyrics),
                    tint = accentLight,
                    modifier = Modifier.size(24.dp),
                )
            }
            // Opposite the lyrics button: the translation toggle (dimmed while off or when the song has none).
            val hasTranslation = lyrics is LyricsState.Ready && lyrics.lines.any { it.translation != null || it.transliteration != null }
            GlassIconButton(
                onClick = {
                    if (hasTranslation) showTranslation = !showTranslation
                },
                backdrop = backdrop,
                size = 44.dp,
                style = style,
                material = glassMaterial,
                shadow = AppGlass.shadow(GlassShadows.Float),
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .navigationBarsPadding()
                    .padding(end = 28.dp, bottom = 18.dp),
            stroke = AppGlass.buttonStroke(),
            shape = AppGlass.shape((44.dp) / 2),
        ) {
                Icon(
                    imageVector = MiuixIcons.Symbol.Translate.toImageVector(),
                    contentDescription = stringResource(Res.string.music_lyrics_translation),
                    tint = accentLight.copy(alpha = if (hasTranslation && showTranslation) 1f else 0.45f),
                    modifier = Modifier.size(24.dp),
                )
            }
        }
    }
}

/**
 * Artwork (or a plain tinted placeholder) whose far edge dissolves into [accent], with the drag handle
 * and "Now playing" label on top. Dragging down by more than a few dozen dp closes the player.
 */
@Composable
private fun MusicCover(
    artwork: ImageBitmap?,
    accent: Color,
    horizontalFade: Boolean,
    onClose: () -> Unit,
    dragModifier: Modifier,
    isPlaying: Boolean,
    castDeviceName: String? = null,
    modifier: Modifier = Modifier,
) {
    Box(modifier = modifier.clipToBounds().then(dragModifier)) {
        // The artwork dissolves into the background wash behind it (mask instead of a flat colour).
        Box(
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
                .drawWithContent {
                    drawContent()
                    // Side by side, the top scrim is painted in here so it dissolves with the artwork: a band of
                    // its own stopped dead at the cover's edge and drew a line down the screen.
                    if (horizontalFade) drawRect(coverTopScrim(140.dp.toPx()))
                    drawRect(
                        brush = if (horizontalFade) {
                            // Eased, so neither end of the fade reads as an edge.
                            Brush.horizontalGradient(
                                0.40f to Color.Black,
                                0.55f to Color.Black.copy(alpha = 0.92f),
                                0.68f to Color.Black.copy(alpha = 0.70f),
                                0.80f to Color.Black.copy(alpha = 0.40f),
                                0.90f to Color.Black.copy(alpha = 0.15f),
                                0.96f to Color.Black.copy(alpha = 0.03f),
                                1f to Color.Transparent,
                            )
                        } else {
                            Brush.verticalGradient(0.5f to Color.Black, 1f to Color.Transparent)
                        },
                        blendMode = BlendMode.DstIn,
                    )
                },
        ) {
            if (artwork != null) {
                Image(
                    bitmap = artwork,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                )
            } else {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(Brush.verticalGradient(listOf(lerp(accent, Color.White, 0.25f), accent))),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = MiuixIcons.Symbol.Music1.toImageVector(),
                        contentDescription = null,
                        tint = Color.White.copy(alpha = 0.55f),
                        modifier = Modifier.size(96.dp),
                    )
                }
            }
        }
        // Keeps the status bar and handle readable on bright artwork (full width only; see above for side by side).
        if (!horizontalFade) {
            Box(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .fillMaxWidth()
                    .height(140.dp)
                    .background(coverTopScrim()),
            )
        }
        Column(
            modifier = Modifier.align(Alignment.TopCenter).statusBarsPadding().padding(top = 2.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Box(
                modifier = Modifier
                    .clickable(onClick = onClose)
                    .padding(horizontal = 40.dp, vertical = 12.dp),
            ) {
                Box(
                    modifier = Modifier
                        .width(44.dp)
                        .height(5.dp)
                        .clip(RoundedCornerShape(50))
                        .background(Color.White.copy(alpha = 0.7f)),
                )
            }
            // Only shown while the song is actually playing; paused, it fades out and the handle stays alone.
            val labelAlpha by animateFloatAsState(
                targetValue = if (isPlaying) 1f else 0f,
                animationSpec = tween(220),
                label = "nowPlayingLabel",
            )
            Text(
                text = if (castDeviceName != null) {
                    stringResource(Res.string.music_cast_playing_on, castDeviceName)
                } else {
                    stringResource(Res.string.music_now_playing)
                },
                color = Color.White,
                fontSize = 14.sp,
                fontWeight = FontWeight.Medium,
                modifier = Modifier.alpha(labelAlpha),
            )
        }
    }
}

/** Darkens the top of the artwork, fading out by [endY] (the whole drawn height when unspecified). */
private fun coverTopScrim(endY: Float = Float.POSITIVE_INFINITY): Brush =
    Brush.verticalGradient(listOf(Color.Black.copy(alpha = 0.4f), Color.Transparent), endY = endY)

/** The small cover shown beside the title while the play queue is open. */
@Composable
private fun QueueMiniArtwork(artwork: ImageBitmap?, accent: Color, modifier: Modifier = Modifier) {
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(14.dp))
            .background(Brush.verticalGradient(listOf(lerp(accent, Color.White, 0.25f), accent))),
        contentAlignment = Alignment.Center,
    ) {
        if (artwork != null) {
            Image(
                bitmap = artwork,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
        } else {
            Icon(
                imageVector = MiuixIcons.Symbol.Music1.toImageVector(),
                contentDescription = null,
                tint = Color.White.copy(alpha = 0.55f),
                modifier = Modifier.size(32.dp),
            )
        }
    }
}

/** Shuffle / in order / repeat one as three separate glass buttons; the current mode is filled with [activeColor]. */
@Composable
private fun PlayModeButtons(
    mode: PlayMode,
    onModeChange: (PlayMode) -> Unit,
    onColor: Color,
    activeColor: Color,
    backdrop: Backdrop?,
    style: GlassStyle,
    material: GlassMaterial? = null,
) {
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
        PlayMode.entries.forEach { segmentMode ->
            AccentToggleButton(
                selected = mode == segmentMode,
                activeColor = activeColor,
                onClick = { onModeChange(segmentMode) },
                backdrop = backdrop,
                style = style,
                material = material,
                icon = segmentMode.icon,
                contentDescription = segmentMode.label(),
                idleTint = onColor.copy(alpha = 0.7f),
            )
        }
    }
}

/**
 * A 40 dp round button: plain glass while idle; once selected it is filled with [activeColor] (the same solid
 * colour as the seek bar's played part) and the glyph switches to a dark or white tint that reads on it.
 */
@Composable
private fun AccentToggleButton(
    selected: Boolean,
    activeColor: Color,
    onClick: () -> Unit,
    backdrop: Backdrop?,
    style: GlassStyle,
    material: GlassMaterial?,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    contentDescription: String,
    idleTint: Color,
) {
    if (selected) {
        val onActive = if (activeColor.luminance() > 0.5f) Color(0xFF1C1C1E) else Color.White
        Box(
            modifier = Modifier
                .size(40.dp)
                .clip(CircleShape)
                .background(activeColor)
                .clickable(onClick = onClick),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = icon,
                contentDescription = contentDescription,
                tint = onActive,
                modifier = Modifier.size(22.dp),
            )
        }
    } else {
        GlassIconButton(
            onClick = onClick,
            backdrop = backdrop,
            size = 40.dp,
            style = style,
            material = material,
            shadow = AppGlass.shadow(GlassShadows.Float),
            stroke = AppGlass.buttonStroke(),
            shape = AppGlass.shape((40.dp) / 2),
        ) {
            Icon(
                imageVector = icon,
                contentDescription = contentDescription,
                tint = idleTint,
                modifier = Modifier.size(22.dp),
            )
        }
    }
}

/** Height of the bottom-centre quality capsule: just a little taller than its 12 sp label. */
val QualityCapsuleHeight = 22.dp
val SleepTimerIconSize = 14.dp
private val SleepTimerGap = 8.dp

/** Label of a sound-quality tier: "Hi-Res" for HR, the tier code for HQ / SQ, [standard] when there is no tier. */
fun qualityText(quality: AudioQuality?, standard: String): String = when (quality) {
    null -> standard
    AudioQuality.HR -> "Hi-Res"
    else -> quality.label
}

/** The text inside the bottom-centre quality button; also the anchor content the quality menu cross-fades from. */
@Composable
fun QualityButtonLabel(
    quality: AudioQuality?,
    onColor: Color,
    modifier: Modifier = Modifier,
    labelOverride: String? = null,
) {
    Text(
        text = labelOverride ?: qualityText(quality, stringResource(Res.string.music_quality_standard)),
        color = quality?.color ?: onColor.copy(alpha = 0.85f),
        fontSize = 12.sp,
        fontWeight = FontWeight.Bold,
        maxLines = 1,
        modifier = modifier,
    )
}
