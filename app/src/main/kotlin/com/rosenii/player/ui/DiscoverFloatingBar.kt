package com.rosenii.player.ui

import androidx.compose.foundation.shape.CircleShape
import android.net.Uri
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.media3.common.Player
import com.rosenii.player.R
import com.rosenii.player.network.SearchSongs
import kotlinx.coroutines.delay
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
import top.yukonga.miuix.kmp.material.GlassDefaults
import top.yukonga.miuix.kmp.material.GlassShadows
import top.yukonga.miuix.kmp.material.GlassShape
import top.yukonga.miuix.kmp.nav.transition.navTransitionSource
import top.yukonga.miuix.kmp.symbol.toImageVector
import top.yukonga.miuix.kmp.theme.MiuixTheme

/**
 * What the Discover pages' floating bar needs from the app: the player (for the capsule), where "home" is
 * and how to open the full player. Provided once at the app root as [LocalDiscoverBarHost].
 */
@Stable
class DiscoverBarHost(
    val player: Player?,
    val onHome: () -> Unit,
    val onOpenPlayer: () -> Unit,
)

val LocalDiscoverBarHost = compositionLocalOf<DiscoverBarHost?> { null }

/**
 * A search that lives inside the floating bar: while [active] the capsule turns into a text field and the right
 * button into a close button. Used by pages that filter their own list instead of opening a search overlay.
 */
@Stable
class DiscoverBarSearch(
    val active: Boolean,
    val query: String,
    val hint: String,
    val onQueryChange: (String) -> Unit,
    val onClose: () -> Unit,
)

private class BarTrack(val title: String, val artist: String?, val coverUri: String?, val playing: Boolean, val mediaUri: Uri?)

/** What the player has loaded, kept up to date from its events; null while nothing is loaded. */
@Composable
private fun rememberBarTrack(player: Player?): BarTrack? {
    var track by remember(player) { mutableStateOf<BarTrack?>(null) }
    DisposableEffect(player) {
        val p = player
        if (p == null) {
            track = null
            return@DisposableEffect onDispose { }
        }
        fun refresh() {
            val item = p.currentMediaItem
            track = if (item == null || p.playbackState == Player.STATE_IDLE) {
                null
            } else {
                val meta = item.mediaMetadata
                val uri = (item.localConfiguration?.uri ?: item.requestMetadata.mediaUri)?.toString()
                val title = meta.title?.toString()?.takeIf { it.isNotBlank() }
                    ?: meta.displayTitle?.toString()?.takeIf { it.isNotBlank() }
                    ?: uri?.substringAfterLast('/')?.substringBeforeLast('.').orEmpty()
                BarTrack(
                    title = title,
                    artist = meta.artist?.toString()?.takeIf { it.isNotBlank() },
                    coverUri = meta.artworkUri?.toString() ?: uri,
                    playing = p.playWhenReady && p.playbackState != Player.STATE_ENDED,
                    mediaUri = item.localConfiguration?.uri ?: item.requestMetadata.mediaUri,
                )
            }
        }
        val listener = object : Player.Listener {
            override fun onEvents(player: Player, events: Player.Events) = refresh()
        }
        p.addListener(listener)
        refresh()
        onDispose { p.removeListener(listener) }
    }
    return track
}

/** Filled house; Miuix ships only an outline one. */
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

/**
 * The floating bar of the Discover pages (and of the Music page when it is not the Home tab), three glass parts: a
 * home button (back to the app's home page), the now-playing capsule (cover, title, artist, play / pause; tapping it
 * opens the player, which expands out of the capsule) and a search button. The two round buttons are as big as the
 * top bar's buttons, so their radius matches theirs.
 * The Music page passes [onPlaylists]: its left button is then the 歌单 button (opens the playlists page) instead of
 * the home button.
 * Place it in a Scaffold's bottomBar, with [backdrop] being the layer backdrop of the page's content. Draws nothing
 * when the app did not provide a [DiscoverBarHost].
 */
@Composable
fun DiscoverFloatingBar(
    backdrop: Backdrop?,
    onSearch: () -> Unit,
    modifier: Modifier = Modifier,
    inlineSearch: DiscoverBarSearch? = null,
    /** The right button shows a close icon and [onSearch] is what it does (the bar sits under a search overlay). */
    closeInstead: Boolean = false,
    /** Runs before the left button leaves the page, e.g. to close a search overlay. */
    onBeforeHome: (() -> Unit)? = null,
    /** When set, the left button is the 歌单 button that calls this, instead of the home button. */
    onPlaylists: (() -> Unit)? = null,
    /** The bar sits inside a parent that already provides the side margins and the system-bar insets (above the navigation bar). */
    stacked: Boolean = false,
) {
    val host = LocalDiscoverBarHost.current ?: return
    val isDark = MiuixTheme.colorScheme.background.luminance() < 0.5f
    val style = AppGlass.style(isDark)
    val buttonSize = GlassTopAppBarDefaults.ButtonSize
    // The capsule is exactly as tall as the two round buttons beside it.
    val height = buttonSize
    val shape = AppGlass.shape(height / 2)
    val onSurface = MiuixTheme.colorScheme.onSurface
    val track = rememberBarTrack(host.player)
    val searching = inlineSearch?.active == true
    // While a song plays, its artist line shows the lyric line being sung (when the song has synced lyrics).
    val mediaUri = track?.mediaUri
    val remote = mediaUri?.takeIf { it.scheme == "http" || it.scheme == "https" }?.toString()?.let(SearchSongs::find)
    val lyrics = rememberLyrics(mediaUri?.takeIf { remote != null || it.scheme == "content" || it.scheme == "file" }, remote)
    val playing = track?.playing == true
    var lyricPosition by remember { mutableLongStateOf(0L) }
    LaunchedEffect(host.player, playing, mediaUri) {
        val p = host.player ?: return@LaunchedEffect
        lyricPosition = p.currentPosition
        while (playing) {
            lyricPosition = p.currentPosition
            delay(300)
        }
    }
    val barPosition = rememberSmoothPosition(lyricPosition, playing, (lyrics as? LyricsState.Ready)?.hasWords == true)
    val lyricLine = if (playing && lyrics is LyricsState.Ready && lyrics.synced) {
        lyrics.lines.lastOrNull { it.timeMs <= lyricPosition + 120L }?.takeIf { it.text.isNotBlank() }
    } else {
        null
    }

    Row(
        modifier = modifier
            .fillMaxWidth()
            .then(
                if (stacked) {
                    Modifier
                } else {
                    Modifier.navigationBarsPadding().imePadding().padding(horizontal = 24.dp).padding(bottom = 12.dp)
                },
            ),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        GlassIconButton(
            onClick = {
                onBeforeHome?.invoke()
                if (onPlaylists != null) onPlaylists() else host.onHome()
            },
            backdrop = backdrop,
            size = buttonSize,
            style = style,
            shadow = AppGlass.shadow(GlassShadows.Float),
            modifier = if (onPlaylists != null) Modifier.navTransitionSource(
                                    route = Route.Playlists,
                                    cornerRadius = 24.dp,
                                    containerColor = MiuixTheme.colorScheme.surfaceContainer,
                                    shape = CircleShape,
                                    sourceKey = "discover-bar-playlists",
                                ) else Modifier,
            stroke = AppGlass.buttonStroke(),
            material = AppGlass.buttonMaterial(),
            shape = AppGlass.shape((buttonSize) / 2),
        ) {
            Icon(
                imageVector = if (onPlaylists != null) MiuixIcons.Symbol.Playlist.toImageVector() else HomeFillIcon,
                contentDescription = stringResource(if (onPlaylists != null) R.string.discover_bar_playlists else R.string.discover_bar_home),
                modifier = Modifier.size(26.dp),
                tint = onSurface,
            )
        }

        Row(
            modifier = Modifier
                .weight(1f)
                .height(height)
                // The player page expands out of the capsule and closes back into it: one continuous motion.
                .navTransitionSource(
                    route = Route.Player,
                    cornerRadius = height / 2,
                    containerColor = MiuixTheme.colorScheme.surfaceContainer,
                    shape = RoundedCornerShape(height / 2),
                    sourceKey = "discover-bar-capsule",
                )
                .glassPanel(
                    backdrop = backdrop,
                    shape = shape,
                    style = style,
                    material = AppGlass.buttonMaterial(),
                    stroke = AppGlass.stroke(isDark, GlassTopAppBarDefaults.buttonStroke()),
                    shadow = AppGlass.shadow(GlassShadows.Float),
                    fallback = Modifier.clip(shape).background(MiuixTheme.colorScheme.surfaceContainerHigh),
                )
                .clip(shape)
                .then(
                    if (!searching && track != null) {
                        Modifier.clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                            onClick = host.onOpenPlayer,
                        )
                    } else {
                        Modifier
                    },
                ),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (inlineSearch != null && searching) {
                InlineSearchField(inlineSearch, onSurface)
            } else {
                Spacer(Modifier.width(8.dp))
                MediaArtwork(
                    uri = track?.coverUri,
                    isVideo = false,
                    modifier = Modifier.size(height - 14.dp),
                    cornerRadius = 9.dp,
                    iconSize = 18.dp,
                )
                Column(
                    modifier = Modifier.weight(1f).padding(start = 10.dp, end = 6.dp),
                    verticalArrangement = Arrangement.Center,
                ) {
                    Text(
                        text = track?.title ?: stringResource(R.string.discover_bar_idle),
                        color = onSurface,
                        fontSize = 14.sp,
                        lineHeight = 18.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (lyricLine != null) {
                        Crossfade(targetState = lyricLine, animationSpec = tween(240), label = "barSubtitle") { line ->
                            LyricText(
                                line = line,
                                active = true,
                                alpha = 0.6f,
                                position = barPosition,
                                onColor = onSurface,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Normal,
                                lineHeight = 14.sp,
                                textAlign = TextAlign.Start,
                                maxLines = 1,
                            )
                        }
                    } else {
                        track?.artist?.let { artist ->
                            Text(
                                text = artist,
                                color = onSurface.copy(alpha = 0.6f),
                                fontSize = 11.sp,
                                lineHeight = 14.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
                Box(
                    modifier = Modifier
                        .size(height)
                        .clip(shape)
                        .clickable(enabled = track != null) {
                            val p = host.player ?: return@clickable
                            if (p.playWhenReady && p.playbackState != Player.STATE_ENDED) {
                                p.pause()
                            } else {
                                if (p.playbackState == Player.STATE_ENDED) p.seekToDefaultPosition()
                                p.play()
                            }
                        },
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = (if (track?.playing == true) MiuixIcons.Symbol.Pause else MiuixIcons.Symbol.Play).toImageVector(),
                        contentDescription = stringResource(R.string.player_play),
                        modifier = Modifier.size(22.dp),
                        tint = onSurface.copy(alpha = if (track != null) 1f else 0.35f),
                    )
                }
            }
        }

        GlassIconButton(
            onClick = if (searching) inlineSearch!!.onClose else onSearch,
            backdrop = backdrop,
            size = buttonSize,
            style = style,
            shadow = AppGlass.shadow(GlassShadows.Float),
            stroke = AppGlass.buttonStroke(),
            material = AppGlass.buttonMaterial(),
            shape = AppGlass.shape((buttonSize) / 2),
        ) {
            Icon(
                imageVector = (if (searching || closeInstead) MiuixIcons.Symbol.Close1 else MiuixIcons.Symbol.Search).toImageVector(),
                contentDescription = stringResource(R.string.action_search),
                modifier = Modifier.size(28.dp),
                tint = onSurface,
            )
        }
    }
}

/** The capsule while the bar searches its page: a single-line field that takes the keyboard at once. */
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

/** How much room a list needs under its last item so the floating bar does not cover it. */
val FloatingBarClearance = 120.dp

/** True while the Music page, as the Home tab, shows the floating player bar: its 歌单 and search buttons are then in the bar, not the top bar. */
val LocalMusicHomeBar = androidx.compose.runtime.compositionLocalOf { false }

/**
 * Wraps the results of a search overlay with the floating player bar at the bottom: the bar blurs the results under
 * it, its right button closes the search ([onClose]) and its left button (home, or 歌单 when [onPlaylists] is set)
 * closes it before leaving.
 */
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
