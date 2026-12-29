package com.rosenii.player.ui

import kotlinx.coroutines.launch
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.foundation.focusable
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.rosenii.player.resources.Res
import com.rosenii.player.resources.image_load_failed
import com.rosenii.player.resources.player_back
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import org.jetbrains.compose.resources.stringResource
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.InfiniteProgressIndicator
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.blur.Backdrop
import top.yukonga.miuix.kmp.blur.layerBackdrop
import top.yukonga.miuix.kmp.blur.rememberLayerBackdrop
import top.yukonga.miuix.kmp.glass.glassPanel
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.Back
import top.yukonga.miuix.kmp.material.GlassShadows
import top.yukonga.miuix.kmp.material.GlassStyle
import top.yukonga.miuix.kmp.symbol.toImageVector
import top.yukonga.miuix.kmp.theme.MiuixTheme

/** What the viewer shows: [images] (a folder's pictures) opened at [startIndex]. */
class ImageViewerRequest(val images: List<ViewerImage>, val startIndex: Int)

/** Full-screen picture viewer: swipe between pictures, pinch or double-tap to zoom, tap to show or hide the glass controls. */
@Composable
fun ImageViewerScreen(request: ImageViewerRequest, onBack: () -> Unit) {
    val images = request.images
    val pagerState = rememberPagerState(
        initialPage = request.startIndex.coerceIn(0, (images.size - 1).coerceAtLeast(0)),
        pageCount = { images.size },
    )
    var barVisible by remember { mutableStateOf(true) }
    // A mouse cannot swipe the pager, so keyboards get the arrow keys.
    val keyFocus = remember { FocusRequester() }
    val keyScope = rememberCoroutineScope()
    LaunchedEffect(Unit) { runCatching { keyFocus.requestFocus() } }
    // The glass controls blur the picture behind them, so the pager is what the backdrop records.
    val backdrop = rememberLayerBackdrop()
    val style = AppGlass.style(true)
    val capsule = AppGlass.shape(ViewerBarHeight / 2)
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
            .onPreviewKeyEvent {
                val step = when (it.key) {
                    Key.DirectionLeft -> -1
                    Key.DirectionRight -> 1
                    else -> 0
                }
                val target = pagerState.currentPage + step
                if (it.type != KeyEventType.KeyDown || step == 0 || target !in images.indices) {
                    false
                } else {
                    keyScope.launch { pagerState.animateScrollToPage(target) }
                    true
                }
            }
            .focusRequester(keyFocus)
            .focusable(),
    ) {
        HorizontalPager(
            state = pagerState,
            modifier = Modifier.fillMaxSize().layerBackdrop(backdrop),
            beyondViewportPageCount = 0,
            key = { index -> "$index|${images[index].source}" },
        ) { page ->
            ViewerPage(images[page], onTap = { barVisible = !barVisible })
        }
        if (barVisible) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .statusBarsPadding()
                    .padding(horizontal = 16.dp, vertical = 8.dp),
            ) {
                // The same glass panel as the title and the counter (a GlassIconButton draws a lighter material), so the
                // three controls look alike.
                Box(
                    modifier = Modifier
                        .align(Alignment.CenterStart)
                        .size(ViewerBarHeight)
                        .glassCapsule(backdrop, capsule, style)
                        .clip(CircleShape)
                        .clickable(onClick = onBack),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = MiuixIcons.Symbol.Back.toImageVector(),
                        contentDescription = stringResource(Res.string.player_back),
                        tint = Color.White,
                        modifier = Modifier.size(22.dp),
                    )
                }
                // Same room on both sides, so the title sits in the middle of the screen whatever the counter's width.
                val title = images.getOrNull(pagerState.currentPage)?.title.orEmpty()
                if (title.isNotEmpty()) {
                    Box(
                        modifier = Modifier
                            .align(Alignment.Center)
                            .padding(horizontal = ViewerBarSideRoom)
                            .height(ViewerBarHeight)
                            .glassCapsule(backdrop, capsule, style),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = title,
                            color = Color.White,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(horizontal = 16.dp),
                        )
                    }
                }
                if (images.size > 1) {
                    Box(
                        modifier = Modifier
                            .align(Alignment.CenterEnd)
                            .height(ViewerBarHeight)
                            .glassCapsule(backdrop, capsule, style),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = "${pagerState.currentPage + 1}/${images.size}",
                            color = Color.White,
                            maxLines = 1,
                            modifier = Modifier.padding(horizontal = 14.dp),
                        )
                    }
                }
            }
        }
    }
}

private val ViewerBarHeight = 40.dp

// Room kept free on each side of the title: the back button, or the widest "1234/9999" counter, plus gaps.
private val ViewerBarSideRoom = 96.dp

private fun Modifier.glassCapsule(
    backdrop: Backdrop?,
    shape: top.yukonga.miuix.kmp.material.GlassShape,
    style: GlassStyle,
): Modifier = this.glassPanel(
    backdrop = backdrop,
    shape = shape,
    style = style,
    shadow = AppGlass.shadow(GlassShadows.Float),
    fallback = Modifier.background(Color.White.copy(alpha = 0.16f), shape),
)

@Composable
private fun ViewerPage(image: ViewerImage, onTap: () -> Unit) {
    val loader = LocalMediaImageLoader.current
    // null while loading; failed distinguishes "could not be read" from "still loading".
    val state = produceState<Pair<ImageBitmap?, Boolean>>(
        initialValue = ArtworkMemoryCache.get(viewerCacheKey(image.source)) to false,
        image.source,
        loader,
    ) {
        if (value.first != null) return@produceState
        val bitmap = loader?.let { runCatching { it.full(image.source) }.getOrNull() }
        if (bitmap != null) ArtworkMemoryCache.put(viewerCacheKey(image.source), bitmap)
        value = bitmap to (bitmap == null)
    }
    val (bitmap, failed) = state.value
    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        when {
            bitmap != null -> ZoomableImage(bitmap, onTap)
            failed -> Text(text = stringResource(Res.string.image_load_failed), color = Color.White)
            else -> InfiniteProgressIndicator(color = Color.White)
        }
    }
}

@Composable
private fun ZoomableImage(bitmap: ImageBitmap, onTap: () -> Unit) {
    var scale by remember { mutableFloatStateOf(1f) }
    var offset by remember { mutableStateOf(Offset.Zero) }
    var box by remember { mutableStateOf(IntSize.Zero) }
    Box(
        modifier = Modifier
            .fillMaxSize()
            .onSizeChanged { box = it }
            .pointerInput(Unit) {
                detectTapGestures(
                    onTap = { onTap() },
                    onDoubleTap = {
                        if (scale > 1f) {
                            scale = 1f
                            offset = Offset.Zero
                        } else {
                            scale = 2.5f
                        }
                    },
                )
            }
            .pointerInput(Unit) {
                // Pinch (two fingers) always zooms; one finger pans only while zoomed in, so a swipe at 1x still pages.
                awaitEachGesture {
                    awaitFirstDown(requireUnconsumed = false)
                    do {
                        val event = awaitPointerEvent()
                        val pressed = event.changes.count { it.pressed }
                        if (pressed >= 2 || scale > 1f) {
                            val zoom = event.calculateZoom()
                            val pan = event.calculatePan()
                            val newScale = (scale * zoom).coerceIn(1f, 6f)
                            val maxX = box.width * (newScale - 1f) / 2f
                            val maxY = box.height * (newScale - 1f) / 2f
                            offset = if (newScale <= 1f) {
                                Offset.Zero
                            } else {
                                Offset(
                                    (offset.x + pan.x).coerceIn(-maxX, maxX),
                                    (offset.y + pan.y).coerceIn(-maxY, maxY),
                                )
                            }
                            scale = newScale
                            event.changes.forEach { if (it.positionChanged()) it.consume() }
                        }
                    } while (event.changes.any { it.pressed })
                }
            },
    ) {
        Image(
            bitmap = bitmap,
            contentDescription = null,
            contentScale = ContentScale.Fit,
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer {
                    scaleX = scale
                    scaleY = scale
                    translationX = offset.x
                    translationY = offset.y
                },
        )
    }
}

/** Pictures of network sources are fetched a few at a time, so a long folder does not open dozens of connections at once. */
private val NetworkThumbGate = Semaphore(3)

private fun isLocalImageSource(source: String): Boolean =
    source.startsWith("content://") || source.startsWith("file://") || source.startsWith("/") || source.startsWith("ph://")

private fun viewerCacheKey(source: String) = "viewer:$source"

private fun thumbCacheKey(source: String, px: Int) = "thumb:$source@$px"

/** A square thumbnail of a picture of the device's library, or of a network source's file (fetched with that source's credentials). */
@Composable
fun ImageThumb(source: String, modifier: Modifier = Modifier, px: Int = 320) {
    val loader = LocalMediaImageLoader.current
    // Smaller thumbnails for a dense grid keep many of them; each size is cached on its own.
    val cacheKey = thumbCacheKey(source, px)
    var image by remember(cacheKey, loader) { mutableStateOf(ArtworkMemoryCache.get(cacheKey)) }
    LaunchedEffect(cacheKey, loader) {
        if (image == null && loader != null) {
            val load: suspend () -> ImageBitmap? = { runCatching { loader.thumbnail(source, px) }.getOrNull() }
            val bitmap = if (isLocalImageSource(source)) load() else NetworkThumbGate.withPermit { load() }
            if (bitmap != null) {
                ArtworkMemoryCache.put(cacheKey, bitmap)
                image = bitmap
            }
        }
    }
    Box(modifier = modifier.background(MiuixTheme.colorScheme.secondaryContainer)) {
        image?.let {
            Image(
                bitmap = it,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
        }
    }
}
