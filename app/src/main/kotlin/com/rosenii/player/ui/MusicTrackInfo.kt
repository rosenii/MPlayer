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
import androidx.activity.compose.BackHandler
import androidx.navigationevent.DirectNavigationEventInput
import androidx.navigationevent.NavigationEvent
import androidx.navigationevent.compose.LocalNavigationEventDispatcherOwner
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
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
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerInputChange
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import android.widget.Toast
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.rosenii.player.R
import com.rosenii.player.network.NetSongMeta
import com.rosenii.player.network.SearchSongInfo
import com.rosenii.player.network.FetchedSongMeta
import com.rosenii.player.network.SearchSongs
import com.rosenii.player.network.SongDownloader
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.InfiniteProgressIndicator
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.blur.Backdrop
import top.yukonga.miuix.kmp.glass.GlassIconButton
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.ChevronForward
import top.yukonga.miuix.kmp.icon.symbol.Community
import top.yukonga.miuix.kmp.icon.symbol.More
import top.yukonga.miuix.kmp.icon.symbol.PlaybackSpeed
import top.yukonga.miuix.kmp.icon.symbol.Timer
import top.yukonga.miuix.kmp.icon.symbol.Music1
import top.yukonga.miuix.kmp.icon.symbol.Pause
import top.yukonga.miuix.kmp.icon.symbol.Play
import top.yukonga.miuix.kmp.icon.symbol.Playlist
import top.yukonga.miuix.kmp.icon.symbol.QuotationMarks
import top.yukonga.miuix.kmp.icon.symbol.Translate
import top.yukonga.miuix.kmp.icon.symbol.VolumeOff
import top.yukonga.miuix.kmp.icon.symbol.VolumeUp
import top.yukonga.miuix.kmp.material.GlassDefaults
import top.yukonga.miuix.kmp.material.GlassShadows
import top.yukonga.miuix.kmp.material.GlassStyle
import top.yukonga.miuix.kmp.material.GlassMaterial
import top.yukonga.miuix.kmp.material.GlassColorLayer
import top.yukonga.miuix.kmp.material.GlassColorBlendMode
import top.yukonga.miuix.kmp.symbol.SymbolWeights
import top.yukonga.miuix.kmp.symbol.toImageVector

private const val ARTWORK_PX = 1024

private val TrackInfoCache = LruCache<String, TrackInfo>(24)

/**
 * Loads [TrackInfo] for a local audio file off the main thread; null while loading or for streams. A song streamed
 * from the network ([remote], see [SearchSongs]) gets its artist and its cover from what the search found, the
 * cover being downloaded (or asked of the song's plugin) here. Keyed by the song, not the stream address.
 */
@Composable
internal fun rememberTrackInfo(uri: Uri?, remote: SearchSongInfo? = null): TrackInfo? {
    val context = LocalContext.current
    val songKey = remote?.let { "net:${it.siteKey}:${it.itemId}" } ?: uri?.toString()
    // Changes when "Get cover & lyrics" stored something: the cover (and the colours taken from it) are loaded again.
    val fetched = FetchedSongMeta.version
    val key = songKey?.let { "$it#$fetched" }
    var info by remember(key) { mutableStateOf(key?.let { TrackInfoCache.get(it) }) }
    LaunchedEffect(key) {
        if (uri != null && key != null && info == null) {
            val cover = if (remote != null) NetSongMeta.coverBytes(context, remote) else null
            val loaded = withContext(Dispatchers.IO) { loadTrackInfo(context, uri, remote, cover) }
            // A song whose cover could not be fetched (offline, a slow host) is not remembered: opening it again retries.
            if (remote == null || loaded.artwork != null) TrackInfoCache.put(key, loaded)
            info = loaded
        }
    }
    return info
}

private fun loadTrackInfo(context: Context, uri: Uri, remote: SearchSongInfo? = null, remoteCover: ByteArray? = null): TrackInfo {
    var artist: String? = null
    var album: String? = null
    var albumArtist: String? = null
    var composer: String? = null
    var lyricist: String? = null
    var date: String? = null
    var genre: String? = null
    var bitmap: Bitmap? = null
    // Network streams have no cheap local tags; do not hit the network just to read them. A song of a music
    // source brings what its search result knew: the artist, and the cover (downloaded by the caller).
    if (remote != null) {
        artist = remote.artist?.takeIf { it.isNotBlank() }
        bitmap = remoteCover?.let { runCatching { decodeSampled(it) }.getOrNull() }
    }
    if (uri.scheme == ContentResolver.SCHEME_CONTENT || uri.scheme == ContentResolver.SCHEME_FILE) {
        val retriever = MediaMetadataRetriever()
        try {
            retriever.setDataSource(context, uri)
            artist = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ARTIST)?.takeIf { it.isNotBlank() }
                ?: retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ALBUMARTIST)?.takeIf { it.isNotBlank() }
            album = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ALBUM)?.takeIf { it.isNotBlank() }
            fun tag(key: Int) = retriever.extractMetadata(key)?.trim()?.takeIf { it.isNotEmpty() }
            albumArtist = tag(MediaMetadataRetriever.METADATA_KEY_ALBUMARTIST)
            composer = tag(MediaMetadataRetriever.METADATA_KEY_COMPOSER)
            lyricist = tag(MediaMetadataRetriever.METADATA_KEY_WRITER)
            date = tag(MediaMetadataRetriever.METADATA_KEY_DATE) ?: tag(MediaMetadataRetriever.METADATA_KEY_YEAR)
            genre = tag(MediaMetadataRetriever.METADATA_KEY_GENRE)
            bitmap = retriever.embeddedPicture?.let { decodeSampled(it) }
        } catch (_: RuntimeException) {
            // Unreadable tags: show the plain player.
        } finally {
            runCatching { retriever.release() }
        }
        // A cover found on the network ("Get cover & lyrics") stands in for a missing embedded one.
        if (bitmap == null && remote == null) {
            bitmap = FetchedSongMeta.readCover(context, FetchedSongMeta.keyOfLocal(uri))?.let { runCatching { decodeSampled(it) }.getOrNull() }
        }
        if (bitmap == null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            bitmap = runCatching {
                context.contentResolver.loadThumbnail(uri, Size(ARTWORK_PX, ARTWORK_PX), null)
            }.getOrNull()
        }
    }
    val base = bitmap?.let { averageOf(it) } ?: DefaultBase
    val palette = bitmap?.let { paletteOf(it, base) } ?: variantsOf(base)
    val bottomEdge = bitmap?.let { edgeColors(it, bottom = true) } ?: palette.take(3)
    val rightEdge = bitmap?.let { edgeColors(it, bottom = false) } ?: palette.take(3)
    return TrackInfo(artist, album, bitmap?.asImageBitmap(), base, palette, bottomEdge, rightEdge, albumArtist, composer, lyricist, date, genre)
}

/** Plain average of the outer quarter of one edge in three parts: bottom → left / middle / right, right → top / middle / bottom. */
private fun edgeColors(source: Bitmap, bottom: Boolean): List<Color> = runCatching {
    val soft = if (source.config == Bitmap.Config.HARDWARE) source.copy(Bitmap.Config.ARGB_8888, false) else source
    val n = 24
    val small = Bitmap.createScaledBitmap(soft, n, n, true)
    val strip = n / 4
    List(3) { part ->
        val from = part * n / 3
        val to = (part + 1) * n / 3
        var r = 0L
        var g = 0L
        var b = 0L
        var count = 0
        for (along in from until to) {
            for (depth in 0 until strip) {
                val x = if (bottom) along else n - 1 - depth
                val y = if (bottom) n - 1 - depth else along
                val pixel = small.getPixel(x, y)
                r += android.graphics.Color.red(pixel)
                g += android.graphics.Color.green(pixel)
                b += android.graphics.Color.blue(pixel)
                count++
            }
        }
        Color(android.graphics.Color.rgb((r / count).toInt(), (g / count).toInt(), (b / count).toInt()))
    }
}.getOrElse { listOf(DefaultBase, DefaultBase, DefaultBase) }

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

/** Up to four dominant, distinct hues of the artwork (12 hue buckets weighted by saturation and brightness). */
private fun paletteOf(source: Bitmap, base: Color): List<Color> = runCatching {
    val soft = if (source.config == Bitmap.Config.HARDWARE) source.copy(Bitmap.Config.ARGB_8888, false) else source
    val small = Bitmap.createScaledBitmap(soft, 32, 32, true)
    val hsv = FloatArray(3)
    val weight = DoubleArray(12)
    val sums = Array(12) { DoubleArray(3) }
    for (y in 0 until small.height) {
        for (x in 0 until small.width) {
            val pixel = small.getPixel(x, y)
            android.graphics.Color.colorToHSV(pixel, hsv)
            if (hsv[1] < 0.18f || hsv[2] < 0.18f) continue
            val bucket = ((hsv[0] / 30f).toInt()).coerceIn(0, 11)
            val w = (hsv[1] * hsv[2]).toDouble()
            weight[bucket] += w
            sums[bucket][0] += android.graphics.Color.red(pixel) * w
            sums[bucket][1] += android.graphics.Color.green(pixel) * w
            sums[bucket][2] += android.graphics.Color.blue(pixel) * w
        }
    }
    val top = weight.indices.sortedByDescending { weight[it] }.filter { weight[it] > 0.0 }
    val best = top.firstOrNull()?.let { weight[it] } ?: 0.0
    val picked = top.filter { weight[it] >= best * 0.12 }.take(4).map { i ->
        Color(
            android.graphics.Color.rgb(
                (sums[i][0] / weight[i]).toInt(),
                (sums[i][1] / weight[i]).toInt(),
                (sums[i][2] / weight[i]).toInt(),
            ),
        )
    }
    if (picked.size >= 4) {
        picked
    } else {
        // Fill up with relatives of the first colour so there are always four blobs.
        picked + variantsOf(picked.firstOrNull() ?: base).drop(picked.size.coerceAtLeast(1)).take(4 - picked.size)
    }
}.getOrElse { variantsOf(base) }
