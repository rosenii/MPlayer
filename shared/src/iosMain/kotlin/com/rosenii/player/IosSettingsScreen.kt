package com.rosenii.player

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.rosenii.player.library.formatFileSize
import com.rosenii.player.resources.*
import com.rosenii.player.ui.LayoutSettings
import com.rosenii.player.ui.PageHorizontalPadding
import com.rosenii.player.ui.pages.CommonSettingsPage
import org.jetbrains.compose.resources.stringResource
import top.yukonga.miuix.kmp.basic.BasicComponent
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.ScrollBehavior
import top.yukonga.miuix.kmp.basic.SmallTitle
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.blur.Backdrop
import top.yukonga.miuix.kmp.glass.GlassDialog
import top.yukonga.miuix.kmp.glass.GlassDialogButton
import top.yukonga.miuix.kmp.glass.GlassDialogButtonRole
import top.yukonga.miuix.kmp.glass.GlassDropdownPreference
import top.yukonga.miuix.kmp.preference.SwitchPreference
import top.yukonga.miuix.kmp.theme.MiuixTheme

/** Settings with the shared Appearance / Layout / About page plus the iOS playback and storage sections. */
@Composable
fun IosSettingsPage(
    state: IosAppState,
    listState: LazyListState,
    scrollBehavior: ScrollBehavior,
    contentPadding: PaddingValues,
    backdrop: Backdrop,
    versionName: String,
    onOpenGlassAppearance: () -> Unit,
    onOpenAbout: () -> Unit,
    onClearLibrary: () -> Unit,
) {
    val layout = state.layout
    val playbackSettings = state.playbackSettings
    var confirmClear by remember { mutableStateOf(false) }
    val aspectItems = listOf(
        stringResource(Res.string.player_aspect_original),
        stringResource(Res.string.player_aspect_fill),
        stringResource(Res.string.player_aspect_crop),
    )
    val speeds = listOf(0.5f, 0.75f, 1f, 1.25f, 1.5f, 2f)
    val speedItems = speeds.map { if (it == 1f) "1.0×" else "${it}×" }
    val speedIndex = speeds.indexOfFirst { kotlin.math.abs(it - playbackSettings.defaultSpeed) < 0.01f }.coerceAtLeast(0)
    val skipChoices = listOf(0, 30, 60, 90, 120, 180)
    val skipItems = skipChoices.map { if (it == 0) stringResource(Res.string.settings_off) else "$it s" }

    CommonSettingsPage(
        state = listState,
        scrollBehavior = scrollBehavior,
        contentPadding = contentPadding,
        backdrop = backdrop,
        layout = layout,
        onLayoutChange = state::updateLayout,
        themeMode = state.themeMode,
        onThemeModeChange = state::setThemeMode,
        language = state.language,
        onLanguageChange = state::setLanguage,
        versionName = versionName,
        onOpenGlassAppearance = onOpenGlassAppearance,
        onOpenAbout = onOpenAbout,
        middle = {
            item(key = "ios-video-title") { SmallTitle(text = stringResource(Res.string.settings_playback)) }
            item(key = "ios-video") {
                Card(modifier = Modifier.padding(horizontal = PageHorizontalPadding).padding(bottom = 12.dp)) {
                    SwitchPreference(
                        title = stringResource(Res.string.settings_resume),
                        summary = stringResource(Res.string.settings_resume_summary),
                        checked = playbackSettings.resumePlayback,
                        onCheckedChange = { state.updatePlaybackSettings(playbackSettings.copy(resumePlayback = it)) },
                    )
                    SwitchPreference(
                        title = stringResource(Res.string.settings_background_play),
                        summary = stringResource(Res.string.settings_background_play_summary),
                        checked = playbackSettings.backgroundPlayback,
                        onCheckedChange = { state.updatePlaybackSettings(playbackSettings.copy(backgroundPlayback = it)) },
                    )
                    GlassDropdownPreference(
                        title = stringResource(Res.string.settings_default_aspect),
                        items = aspectItems,
                        selectedIndex = playbackSettings.defaultAspect,
                        onSelectedIndexChange = { state.updatePlaybackSettings(playbackSettings.copy(defaultAspect = it)) },
                        backdrop = backdrop,
                    )
                    SwitchPreference(
                        title = stringResource(Res.string.ios_auto_next),
                        summary = stringResource(Res.string.ios_auto_next_summary),
                        checked = playbackSettings.autoPlayNext,
                        onCheckedChange = { state.updatePlaybackSettings(playbackSettings.copy(autoPlayNext = it)) },
                    )
                    SwitchPreference(
                        title = stringResource(Res.string.ios_loop_video),
                        summary = stringResource(Res.string.player_loop),
                        checked = playbackSettings.loopVideo,
                        onCheckedChange = { state.updatePlaybackSettings(playbackSettings.copy(loopVideo = it)) },
                    )
                    SwitchPreference(
                        title = stringResource(Res.string.player_keep_screen_on),
                        checked = playbackSettings.keepScreenOn,
                        onCheckedChange = { state.updatePlaybackSettings(playbackSettings.copy(keepScreenOn = it)) },
                    )
                    GlassDropdownPreference(
                        title = stringResource(Res.string.player_skip_intro_outro) + " · " + stringResource(Res.string.skip_intro),
                        items = skipItems,
                        selectedIndex = skipChoices.indexOf(playbackSettings.skipIntroSec).coerceAtLeast(0),
                        onSelectedIndexChange = {
                            state.updatePlaybackSettings(playbackSettings.copy(skipIntroSec = skipChoices.getOrElse(it) { 0 }))
                        },
                        backdrop = backdrop,
                    )
                    GlassDropdownPreference(
                        title = stringResource(Res.string.player_skip_intro_outro) + " · " + stringResource(Res.string.skip_outro),
                        items = skipItems,
                        selectedIndex = skipChoices.indexOf(playbackSettings.skipOutroSec).coerceAtLeast(0),
                        onSelectedIndexChange = {
                            state.updatePlaybackSettings(playbackSettings.copy(skipOutroSec = skipChoices.getOrElse(it) { 0 }))
                        },
                        backdrop = backdrop,
                    )
                }
            }
            item(key = "ios-music-title") { SmallTitle(text = stringResource(Res.string.settings_music_playback)) }
            item(key = "ios-music") {
                Card(modifier = Modifier.padding(horizontal = PageHorizontalPadding).padding(bottom = 12.dp)) {
                    GlassDropdownPreference(
                        title = stringResource(Res.string.player_speed) + " · " + stringResource(Res.string.audio_speed),
                        items = speedItems,
                        selectedIndex = speedIndex,
                        onSelectedIndexChange = {
                            state.updatePlaybackSettings(playbackSettings.copy(defaultSpeed = speeds.getOrElse(it) { 1f }))
                        },
                        backdrop = backdrop,
                    )
                    SwitchPreference(
                        title = stringResource(Res.string.settings_filter_short_audio),
                        summary = stringResource(Res.string.settings_filter_short_audio_summary),
                        checked = playbackSettings.filterShortAudio,
                        onCheckedChange = { state.updatePlaybackSettings(playbackSettings.copy(filterShortAudio = it)) },
                    )
                    SwitchPreference(
                        title = stringResource(Res.string.settings_music_flow),
                        summary = stringResource(Res.string.settings_music_flow_summary),
                        checked = layout.musicFlowBackground,
                        onCheckedChange = { state.updateLayout(layout.copy(musicFlowBackground = it)) },
                    )
                    SwitchPreference(
                        title = stringResource(Res.string.settings_music_lyrics_blur),
                        summary = stringResource(Res.string.settings_music_lyrics_blur_summary),
                        checked = layout.musicLyricsBlur,
                        onCheckedChange = { state.updateLayout(layout.copy(musicLyricsBlur = it)) },
                    )
                    SwitchPreference(
                        title = stringResource(Res.string.settings_music_mini_lyrics),
                        summary = stringResource(Res.string.settings_music_mini_lyrics_summary),
                        checked = layout.musicMiniLyrics,
                        onCheckedChange = { state.updateLayout(layout.copy(musicMiniLyrics = it)) },
                    )
                }
            }
            item(key = "ios-storage-title") { SmallTitle(text = stringResource(Res.string.ios_settings_storage)) }
            item(key = "ios-storage") {
                Card(modifier = Modifier.padding(horizontal = PageHorizontalPadding).padding(bottom = 12.dp)) {
                    BasicComponent(
                        title = stringResource(Res.string.home_library),
                        summary = stringResource(
                            Res.string.ios_library_stats,
                            state.library.size,
                            formatFileSize(state.library.sumOf { it.sizeBytes }),
                        ),
                    )
                    BasicComponent(
                        title = stringResource(Res.string.ios_clear_library),
                        onClick = { confirmClear = true },
                    )
                }
            }
        },
    )

    GlassDialog(
        material = com.rosenii.player.ui.AppGlass.dialogMaterial(),
        stroke = com.rosenii.player.ui.AppGlass.dialogStroke(),
        show = confirmClear,
        onDismissRequest = { confirmClear = false },
        backdrop = backdrop,
        title = stringResource(Res.string.ios_clear_library_title),
        summary = stringResource(Res.string.ios_clear_library_summary),
    ) {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            GlassDialogButton(onClick = { confirmClear = false }, modifier = Modifier.weight(1f)) {
                Text(text = stringResource(Res.string.action_cancel), style = MiuixTheme.textStyles.button)
            }
            GlassDialogButton(
                onClick = {
                    confirmClear = false
                    onClearLibrary()
                },
                modifier = Modifier.weight(1f),
                role = GlassDialogButtonRole.Destructive,
            ) {
                Text(text = stringResource(Res.string.media_delete), style = MiuixTheme.textStyles.button)
            }
        }
    }
}
