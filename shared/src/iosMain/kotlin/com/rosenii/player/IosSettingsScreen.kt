package com.rosenii.player

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.rosenii.player.library.LibraryKind
import com.rosenii.player.library.formatFileSize
import com.rosenii.player.resources.Res
import com.rosenii.player.resources.action_cancel
import com.rosenii.player.resources.home_library
import com.rosenii.player.resources.media_delete
import com.rosenii.player.resources.audio_output_title
import com.rosenii.player.resources.cache_downloads_title
import com.rosenii.player.resources.debug_title
import com.rosenii.player.resources.gesture_title
import com.rosenii.player.resources.ios_clear_library
import com.rosenii.player.resources.ios_clear_library_summary
import com.rosenii.player.resources.ios_clear_library_title
import com.rosenii.player.resources.ios_library_stats
import com.rosenii.player.resources.ios_settings_storage
import com.rosenii.player.resources.media3_title
import com.rosenii.player.resources.player_aspect_original
import com.rosenii.player.resources.pro_locked_toast
import com.rosenii.player.resources.pro_title
import com.rosenii.player.resources.settings_auto_pip
import com.rosenii.player.resources.settings_render
import com.rosenii.player.resources.subtitle_style
import com.rosenii.player.ui.PageHorizontalPadding
import com.rosenii.player.ui.pages.SettingsUiActions
import com.rosenii.player.ui.pages.SettingsCapabilities
import com.rosenii.player.ui.pages.SettingsUiState
import com.rosenii.player.ui.pages.SharedSettingsPage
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
import top.yukonga.miuix.kmp.theme.MiuixTheme

/**
 * iOS settings: the same shared settings page as Android, with M Pro, video/music playback, advanced,
 * appearance/layout/about and native dialogs. Unsupported Android-only pages show the same row and title
 * with a native explanation.
 */
@Composable
fun IosSettingsPage(
    state: IosAppState,
    listState: LazyListState,
    scrollBehavior: ScrollBehavior,
    contentPadding: PaddingValues,
    backdrop: Backdrop,
    versionName: String,
    onOpenPro: () -> Unit,
    onOpenGlassAppearance: () -> Unit,
    onOpenAbout: () -> Unit,
    onClearLibrary: () -> Unit,
) {
    val misc = state.misc
    val updateMisc: (IosMiscSettings) -> Unit = {
        state.updateMisc(it)
    }
    var showSkip by remember { mutableStateOf(false) }
    var confirmClear by remember { mutableStateOf(false) }
    var notice by remember { mutableStateOf<IosSettingsNotice?>(null) }
    val zh = state.language == AppLanguage.SimplifiedChinese || state.language == AppLanguage.TraditionalChinese
    fun explain(title: String, english: String, chinese: String) {
        notice = IosSettingsNotice(title, if (zh) chinese else english)
    }
    val renderTitle = stringResource(Res.string.settings_render)
    val autoPipTitle = stringResource(Res.string.settings_auto_pip)
    val gestureTitle = stringResource(Res.string.gesture_title)
    val subtitleTitle = stringResource(Res.string.subtitle_style)
    val cacheTitle = stringResource(Res.string.cache_downloads_title)
    val audioOutputTitle = stringResource(Res.string.audio_output_title)
    val media3Title = stringResource(Res.string.media3_title)
    val debugTitle = stringResource(Res.string.debug_title)
    val proTitle = stringResource(Res.string.pro_title)
    val proLocked = stringResource(Res.string.pro_locked_toast)

    val activeHome = state.activeHome
    val uiState = SettingsUiState(
        proUnlocked = misc.proUnlocked,
        activeHome = activeHome,
        renderMode = misc.renderMode,
        resumePlayback = state.playbackSettings.resumePlayback,
        backgroundPlayback = state.playbackSettings.backgroundPlayback,
        autoPip = misc.autoPip,
        defaultAspect = state.playbackSettings.defaultAspect,
        defaultChannel = misc.defaultChannel,
        filterShortAudio = state.playbackSettings.filterShortAudio,
        autoFetchSongMeta = misc.autoFetchSongMeta,
        searchQueueMode = misc.searchQueueMode,
        netMusicQuality = misc.netMusicQuality,
        netMusicCacheMb = misc.netMusicCacheMb,
        netMusicCacheSongs = null,
        spiderPopupMode = misc.spiderPopupMode,
        customDnsChoice = misc.customDnsChoice,
        customDnsUrl = misc.customDnsUrl,
        privateHideMode = misc.privateHideMode,
        media3Enabled = misc.media3Enabled,
        debugEnabled = misc.debugEnabled,
    )
    val actions = object : SettingsUiActions {
        override fun onOpenPro() = onOpenPro()
        override fun onPickAppHome(kind: LibraryKind?) {
            if (misc.proUnlocked) state.pickHomePage(kind) else notice = IosSettingsNotice(proTitle, proLocked)
        }
        override fun onHomePullPrivateChange(enabled: Boolean) {
            if (misc.proUnlocked) state.updateLayout(state.layout.copy(homePullPrivate = enabled)) else notice = IosSettingsNotice(proTitle, proLocked)
        }
        override fun onRenderModeChange(index: Int) {
            explain(
                renderTitle,
                "iOS always renders video through libmpv on Metal. SurfaceView/TextureView are Android-only.",
                "iOS 端统一使用 libmpv（Metal）渲染视频，SurfaceView / TextureView 仅适用于 Android。",
            )
        }
        override fun onResumePlaybackChange(enabled: Boolean) {
            state.updatePlaybackSettings(state.playbackSettings.copy(resumePlayback = enabled))
        }
        override fun onBackgroundPlaybackChange(enabled: Boolean) {
            state.updatePlaybackSettings(state.playbackSettings.copy(backgroundPlayback = enabled))
        }
        override fun onAutoPipChange(enabled: Boolean) {
            explain(
                autoPipTitle,
                "Picture-in-picture is not implemented in the iOS build yet. Video stops when the app goes to the background unless background playback is on.",
                "iOS 版尚未实现画中画；未开启后台播放时，应用进入后台会暂停视频。",
            )
        }
        override fun onOpenGestureSettings() {
            explain(
                gestureTitle,
                "Custom gesture settings are Android-only in this build. iOS currently supports tap for controls and double-tap on the left/right side to seek 10 seconds.",
                "手势设置页目前仅 Android 版提供。iOS 当前支持单击显示/隐藏控制栏、双击左右区域快退/快进 10 秒。",
            )
        }
        override fun onOpenSubtitleStyle() {
            if (misc.proUnlocked) {
                explain(
                    subtitleTitle,
                    "Custom subtitle styling is Android-only in this build. iOS shows external LRC/SRT/VTT subtitles with the default style.",
                    "自定义字幕样式目前仅 Android 版提供。iOS 使用默认样式显示外挂 LRC / SRT / VTT 字幕。",
                )
            } else {
                notice = IosSettingsNotice(proTitle, proLocked)
            }
        }
        override fun onDefaultAspectChange(index: Int) {
            state.updatePlaybackSettings(state.playbackSettings.copy(defaultAspect = index.coerceIn(0, 2)))
        }
        override fun onDefaultChannelChange(index: Int) {
            updateMisc(misc.copy(defaultChannel = index.coerceIn(0, 2)))
        }
        override fun onOpenSkipSettings() { showSkip = true }
        override fun onFilterShortAudioChange(enabled: Boolean) {
            state.updatePlaybackSettings(state.playbackSettings.copy(filterShortAudio = enabled))
        }
        override fun onMusicFlowChange(enabled: Boolean) {
            state.updateLayout(state.layout.copy(musicFlowBackground = enabled))
        }
        override fun onMusicLyricsBlurChange(enabled: Boolean) {
            if (misc.proUnlocked) state.updateLayout(state.layout.copy(musicLyricsBlur = enabled)) else notice = IosSettingsNotice(proTitle, proLocked)
        }
        override fun onAutoFetchSongMetaChange(enabled: Boolean) {
            updateMisc(misc.copy(autoFetchSongMeta = enabled))
        }
        override fun onMusicMiniLyricsChange(enabled: Boolean) {
            state.updateLayout(state.layout.copy(musicMiniLyrics = enabled))
        }
        override fun onSearchQueueModeChange(index: Int) {
            updateMisc(misc.copy(searchQueueMode = index.coerceIn(0, 2)))
        }
        override fun onNetMusicQualityChange(index: Int) {
            updateMisc(misc.copy(netMusicQuality = index.coerceIn(0, 4)))
        }
        override fun onNetMusicCacheChange(index: Int, megabytes: Int) {
            updateMisc(misc.copy(netMusicCacheMb = megabytes))
        }
        override fun onClearNetMusicCache() {
            updateMisc(misc.copy(netMusicCacheMb = misc.netMusicCacheMb))
        }
        override fun onOpenCacheDownloads() {
            explain(
                cacheTitle,
                "Video downloads and the network music cache are not implemented in the iOS build.",
                "iOS 版尚未实现视频下载和网络音乐缓存。",
            )
        }
        override fun onSpiderPopupModeChange(index: Int) {
            updateMisc(misc.copy(spiderPopupMode = index.coerceIn(0, 2)))
        }
        override fun onCustomDnsChange(choice: Int, customUrl: String?) {
            updateMisc(
                misc.copy(
                    customDnsChoice = choice.coerceIn(0, 6),
                    customDnsUrl = if (choice == 6 && customUrl != null) customUrl else misc.customDnsUrl,
                ),
            )
        }
        override fun onPrivateHideModeChange(index: Int) {
            updateMisc(misc.copy(privateHideMode = index.coerceIn(0, 1)))
        }
        override fun onOpenAudioOutput() {
            explain(
                audioOutputTitle,
                "Audio focus, volume balance, equalizer, effects and output sampling are Android-only in this build; iOS plays through AVAudioSession.",
                "音频焦点、音量平衡、均衡器、音效和输出采样率目前仅 Android 版提供；iOS 通过 AVAudioSession 播放。",
            )
        }
        override fun onOpenMedia3Settings() {
            explain(
                media3Title,
                "iOS uses libmpv instead of Media3/ExoPlayer, so the Media3 options do not apply.",
                "iOS 使用 libmpv 而不是 Media3 / ExoPlayer，因此 Media3 选项不适用。",
            )
        }
        override fun onOpenDebug() {
            explain(
                debugTitle,
                "The on-device debug log viewer is Android-only in this build.",
                "本机调试日志页面目前仅 Android 版提供。",
            )
        }
    }

    SharedSettingsPage(
        state = uiState,
        actions = actions,
        stateHolder = listState,
        scrollBehavior = scrollBehavior,
        contentPadding = contentPadding,
        backdrop = backdrop,
        layout = state.layout,
        onLayoutChange = state::updateLayout,
        themeMode = state.themeMode,
        onThemeModeChange = state::setThemeMode,
        language = state.language,
        onLanguageChange = state::setLanguage,
        versionName = versionName,
        onOpenGlassAppearance = onOpenGlassAppearance,
        onOpenAbout = onOpenAbout,
        capabilities = IosSettingsCapabilities,
        extraContent = {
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
        dialogs = {
            IosSkipSettingsDialog(
                show = showSkip,
                backdrop = backdrop,
                settings = state.playbackSettings,
                onDismiss = { showSkip = false },
                onApply = state::updatePlaybackSettings,
            )
            IosSettingsNoticeDialog(notice = notice, backdrop = backdrop, onDismiss = { notice = null })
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
        },
    )
}

/**
 * iOS supports the local library, the libmpv player, subscriptions and the shared appearance/layout choices.
 * Android-only engine rows (Media3, Surface/Texture rendering, PiP, gestures, audio output, debug log, APK cache,
 * spider pop-up guard, custom DNS, private space and its home-pull switch) are not rendered at all, instead of
 * opening an explanatory dialog.
 */
val IosSettingsCapabilities = SettingsCapabilities(
    homeKinds = listOf(LibraryKind.Music, LibraryKind.Videos, LibraryKind.Folders, LibraryKind.Aggregate),
    renderMode = false,
    autoPip = false,
    gestureSettings = false,
    subtitleStyle = false,
    defaultChannel = false,
    filterShortAudio = true,
    musicEffects = false,
    autoFetchSongMeta = false,
    musicSearchQueueMode = true,
    netMusicQuality = false,
    netMusicCache = false,
    cacheDownloads = false,
    spiderPopup = false,
    customDns = false,
    privateSpace = false,
    audioOutput = false,
    media3 = false,
    debug = false,
)
