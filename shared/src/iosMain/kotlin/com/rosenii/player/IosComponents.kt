package com.rosenii.player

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
import platform.Foundation.NSData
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

/** iOS implementation of the shared [MediaArtworkLoader]: read embedded artwork from local files via AVAsset. */
object IosMediaArtworkLoader : MediaArtworkLoader {
    override suspend fun load(uri: String, isVideo: Boolean): Any? {
        if (uri.startsWith("http://", ignoreCase = true) || uri.startsWith("https://", ignoreCase = true)) {
            return try {
                val response = iosHttp(uri, timeoutSeconds = 20.0, decodeText = false)
                response.data?.takeIf { response.status in 200..299 && it.length <= 8_388_608UL }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                null
            }
        }
        val path = when {
            uri.startsWith("/") -> uri
            else -> NSURL.URLWithString(uri)?.path
        } ?: return null
        if (!path.startsWith("/")) return null
        return withContext(Dispatchers.Default) {
            runCatching { MediaStorage.artwork(path) }.getOrNull()
        }
    }

    @Composable
    override fun Render(data: Any, modifier: Modifier) {
        if (data is NSData) IosArtworkView(data, modifier)
    }
}
