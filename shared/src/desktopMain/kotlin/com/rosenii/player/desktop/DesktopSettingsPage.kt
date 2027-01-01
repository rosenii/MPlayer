package com.rosenii.player.desktop

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.rosenii.player.AppLanguage
import com.rosenii.player.AppLog
import com.rosenii.player.DesktopStore
import com.rosenii.player.SettingsKeys
import com.rosenii.player.library.LibraryKind
import com.rosenii.player.player.AudioEffectSettings
import com.rosenii.player.player.DragPreviewSetting
import com.rosenii.player.player.MpvEngineCore
import com.rosenii.player.player.PREF_ASPECT_MODE
import com.rosenii.player.player.PlayerController
import com.rosenii.player.player.SkipSettings
import com.rosenii.player.player.SubtitleStyle
import com.rosenii.player.resources.*
import com.rosenii.player.ui.AudioEffectsDialog
import com.rosenii.player.ui.LayoutSettings
import com.rosenii.player.ui.PageHorizontalPadding
import com.rosenii.player.ui.SkipSettingsDialog
import com.rosenii.player.ui.SubtitleStyleDialog
import com.rosenii.player.ui.pages.LocalOpenBackup
import com.rosenii.player.ui.pages.SettingsCapabilities
import com.rosenii.player.ui.pages.SettingsChoices
import com.rosenii.player.ui.pages.SharedSettingsActions
import com.rosenii.player.ui.pages.SharedSettingsPage
import com.rosenii.player.ui.pages.settingsUiState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.jetbrains.compose.resources.stringResource
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.ScrollBehavior
import top.yukonga.miuix.kmp.basic.SmallTitle
import top.yukonga.miuix.kmp.blur.Backdrop
import top.yukonga.miuix.kmp.preference.ArrowPreference

/** The pages that can stand in for Home here. */
internal val desktopHomeKinds =
    listOf(LibraryKind.Music, LibraryKind.Videos, LibraryKind.Folders, LibraryKind.Images, LibraryKind.Aggregate, LibraryKind.Emby)

/** Only the rows whose feature exists on Windows. */
private val DesktopSettingsCapabilities = SettingsCapabilities(
    customHome = true,
    homeKinds = desktopHomeKinds,
    backgroundPlayback = false,
    renderMode = false,
    autoPip = false,
    gestureSettings = false,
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
    privateSpace = false,
    privateHideMode = false,
    audioOutput = true,
    media3 = false,
    mpvConfig = true,
    debug = true,
    dragPreview = true,
)

private fun readChoices() = SettingsChoices(
    defaultAspect = DesktopStore.getInt(PREF_ASPECT_MODE, 0).coerceIn(0, 2),
    defaultChannel = DesktopStore.getInt(KEY_CHANNEL_MODE, 0).coerceIn(0, 2),
    netMusicCacheMb = netMusicCacheMb(),
    searchQueueMode = searchQueueMode(),
    netMusicQuality = SettingsKeys.QUALITY_LEVELS.indexOf(preferredNetQuality()),
    dragPreview = DesktopStore.getInt(DragPreviewSetting.KEY, 0).coerceIn(0, 2),
    autoFetchSongMeta = DesktopStore.getBoolean(SettingsKeys.AUTO_FETCH_SONG_META, true),
)

/** The shared settings page, wired to the Windows store, player and cache. */
@Composable
internal fun DesktopSettingsPage(
    state: LazyListState,
    scrollBehavior: ScrollBehavior,
    contentPadding: PaddingValues,
    backdrop: Backdrop,
    layout: LayoutSettings,
    onLayoutChange: (LayoutSettings) -> Unit,
    themeMode: Int,
    onThemeModeChange: (Int) -> Unit,
    language: AppLanguage,
    onLanguageChange: (AppLanguage) -> Unit,
    versionName: String,
    player: PlayerController,
    audioEngine: MpvEngineCore,
    activeHome: LibraryKind?,
    onPickAppHome: (LibraryKind?) -> Unit,
    proUnlocked: Boolean,
    onOpenPro: () -> Unit,
    onProLocked: () -> Unit,
    filterShortAudio: Boolean,
    onFilterShortAudioChange: (Boolean) -> Unit,
    onOpenGlassAppearance: () -> Unit,
    onOpenAbout: () -> Unit,
    onOpenBackup: () -> Unit,
    onOpenFolders: () -> Unit,
    onOpenMpvConfig: () -> Unit,
    onOpenDebug: () -> Unit,
    onOpenDownloads: () -> Unit,
) {
    var choices by remember { mutableStateOf(readChoices()) }
    var resume by remember { mutableStateOf(DesktopStore.getBoolean(KEY_RESUME, true)) }
    var subtitleStyle by remember { mutableStateOf(SubtitleStyle.read(DesktopStore)) }
    var skip by remember { mutableStateOf(SkipSettings.read(DesktopStore)) }
    var showSubtitleStyle by remember { mutableStateOf(false) }
    var showSkip by remember { mutableStateOf(false) }
    var showAudioEffects by remember { mutableStateOf(false) }
    var cacheSongs by remember { mutableStateOf<Int?>(null) }
    var cacheRevision by remember { mutableStateOf(0) }
    val scope = rememberCoroutineScope()

    LaunchedEffect(choices.netMusicCacheMb, cacheRevision) {
        cacheSongs = withContext(Dispatchers.IO) { runCatching { desktopMusicCache.entries().size }.getOrNull() }
    }

    val saveChoices: (SettingsChoices) -> Unit = { next ->
        val old = choices
        choices = next
        val editor = DesktopStore.edit()
        if (next.defaultAspect != old.defaultAspect) editor.putInt(PREF_ASPECT_MODE, next.defaultAspect)
        if (next.defaultChannel != old.defaultChannel) {
            editor.putInt(KEY_CHANNEL_MODE, next.defaultChannel)
            player.setChannelMode(next.defaultChannel)
        }
        if (next.dragPreview != old.dragPreview) editor.putInt(DragPreviewSetting.KEY, next.dragPreview)
        if (next.netMusicCacheMb != old.netMusicCacheMb) editor.putInt(SettingsKeys.NET_MUSIC_CACHE_MB, next.netMusicCacheMb)
        if (next.autoFetchSongMeta != old.autoFetchSongMeta) {
            editor.putBoolean(SettingsKeys.AUTO_FETCH_SONG_META, next.autoFetchSongMeta)
        }
        if (next.netMusicQuality != old.netMusicQuality) {
            editor.putString(SettingsKeys.NET_MUSIC_QUALITY, SettingsKeys.qualityAt(next.netMusicQuality))
        }
        if (next.searchQueueMode != old.searchQueueMode) editor.putInt(KEY_SEARCH_QUEUE, next.searchQueueMode)
        editor.apply()
        // A smaller limit (or "off") frees the space at once.
        if (next.netMusicCacheMb < old.netMusicCacheMb) {
            scope.launch {
                withContext(Dispatchers.IO) { runCatching { desktopMusicCache.trim() } }
                cacheRevision++
            }
        }
    }

    val actions = object : SharedSettingsActions(proUnlocked, layout, onLayoutChange, { choices }, saveChoices) {
        override fun onProLocked() = onProLocked.invoke()
        override fun onOpenPro() = onOpenPro.invoke()
        override fun onResumePlaybackChange(enabled: Boolean) {
            resume = enabled
            DesktopStore.edit().putBoolean(KEY_RESUME, enabled).apply()
        }
        override fun onOpenSubtitleStyle() = requirePro { showSubtitleStyle = true }
        override fun onOpenSkipSettings() {
            // The player menu may have changed them since this page was built.
            skip = SkipSettings.read(DesktopStore)
            showSkip = true
        }
        override fun onFilterShortAudioChange(enabled: Boolean) = onFilterShortAudioChange.invoke(enabled)
        override fun onClearNetMusicCache() {
            scope.launch {
                withContext(Dispatchers.IO) { runCatching { desktopMusicCache.clear() } }
                cacheRevision++
            }
        }
        override fun onPickAppHome(kind: LibraryKind?) = requirePro { onPickAppHome.invoke(kind) }
        override fun onOpenAudioOutput() {
            showAudioEffects = true
        }
        override fun onOpenMpvConfig() = onOpenMpvConfig.invoke()
        override fun onOpenDebug() = onOpenDebug.invoke()
        override fun onOpenCacheDownloads() = onOpenDownloads.invoke()
    }

    CompositionLocalProvider(LocalOpenBackup provides onOpenBackup) {
        SharedSettingsPage(
            state = settingsUiState(
                choices = choices,
                proUnlocked = proUnlocked,
                activeHome = activeHome,
                renderMode = 0,
                resumePlayback = resume,
                backgroundPlayback = false,
                filterShortAudio = filterShortAudio,
                media3Enabled = false,
                debugEnabled = AppLog.enabled,
                netMusicCacheSongs = cacheSongs,
            ),
            actions = actions,
            stateHolder = state,
            scrollBehavior = scrollBehavior,
            contentPadding = contentPadding,
            backdrop = backdrop,
            layout = layout,
            onLayoutChange = onLayoutChange,
            themeMode = themeMode,
            onThemeModeChange = onThemeModeChange,
            language = language,
            onLanguageChange = onLanguageChange,
            versionName = versionName,
            onOpenGlassAppearance = onOpenGlassAppearance,
            onOpenAbout = onOpenAbout,
            capabilities = DesktopSettingsCapabilities,
            extraContent = {
                item(key = "library-title") { SmallTitle(text = stringResource(Res.string.home_library)) }
                item(key = "library") {
                    Card(Modifier.padding(horizontal = PageHorizontalPadding).padding(bottom = 12.dp)) {
                        ArrowPreference(title = stringResource(Res.string.media_folders_title), onClick = onOpenFolders)
                    }
                }
            },
            dialogs = {
                AudioEffectsDialog(
                    show = showAudioEffects,
                    onDismiss = { showAudioEffects = false },
                    backdrop = backdrop,
                    audioFilters = audioEngine.audioFilters,
                    settings = AudioEffectSettings.read(DesktopStore),
                    onChange = {
                        it.save(DesktopStore)
                        audioEngine.setAudioEffects(it.dsp(), it.replayGain)
                    },
                )
                SubtitleStyleDialog(
                    show = showSubtitleStyle,
                    onDismiss = { showSubtitleStyle = false },
                    backdrop = backdrop,
                    style = subtitleStyle,
                    onStyleChange = {
                        subtitleStyle = it
                        it.save(DesktopStore)
                        player.setSubtitleStyle(it)
                    },
                )
                SkipSettingsDialog(
                    show = showSkip,
                    onDismiss = { showSkip = false },
                    backdrop = backdrop,
                    settings = skip,
                    onSettingsChange = {
                        skip = it
                        it.save(DesktopStore)
                        player.setSkipSettings(it)
                    },
                )
            },
        )
    }
}
