package com.rosenii.player.ui

import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.rosenii.player.resources.Res
import com.rosenii.player.resources.action_search
import com.rosenii.player.resources.discover_bar_home
import com.rosenii.player.resources.discover_bar_playlists
import com.rosenii.player.resources.player_play
import kotlinx.coroutines.delay
import org.jetbrains.compose.resources.stringResource
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.blur.Backdrop
import top.yukonga.miuix.kmp.blur.layerBackdrop
import top.yukonga.miuix.kmp.blur.rememberLayerBackdrop
import top.yukonga.miuix.kmp.glass.GlassIconButton
import top.yukonga.miuix.kmp.glass.GlassTopAppBarDefaults
import top.yukonga.miuix.kmp.glass.glassPanel
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.Close1
import top.yukonga.miuix.kmp.icon.symbol.Pause
import top.yukonga.miuix.kmp.icon.symbol.Play
import top.yukonga.miuix.kmp.icon.symbol.Playlist
import top.yukonga.miuix.kmp.icon.symbol.Search
import top.yukonga.miuix.kmp.material.GlassShadows
import top.yukonga.miuix.kmp.nav.transition.navTransitionSource
import top.yukonga.miuix.kmp.symbol.toImageVector
import top.yukonga.miuix.kmp.theme.MiuixTheme

/** What the Discover floating bar knows about the current audio; the platform refreshes it while playing. */
data class DiscoverBarTrack(
    val title: String,
    val artist: String?,
    val coverUri: String?,
    val playing: Boolean,
    val positionMs: Long = 0L,
    /** The stream / file address, used to look up the song's lyrics. */
    val mediaUri: String? = null,
)

/**
 * Platform bindings of the shared floating bar. The platform supplies the current track (and optionally its lyrics);
 * the bar layout, lyric selection, search field and buttons are shared.
 */
@Stable
class DiscoverBarHost(
    val track: @Composable () -> DiscoverBarTrack?,
    val lyrics: @Composable (DiscoverBarTrack?) -> LyricsState? = { null },
    val onHome: () -> Unit,
    val onOpenPlayer: () -> Unit,
    val onPlayPause: () -> Unit,
)

val LocalDiscoverBarHost = compositionLocalOf<DiscoverBarHost?> { null }

private val HomeFillIcon: ImageVector by lazy {
    ImageVector.Builder("HomeFill", 24.dp, 24.dp, 24f, 24f).apply {
        path(fill = SolidColor(Color.Black)) {
            moveTo(10f, 20f)
            verticalLineToRelative(-6f)
            horizontalLineToRelative(4f)
            verticalLineToRelative(6f)
            horizontalLineToRelative(5f)
            verticalLineToRelative(-8f)
            horizontalLineToRelative(3f)
            lineTo(12f, 3f)
            lineTo(2f, 12f)
            horizontalLineToRelative(3f)
            verticalLineToRelative(8f)
            close()
        }
    }.build()
}

@Composable
fun DiscoverFloatingBar(
    backdrop: Backdrop?,
    onSearch: () -> Unit,
    modifier: Modifier = Modifier,
    inlineSearch: DiscoverBarSearch? = null,
    closeInstead: Boolean = false,
    onBeforeHome: (() -> Unit)? = null,
    onPlaylists: (() -> Unit)? = null,
    stacked: Boolean = false,
) {
    val host = LocalDiscoverBarHost.current ?: return
    val track = host.track()
    val searching = inlineSearch?.active == true
    val lyrics = host.lyrics(track)
    val barPosition = rememberSmoothPosition(
        track?.positionMs ?: 0L,
        track?.playing == true,
        (lyrics as? LyricsState.Ready)?.hasWords == true,
    )
    val lyricLine = if (track?.playing == true && lyrics is LyricsState.Ready && lyrics.synced) {
        lyrics.lines.lastOrNull { it.timeMs <= (track.positionMs + 120L) }?.takeIf { it.text.isNotBlank() }
    } else {
        null
    }
    val (leftIcon, leftDescription) = floatingBarLeft(onPlaylists != null)
    val subtitle: (@Composable () -> Unit)? = if (lyricLine != null) {
        {
            Crossfade(targetState = lyricLine, animationSpec = tween(240), label = "barSubtitle") { line ->
                LyricText(
                    line = line,
                    active = true,
                    alpha = 0.6f,
                    position = barPosition,
                    onColor = MiuixTheme.colorScheme.onSurface,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Normal,
                    lineHeight = 14.sp,
                    textAlign = TextAlign.Start,
                    maxLines = 1,
                )
            }
        }
    } else {
        null
    }
    AppFloatingBar(
        backdrop = backdrop,
        state = track?.let {
            FloatingBarState(
                title = it.title,
                artist = it.artist,
                coverUri = it.coverUri,
                playing = it.playing,
            )
        },
        leftIcon = leftIcon,
        leftDescription = leftDescription,
        leftRoute = if (onPlaylists != null) Route.Playlists else null,
        leftSourceKey = "discover-bar-playlists",
        onLeft = { if (onPlaylists != null) onPlaylists() else host.onHome() },
        onOpenPlayer = host.onOpenPlayer,
        onPlayPause = host.onPlayPause,
        onSearch = onSearch,
        modifier = modifier,
        leftBefore = onBeforeHome,
        searching = searching,
        searchQuery = inlineSearch?.query.orEmpty(),
        searchHint = inlineSearch?.hint.orEmpty(),
        onSearchQueryChange = { inlineSearch?.onQueryChange?.invoke(it) },
        onCloseSearch = { inlineSearch?.onClose?.invoke() },
        closeInstead = closeInstead,
        stacked = stacked,
        subtitle = subtitle,
    )
}

@Composable
private fun InlineSearchField(search: DiscoverBarSearch, onSurface: Color) {
    val focus = remember { FocusRequester() }
    val keyboard = LocalSoftwareKeyboardController.current
    LaunchedEffect(Unit) { focus.requestFocus() }
    BasicTextField(
        value = search.query,
        onValueChange = search.onQueryChange,
        singleLine = true,
        textStyle = TextStyle(color = onSurface, fontSize = 16.sp),
        cursorBrush = SolidColor(onSurface),
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
        keyboardActions = KeyboardActions(onSearch = { keyboard?.hide() }),
        modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp).focusRequester(focus),
        decorationBox = { inner ->
            Box(contentAlignment = Alignment.CenterStart) {
                if (search.query.isEmpty()) {
                    Text(
                        text = search.hint,
                        color = onSurface.copy(alpha = 0.5f),
                        fontSize = 16.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                inner()
            }
        },
    )
}

@Composable
fun SearchResultsWithFloatingBar(onClose: () -> Unit, onPlaylists: (() -> Unit)? = null, content: @Composable () -> Unit) {
    val backdrop = rememberLayerBackdrop()
    Box(modifier = Modifier.fillMaxSize()) {
        Box(modifier = Modifier.fillMaxSize().layerBackdrop(backdrop)) { content() }
        DiscoverFloatingBar(
            backdrop = backdrop,
            onSearch = onClose,
            modifier = Modifier.align(Alignment.BottomCenter),
            closeInstead = true,
            onBeforeHome = onClose,
            onPlaylists = onPlaylists,
        )
    }
}
