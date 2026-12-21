package com.rosenii.player.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.rosenii.player.resources.Res
import com.rosenii.player.resources.action_search
import com.rosenii.player.resources.discover_bar_home
import com.rosenii.player.resources.discover_bar_idle
import com.rosenii.player.resources.discover_bar_playlists
import com.rosenii.player.resources.player_play
import kotlinx.coroutines.isActive
import org.jetbrains.compose.resources.stringResource
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.blur.Backdrop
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

/** What the bottom bar needs to know about the audio that is currently playing. */
@Immutable
data class NowPlaying(
    val uri: String?,
    /** Cover address of a streamed song (its stream has no tags to read); null for local files. */
    val artwork: String? = null,
    /** True for a video played as audio only: its cover is a video frame instead of embedded artwork. */
    val isVideo: Boolean,
    /** False while paused: the cover keeps its angle but stops turning. */
    val spinning: Boolean,
)

/** Everything the shared floating player bar draws; both platforms fill it from their own player. */
@Immutable
data class FloatingBarState(
    val title: String,
    val artist: String? = null,
    val coverUri: String? = null,
    val isVideo: Boolean = false,
    val playing: Boolean = false,
)

/** How much room a list needs under its last item so the floating bar does not cover it. */
val FloatingBarClearance = 120.dp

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
 * The shared floating player bar of the Music / Discover pages: three glass parts, a left button (home, or 歌单 on
 * the Music page), the now-playing capsule (cover, title, subtitle, play / pause; tapping opens the player) and a
 * search / close button. Android and iOS use this same composable so the bar cannot look different between builds.
 *
 * [leftIcon]/[leftDescription] choose the left button. [leftRoute] enables the miuix-nav expansion transition from
 * that button into the page it opens. [subtitle] is an optional composable (Android shows the current lyric there,
 * iOS can show the artist) placed under the title.
 */
@Composable
fun AppFloatingBar(
    backdrop: Backdrop?,
    state: FloatingBarState?,
    leftIcon: ImageVector,
    leftDescription: String,
    onLeft: () -> Unit,
    onOpenPlayer: () -> Unit,
    onPlayPause: () -> Unit,
    onSearch: () -> Unit,
    modifier: Modifier = Modifier,
    leftRoute: Route? = null,
    leftSourceKey: String = "discover-bar-left",
    leftBefore: (() -> Unit)? = null,
    /** The capsule shows an inline search field instead of the track. */
    searching: Boolean = false,
    searchQuery: String = "",
    searchHint: String = "",
    onSearchQueryChange: (String) -> Unit = {},
    onCloseSearch: () -> Unit = {},
    /** The right button shows a close icon and calls [onSearch]. */
    closeInstead: Boolean = false,
    /** The bar sits inside a parent that already provides the margins and system-bar insets. */
    stacked: Boolean = false,
    subtitle: (@Composable () -> Unit)? = null,
) {
    val isDark = MiuixTheme.colorScheme.background.luminance() < 0.5f
    val style = AppGlass.style(isDark)
    val buttonSize = GlassTopAppBarDefaults.ButtonSize
    val height = buttonSize
    val shape = AppGlass.shape(height / 2)
    val onSurface = MiuixTheme.colorScheme.onSurface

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
        val leftModifier = if (leftRoute != null) {
            Modifier.navTransitionSource(
                route = leftRoute,
                cornerRadius = 24.dp,
                containerColor = MiuixTheme.colorScheme.surfaceContainer,
                shape = CircleShape,
                sourceKey = leftSourceKey,
            )
        } else {
            Modifier
        }
        GlassIconButton(
            onClick = {
                leftBefore?.invoke()
                onLeft()
            },
            backdrop = backdrop,
            size = buttonSize,
            style = style,
            shadow = AppGlass.shadow(GlassShadows.Float),
            modifier = leftModifier,
            stroke = AppGlass.buttonStroke(),
            material = AppGlass.buttonMaterial(),
            shape = AppGlass.shape(buttonSize / 2),
        ) {
            Icon(
                imageVector = leftIcon,
                contentDescription = leftDescription,
                modifier = Modifier.size(26.dp),
                tint = onSurface,
            )
        }

        Row(
            modifier = Modifier
                .weight(1f)
                .height(height)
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
                    if (!searching && state != null) {
                        Modifier.clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                            onClick = onOpenPlayer,
                        )
                    } else {
                        Modifier
                    },
                ),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (searching) {
                InlineSearchField(searchQuery, searchHint, onSearchQueryChange, onSurface)
            } else {
                Spacer(Modifier.width(8.dp))
                MediaArtwork(
                    uri = state?.coverUri,
                    isVideo = state?.isVideo == true,
                    modifier = Modifier.size(height - 14.dp),
                    cornerRadius = 9.dp,
                    iconSize = 18.dp,
                )
                Column(
                    modifier = Modifier.weight(1f).padding(start = 10.dp, end = 6.dp),
                    verticalArrangement = Arrangement.Center,
                ) {
                    Text(
                        text = state?.title ?: stringResource(Res.string.discover_bar_idle),
                        color = onSurface,
                        fontSize = 14.sp,
                        lineHeight = 18.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (subtitle != null) {
                        subtitle()
                    } else {
                        state?.artist?.takeIf { it.isNotBlank() }?.let { artist ->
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
                        .clickable(enabled = state != null, onClick = onPlayPause),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = (if (state?.playing == true) MiuixIcons.Symbol.Pause else MiuixIcons.Symbol.Play).toImageVector(),
                        contentDescription = stringResource(Res.string.player_play),
                        modifier = Modifier.size(22.dp),
                        tint = onSurface.copy(alpha = if (state != null) 1f else 0.35f),
                    )
                }
            }
        }

        GlassIconButton(
            onClick = if (searching) onCloseSearch else onSearch,
            backdrop = backdrop,
            size = buttonSize,
            style = style,
            shadow = AppGlass.shadow(GlassShadows.Float),
            stroke = AppGlass.buttonStroke(),
            material = AppGlass.buttonMaterial(),
            shape = AppGlass.shape(buttonSize / 2),
        ) {
            Icon(
                imageVector = (if (searching || closeInstead) MiuixIcons.Symbol.Close1 else MiuixIcons.Symbol.Search).toImageVector(),
                contentDescription = stringResource(Res.string.action_search),
                modifier = Modifier.size(28.dp),
                tint = onSurface,
            )
        }
    }
}

@Composable
private fun InlineSearchField(
    query: String,
    hint: String,
    onQueryChange: (String) -> Unit,
    onSurface: Color,
) {
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { focus.requestFocus() }
    BasicTextField(
        value = query,
        onValueChange = onQueryChange,
        singleLine = true,
        textStyle = TextStyle(color = onSurface, fontSize = 16.sp),
        cursorBrush = SolidColor(onSurface),
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
        keyboardActions = KeyboardActions(onSearch = { focus.freeFocus() }),
        modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp).focusRequester(focus),
        decorationBox = { inner ->
            Box(contentAlignment = Alignment.CenterStart) {
                if (query.isEmpty()) {
                    Text(
                        text = hint,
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

/** Round cover of the playing audio. Turns clockwise at a constant speed while [NowPlaying.spinning]. */
@Composable
fun SpinningCover(
    nowPlaying: NowPlaying,
    size: androidx.compose.ui.unit.Dp,
    contentDescription: String,
) {
    val angle = remember { Animatable(0f) }
    LaunchedEffect(nowPlaying.spinning) {
        if (nowPlaying.spinning) {
            while (isActive) {
                angle.animateTo(angle.value + 360f, tween(durationMillis = 12_000, easing = LinearEasing))
                angle.snapTo(angle.value % 360f)
            }
        }
    }
    MediaArtwork(
        uri = nowPlaying.artwork ?: nowPlaying.uri,
        isVideo = nowPlaying.isVideo,
        modifier = Modifier
            .size(size)
            .semantics { this.contentDescription = contentDescription }
            .graphicsLayer { rotationZ = angle.value },
        cornerRadius = size / 2,
        iconSize = size * 0.45f,
    )
}

/** Left button icon and label for the floating bar, shared so both platforms choose the same one. */
@Composable
fun floatingBarLeft(playlists: Boolean): Pair<ImageVector, String> =
    if (playlists) {
        MiuixIcons.Symbol.Playlist.toImageVector() to stringResource(Res.string.discover_bar_playlists)
    } else {
        HomeFillIcon to stringResource(Res.string.discover_bar_home)
    }
