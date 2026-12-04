package com.rosenii.player.ui

import android.content.ContentResolver
import android.content.Context
import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Build
import android.util.LruCache
import android.util.Size
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.rosenii.player.R
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.IconButton
import top.yukonga.miuix.kmp.basic.Slider
import top.yukonga.miuix.kmp.basic.SliderDefaults
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.blur.Backdrop
import top.yukonga.miuix.kmp.glass.GlassIconButton
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.More
import top.yukonga.miuix.kmp.icon.symbol.Music1
import top.yukonga.miuix.kmp.icon.symbol.Pause
import top.yukonga.miuix.kmp.icon.symbol.Play
import top.yukonga.miuix.kmp.icon.symbol.Playlist
import top.yukonga.miuix.kmp.icon.symbol.QuotationMarks
import top.yukonga.miuix.kmp.icon.symbol.Starred
import top.yukonga.miuix.kmp.icon.symbol.VolumeOff
import top.yukonga.miuix.kmp.icon.symbol.VolumeUp
import top.yukonga.miuix.kmp.material.GlassDefaults
import top.yukonga.miuix.kmp.material.GlassShadows
import top.yukonga.miuix.kmp.symbol.toImageVector

private const val ARTWORK_PX = 1024
private val DefaultAccent = Color(0xFF3F5A44)
private val SliderHeight = 12.dp

/** Tags, artwork and the colour sampled from it for one audio file. */
@Immutable
internal class TrackInfo(
    val artist: String?,
    val album: String?,
    val artwork: ImageBitmap?,
    val accent: Color,
)

private val TrackInfoCache = LruCache<String, TrackInfo>(24)

/** Loads [TrackInfo] for a local audio file off the main thread; null while loading or for streams. */
@Composable
internal fun rememberTrackInfo(uri: Uri?): TrackInfo? {
    val context = LocalContext.current
    val key = uri?.toString()
    var info by remember(key) { mutableStateOf(key?.let { TrackInfoCache.get(it) }) }
    LaunchedEffect(key) {
        if (uri != null && key != null && info == null) {
            val loaded = withContext(Dispatchers.IO) { loadTrackInfo(context, uri) }
            TrackInfoCache.put(key, loaded)
            info = loaded
        }
    }
    return info
}

private fun loadTrackInfo(context: Context, uri: Uri): TrackInfo {
    var artist: String? = null
    var album: String? = null
    var bitmap: Bitmap? = null
    // Network streams have no cheap local tags; do not hit the network just to read them.
    if (uri.scheme == ContentResolver.SCHEME_CONTENT || uri.scheme == ContentResolver.SCHEME_FILE) {
        val retriever = MediaMetadataRetriever()
        try {
            retriever.setDataSource(context, uri)
            artist = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ARTIST)?.takeIf { it.isNotBlank() }
                ?: retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ALBUMARTIST)?.takeIf { it.isNotBlank() }
            album = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ALBUM)?.takeIf { it.isNotBlank() }
            bitmap = retriever.embeddedPicture?.let { decodeSampled(it) }
        } catch (_: RuntimeException) {
            // Unreadable tags: show the plain player.
        } finally {
            runCatching { retriever.release() }
        }
        if (bitmap == null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            bitmap = runCatching {
                context.contentResolver.loadThumbnail(uri, Size(ARTWORK_PX, ARTWORK_PX), null)
            }.getOrNull()
        }
    }
    val accent = bitmap?.let { accentOf(it) } ?: DefaultAccent
    return TrackInfo(artist, album, bitmap?.asImageBitmap(), accent)
}

private fun decodeSampled(bytes: ByteArray): Bitmap? {
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
    var sample = 1
    while (bounds.outWidth / (sample * 2) >= ARTWORK_PX && bounds.outHeight / (sample * 2) >= ARTWORK_PX) sample *= 2
    return BitmapFactory.decodeByteArray(bytes, 0, bytes.size, BitmapFactory.Options().apply { inSampleSize = sample })
}

/**
 * A background colour for the artwork: the saturation-weighted average colour, pushed into a
 * mid-dark range so white text and light controls stay readable on top of it.
 */
private fun accentOf(source: Bitmap): Color = runCatching {
    val soft = if (source.config == Bitmap.Config.HARDWARE) source.copy(Bitmap.Config.ARGB_8888, false) else source
    val small = Bitmap.createScaledBitmap(soft, 24, 24, true)
    val hsv = FloatArray(3)
    var r = 0.0
    var g = 0.0
    var b = 0.0
    var total = 0.0
    for (y in 0 until small.height) {
        for (x in 0 until small.width) {
            val pixel = small.getPixel(x, y)
            android.graphics.Color.colorToHSV(pixel, hsv)
            val weight = 0.15 + hsv[1] * hsv[2]
            r += android.graphics.Color.red(pixel) * weight
            g += android.graphics.Color.green(pixel) * weight
            b += android.graphics.Color.blue(pixel) * weight
            total += weight
        }
    }
    val average = android.graphics.Color.rgb((r / total).toInt(), (g / total).toInt(), (b / total).toInt())
    android.graphics.Color.colorToHSV(average, hsv)
    hsv[1] = hsv[1].coerceIn(0.45f, 0.85f)
    hsv[2] = hsv[2].coerceIn(0.38f, 0.56f)
    Color(android.graphics.Color.HSVToColor(hsv))
}.getOrDefault(DefaultAccent)

/**
 * Main screen for audio playback: artwork that fades into a colour taken from it, title / artist with
 * favourite and more buttons, a seek bar, transport controls, a volume bar and a row of extra actions.
 * Pull the artwork down (or tap the handle) to close.
 *
 * All state lives in the caller; this composable only draws it. The popup menus are owned by the caller
 * too, which is why the "more" and speed buttons take the anchor modifiers of their menus.
 */
@Composable
internal fun MusicPlayerScreen(
    title: String,
    info: TrackInfo?,
    isPlaying: Boolean,
    positionMs: Long,
    durationMs: Long,
    knownDuration: Boolean,
    dragFraction: Float?,
    onSeekDrag: (Float) -> Unit,
    onSeekFinished: () -> Unit,
    onTogglePlay: () -> Unit,
    onRewind: () -> Unit,
    onForward: () -> Unit,
    volume: Float,
    onVolumeChange: (Float) -> Unit,
    onVolumeFinished: () -> Unit,
    isFavorite: Boolean,
    onToggleFavorite: (() -> Unit)?,
    speedText: String,
    onSpeedClick: () -> Unit,
    speedButtonModifier: Modifier,
    speedContentModifier: Modifier,
    onMoreClick: () -> Unit,
    moreButtonModifier: Modifier,
    moreContentModifier: Modifier,
    backdrop: Backdrop?,
    backdropModifier: Modifier,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val accent = info?.accent ?: DefaultAccent
    val accentLight = remember(accent) { lerp(accent, Color.White, 0.62f) }
    val accentDark = remember(accent) { lerp(accent, Color.Black, 0.38f) }
    val isLandscape = LocalConfiguration.current.orientation == Configuration.ORIENTATION_LANDSCAPE
    val style = GlassDefaults.style(true)
    val artist = info?.artist
    val album = info?.album
    val shownPosition = dragFraction?.let { (it * durationMs).toLong() } ?: positionMs
    val sliderColors = SliderDefaults.sliderColors(
        foregroundColor = accentLight,
        backgroundColor = Color.White.copy(alpha = 0.22f),
        thumbColor = accentLight,
    )

    val controls: @Composable ColumnScope.(Boolean) -> Unit = { compact ->
        // Title, artist and the round buttons.
        Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    color = Color.White,
                    fontSize = 24.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                if (artist != null) {
                    Text(
                        text = artist,
                        color = accentLight,
                        fontSize = 18.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            Spacer(Modifier.width(12.dp))
            if (onToggleFavorite != null) {
                ControlButton(
                    icon = MiuixIcons.Symbol.Starred,
                    description = stringResource(R.string.manage_favorite),
                    backdrop = backdrop,
                    tint = if (isFavorite) Color.White else Color.White.copy(alpha = 0.5f),
                    onClick = onToggleFavorite,
                )
                Spacer(Modifier.width(10.dp))
            }
            ControlButton(
                icon = MiuixIcons.Symbol.More,
                description = stringResource(R.string.player_more),
                backdrop = backdrop,
                modifier = moreButtonModifier,
                iconModifier = moreContentModifier,
                onClick = onMoreClick,
            )
        }
        if (album != null && !compact) {
            Spacer(Modifier.height(6.dp))
            Text(
                text = album,
                color = accentLight.copy(alpha = 0.75f),
                fontSize = 15.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }

        Spacer(Modifier.weight(1f))

        // Seek bar with elapsed / remaining time.
        Slider(
            value = dragFraction ?: if (knownDuration) (positionMs.toFloat() / durationMs).coerceIn(0f, 1f) else 0f,
            onValueChange = onSeekDrag,
            onValueChangeFinished = onSeekFinished,
            enabled = knownDuration,
            height = SliderHeight,
            colors = sliderColors,
            modifier = Modifier.fillMaxWidth(),
        )
        Spacer(Modifier.height(6.dp))
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(text = formatTime(shownPosition), color = accentLight, fontSize = 13.sp)
            Text(
                text = if (knownDuration) "-" + formatTime((durationMs - shownPosition).coerceAtLeast(0L)) else "--:--",
                color = accentLight,
                fontSize = 13.sp,
            )
        }

        Spacer(Modifier.weight(1f))

        // Transport: back 10 s, play / pause, forward 10 s.
        val sideSize = if (compact) 56.dp else 72.dp
        val playSize = if (compact) 72.dp else 88.dp
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceEvenly,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(onClick = onRewind, minWidth = sideSize, minHeight = sideSize, cornerRadius = sideSize / 2) {
                Box(modifier = Modifier.graphicsLayer(scaleX = 1.5f, scaleY = 1.5f)) {
                    SeekIcon(forward = false, description = stringResource(R.string.player_seek_back))
                }
            }
            IconButton(onClick = onTogglePlay, minWidth = playSize, minHeight = playSize, cornerRadius = playSize / 2) {
                Icon(
                    imageVector = (if (isPlaying) MiuixIcons.Symbol.Pause else MiuixIcons.Symbol.Play).toImageVector(),
                    contentDescription = stringResource(if (isPlaying) R.string.player_pause else R.string.player_play),
                    tint = Color.White,
                    modifier = Modifier.size(playSize * 0.68f),
                )
            }
            IconButton(onClick = onForward, minWidth = sideSize, minHeight = sideSize, cornerRadius = sideSize / 2) {
                Box(modifier = Modifier.graphicsLayer(scaleX = 1.5f, scaleY = 1.5f)) {
                    SeekIcon(forward = true, description = stringResource(R.string.player_seek_forward))
                }
            }
        }

        Spacer(Modifier.weight(1f))

        // Volume.
        Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Icon(
                imageVector = MiuixIcons.Symbol.VolumeOff.toImageVector(),
                contentDescription = null,
                tint = accentLight,
                modifier = Modifier.size(20.dp),
            )
            Slider(
                value = volume,
                onValueChange = onVolumeChange,
                onValueChangeFinished = onVolumeFinished,
                height = SliderHeight,
                colors = sliderColors,
                modifier = Modifier.weight(1f).padding(horizontal = 12.dp),
            )
            Icon(
                imageVector = MiuixIcons.Symbol.VolumeUp.toImageVector(),
                contentDescription = stringResource(R.string.player_volume),
                tint = accentLight,
                modifier = Modifier.size(20.dp),
            )
        }

        Spacer(Modifier.height(if (compact) 6.dp else 14.dp))

        // Extra actions. Lyrics and the queue are reserved for the next step, so they are dimmed.
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(onClick = {}, enabled = false, minWidth = 48.dp, minHeight = 48.dp, cornerRadius = 24.dp) {
                Icon(
                    imageVector = MiuixIcons.Symbol.QuotationMarks.toImageVector(),
                    contentDescription = stringResource(R.string.music_lyrics),
                    tint = Color.White.copy(alpha = 0.4f),
                    modifier = Modifier.size(26.dp),
                )
            }
            GlassIconButton(
                onClick = onSpeedClick,
                backdrop = backdrop,
                size = 40.dp,
                style = style,
                shadow = GlassShadows.Float,
                modifier = speedButtonModifier,
            ) {
                Text(
                    text = speedText,
                    color = Color.White,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Medium,
                    modifier = speedContentModifier,
                )
            }
            IconButton(onClick = {}, enabled = false, minWidth = 48.dp, minHeight = 48.dp, cornerRadius = 24.dp) {
                Icon(
                    imageVector = MiuixIcons.Symbol.Playlist.toImageVector(),
                    contentDescription = stringResource(R.string.music_queue),
                    tint = Color.White.copy(alpha = 0.4f),
                    modifier = Modifier.size(26.dp),
                )
            }
        }
    }

    // Two layers: the artwork and colour wash are recorded as the glass backdrop, the controls sit on top
    // of them (glass buttons must not sample a layer that contains themselves).
    BoxWithConstraints(modifier = modifier.fillMaxSize().background(accent)) {
        if (!isLandscape) {
            // The artwork is a square, but never takes more than about half of a short screen.
            val coverHeight = minOf(maxWidth, maxHeight * 0.47f)
            Column(modifier = Modifier.fillMaxSize().then(backdropModifier)) {
                MusicCover(
                    artwork = info?.artwork,
                    accent = accent,
                    horizontalFade = false,
                    onClose = onClose,
                    modifier = Modifier.fillMaxWidth().height(coverHeight),
                )
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f)
                        .background(Brush.verticalGradient(listOf(accent, accentDark))),
                )
            }
            Column(modifier = Modifier.fillMaxSize()) {
                Spacer(Modifier.height(coverHeight))
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f)
                        .navigationBarsPadding()
                        .padding(start = 28.dp, end = 28.dp, top = 12.dp, bottom = 12.dp),
                ) { controls(false) }
            }
        } else {
            // Read here: inside the Row lambda the scope's maxHeight is not reachable (DSL scope rule).
            val coverSide = maxHeight
            Row(modifier = Modifier.fillMaxSize().then(backdropModifier)) {
                MusicCover(
                    artwork = info?.artwork,
                    accent = accent,
                    horizontalFade = true,
                    onClose = onClose,
                    modifier = Modifier.fillMaxHeight().aspectRatio(1f),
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
    modifier: Modifier = Modifier,
) {
    val closeThreshold = with(LocalDensity.current) { 96.dp.toPx() }
    Box(
        modifier = modifier.pointerInput(onClose) {
            var total = 0f
            detectVerticalDragGestures(
                onDragStart = { total = 0f },
                onDragEnd = { if (total > closeThreshold) onClose() },
                onDragCancel = { total = 0f },
            ) { _, delta -> total += delta }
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
        // Fade into the colour of the controls area.
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    if (horizontalFade) {
                        Brush.horizontalGradient(0.6f to Color.Transparent, 1f to accent)
                    } else {
                        Brush.verticalGradient(0.55f to Color.Transparent, 1f to accent)
                    },
                ),
        )
        // Keeps the status bar and handle readable on bright artwork.
        Box(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .fillMaxWidth()
                .height(140.dp)
                .background(Brush.verticalGradient(listOf(Color.Black.copy(alpha = 0.4f), Color.Transparent))),
        )
        Column(
            modifier = Modifier.align(Alignment.TopCenter).statusBarsPadding().padding(top = 2.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Box(
                modifier = Modifier
                    .clickable(onClick = onClose)
                    .padding(horizontal = 32.dp, vertical = 8.dp),
            ) {
                Box(
                    modifier = Modifier
                        .width(44.dp)
                        .height(5.dp)
                        .clip(RoundedCornerShape(50))
                        .background(Color.White.copy(alpha = 0.7f)),
                )
            }
            Text(
                text = stringResource(R.string.music_now_playing),
                color = Color.White,
                fontSize = 14.sp,
                fontWeight = FontWeight.Medium,
            )
        }
    }
}
