package com.rosenii.player.ui

import android.content.ContentResolver
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.media.ExifInterface
import android.net.Uri
import android.os.Build
import android.util.LruCache
import android.util.Size
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.shape.CircleShape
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.okhttp.OkHttpDataSource
import com.rosenii.player.R
import com.rosenii.player.network.NetworkDataSourceFactory
import com.rosenii.player.network.SourceCallFactory
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.InfiniteProgressIndicator
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.blur.layerBackdrop
import top.yukonga.miuix.kmp.blur.rememberLayerBackdrop
import top.yukonga.miuix.kmp.glass.glassPanel
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.Back
import top.yukonga.miuix.kmp.material.GlassDefaults
import top.yukonga.miuix.kmp.material.GlassShadows
import top.yukonga.miuix.kmp.material.GlassShape
import top.yukonga.miuix.kmp.symbol.toImageVector
import top.yukonga.miuix.kmp.theme.MiuixTheme
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.IOException

/** One picture of the viewer. [source] is a `content://` / `file://` URI of the device, or the URL of a network source's file. */
data class ViewerImage(val title: String, val source: String)

/** What the viewer shows: [images] (a folder's pictures) opened at [startIndex]. */
class ImageViewerRequest(val images: List<ViewerImage>, val startIndex: Int)

private const val MAX_DECODE_EDGE = 2560
private const val MAX_DOWNLOAD_BYTES = 64 * 1024 * 1024

private val ViewerCache = object : LruCache<String, ImageBitmap>(32 * 1024 * 1024) {
    override fun sizeOf(key: String, value: ImageBitmap): Int = value.width * value.height * 4
}

private val ThumbCache = object : LruCache<String, ImageBitmap>(24 * 1024 * 1024) {
    override fun sizeOf(key: String, value: ImageBitmap): Int = value.width * value.height * 4
}

/** Full-screen picture viewer: swipe between pictures, pinch or double-tap to zoom, tap to show or hide the glass controls. */
@Composable
fun ImageViewerScreen(request: ImageViewerRequest, onBack: () -> Unit) {
    val images = request.images
    val pagerState = rememberPagerState(
        initialPage = request.startIndex.coerceIn(0, (images.size - 1).coerceAtLeast(0)),
        pageCount = { images.size },
    )
    var barVisible by remember { mutableStateOf(true) }
    // The glass controls blur the picture behind them, so the pager is what the backdrop records.
    val backdrop = rememberLayerBackdrop()
    val style = AppGlass.style(true)
    val capsule = AppGlass.shape(ViewerBarHeight / 2)
    Box(modifier = Modifier.fillMaxSize().background(Color.Black)) {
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
                        contentDescription = stringResource(R.string.player_back),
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
    backdrop: top.yukonga.miuix.kmp.blur.Backdrop?,
    shape: GlassShape,
    style: top.yukonga.miuix.kmp.material.GlassStyle,
): Modifier = this.glassPanel(
    backdrop = backdrop,
    shape = shape,
    style = style,
    shadow = AppGlass.shadow(GlassShadows.Float),
    fallback = Modifier.background(Color.White.copy(alpha = 0.16f), shape),
)

@Composable
private fun ViewerPage(image: ViewerImage, onTap: () -> Unit) {
    val context = LocalContext.current
    // null while loading; failed distinguishes "could not be read" from "still loading".
    val state = produceState<Pair<ImageBitmap?, Boolean>>(
        initialValue = ViewerCache.get(image.source) to false,
        image.source,
    ) {
        if (value.first != null) return@produceState
        val bitmap = withContext(Dispatchers.IO) {
            runCatching { loadViewerBitmap(context, image.source) }.getOrNull()?.asImageBitmap()
        }
        if (bitmap != null) ViewerCache.put(image.source, bitmap)
        value = bitmap to (bitmap == null)
    }
    val (bitmap, failed) = state.value
    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        when {
            bitmap != null -> ZoomableImage(bitmap, onTap)
            failed -> Text(text = stringResource(R.string.image_load_failed), color = Color.White)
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

private fun isLocalSource(source: String): Boolean {
    val scheme = Uri.parse(source).scheme
    return scheme == ContentResolver.SCHEME_CONTENT || scheme == ContentResolver.SCHEME_FILE
}

/** A square thumbnail of a picture of the device's library, or of a network source's file (fetched with that source's credentials). */
@Composable
fun ImageThumb(source: String, modifier: Modifier = Modifier, px: Int = 320) {
    val context = LocalContext.current
    // Smaller thumbnails for a dense grid keep many of them in the cache; each size is cached on its own.
    val cacheKey = "$source@$px"
    var image by remember(cacheKey) { mutableStateOf(ThumbCache.get(cacheKey)) }
    LaunchedEffect(cacheKey) {
        if (image == null) {
            val load: suspend () -> androidx.compose.ui.graphics.ImageBitmap? = {
                withContext(Dispatchers.IO) {
                    runCatching { loadImageThumb(context, source, px) }.getOrNull()?.asImageBitmap()
                }
            }
            val bitmap = if (isLocalSource(source)) load() else NetworkThumbGate.withPermit { load() }
            if (bitmap != null) {
                ThumbCache.put(cacheKey, bitmap)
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

private fun loadImageThumb(context: Context, source: String, px: Int = 320): Bitmap? {
    val uri = Uri.parse(source)
    if (!isLocalSource(source)) return loadNetworkThumb(context, uri, px)
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
        runCatching { context.contentResolver.loadThumbnail(uri, Size(px, px), null) }.getOrNull()?.let { return it }
    }
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
    if (bounds.outWidth <= 0) return null
    var sample = 1
    while (minOf(bounds.outWidth, bounds.outHeight) / (sample * 2) >= px) sample *= 2
    return context.contentResolver.openInputStream(uri)?.use {
        BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = sample })
    }
}

/** Downloads the picture and decodes it down to roughly [px] on the short side, with the EXIF rotation applied. */
private fun loadNetworkThumb(context: Context, uri: Uri, px: Int): Bitmap? {
    val bytes = readNetworkBytes(context, uri)
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
    if (bounds.outWidth <= 0) return null
    var sample = 1
    while (minOf(bounds.outWidth, bounds.outHeight) / (sample * 2) >= px) sample *= 2
    val decoded = BitmapFactory.decodeByteArray(bytes, 0, bytes.size, BitmapFactory.Options().apply { inSampleSize = sample })
        ?: return null
    val degrees = runCatching {
        when (ExifInterface(ByteArrayInputStream(bytes)).getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)) {
            ExifInterface.ORIENTATION_ROTATE_90 -> 90f
            ExifInterface.ORIENTATION_ROTATE_180 -> 180f
            ExifInterface.ORIENTATION_ROTATE_270 -> 270f
            else -> 0f
        }
    }.getOrDefault(0f)
    if (degrees == 0f) return decoded
    val matrix = Matrix().apply { postRotate(degrees) }
    return Bitmap.createBitmap(decoded, 0, 0, decoded.width, decoded.height, matrix, true)
}

private fun loadViewerBitmap(context: Context, source: String): Bitmap? {
    val uri = Uri.parse(source)
    val bytes = if (uri.scheme == ContentResolver.SCHEME_CONTENT || uri.scheme == ContentResolver.SCHEME_FILE) {
        context.contentResolver.openInputStream(uri)?.use { it.readBytes() } ?: throw IOException("Cannot open $source")
    } else {
        readNetworkBytes(context, uri)
    }
    return decodeForViewer(bytes)
}

@androidx.annotation.OptIn(UnstableApi::class)
private fun readNetworkBytes(context: Context, uri: Uri): ByteArray {
    // The same data sources as playback: http(s) with the source's credentials and pinned certificate, smb://, ftp://.
    val dataSource = NetworkDataSourceFactory(
        DefaultDataSource.Factory(context, OkHttpDataSource.Factory(SourceCallFactory)),
    ).createDataSource()
    try {
        dataSource.open(DataSpec(uri))
        val out = ByteArrayOutputStream()
        val buffer = ByteArray(32 * 1024)
        while (true) {
            val n = dataSource.read(buffer, 0, buffer.size)
            if (n < 0) break
            out.write(buffer, 0, n)
            if (out.size() > MAX_DOWNLOAD_BYTES) throw IOException("Picture too large")
        }
        return out.toByteArray()
    } finally {
        runCatching { dataSource.close() }
    }
}

/** Decodes [bytes] down to at most [MAX_DECODE_EDGE] on the long side and applies the EXIF rotation. */
private fun decodeForViewer(bytes: ByteArray): Bitmap? {
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
    if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
    var sample = 1
    while (maxOf(bounds.outWidth, bounds.outHeight) / sample > MAX_DECODE_EDGE) sample *= 2
    val decoded = BitmapFactory.decodeByteArray(bytes, 0, bytes.size, BitmapFactory.Options().apply { inSampleSize = sample })
        ?: return null
    val orientation = runCatching {
        ExifInterface(ByteArrayInputStream(bytes)).getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)
    }.getOrDefault(ExifInterface.ORIENTATION_NORMAL)
    val matrix = Matrix()
    when (orientation) {
        ExifInterface.ORIENTATION_ROTATE_90 -> matrix.postRotate(90f)
        ExifInterface.ORIENTATION_ROTATE_180 -> matrix.postRotate(180f)
        ExifInterface.ORIENTATION_ROTATE_270 -> matrix.postRotate(270f)
        ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> matrix.postScale(-1f, 1f)
        ExifInterface.ORIENTATION_FLIP_VERTICAL -> matrix.postScale(1f, -1f)
        ExifInterface.ORIENTATION_TRANSPOSE -> {
            matrix.postRotate(90f)
            matrix.postScale(-1f, 1f)
        }

        ExifInterface.ORIENTATION_TRANSVERSE -> {
            matrix.postRotate(270f)
            matrix.postScale(-1f, 1f)
        }

        else -> return decoded
    }
    return runCatching { Bitmap.createBitmap(decoded, 0, 0, decoded.width, decoded.height, matrix, true) }.getOrDefault(decoded)
}
