package com.rosenii.player

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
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
import com.rosenii.player.resources.settings_custom_home_no_emby
import com.rosenii.player.resources.settings_auto_pip
import com.rosenii.player.resources.settings_render
import com.rosenii.player.resources.subtitle_style
import com.rosenii.player.ui.PageHorizontalPadding
import com.rosenii.player.ui.pages.SettingsChoices
import com.rosenii.player.ui.pages.SharedSettingsActions
import com.rosenii.player.ui.pages.settingsUiState
import com.rosenii.player.ui.pages.SettingsCapabilities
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
import kotlinx.coroutines.launch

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
    onOpenGestureSettings: () -> Unit,
    onOpenGlassAppearance: () -> Unit,
    onOpenAbout: () -> Unit,
    onOpenDebug: () -> Unit,
    onOpenMpvConfig: () -> Unit,
    onOpenCacheDownloads: () -> Unit,
    onClearLibrary: () -> Unit,
) {
    val misc = state.misc
    var showSkip by remember { mutableStateOf(false) }
    var showSubtitleStyle by remember { mutableStateOf(false) }
    var showAudioEffects by remember { mutableStateOf(false) }
    var confirmClear by remember { mutableStateOf(false) }
    var notice by remember { mutableStateOf<IosSettingsNotice?>(null) }
    val settingsScope = rememberCoroutineScope()
    var cacheSongs by remember { mutableStateOf<Int?>(null) }
    var cacheRevision by remember { mutableIntStateOf(0) }
    LaunchedEffect(state.misc.netMusicCacheMb, cacheRevision) {
        cacheSongs = if (state.misc.netMusicCacheMb > 0) {
            runCatching { IosMusicCache.songCount() }.getOrNull()
        } else {
            null
        }
    }
    val gestureTitle = stringResource(Res.string.gesture_title)
    val subtitleTitle = stringResource(Res.string.subtitle_style)
    val proTitle = stringResource(Res.string.pro_title)
    val proLocked = stringResource(Res.string.pro_locked_toast)
    val noEmbySource = stringResource(Res.string.settings_custom_home_no_emby)

    val playback = state.playbackSettings
    val choices = {
        SettingsChoices(
            autoPip = state.misc.autoPip,
            defaultAspect = state.playbackSettings.defaultAspect,
            defaultChannel = state.misc.defaultChannel,
            autoFetchSongMeta = state.misc.autoFetchSongMeta,
            dragPreview = state.misc.dragPreview,
            searchQueueMode = state.misc.searchQueueMode,
            netMusicQuality = state.misc.netMusicQuality,
            netMusicCacheMb = state.misc.netMusicCacheMb,
            spiderPopupMode = state.misc.spiderPopupMode,
            customDnsChoice = state.misc.customDnsChoice,
            customDnsUrl = state.misc.customDnsUrl,
            privateHideMode = state.misc.privateHideMode,
        )
    }
    val saveChoices: (SettingsChoices) -> Unit = { next ->
        state.updateMisc(
            state.misc.copy(
                autoPip = next.autoPip,
                defaultChannel = next.defaultChannel,
                autoFetchSongMeta = next.autoFetchSongMeta,
                dragPreview = next.dragPreview,
                searchQueueMode = next.searchQueueMode,
                netMusicQuality = next.netMusicQuality,
                netMusicCacheMb = next.netMusicCacheMb,
                spiderPopupMode = next.spiderPopupMode,
                customDnsChoice = next.customDnsChoice,
                customDnsUrl = next.customDnsUrl,
                privateHideMode = next.privateHideMode,
            ),
        )
        // The aspect belongs to the player's settings.
        if (next.defaultAspect != state.playbackSettings.defaultAspect) {
            state.updatePlaybackSettings(state.playbackSettings.copy(defaultAspect = next.defaultAspect))
        }
    }
    val uiState = settingsUiState(
        choices = choices(),
        proUnlocked = misc.proUnlocked,
        activeHome = state.activeHome,
        renderMode = misc.renderMode,
        resumePlayback = playback.resumePlayback,
        backgroundPlayback = playback.backgroundPlayback,
        filterShortAudio = playback.filterShortAudio,
        media3Enabled = misc.media3Enabled,
        debugEnabled = AppLog.enabled,
        netMusicCacheSongs = cacheSongs,
    )
    val actions = object : SharedSettingsActions(misc.proUnlocked, state.layout, state::updateLayout, choices, saveChoices) {
        override fun onProLocked() {
            notice = IosSettingsNotice(proTitle, proLocked)
        }
        override fun onOpenPro() = onOpenPro()
        override fun onPickAppHome(kind: LibraryKind?) = requirePro {
            if (kind == LibraryKind.Emby) {
                val sources = state.network.sources.filter { it.type == IosNetworkType.Emby }
                if (sources.none { it.id == state.homeEmbySource }) {
                    val first = sources.firstOrNull()
                    if (first == null) {
                        state.toast = IosToast(noEmbySource)
                        return@requirePro
                    }
                    state.updateHomeEmbySource(first.id)
                }
            }
            state.pickHomePage(kind)
        }
        // Not rendered on iOS (see IosSettingsCapabilities).
        override fun onRenderModeChange(index: Int) = Unit
        override fun onResumePlaybackChange(enabled: Boolean) {
            state.updatePlaybackSettings(state.playbackSettings.copy(resumePlayback = enabled))
        }
        override fun onBackgroundPlaybackChange(enabled: Boolean) {
            state.updatePlaybackSettings(state.playbackSettings.copy(backgroundPlayback = enabled))
        }
        // Not rendered on iOS (see IosSettingsCapabilities).
        override fun onAutoPipChange(enabled: Boolean) = Unit
        override fun onOpenGestureSettings() = onOpenGestureSettings.invoke()
        override fun onOpenSubtitleStyle() = requirePro { showSubtitleStyle = true }
        override fun onOpenSkipSettings() { showSkip = true }
        override fun onFilterShortAudioChange(enabled: Boolean) {
            state.updatePlaybackSettings(state.playbackSettings.copy(filterShortAudio = enabled))
        }
        // Not rendered on iOS (see IosSettingsCapabilities).
        override fun onOpenCacheDownloads() = onOpenCacheDownloads()
        override fun onClearNetMusicCache() {
            settingsScope.launch {
                runCatching { IosMusicCache.clearAll() }
                cacheRevision++
            }
        }
        override fun onOpenAudioOutput() { showAudioEffects = true }
        // Not rendered on iOS (see IosSettingsCapabilities).
        override fun onOpenMedia3Settings() = Unit
        override fun onOpenDebug() = onOpenDebug.invoke()
        override fun onOpenMpvConfig() = onOpenMpvConfig.invoke()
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
            com.rosenii.player.ui.SubtitleStyleDialog(
                show = showSubtitleStyle,
                onDismiss = { showSubtitleStyle = false },
                backdrop = backdrop,
                style = com.rosenii.player.player.SubtitleStyle.read(state.store),
                onStyleChange = { it.save(state.store) },
            )
            com.rosenii.player.ui.AudioEffectsDialog(
                show = showAudioEffects,
                onDismiss = { showAudioEffects = false },
                backdrop = backdrop,
                audioFilters = (PlayerEngineBridge.engine as? com.rosenii.player.player.MpvEngineCore)?.audioFilters.orEmpty(),
                settings = com.rosenii.player.player.AudioEffectSettings.read(state.store),
                onChange = {
                    it.save(state.store)
                    applyIosAudioEffects(state.store)
                },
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
 * Android-only engine rows (Media3, Surface/Texture rendering, PiP, APK cache,
 * spider pop-up guard, custom DNS, private space and its home-pull switch) are not rendered at all, instead of
 * opening an explanatory dialog.
 */
val IosSettingsCapabilities = SettingsCapabilities(
    homeKinds = listOf(LibraryKind.Music, LibraryKind.Videos, LibraryKind.Folders, LibraryKind.Images, LibraryKind.Aggregate, LibraryKind.Emby),
    renderMode = false,
    autoPip = false,
    gestureSettings = true,
    subtitleStyle = true,
    defaultChannel = true,
    filterShortAudio = true,
    musicEffects = true,
    autoFetchSongMeta = true,
    musicSearchQueueMode = true,
    netMusicQuality = true,
    netMusicCache = true,
    cacheDownloads = true,
    spiderPopup = false,
    customDns = false,
    privateSpace = true,
    privateHideMode = false,
    audioOutput = true,
    media3 = false,
    mpvConfig = true,
    debug = true,
)
