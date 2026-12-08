package com.rosenii.player.ui

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.rosenii.player.R
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.blur.Backdrop
import top.yukonga.miuix.kmp.blur.ProgressiveBlur
import top.yukonga.miuix.kmp.blur.layerBackdrop
import top.yukonga.miuix.kmp.blur.progressiveTextureBlur
import top.yukonga.miuix.kmp.blur.rememberLayerBackdrop
import top.yukonga.miuix.kmp.material.isRuntimeShaderSupported
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.QuotationMarks
import top.yukonga.miuix.kmp.symbol.toImageVector
import kotlin.math.abs

/**
 * The scrolling lyrics under the shrunken artwork. Synced lyrics keep the current line around a third
 * of the panel and dim the neighbours; unsynced lyrics stay static. Tapping a synced line seeks there.
 */
@Composable
internal fun LyricsPanel(
    state: LyricsState,
    positionMs: Long,
    onSeek: (Long) -> Unit,
    onColor: Color,
    secondaryColor: Color,
    progressiveBlur: Boolean = true,
    /** The player's opaque background; the blur needs it underneath the (transparent) lyrics layer. */
    background: Backdrop? = null,
    /** How far the panel may grow past its slot (the parent's padding) so the blur reaches the screen edges. */
    bleedStart: Dp = 0.dp,
    bleedEnd: Dp = 0.dp,
    bleedBottom: Dp = 0.dp,
    modifier: Modifier = Modifier,
) {
    when (state) {
        LyricsState.Loading -> LyricsMessage(
            text = stringResource(R.string.music_lyrics_loading),
            onColor = onColor,
            secondaryColor = secondaryColor,
            modifier = modifier,
        )

        LyricsState.None -> LyricsMessage(
            text = stringResource(R.string.music_lyrics_empty),
            onColor = onColor,
            secondaryColor = secondaryColor,
            modifier = modifier,
        )

        is LyricsState.Ready -> {
            val currentIndex = remember(state, positionMs) {
                if (state.synced) {
                    state.lines.indexOfLast { it.timeMs <= positionMs + 120L }
                } else {
                    -1
                }
            }
            LyricsList(
                lyrics = state,
                currentIndex = currentIndex,
                onSeek = onSeek,
                onColor = onColor,
                progressiveBlur = progressiveBlur,
                background = background,
                bleedStart = bleedStart,
                bleedEnd = bleedEnd,
                bleedBottom = bleedBottom,
                modifier = modifier,
            )
        }
    }
}

@Composable
private fun LyricsMessage(
    text: String,
    onColor: Color,
    secondaryColor: Color,
    modifier: Modifier = Modifier,
) {
    Box(modifier = modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Icon(
                imageVector = MiuixIcons.Symbol.QuotationMarks.toImageVector(),
                contentDescription = null,
                tint = onColor.copy(alpha = 0.28f),
                modifier = Modifier.size(38.dp),
            )
            Spacer(Modifier.height(12.dp))
            Text(
                text = text,
                color = secondaryColor.copy(alpha = 0.9f),
                fontSize = 16.sp,
            )
        }
    }
}

@Composable
private fun LyricsList(
    lyrics: LyricsState.Ready,
    currentIndex: Int,
    onSeek: (Long) -> Unit,
    onColor: Color,
    progressiveBlur: Boolean,
    background: Backdrop?,
    bleedStart: Dp,
    bleedEnd: Dp,
    bleedBottom: Dp,
    modifier: Modifier = Modifier,
) {
    var panelCoordinates by remember { mutableStateOf<LayoutCoordinates?>(null) }
    BoxWithConstraints(
        modifier = modifier
            .bleed(bleedStart, bleedEnd, bleedBottom)
            .fillMaxSize()
            .onGloballyPositioned { panelCoordinates = it },
    ) {
        // Height of the slot the parent actually gave us; the bottom bleed is extra blur-only room.
        val viewHeight = maxHeight - bleedBottom
        val listState = rememberLazyListState()
        val density = LocalDensity.current
        // Where the current line sits, measured from the top of the viewport. It is also the list's top padding:
        // the list starts at the focus line instead of at the very top, so before the first line is reached (and
        // for lyrics that do not scroll) the first lines are not inside the blurred band above the focus line.
        val focusTop = viewHeight * 0.34f
        // Jump straight to the current line when the panel opens, animate between lines afterwards.
        var firstScroll by remember(lyrics) { mutableStateOf(true) }
        LaunchedEffect(currentIndex, lyrics) {
            if (lyrics.synced && currentIndex >= 0 && lyrics.lines.isNotEmpty()) {
                if (firstScroll) {
                    listState.scrollToItem(currentIndex)
                    firstScroll = false
                } else {
                    listState.animateScrollToItem(currentIndex)
                }
            }
        }
        // The current line sits at 34 % of the panel (the list's top padding). Above it and (past the room a two-line lyric needs)
        // below it, the lines dissolve into a progressive blur that is strongest at the panel's edges.
        val blurSupported = progressiveBlur && background != null && isRuntimeShaderSupported()
        // The blur shader turns every semi-transparent pixel it samples fully opaque (it assumes an opaque
        // backdrop), so a transparent lyrics layer came out as solid black blocks. The player's background is
        // therefore drawn under the lyrics inside the recorded layer only (never on screen), which makes the
        // layer opaque and lets the blurred bands match the real background pixel for pixel.
        val underlay: (DrawScope.() -> Unit)? = if (background != null) {
            {
                val scope = this
                val coordinates = panelCoordinates
                if (coordinates != null && coordinates.isAttached) {
                    with(background) { scope.drawBackdrop(scope, coordinates) }
                }
            }
        } else {
            null
        }
        val lyricsBackdrop = rememberLayerBackdrop(onDrawUnderlay = underlay)
        val topBand = focusTop
        val bottomBandStart = (focusTop + 112.dp).coerceAtMost(viewHeight)
        val bottomBand = maxHeight - bottomBandStart
        val topBandPx = with(density) { topBand.toPx() }
        val bottomStartPx = with(density) { bottomBandStart.toPx() }
        val listModifier = if (blurSupported) {
            // The sharp lines are cut out of both bands; the blur overlays below redraw them (blurred toward
            // the edges, pixel-sharp at the inner end). The recording sits inside the cut, so it stays whole.
            Modifier
                .fillMaxSize()
                .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
                .drawWithContent {
                    drawContent()
                    drawRect(Color.Black, Offset.Zero, Size(size.width, topBandPx), blendMode = BlendMode.DstOut)
                    drawRect(
                        Color.Black,
                        Offset(0f, bottomStartPx),
                        Size(size.width, size.height - bottomStartPx),
                        blendMode = BlendMode.DstOut,
                    )
                }
                .layerBackdrop(lyricsBackdrop)
        } else {
            Modifier.fillMaxSize()
        }
        LazyColumn(
            state = listState,
            contentPadding = PaddingValues(start = bleedStart, end = bleedEnd, top = focusTop + 4.dp, bottom = viewHeight * 0.52f),
            modifier = listModifier,
        ) {
            itemsIndexed(
                items = lyrics.lines,
                key = { index, line -> "$index-${line.timeMs}" },
            ) { index, line ->
                val active = lyrics.synced && index == currentIndex
                val distance = if (lyrics.synced && currentIndex >= 0) abs(index - currentIndex) else 0
                val targetAlpha = when {
                    !lyrics.synced -> 0.72f
                    active -> 1f
                    distance == 1 -> 0.60f
                    distance == 2 -> 0.44f
                    else -> 0.32f
                }
                val alpha by animateFloatAsState(
                    targetValue = targetAlpha,
                    animationSpec = tween(320),
                    label = "lyricsAlpha",
                )
                Text(
                    text = line.text,
                    color = onColor.copy(alpha = alpha),
                    fontSize = if (active) 27.sp else 25.sp,
                    fontWeight = if (active) FontWeight.SemiBold else FontWeight.Medium,
                    lineHeight = 37.sp,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable(enabled = lyrics.synced) { onSeek(line.timeMs) }
                        .padding(vertical = 8.dp),
                )
            }
        }
        if (blurSupported) {
            val fadePx = with(density) { TopFadeHeight.toPx() }
            Box(
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .fillMaxWidth()
                    .height(topBand)
                    // The blur is strongest right at the top edge; fade it in so no hard seam shows under the header.
                    .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
                    .drawWithContent {
                        drawContent()
                        drawRect(
                            brush = Brush.verticalGradient(0f to Color.Transparent, 1f to Color.Black, startY = 0f, endY = fadePx),
                            topLeft = Offset.Zero,
                            size = Size(size.width, fadePx),
                            blendMode = BlendMode.DstIn,
                        )
                    }
                    .progressiveTextureBlur(
                        backdrop = lyricsBackdrop,
                        shape = RectangleShape,
                        blurRadius = LyricsBlurRadius,
                        gradient = ProgressiveBlur.Top,
                    ),
            )
            if (bottomBand > 0.dp) {
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .fillMaxWidth()
                        .height(bottomBand)
                        .progressiveTextureBlur(
                            backdrop = lyricsBackdrop,
                            shape = RectangleShape,
                            blurRadius = LyricsBlurRadius,
                            gradient = ProgressiveBlur.Bottom,
                        ),
                )
            }
        }
    }
}

/** Blur radius in dp at the outer edge of the lyrics' progressive blur. */
private const val LyricsBlurRadius = 12f

/** Height of the transparent-to-opaque ramp at the top edge of the blur. */
private val TopFadeHeight = 40.dp

/** Lets a layout grow past the constraints it was given (start / end / bottom) without moving its slot. */
private fun Modifier.bleed(start: Dp, end: Dp, bottom: Dp): Modifier = layout { measurable, constraints ->
    val s = start.roundToPx()
    val e = end.roundToPx()
    val b = bottom.roundToPx()
    val width = constraints.maxWidth + s + e
    val height = constraints.maxHeight + b
    val placeable = measurable.measure(Constraints.fixed(width, height))
    layout(constraints.maxWidth, constraints.maxHeight) { placeable.place(-s, 0) }
}

