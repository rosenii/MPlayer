package com.rosenii.player.ui.pages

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
    onOpenDebug: () -> Unit,
    onOpenCacheDownloads: () -> Unit,
    onOpenAbout: () -> Unit,
    homePages: HomePages = HomePages(),
    onPickAppHome: (LibraryKind?) -> Unit = {},
) {
    val context = LocalContext.current
    val prefs = remember(context) { context.getSharedPreferences("settings", android.content.Context.MODE_PRIVATE) }
    var skipSettings by remember { mutableStateOf(SkipSettings.read(prefs)) }
    var defaultAspect by remember { mutableStateOf(prefs.getInt(PREF_ASPECT_MODE, 0).coerceIn(0, 2)) }
    var defaultChannel by remember { mutableStateOf(prefs.getInt(PREF_CHANNEL_MODE, 0).coerceIn(0, 2)) }
    var showSubtitleStyle by remember { mutableStateOf(false) }
    var showSkipSettings by remember { mutableStateOf(false) }
    var netMusicQuality by remember { mutableStateOf(NetMusicQuality.index(context)) }
    var netMusicCacheMb by remember { mutableStateOf(NetworkMusicCache.limitMb(context)) }
    var netMusicCacheSongs by remember { mutableStateOf<Int?>(null) }
    val settingsScope = rememberCoroutineScope()
    LaunchedEffect(netMusicCacheMb) {
        netMusicCacheSongs = if (netMusicCacheMb > 0) {
            withContext(Dispatchers.IO) {
                runCatching { NetworkMusicCache.songCount(context) }.getOrDefault(0)
            }
        } else {
            null
        }
    }
    var autoPip by remember { mutableStateOf(prefs.getBoolean(PREF_AUTO_PIP, true)) }
    var autoFetchSongMeta by remember { mutableStateOf(prefs.getBoolean(FetchedSongMeta.PREF_AUTO, true)) }
    var spiderPopupMode by remember { mutableStateOf(SpiderPopupGuard.mode) }
    var customDnsChoice by remember { mutableStateOf(CustomDns.choice(context).ordinal) }
    var customDnsUrl by remember { mutableStateOf(CustomDns.customUrl(context)) }
    var privateHideMode by remember { mutableStateOf(PrivateHideMode.mode(context).ordinal) }
    var searchQueueMode by remember { mutableStateOf(SearchQueueMode.mode(context)) }

    val uiState = SettingsUiState(
        proUnlocked = proUnlocked,
        activeHome = homePages.active,
        renderMode = renderMode,
        resumePlayback = resumePlayback,
        backgroundPlayback = backgroundPlayback,
        autoPip = autoPip,
        defaultAspect = defaultAspect,
        defaultChannel = defaultChannel,
        filterShortAudio = filterShortAudio,
        autoFetchSongMeta = autoFetchSongMeta,
        searchQueueMode = searchQueueMode,
        netMusicQuality = netMusicQuality,
        netMusicCacheMb = netMusicCacheMb,
        netMusicCacheSongs = netMusicCacheSongs,
        spiderPopupMode = spiderPopupMode,
        customDnsChoice = customDnsChoice,
        customDnsUrl = customDnsUrl,
        privateHideMode = privateHideMode,
        media3Enabled = media3Enabled,
        debugEnabled = AppLog.enabled,
    )
    val actions = object : SettingsUiActions {
        override fun onOpenPro() = onOpenPro()
        override fun onPickAppHome(kind: LibraryKind?) = onPickAppHome(kind)
        override fun onHomePullPrivateChange(enabled: Boolean) {
            if (proUnlocked) onLayoutChange(layout.copy(homePullPrivate = enabled)) else context.toastProLocked()
        }
        override fun onRenderModeChange(index: Int) = onRenderModeChange(index)
        override fun onResumePlaybackChange(enabled: Boolean) = onResumePlaybackChange(enabled)
        override fun onBackgroundPlaybackChange(enabled: Boolean) = onBackgroundPlaybackChange(enabled)
        override fun onAutoPipChange(enabled: Boolean) {
            autoPip = enabled
            prefs.edit().putBoolean(PREF_AUTO_PIP, enabled).apply()
        }
        override fun onOpenGestureSettings() = onOpenGestureSettings()
        override fun onOpenSubtitleStyle() {
            if (proUnlocked) showSubtitleStyle = true else context.toastProLocked()
        }
        override fun onDefaultAspectChange(index: Int) {
            defaultAspect = index.coerceIn(0, 2)
            prefs.edit().putInt(PREF_ASPECT_MODE, defaultAspect).apply()
        }
        override fun onDefaultChannelChange(index: Int) {
            defaultChannel = index.coerceIn(0, 2)
            prefs.edit().putInt(PREF_CHANNEL_MODE, defaultChannel).apply()
        }
        override fun onOpenSkipSettings() { showSkipSettings = true }
        override fun onFilterShortAudioChange(enabled: Boolean) = onFilterShortAudioChange(enabled)
        override fun onMusicFlowChange(enabled: Boolean) = onLayoutChange(layout.copy(musicFlowBackground = enabled))
        override fun onMusicLyricsBlurChange(enabled: Boolean) {
            if (proUnlocked) onLayoutChange(layout.copy(musicLyricsBlur = enabled)) else context.toastProLocked()
        }
        override fun onAutoFetchSongMetaChange(enabled: Boolean) {
            autoFetchSongMeta = enabled
            prefs.edit().putBoolean(FetchedSongMeta.PREF_AUTO, enabled).apply()
        }
        override fun onMusicMiniLyricsChange(enabled: Boolean) = onLayoutChange(layout.copy(musicMiniLyrics = enabled))
        override fun onSearchQueueModeChange(index: Int) {
            searchQueueMode = index.coerceIn(0, 2)
            SearchQueueMode.setMode(context, searchQueueMode)
        }
        override fun onNetMusicQualityChange(index: Int) {
            netMusicQuality = index.coerceIn(0, 4)
            NetMusicQuality.setIndex(context, netMusicQuality)
        }
        override fun onNetMusicCacheChange(index: Int, megabytes: Int) {
            netMusicCacheMb = megabytes
            NetworkMusicCache.setLimitMb(context, megabytes)
        }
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
        override fun onSpiderPopupModeChange(index: Int) {
            spiderPopupMode = index.coerceIn(0, 2)
            SpiderPopupGuard.setMode(context, spiderPopupMode)
        }
        override fun onCustomDnsChange(choice: Int, customUrl: String?) {
            val picked = CustomDns.Choice.entries.getOrNull(choice) ?: return
            customDnsChoice = picked.ordinal
            if (picked == CustomDns.Choice.Custom) {
                val url = customUrl ?: return
                customDnsUrl = url
                CustomDns.set(context, picked, url)
            } else {
                CustomDns.set(context, picked)
            }
        }
        override fun onPrivateHideModeChange(index: Int) {
            val picked = PrivateHideMode.Mode.entries.getOrNull(index) ?: return
            privateHideMode = picked.ordinal
            PrivateHideMode.set(context, picked)
        }
        override fun onOpenAudioOutput() = onOpenAudioOutput()
        override fun onOpenMedia3Settings() = onOpenMedia3Settings()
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
        dialogs = {
            SubtitleStyleDialog(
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
                    it.save(prefs)
                },
            )
        },
    )
}
