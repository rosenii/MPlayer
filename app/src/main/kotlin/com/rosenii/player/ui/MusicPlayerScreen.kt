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
import androidx.compose.ui.graphics.toArgb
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
import top.yukonga.miuix.kmp.basic.Slider
import top.yukonga.miuix.kmp.basic.SliderDefaults
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.blur.Backdrop
import top.yukonga.miuix.kmp.glass.GlassIconButton
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.More
import top.yukonga.miuix.kmp.icon.symbol.PlaybackSpeed
import top.yukonga.miuix.kmp.icon.symbol.Music1
import top.yukonga.miuix.kmp.icon.symbol.Pause
import top.yukonga.miuix.kmp.icon.symbol.Play
import top.yukonga.miuix.kmp.icon.symbol.Playlist
import top.yukonga.miuix.kmp.icon.symbol.QuotationMarks
import top.yukonga.miuix.kmp.icon.symbol.VolumeOff
import top.yukonga.miuix.kmp.icon.symbol.VolumeUp
import top.yukonga.miuix.kmp.material.GlassDefaults
import top.yukonga.miuix.kmp.material.GlassShadows
import top.yukonga.miuix.kmp.symbol.SymbolWeights
import top.yukonga.miuix.kmp.symbol.toImageVector

private const val ARTWORK_PX = 1024
private val DefaultBase = Color(0xFF5E8F5A)
private val SliderHeight = 12.dp

/** Tags, artwork and the colour sampled from it for one audio file. */
@Immutable
internal class TrackInfo(
    val artist: String?,
    val album: String?,
    val artwork: ImageBitmap?,
    /** Saturation-weighted average colour of the artwork; [tuneAccent] fits it to the light / dark theme. */
    val base: Color,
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
    val base = bitmap?.let { averageOf(it) } ?: DefaultBase
    return TrackInfo(artist, album, bitmap?.asImageBitmap(), base)
}

private fun decodeSampled(bytes: ByteArray): Bitmap? {
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
    var sample = 1
    while (bounds.outWidth / (sample * 2) >= ARTWORK_PX && bounds.outHeight / (sample * 2) >= ARTWORK_PX) sample *= 2
    return BitmapFactory.decodeByteArray(bytes, 0, bytes.size, BitmapFactory.Options().apply { inSampleSize = sample })
}

/** The saturation-weighted average colour of the artwork (grey pixels count for little). */
private fun averageOf(source: Bitmap): Color = runCatching {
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
    Color(android.graphics.Color.rgb((r / total).toInt(), (g / total).toInt(), (b / total).toInt()))
}.getOrDefault(DefaultBase)

/**
 * Fits the artwork colour to the theme: bright and vivid in light mode, deep and muted in dark mode.
 * Near-grey artwork stays grey instead of picking up a random hue.
 */
private fun tuneAccent(base: Color, dark: Boolean): Color {
    val hsv = FloatArray(3)
    android.graphics.Color.colorToHSV(base.toArgb(), hsv)
    val neutral = hsv[1] < 0.1f
    if (dark) {
        hsv[1] = if (neutral) hsv[1] else (hsv[1] * 1.2f).coerceIn(0.42f, 0.85f)
        hsv[2] = 0.22f + 0.26f * hsv[2]
    } else {
        hsv[1] = if (neutral) hsv[1] else (hsv[1] * 1.3f).coerceIn(0.50f, 0.90f)
        hsv[2] = 0.70f + 0.14f * hsv[2]
    }
    return Color(android.graphics.Color.HSVToColor(hsv))
}

/** Text / icon colour that reads on the tuned background. */
internal fun musicOnColor(dark: Boolean): Color = if (dark) Color.White else Color(0xFF1C1C1E)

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
    hasNext: Boolean,
    onPrevious: () -> Unit,
    onNext: () -> Unit,
    volume: Float,
    onVolumeChange: (Float) -> Unit,
    onVolumeFinished: () -> Unit,
    queueSize: Int,
    onQueueClick: () -> Unit,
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
    // Where the colour wash ends at the bottom: deeper in dark mode, airier in light mode.
    val accentEnd = remember(accent, darkTheme) {
        if (darkTheme) lerp(accent, Color.Black, 0.40f) else lerp(accent, Color.White, 0.12f)
    }
    val isLandscape = LocalConfiguration.current.orientation == Configuration.ORIENTATION_LANDSCAPE
    val style = GlassDefaults.style(true)
    val artist = info?.artist
    val album = info?.album
    val shownPosition = dragFraction?.let { (it * durationMs).toLong() } ?: positionMs
    val sliderColors = SliderDefaults.sliderColors(
        foregroundColor = accentLight,
        backgroundColor = onColor.copy(alpha = if (darkTheme) 0.22f else 0.14f),
        thumbColor = accentLight,
    )

    val controls: @Composable ColumnScope.(Boolean) -> Unit = { compact ->
        // Title, artist and the round buttons.
        Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    color = onColor,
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
                GlassIconButton(
                    onClick = onToggleFavorite,
                    backdrop = backdrop,
                    size = ButtonSize,
                    style = style,
                    shadow = GlassShadows.Float,
                ) {
                    Icon(
                        imageVector = if (isFavorite) StarFillIcon else StarOutlineIcon,
                        contentDescription = stringResource(R.string.manage_favorite),
                        tint = if (isFavorite) onColor else onColor.copy(alpha = 0.7f),
                        modifier = Modifier.size(ButtonIconSize),
                    )
                }
                Spacer(Modifier.width(10.dp))
            }
            ControlButton(
                icon = MiuixIcons.Symbol.More,
                description = stringResource(R.string.player_more),
                backdrop = backdrop,
                tint = onColor,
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
        GlassSlider(
            fraction = dragFraction ?: if (knownDuration) (positionMs.toFloat() / durationMs).coerceIn(0f, 1f) else 0f,
            onFractionChange = onSeekDrag,
            onFractionChangeFinished = onSeekFinished,
            backdrop = backdrop,
            style = style,
            enabled = knownDuration,
            thickness = SliderHeight,
            draggingThickness = SliderHeight + 6.dp,
            playedColor = accentLight,
            bufferedColor = accentLight.copy(alpha = 0.35f),
            fallbackColor = onColor.copy(alpha = if (darkTheme) 0.22f else 0.14f),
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
                shadow = GlassShadows.Float,
            ) {
                Icon(
                    // The "next" glyph mirrored.
                    imageVector = MiuixIcons.Symbol.PlaybackSpeed.toImageVector(weight = symbolWeight),
                    contentDescription = stringResource(R.string.music_previous),
                    tint = onColor,
                    modifier = Modifier.size(sideIconSize).graphicsLayer(scaleX = -1f),
                )
            }
            GlassIconButton(
                onClick = onTogglePlay,
                backdrop = backdrop,
                size = playSize,
                style = style,
                shadow = GlassShadows.Float,
            ) {
                Icon(
                    imageVector = (if (isPlaying) MiuixIcons.Symbol.Pause else MiuixIcons.Symbol.Play)
                        .toImageVector(weight = symbolWeight),
                    contentDescription = stringResource(if (isPlaying) R.string.player_pause else R.string.player_play),
                    tint = onColor,
                    modifier = Modifier.size(playIconSize),
                )
            }
            GlassIconButton(
                onClick = { if (hasNext) onNext() },
                backdrop = backdrop,
                size = sideSize,
                style = style,
                shadow = GlassShadows.Float,
            ) {
                Icon(
                    imageVector = MiuixIcons.Symbol.PlaybackSpeed.toImageVector(weight = symbolWeight),
                    contentDescription = stringResource(R.string.music_next),
                    tint = onColor.copy(alpha = if (hasNext) 1f else 0.35f),
                    modifier = Modifier.size(sideIconSize),
                )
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

        // Extra actions. Lyrics are reserved for the next step, so they are dimmed; the queue opens the play queue sheet.
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            GlassIconButton(
                onClick = {},
                backdrop = backdrop,
                size = 40.dp,
                style = style,
                shadow = GlassShadows.Float,
            ) {
                Icon(
                    imageVector = MiuixIcons.Symbol.QuotationMarks.toImageVector(),
                    contentDescription = stringResource(R.string.music_lyrics),
                    tint = onColor.copy(alpha = 0.4f),
                    modifier = Modifier.size(22.dp),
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
                    color = onColor,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Medium,
                    modifier = speedContentModifier,
                )
            }
            GlassIconButton(
                onClick = onQueueClick,
                backdrop = backdrop,
                size = 40.dp,
                style = style,
                shadow = GlassShadows.Float,
            ) {
                Icon(
                    imageVector = MiuixIcons.Symbol.Playlist.toImageVector(),
                    contentDescription = stringResource(R.string.music_queue),
                    tint = onColor.copy(alpha = if (queueSize > 1) 1f else 0.4f),
                    modifier = Modifier.size(22.dp),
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
                        .background(Brush.verticalGradient(listOf(accent, accentEnd))),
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
