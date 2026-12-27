package com.rosenii.player.ui.pages

import com.rosenii.player.player.VideoBackend
import com.rosenii.player.SharedPreferencesStore
import com.rosenii.player.ui.save
import com.rosenii.player.ui.read
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import com.rosenii.player.AppLanguage
import com.rosenii.player.AppLog
import com.rosenii.player.BuildConfig
import com.rosenii.player.library.LibraryKind
import com.rosenii.player.library.PrivateHideMode
import com.rosenii.player.network.CustomDns
import com.rosenii.player.network.FetchedSongMeta
import com.rosenii.player.network.NetMusicQuality
import com.rosenii.player.network.NetworkMusicCache
import com.rosenii.player.network.SearchQueueMode
import com.rosenii.player.network.SpiderPopupGuard
import com.rosenii.player.player.DragPreview
import com.rosenii.player.player.DragPreviewSetting
import com.rosenii.player.player.PREF_ASPECT_MODE
import com.rosenii.player.player.PREF_AUTO_PIP
import com.rosenii.player.player.PREF_CHANNEL_MODE
import com.rosenii.player.player.SkipSettings
import com.rosenii.player.player.SubtitleStyle
import com.rosenii.player.ui.HomePages
import com.rosenii.player.ui.LayoutSettings
import com.rosenii.player.ui.SkipSettingsDialog
import com.rosenii.player.ui.SubtitleStyleDialog
import com.rosenii.player.ui.toastProLocked
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import top.yukonga.miuix.kmp.basic.ScrollBehavior
import top.yukonga.miuix.kmp.blur.Backdrop

/**
 * Android settings entry point. The layout, cards, menus and dialogs are the shared [SharedSettingsPage];
 * this function only reads Android's persisted preferences and updates the Android engines from its callbacks.
 */
@Composable
fun SettingsPage(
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
    renderMode: Int,
    onRenderModeChange: (Int) -> Unit,
    resumePlayback: Boolean,
    onResumePlaybackChange: (Boolean) -> Unit,
    backgroundPlayback: Boolean,
    onBackgroundPlaybackChange: (Boolean) -> Unit,
    filterShortAudio: Boolean,
    onFilterShortAudioChange: (Boolean) -> Unit,
    onOpenGestureSettings: () -> Unit,
    onOpenGlassAppearance: () -> Unit,
    media3Enabled: Boolean,
    onOpenMedia3Settings: () -> Unit,
    onOpenAudioOutput: () -> Unit,
    proUnlocked: Boolean,
    onOpenPro: () -> Unit,
    onOpenMpvConfig: () -> Unit,
    onOpenDebug: () -> Unit,
    onOpenCacheDownloads: () -> Unit,
    onOpenAbout: () -> Unit,
    homePages: HomePages = HomePages(),
    onPickAppHome: (LibraryKind?) -> Unit = {},
) {
    val context = LocalContext.current
    val prefs = remember(context) { context.getSharedPreferences("settings", android.content.Context.MODE_PRIVATE) }
    var skipSettings by remember { mutableStateOf(SkipSettings.read(SharedPreferencesStore(prefs))) }
    var showSubtitleStyle by remember { mutableStateOf(false) }
    var showSkipSettings by remember { mutableStateOf(false) }
    var netMusicCacheSongs by remember { mutableStateOf<Int?>(null) }
    val settingsScope = rememberCoroutineScope()
    var choices by remember {
        mutableStateOf(
            SettingsChoices(
                autoPip = prefs.getBoolean(PREF_AUTO_PIP, true),
                defaultAspect = prefs.getInt(PREF_ASPECT_MODE, 0).coerceIn(0, 2),
                dragPreview = DragPreviewSetting.read(SharedPreferencesStore(prefs)).ordinal,
                defaultChannel = prefs.getInt(PREF_CHANNEL_MODE, 0).coerceIn(0, 2),
                autoFetchSongMeta = prefs.getBoolean(FetchedSongMeta.PREF_AUTO, true),
                searchQueueMode = SearchQueueMode.mode(context),
                netMusicQuality = NetMusicQuality.index(context),
                netMusicCacheMb = NetworkMusicCache.limitMb(context),
                spiderPopupMode = SpiderPopupGuard.mode,
                customDnsChoice = CustomDns.choice(context).ordinal,
                customDnsUrl = CustomDns.customUrl(context),
                privateHideMode = PrivateHideMode.mode(context).ordinal,
            ),
        )
    }
    // Each choice has its own store, some with side effects: only what changed is written.
    val saveChoices: (SettingsChoices) -> Unit = { next ->
        val old = choices
        choices = next
        prefs.edit().apply {
            if (next.autoPip != old.autoPip) putBoolean(PREF_AUTO_PIP, next.autoPip)
            if (next.defaultAspect != old.defaultAspect) putInt(PREF_ASPECT_MODE, next.defaultAspect)
            if (next.defaultChannel != old.defaultChannel) putInt(PREF_CHANNEL_MODE, next.defaultChannel)
            if (next.autoFetchSongMeta != old.autoFetchSongMeta) putBoolean(FetchedSongMeta.PREF_AUTO, next.autoFetchSongMeta)
        }.apply()
        if (next.dragPreview != old.dragPreview) {
            DragPreviewSetting.write(SharedPreferencesStore(prefs), DragPreview.entries[next.dragPreview.coerceIn(0, 2)])
        }
        if (next.searchQueueMode != old.searchQueueMode) SearchQueueMode.setMode(context, next.searchQueueMode)
        if (next.netMusicQuality != old.netMusicQuality) NetMusicQuality.setIndex(context, next.netMusicQuality)
        if (next.netMusicCacheMb != old.netMusicCacheMb) NetworkMusicCache.setLimitMb(context, next.netMusicCacheMb)
        if (next.spiderPopupMode != old.spiderPopupMode) SpiderPopupGuard.setMode(context, next.spiderPopupMode)
        if (next.customDnsChoice != old.customDnsChoice || next.customDnsUrl != old.customDnsUrl) {
            val picked = CustomDns.Choice.entries[next.customDnsChoice]
            if (picked == CustomDns.Choice.Custom) CustomDns.set(context, picked, next.customDnsUrl) else CustomDns.set(context, picked)
        }
        if (next.privateHideMode != old.privateHideMode) {
            PrivateHideMode.set(context, PrivateHideMode.Mode.entries[next.privateHideMode])
        }
    }
    LaunchedEffect(choices.netMusicCacheMb) {
        netMusicCacheSongs = if (choices.netMusicCacheMb > 0) {
            withContext(Dispatchers.IO) {
                runCatching { NetworkMusicCache.songCount(context) }.getOrDefault(0)
            }
        } else {
            null
        }
    }

    val uiState = settingsUiState(
        choices = choices,
        proUnlocked = proUnlocked,
        activeHome = homePages.active,
        renderMode = renderMode,
        resumePlayback = resumePlayback,
        backgroundPlayback = backgroundPlayback,
        filterShortAudio = filterShortAudio,
        media3Enabled = media3Enabled,
        debugEnabled = AppLog.enabled,
        netMusicCacheSongs = netMusicCacheSongs,
    )
    val actions = object : SharedSettingsActions(proUnlocked, layout, onLayoutChange, { choices }, saveChoices) {
        override fun onProLocked() = context.toastProLocked()
        override fun onOpenPro() = onOpenPro()
        override fun onPickAppHome(kind: LibraryKind?) = onPickAppHome(kind)
        override fun onRenderModeChange(index: Int) = onRenderModeChange(index)
        override fun onResumePlaybackChange(enabled: Boolean) = onResumePlaybackChange(enabled)
        override fun onBackgroundPlaybackChange(enabled: Boolean) = onBackgroundPlaybackChange(enabled)
        override fun onOpenGestureSettings() = onOpenGestureSettings()
        override fun onOpenSubtitleStyle() = requirePro { showSubtitleStyle = true }
        override fun onOpenSkipSettings() { showSkipSettings = true }
        override fun onFilterShortAudioChange(enabled: Boolean) = onFilterShortAudioChange(enabled)
        override fun onClearNetMusicCache() {
            settingsScope.launch {
                netMusicCacheSongs = withContext(Dispatchers.IO) {
                    runCatching {
                        NetworkMusicCache.clearAll(context)
                        NetworkMusicCache.songCount(context)
                    }.getOrDefault(0)
                }
            }
        }
        override fun onOpenCacheDownloads() = onOpenCacheDownloads()
        override fun onOpenAudioOutput() = onOpenAudioOutput()
        override fun onOpenMedia3Settings() = onOpenMedia3Settings()
        override fun onOpenMpvConfig() = onOpenMpvConfig()
        override fun onOpenDebug() = onOpenDebug()
    }

    SharedSettingsPage(
        state = uiState,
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
        versionName = BuildConfig.VERSION_NAME,
        onOpenGlassAppearance = onOpenGlassAppearance,
        onOpenAbout = onOpenAbout,
        // The mpv build has no Media3 player, so its configuration entry is left out.
        capabilities = SettingsCapabilities(media3 = !VideoBackend.musicOnMpv, mpvConfig = VideoBackend.musicOnMpv),
        dialogs = {
            SubtitleStyleDialog(
                secondaryStylable = com.rosenii.player.ui.SECONDARY_STYLABLE,
                show = showSubtitleStyle,
                onDismiss = { showSubtitleStyle = false },
                backdrop = backdrop,
                style = SubtitleStyle.read(prefs),
                onStyleChange = { it.save(prefs) },
            )
            SkipSettingsDialog(
                show = showSkipSettings,
                onDismiss = { showSkipSettings = false },
                backdrop = backdrop,
                settings = skipSettings,
                onSettingsChange = {
                    skipSettings = it
                    it.save(SharedPreferencesStore(prefs))
                },
            )
        },
    )
}
