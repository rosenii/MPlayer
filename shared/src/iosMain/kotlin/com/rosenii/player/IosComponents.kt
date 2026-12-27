package com.rosenii.player

import com.rosenii.player.ui.decodeArtwork
import com.rosenii.player.player.PlayerItem
import com.rosenii.player.network.SongMetaKeys
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.Canvas
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.getValue
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.computedStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.rosenii.player.library.MediaEntry
import com.rosenii.player.library.MediaStorage
import com.rosenii.player.resources.Res
import com.rosenii.player.resources.media_type_music
import com.rosenii.player.resources.media_type_video
import com.rosenii.player.resources.player_back
import com.rosenii.player.ui.AppGlass
import com.rosenii.player.ui.MediaArtworkLoader
import com.rosenii.player.ui.ShellHost
import com.rosenii.player.ui.formatDuration
import com.rosenii.player.library.formatFileSize
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.withContext
import org.jetbrains.compose.resources.stringResource
import platform.Foundation.NSURL
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.MiuixScrollBehavior
import top.yukonga.miuix.kmp.basic.Scaffold
import top.yukonga.miuix.kmp.basic.ScrollBehavior
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.blur.Backdrop
import top.yukonga.miuix.kmp.blur.layerBackdrop
import top.yukonga.miuix.kmp.blur.rememberLayerBackdrop
import top.yukonga.miuix.kmp.glass.GlassIconButton
import top.yukonga.miuix.kmp.glass.GlassTopAppBar
import top.yukonga.miuix.kmp.material.isRuntimeShaderSupported
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.Back
import top.yukonga.miuix.kmp.symbol.toImageVector
import top.yukonga.miuix.kmp.theme.MiuixTheme

/** A pushed page with the glass top bar and a back button; the content receives the shared list state and backdrop. */
@Composable
fun IosSubPage(
    title: String,
    onBack: () -> Unit,
    actions: @Composable RowScope.() -> Unit = {},
    content: @Composable (PaddingValues, Backdrop, LazyListState, ScrollBehavior) -> Unit,
) {
    val isDark = MiuixTheme.colorScheme.background.luminance() < 0.5f
    val style = AppGlass.style(isDark)
    val blurEnabled = isRuntimeShaderSupported()
    val backdrop = rememberLayerBackdrop()
    val listState = rememberLazyListState()
    val scrollBehavior = MiuixScrollBehavior()
    val contentUnderTopBar = remember(listState, scrollBehavior) {
        computedStateOf { listState.canScrollBackward || scrollBehavior.state.overscrollOffset < -1f }
    }
    ShellHost(modifier = Modifier.fillMaxSize()) {
        Scaffold(
            modifier = Modifier.fillMaxSize(),
            topBar = {
                GlassTopAppBar(
                    title = title,
                    isContentScrolled = contentUnderTopBar.value,
                    backdrop = backdrop,
                    scrollBehavior = scrollBehavior,
                    progressiveBlur = blurEnabled,
                    style = style,
                    material = AppGlass.buttonMaterial(),
                    stroke = AppGlass.buttonStroke(),
                    buttonShadow = AppGlass.buttonShadow(),
                    buttonShape = AppGlass.buttonShape(),
                    navigationIcon = {
                        GlassIconButton(onClick = onBack) {
                            Icon(
                                imageVector = MiuixIcons.Symbol.Back.toImageVector(),
                                contentDescription = stringResource(Res.string.player_back),
                                tint = MiuixTheme.colorScheme.onSurface,
                                modifier = Modifier.size(28.dp),
                            )
                        }
                    },
                    actions = actions,
                )
            },
        ) { innerPadding ->
            Box(modifier = Modifier.fillMaxSize().layerBackdrop(backdrop)) {
                Box(modifier = Modifier.fillMaxSize().background(MiuixTheme.colorScheme.surface)) {
                    content(innerPadding, backdrop, listState, scrollBehavior)
                }
            }
        }
    }
}

/** One media row used by Home, the library, favorites, history and playlists. */
@Composable
fun IosMediaRow(
    media: MediaEntry,
    summary: String,
    favorite: Boolean,
    onPlay: () -> Unit,
    onToggleFavorite: (() -> Unit)? = null,
    onMore: (() -> Unit)? = null,
    moreLabel: String = "⋯",
) {
    com.rosenii.player.ui.MediaRowCard(
        entry = media, description = summary, onClick = onPlay, onLongClick = onMore,
        trailing = { modifier ->
            Row(modifier = modifier, verticalAlignment = Alignment.CenterVertically) {
                if (onToggleFavorite != null) TextButton(
                    text = if (favorite) "♥" else "♡", onClick = onToggleFavorite, modifier = Modifier.size(40.dp),
                )
                if (onMore != null) TextButton(text = moreLabel, onClick = onMore, modifier = Modifier.size(40.dp))
            }
        },
    )
}

/** Type, artist/album or folder, duration and size in one line. */
@Composable
fun mediaSummary(media: MediaEntry, includePosition: Long? = null): String {
    val type = stringResource(if (media.isVideo) Res.string.media_type_video else Res.string.media_type_music)
    return buildString {
        append(type)
        if (!media.isVideo) {
            media.artist?.takeIf { it.isNotBlank() }?.let { append(" · ").append(it) }
            media.album?.takeIf { it.isNotBlank() }?.let { append(" · ").append(it) }
        } else {
            if (media.folderPath.isNotEmpty()) append(" · ").append(media.folderPath)
        }
        if (includePosition != null) {
            if (includePosition > 0L && media.durationMs > 0L) {
                append(" · ").append(formatDuration(includePosition)).append(" / ").append(formatDuration(media.durationMs))
            } else if (media.durationMs > 0L) {
                append(" · ").append(formatDuration(media.durationMs))
            }
        } else {
            if (media.durationMs > 0L) append(" · ").append(formatDuration(media.durationMs))
            append(" · ").append(formatFileSize(media.sizeBytes))
        }
    }
}

/** A compact section hint inside a page. */
@Composable
fun IosHint(text: String, modifier: Modifier = Modifier) {
    Text(
        text = text,
        color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
        fontSize = 13.sp,
        modifier = modifier.fillMaxWidth().padding(horizontal = com.rosenii.player.ui.PageHorizontalPadding).padding(vertical = 8.dp),
    )
}

/** A cover that is not a file or a link: one fetched online and stored for a song. */
internal const val SONG_META_COVER = "songmeta:"

/** Where the bars and the play queue find a song's cover. */
internal val PlayerItem.iosCoverUri: String?
    get() = artworkUrl?.takeIf { it.isNotBlank() } ?: localPath ?: songMetaKey?.let { SONG_META_COVER + it }

/**
 * iOS implementation of the shared [MediaArtworkLoader]. The cover is decoded and drawn by Compose: a UIKitView
 * stays behind the glass layers, ignores transforms and takes the touches of the button it sits on.
 */
object IosMediaArtworkLoader : MediaArtworkLoader {
    private const val MAX_EDGE = 384
    private const val MAX_ENTRIES = 64
    private const val MAX_DOWNLOAD_BYTES = 8_388_608UL

    /** Follows [IosAppState.songMetaVersion], so a cover fetched later replaces the placeholder. */
    var version by mutableStateOf(0)

    // Main thread only.
    private val memory = LinkedHashMap<String, ImageBitmap>()

    override fun cacheKey(uri: String?, isVideo: Boolean): Any? = "$uri#$version"

    override fun cached(uri: String, isVideo: Boolean): Any? = memory[uri]

    override suspend fun load(uri: String, isVideo: Boolean): Any? {
        val address = if (uri.startsWith("//")) "https:$uri" else uri
        val data = if (address.startsWith("http://", ignoreCase = true) || address.startsWith("https://", ignoreCase = true)) {
            val downloaded = try {
                val response = iosHttp(address, timeoutSeconds = 20.0, decodeText = false)
                response.data?.takeIf { response.status in 200..299 && it.length <= MAX_DOWNLOAD_BYTES }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                null
            }
            downloaded?.toByteArray()
        } else {
            withContext(Dispatchers.Default) { runCatching { localCover(address) }.getOrNull() }
        }
        val image = data?.let { bytes ->
            withContext(Dispatchers.Default) { runCatching { decodeArtwork(bytes)?.scaledDown(MAX_EDGE) }.getOrNull() }
        } ?: return memory[uri]
        memory.remove(uri)
        memory[uri] = image
        while (memory.size > MAX_ENTRIES) memory.remove(memory.keys.first())
        return image
    }

    /** The file's own cover, else the one stored for the song. */
    private fun localCover(uri: String): ByteArray? {
        if (uri.startsWith(SONG_META_COVER)) return iosSongMeta.readCover(uri.removePrefix(SONG_META_COVER))
        val path = (if (uri.startsWith("/")) uri else NSURL.URLWithString(uri)?.path) ?: return null
        if (!path.startsWith("/")) return null
        val key = SongMetaKeys.local(NSURL.fileURLWithPath(path).absoluteString ?: path)
        return iosSongMeta.readPickedCover(key)
            ?: MediaStorage.artwork(path)?.toByteArray()
            ?: iosSongMeta.readCover(key)
    }

    @Composable
    override fun Render(data: Any, modifier: Modifier) {
        if (data is ImageBitmap) {
            Image(bitmap = data, contentDescription = null, contentScale = ContentScale.Crop, modifier = modifier)
        }
    }
}

private fun ImageBitmap.scaledDown(maxEdge: Int): ImageBitmap {
    val edge = maxOf(width, height)
    if (edge <= maxEdge) return this
    val size = IntSize((width * maxEdge / edge).coerceAtLeast(1), (height * maxEdge / edge).coerceAtLeast(1))
    val target = ImageBitmap(size.width, size.height)
    Canvas(target).drawImageRect(
        image = this,
        srcSize = IntSize(width, height),
        dstSize = size,
        paint = Paint().apply { filterQuality = FilterQuality.Medium },
    )
    return target
}
