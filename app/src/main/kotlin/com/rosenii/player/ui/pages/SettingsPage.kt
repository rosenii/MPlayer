package com.rosenii.player.ui.pages

import android.widget.Toast
import com.rosenii.player.ui.AppGlass
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.rosenii.player.AppLanguage
import com.rosenii.player.AppLog
import com.rosenii.player.BuildConfig
import com.rosenii.player.R
import com.rosenii.player.player.PREF_AUTO_PIP
import com.rosenii.player.player.PREF_ASPECT_MODE
import com.rosenii.player.player.PREF_CHANNEL_MODE
import com.rosenii.player.player.SkipSettings
import com.rosenii.player.player.SubtitleStyle
import com.rosenii.player.ui.SkipSettingsDialog
import com.rosenii.player.ui.SubtitleStyleDialog
import com.rosenii.player.ui.FileLayout
import com.rosenii.player.ui.Destination
import com.rosenii.player.ui.HomePages
import com.rosenii.player.library.LibraryKind
import com.rosenii.player.ui.LayoutSettings
import com.rosenii.player.ui.PageHorizontalPadding
import com.rosenii.player.ui.PageList
import com.rosenii.player.ui.LocalProUnlocked
import com.rosenii.player.ui.toastProLocked
import top.yukonga.miuix.kmp.basic.BasicComponent
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.ScrollBehavior
import top.yukonga.miuix.kmp.basic.SmallTitle
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.blur.Backdrop
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import top.yukonga.miuix.kmp.glass.GlassBottomSheet
import top.yukonga.miuix.kmp.glass.GlassDialog
import top.yukonga.miuix.kmp.glass.GlassDialogButton
import top.yukonga.miuix.kmp.glass.GlassDialogButtonRole
import top.yukonga.miuix.kmp.glass.GlassDropdownPreference
import top.yukonga.miuix.kmp.preference.ArrowPreference
import top.yukonga.miuix.kmp.preference.SwitchPreference
import top.yukonga.miuix.kmp.theme.MiuixTheme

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
    val themeItems = listOf(
        stringResource(R.string.settings_theme_system),
        stringResource(R.string.settings_theme_light),
        stringResource(R.string.settings_theme_dark),
    )
    val languageItems = AppLanguage.entries.map { it.nativeName ?: stringResource(R.string.settings_language_system) }
    val renderItems = listOf(
        stringResource(R.string.settings_render_surface),
        stringResource(R.string.settings_render_texture),
    )
    val fileLayoutItems = listOf(
        stringResource(R.string.settings_file_list),
        stringResource(R.string.settings_file_grid),
    )
    // 自定义首页: which page the Home tab shows. null = the regular Home.
    val appHomeKinds = listOf(
        null,
        LibraryKind.Music,
        LibraryKind.Videos,
        LibraryKind.Folders,
        LibraryKind.Images,
        LibraryKind.Aggregate,
        LibraryKind.Emby,
    )
    val appHomeItems = listOf(
        stringResource(R.string.home_default),
        stringResource(R.string.browse_music),
        stringResource(R.string.browse_videos),
        stringResource(R.string.browse_folders),
        stringResource(R.string.browse_images),
        stringResource(R.string.aggregate_title),
        "Emby",
    )
    val appHomeSelected = appHomeKinds.indexOf(homePages.active.takeIf { proUnlocked }).coerceAtLeast(0)
    var showHomeContentSheet by remember { mutableStateOf(false) }
    var showNavContentSheet by remember { mutableStateOf(false) }

    // Playback defaults that the player reads from the shared "settings" prefs when a video opens.
    val context = LocalContext.current
    val prefs = remember(context) { context.getSharedPreferences("settings", android.content.Context.MODE_PRIVATE) }
    var subtitleStyle by remember { mutableStateOf(SubtitleStyle.read(prefs)) }
    var skipSettings by remember { mutableStateOf(SkipSettings.read(prefs)) }
    var defaultAspect by remember { mutableStateOf(prefs.getInt(PREF_ASPECT_MODE, 0).coerceIn(0, 2)) }
    var defaultChannel by remember { mutableStateOf(prefs.getInt(PREF_CHANNEL_MODE, 0).coerceIn(0, 2)) }
    var showSubtitleStyle by remember { mutableStateOf(false) }
    var netMusicQuality by remember { mutableStateOf(com.rosenii.player.network.NetMusicQuality.index(context)) }
    var netMusicCacheMb by remember { mutableStateOf(com.rosenii.player.network.NetworkMusicCache.limitMb(context)) }
    // Songs in the network music cache (null until counted); only counted while the cache is on.
    var netMusicCacheSongs by remember { mutableStateOf<Int?>(null) }
    var showClearNetMusicCache by remember { mutableStateOf(false) }
    val settingsScope = rememberCoroutineScope()
    LaunchedEffect(netMusicCacheMb) {
        netMusicCacheSongs = if (netMusicCacheMb > 0) {
            withContext(Dispatchers.IO) {
                runCatching { com.rosenii.player.network.NetworkMusicCache.songCount(context) }.getOrDefault(0)
            }
        } else {
            null
        }
    }
    var autoPip by remember { mutableStateOf(prefs.getBoolean(PREF_AUTO_PIP, true)) }
    var autoFetchSongMeta by remember { mutableStateOf(prefs.getBoolean(com.rosenii.player.network.FetchedSongMeta.PREF_AUTO, true)) }
    var spiderPopupMode by remember { mutableStateOf(com.rosenii.player.network.SpiderPopupGuard.mode) }
    val spiderPopupItems = listOf(
        stringResource(R.string.settings_spider_popup_allow),
        stringResource(R.string.settings_spider_popup_smart),
        stringResource(R.string.settings_spider_popup_block),
    )
    var customDnsChoice by remember { mutableStateOf(com.rosenii.player.network.CustomDns.choice(context)) }
    var customDnsUrl by remember { mutableStateOf(com.rosenii.player.network.CustomDns.customUrl(context)) }
    var showCustomDns by remember { mutableStateOf(false) }
    var customDnsInput by remember { mutableStateOf("") }
    val customDnsItems = listOf(
        stringResource(R.string.settings_custom_dns_system),
        "Google",
        "Cloudflare",
        stringResource(R.string.settings_custom_dns_alidns),
        stringResource(R.string.settings_custom_dns_dnspod),
        "Quad9",
        stringResource(R.string.settings_custom_dns_custom),
    )
    var privateHideMode by remember { mutableStateOf(com.rosenii.player.library.PrivateHideMode.mode(context)) }
    val privateHideItems = listOf(
        stringResource(R.string.settings_private_hide_move),
        stringResource(R.string.settings_private_hide_in_app),
    )
    var searchQueueMode by remember { mutableStateOf(com.rosenii.player.network.SearchQueueMode.mode(context)) }
    val searchQueueModeItems = listOf(
        stringResource(R.string.settings_search_queue_current),
        stringResource(R.string.settings_search_queue_loaded),
        stringResource(R.string.settings_search_queue_new),
    )
    val netMusicQualityItems = listOf(
        stringResource(R.string.music_quality_low),
        stringResource(R.string.music_quality_standard),
        stringResource(R.string.music_quality_high),
        stringResource(R.string.music_quality_super),
        stringResource(R.string.music_quality_lossless),
    )
    val netMusicCacheItems = listOf(
        stringResource(R.string.settings_net_music_cache_off), "100 MB", "200 MB", "500 MB", "1 GB",
    )
    val pro = LocalProUnlocked.current
    var showSkipSettings by remember { mutableStateOf(false) }
    val aspectItems = listOf(
        stringResource(R.string.player_aspect_original),
        stringResource(R.string.player_aspect_fill),
        stringResource(R.string.player_aspect_crop),
    )
    val channelItems = listOf(
        stringResource(R.string.audio_channels_auto),
        stringResource(R.string.audio_channels_stereo),
        stringResource(R.string.audio_channels_mono),
    )

    val recentValue = if (layout.homeRecentLimit == 0) {
        stringResource(R.string.settings_hidden)
    } else {
        stringResource(R.string.settings_show_count, layout.homeRecentLimit)
    }
    val addedValue = if (layout.homeAddedLimit == 0) {
        stringResource(R.string.settings_hidden)
    } else {
        stringResource(R.string.settings_show_count, layout.homeAddedLimit)
    }
    val favoritesValue = if (layout.homeFavoritesLimit == 0) {
        stringResource(R.string.settings_hidden)
    } else {
        stringResource(R.string.settings_show_count, layout.homeFavoritesLimit)
    }
    val libraryValue = stringResource(
        if (layout.homeLibraryVisible) R.string.settings_shown else R.string.settings_hidden,
    )
    val navLabels = Destination.entries.associateWith { stringResource(it.label) }
    val navContentSummary = Destination.entries
        .filter { it != Destination.Settings && layout.navVisible(it) }
        .joinToString(" · ") { navLabels.getValue(it) }
        .ifEmpty { stringResource(R.string.settings_hidden) }
    val homeContentSummary = stringResource(
        R.string.settings_home_content_summary,
        stringResource(R.string.settings_home_recent_value, recentValue),
        stringResource(R.string.settings_home_favorites_value, favoritesValue),
        stringResource(R.string.settings_home_added_value, addedValue),
        stringResource(R.string.settings_home_library_value, libraryValue),
    )

    PageList(state, scrollBehavior, contentPadding) {
        item(key = "pro-title") { SmallTitle(text = stringResource(R.string.pro_title)) }
        item(key = "pro") {
            if (proUnlocked) {
                Card(modifier = Modifier.padding(horizontal = PageHorizontalPadding).padding(bottom = 12.dp)) {
                    ArrowPreference(
                        title = stringResource(R.string.pro_title),
                        summary = stringResource(R.string.pro_entry_summary_on),
                        onClick = onOpenPro,
                    )
                }
            } else {
                Column(
                    modifier = Modifier
                        .padding(horizontal = PageHorizontalPadding)
                        .padding(bottom = 12.dp)
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(16.dp))
                        .background(Brush.horizontalGradient(listOf(GoldStart, GoldEnd)))
                        .clickable(onClick = onOpenPro)
                        .padding(horizontal = 16.dp, vertical = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    Text(
                        text = stringResource(R.string.pro_title),
                        color = GoldText,
                        fontSize = MiuixTheme.textStyles.headline1.fontSize,
                    )
                    Text(
                        text = stringResource(R.string.pro_entry_summary_off),
                        color = GoldText.copy(alpha = 0.7f),
                        fontSize = MiuixTheme.textStyles.body2.fontSize,
                    )
                }
            }
        }
        item(key = "appearance-title") { SmallTitle(text = stringResource(R.string.settings_appearance)) }
        item(key = "appearance") {
            Card(modifier = Modifier.padding(horizontal = PageHorizontalPadding).padding(bottom = 12.dp)) {
                GlassDropdownPreference(
                    title = stringResource(R.string.settings_theme),
                    items = themeItems,
                    selectedIndex = themeMode,
                    onSelectedIndexChange = onThemeModeChange,
                    backdrop = backdrop,
                )
                GlassDropdownPreference(
                    title = stringResource(R.string.settings_language),
                    items = languageItems,
                    selectedIndex = language.ordinal,
                    onSelectedIndexChange = { onLanguageChange(AppLanguage.entries[it]) },
                    backdrop = backdrop,
                )
                ArrowPreference(
                    title = stringResource(R.string.glass_title),
                    summary = stringResource(R.string.glass_entry_summary),
                    onClick = onOpenGlassAppearance,
                )
            }
        }
        item(key = "layout-title") { SmallTitle(text = stringResource(R.string.settings_layout)) }
        item(key = "layout") {
            Card(modifier = Modifier.padding(horizontal = PageHorizontalPadding).padding(bottom = 12.dp)) {
                GlassDropdownPreference(
                    title = stringResource(R.string.settings_file_style),
                    items = fileLayoutItems,
                    selectedIndex = layout.fileLayout.ordinal,
                    onSelectedIndexChange = { index ->
                        onLayoutChange(layout.withFileLayout(FileLayout.entries[index]))
                    },
                    backdrop = backdrop,
                )
                GlassDropdownPreference(
                    title = stringResource(R.string.settings_custom_home),
                    summary = stringResource(R.string.settings_custom_home_summary),
                    items = appHomeItems,
                    selectedIndex = appHomeSelected,
                    onSelectedIndexChange = { onPickAppHome(appHomeKinds[it]) },
                    backdrop = backdrop,
                )
                ArrowPreference(
                    title = stringResource(R.string.settings_home_content),
                    summary = homeContentSummary,
                    onClick = { showHomeContentSheet = true },
                )
                ArrowPreference(
                    title = stringResource(R.string.settings_nav_content),
                    summary = navContentSummary,
                    onClick = { showNavContentSheet = true },
                )
            }
        }
        item(key = "playback-title") { SmallTitle(text = stringResource(R.string.settings_playback)) }
        item(key = "playback") {
            Card(modifier = Modifier.padding(horizontal = PageHorizontalPadding).padding(bottom = 12.dp)) {
                GlassDropdownPreference(
                    title = stringResource(R.string.settings_render),
                    summary = stringResource(R.string.settings_render_summary),
                    items = renderItems,
                    selectedIndex = renderMode,
                    onSelectedIndexChange = onRenderModeChange,
                    backdrop = backdrop,
                )
                SwitchPreference(
                    title = stringResource(R.string.settings_resume),
                    summary = stringResource(R.string.settings_resume_summary),
                    checked = resumePlayback,
                    onCheckedChange = onResumePlaybackChange,
                )
                SwitchPreference(
                    title = stringResource(R.string.settings_background_play),
                    summary = stringResource(R.string.settings_background_play_summary),
                    checked = backgroundPlayback,
                    onCheckedChange = onBackgroundPlaybackChange,
                )
                SwitchPreference(
                    title = stringResource(R.string.settings_auto_pip),
                    summary = stringResource(R.string.settings_auto_pip_summary),
                    checked = autoPip,
                    onCheckedChange = {
                        autoPip = it
                        prefs.edit().putBoolean(PREF_AUTO_PIP, it).apply()
                    },
                )
                ArrowPreference(
                    title = stringResource(R.string.gesture_title),
                    summary = stringResource(R.string.gesture_entry_summary),
                    onClick = onOpenGestureSettings,
                )
                ArrowPreference(
                    title = stringResource(R.string.subtitle_style),
                    onClick = { if (pro) showSubtitleStyle = true else context.toastProLocked() },
                )
                GlassDropdownPreference(
                    title = stringResource(R.string.settings_default_aspect),
                    summary = stringResource(R.string.settings_default_aspect_summary),
                    items = aspectItems,
                    selectedIndex = defaultAspect,
                    onSelectedIndexChange = {
                        defaultAspect = it
                        prefs.edit().putInt(PREF_ASPECT_MODE, it).apply()
                    },
                    backdrop = backdrop,
                )
                GlassDropdownPreference(
                    title = stringResource(R.string.settings_default_channels),
                    items = channelItems,
                    selectedIndex = defaultChannel,
                    onSelectedIndexChange = {
                        defaultChannel = it
                        prefs.edit().putInt(PREF_CHANNEL_MODE, it).apply()
                    },
                    backdrop = backdrop,
                )
                ArrowPreference(
                    title = stringResource(R.string.skip_title),
                    onClick = { showSkipSettings = true },
                )
            }
        }
        item(key = "music-title") { SmallTitle(text = stringResource(R.string.settings_music_playback)) }
        item(key = "music") {
            Card(modifier = Modifier.padding(horizontal = PageHorizontalPadding).padding(bottom = 12.dp)) {
                SwitchPreference(
                    title = stringResource(R.string.settings_filter_short_audio),
                    summary = stringResource(R.string.settings_filter_short_audio_summary),
                    checked = filterShortAudio,
                    onCheckedChange = onFilterShortAudioChange,
                )
                SwitchPreference(
                    title = stringResource(R.string.settings_music_flow),
                    summary = stringResource(R.string.settings_music_flow_summary),
                    checked = layout.musicFlowBackground,
                    onCheckedChange = { onLayoutChange(layout.copy(musicFlowBackground = it)) },
                )
                SwitchPreference(
                    title = stringResource(R.string.settings_music_lyrics_blur),
                    summary = stringResource(R.string.settings_music_lyrics_blur_summary),
                    checked = pro && layout.musicLyricsBlur,
                    onCheckedChange = { if (pro) onLayoutChange(layout.copy(musicLyricsBlur = it)) else context.toastProLocked() },
                )
                SwitchPreference(
                    title = stringResource(R.string.settings_music_auto_meta),
                    summary = stringResource(R.string.settings_music_auto_meta_summary),
                    checked = autoFetchSongMeta,
                    onCheckedChange = {
                        autoFetchSongMeta = it
                        prefs.edit().putBoolean(com.rosenii.player.network.FetchedSongMeta.PREF_AUTO, it).apply()
                    },
                )
                SwitchPreference(
                    title = stringResource(R.string.settings_music_mini_lyrics),
                    summary = stringResource(R.string.settings_music_mini_lyrics_summary),
                    checked = layout.musicMiniLyrics,
                    onCheckedChange = { onLayoutChange(layout.copy(musicMiniLyrics = it)) },
                )
                GlassDropdownPreference(
                    title = stringResource(R.string.settings_search_queue_mode),
                    summary = stringResource(R.string.settings_search_queue_mode_summary),
                    items = searchQueueModeItems,
                    selectedIndex = searchQueueMode,
                    onSelectedIndexChange = { index ->
                        searchQueueMode = index
                        com.rosenii.player.network.SearchQueueMode.setMode(context, index)
                    },
                    backdrop = backdrop,
                )
                GlassDropdownPreference(
                    title = stringResource(R.string.settings_net_music_default_quality),
                    summary = stringResource(R.string.settings_net_music_default_quality_summary),
                    items = netMusicQualityItems,
                    selectedIndex = netMusicQuality,
                    onSelectedIndexChange = { index ->
                        netMusicQuality = index
                        com.rosenii.player.network.NetMusicQuality.setIndex(context, index)
                    },
                    backdrop = backdrop,
                )
                GlassDropdownPreference(
                    title = stringResource(R.string.settings_net_music_cache),
                    summary = stringResource(R.string.settings_net_music_cache_summary),
                    items = netMusicCacheItems,
                    selectedIndex = com.rosenii.player.network.NetworkMusicCache.OPTIONS_MB.indexOf(netMusicCacheMb).coerceAtLeast(0),
                    onSelectedIndexChange = { index ->
                        val mb = com.rosenii.player.network.NetworkMusicCache.OPTIONS_MB[index]
                        netMusicCacheMb = mb
                        com.rosenii.player.network.NetworkMusicCache.setLimitMb(context, mb)
                    },
                    backdrop = backdrop,
                )
                if (netMusicCacheMb > 0) {
                    val songs = netMusicCacheSongs
                    BasicComponent(
                        title = stringResource(R.string.settings_net_music_cache_clear),
                        summary = songs?.let { pluralStringResource(R.plurals.media_count_music, it, it) },
                        onClick = { showClearNetMusicCache = true },
                    )
                }
            }
        }
        item(key = "advanced-title") { SmallTitle(text = stringResource(R.string.settings_advanced)) }
        item(key = "advanced") {
            Card(modifier = Modifier.padding(horizontal = PageHorizontalPadding).padding(bottom = 12.dp)) {
                ArrowPreference(
                    title = stringResource(R.string.cache_downloads_title),
                    summary = stringResource(R.string.cache_downloads_summary),
                    onClick = onOpenCacheDownloads,
                )
                GlassDropdownPreference(
                    title = stringResource(R.string.settings_spider_popup),
                    summary = stringResource(R.string.settings_spider_popup_summary),
                    items = spiderPopupItems,
                    selectedIndex = spiderPopupMode.coerceIn(0, 2),
                    onSelectedIndexChange = { index ->
                        spiderPopupMode = index
                        com.rosenii.player.network.SpiderPopupGuard.setMode(context, index)
                    },
                    backdrop = backdrop,
                )
                GlassDropdownPreference(
                    title = stringResource(R.string.settings_custom_dns),
                    summary = if (customDnsChoice == com.rosenii.player.network.CustomDns.Choice.Custom && customDnsUrl.isNotBlank()) {
                        customDnsUrl
                    } else {
                        stringResource(R.string.settings_custom_dns_summary)
                    },
                    items = customDnsItems,
                    selectedIndex = customDnsChoice.ordinal,
                    onSelectedIndexChange = { index ->
                        val picked = com.rosenii.player.network.CustomDns.Choice.entries[index]
                        if (picked == com.rosenii.player.network.CustomDns.Choice.Custom) {
                            // Only committed with 保存: cancelling keeps the previous choice.
                            customDnsInput = customDnsUrl
                            showCustomDns = true
                        } else {
                            customDnsChoice = picked
                            com.rosenii.player.network.CustomDns.set(context, picked)
                        }
                    },
                    backdrop = backdrop,
                )
                GlassDropdownPreference(
                    title = stringResource(R.string.settings_private_hide),
                    summary = stringResource(
                        if (privateHideMode == com.rosenii.player.library.PrivateHideMode.Mode.RealMove) {
                            R.string.settings_private_hide_move_summary
                        } else {
                            R.string.settings_private_hide_in_app_summary
                        },
                    ),
                    items = privateHideItems,
                    selectedIndex = privateHideMode.ordinal,
                    onSelectedIndexChange = { index ->
                        val picked = com.rosenii.player.library.PrivateHideMode.Mode.entries[index]
                        privateHideMode = picked
                        com.rosenii.player.library.PrivateHideMode.set(context, picked)
                    },
                    backdrop = backdrop,
                )
                ArrowPreference(
                    title = stringResource(R.string.audio_output_title),
                    summary = stringResource(R.string.audio_output_entry_summary),
                    onClick = onOpenAudioOutput,
                )
                ArrowPreference(
                    title = stringResource(R.string.media3_title),
                    summary = stringResource(if (media3Enabled) R.string.media3_entry_summary_on else R.string.media3_entry_summary_off),
                    onClick = onOpenMedia3Settings,
                )
                ArrowPreference(
                    title = stringResource(R.string.debug_title),
                    summary = stringResource(if (AppLog.enabled) R.string.debug_entry_summary_on else R.string.debug_entry_summary_off),
                    onClick = onOpenDebug,
                )
            }
        }
        item(key = "about-title") { SmallTitle(text = stringResource(R.string.settings_about)) }
        item(key = "about") {
            Card(modifier = Modifier.padding(horizontal = PageHorizontalPadding).padding(bottom = 12.dp)) {
                ArrowPreference(
                    title = stringResource(R.string.settings_version),
                    summary = BuildConfig.VERSION_NAME,
                    onClick = onOpenAbout,
                )
            }
        }
    }

    val customDnsNormalized = com.rosenii.player.network.CustomDns.normalize(customDnsInput)
    GlassDialog(
        material = AppGlass.dialogMaterial(), stroke = AppGlass.dialogStroke(),
        show = showCustomDns,
        onDismissRequest = { showCustomDns = false },
        backdrop = backdrop,
        title = stringResource(R.string.settings_custom_dns),
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            NetworkTextField(
                label = stringResource(R.string.settings_custom_dns_address),
                value = customDnsInput,
                onValueChange = { customDnsInput = it },
                keyboardType = androidx.compose.ui.text.input.KeyboardType.Uri,
                bottomPadding = 4.dp,
            )
            NetworkFieldHint(stringResource(R.string.settings_custom_dns_hint))
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                GlassDialogButton(onClick = { showCustomDns = false }, modifier = Modifier.weight(1f)) {
                    Text(text = stringResource(R.string.action_cancel), style = MiuixTheme.textStyles.button)
                }
                GlassDialogButton(
                    onClick = {
                        val url = customDnsNormalized ?: return@GlassDialogButton
                        customDnsUrl = url
                        customDnsChoice = com.rosenii.player.network.CustomDns.Choice.Custom
                        com.rosenii.player.network.CustomDns.set(context, com.rosenii.player.network.CustomDns.Choice.Custom, url)
                        showCustomDns = false
                    },
                    modifier = Modifier.weight(1f),
                    role = GlassDialogButtonRole.Primary,
                    enabled = customDnsNormalized != null,
                ) {
                    Text(text = stringResource(R.string.network_save), style = MiuixTheme.textStyles.button)
                }
            }
        }
    }
    GlassDialog(
        material = AppGlass.dialogMaterial(), stroke = AppGlass.dialogStroke(),
        show = showClearNetMusicCache,
        onDismissRequest = { showClearNetMusicCache = false },
        backdrop = backdrop,
        title = stringResource(R.string.settings_net_music_cache_clear),
        summary = stringResource(R.string.settings_net_music_cache_clear_summary),
    ) {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            GlassDialogButton(onClick = { showClearNetMusicCache = false }, modifier = Modifier.weight(1f)) {
                Text(text = stringResource(R.string.action_cancel), style = MiuixTheme.textStyles.button)
            }
            GlassDialogButton(
                onClick = {
                    showClearNetMusicCache = false
                    settingsScope.launch {
                        netMusicCacheSongs = withContext(Dispatchers.IO) {
                            runCatching {
                                com.rosenii.player.network.NetworkMusicCache.clearAll(context)
                                com.rosenii.player.network.NetworkMusicCache.songCount(context)
                            }.getOrDefault(0)
                        }
                    }
                },
                modifier = Modifier.weight(1f),
                role = GlassDialogButtonRole.Destructive,
            ) {
                Text(text = stringResource(R.string.settings_net_music_cache_clear_action), style = MiuixTheme.textStyles.button)
            }
        }
    }
    SubtitleStyleDialog(
        show = showSubtitleStyle,
        onDismiss = { showSubtitleStyle = false },
        backdrop = backdrop,
        style = subtitleStyle,
        onStyleChange = {
            subtitleStyle = it
            it.save(prefs)
        },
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
    HomeContentSheet(
        show = showHomeContentSheet,
        layout = layout,
        onLayoutChange = onLayoutChange,
        onDismiss = { showHomeContentSheet = false },
        backdrop = backdrop,
    )
    NavContentSheet(
        show = showNavContentSheet,
        layout = layout,
        onLayoutChange = onLayoutChange,
        onDismiss = { showNavContentSheet = false },
        backdrop = backdrop,
    )
}

/** Which of Home / Media / Network the bottom bar shows (Settings always stays, and one of the three must remain). */
@Composable
private fun NavContentSheet(
    show: Boolean,
    layout: LayoutSettings,
    onLayoutChange: (LayoutSettings) -> Unit,
    onDismiss: () -> Unit,
    backdrop: Backdrop,
) {
    val context = LocalContext.current
    val visibilityLabels = listOf(
        stringResource(R.string.settings_shown),
        stringResource(R.string.settings_hidden),
    )
    val tabs = listOf(Destination.Home, Destination.Browse, Destination.Network)
    GlassBottomSheet(
        material = AppGlass.sheetMaterial(), stroke = AppGlass.sheetStroke(),
        show = show,
        onDismissRequest = onDismiss,
        backdrop = backdrop,
        title = stringResource(R.string.settings_nav_content),
    ) {
        Column(
            modifier = Modifier
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 12.dp)
                .padding(bottom = 24.dp),
        ) {
            Card {
                tabs.forEach { tab ->
                    GlassDropdownPreference(
                        title = stringResource(tab.label),
                        items = visibilityLabels,
                        selectedIndex = if (layout.navVisible(tab)) 0 else 1,
                        onSelectedIndexChange = { index ->
                            val visible = index == 0
                            val next = layout.withNavVisible(tab, visible)
                            if (tabs.any { next.navVisible(it) }) {
                                onLayoutChange(next)
                            } else {
                                Toast.makeText(context, R.string.settings_nav_keep_one, Toast.LENGTH_SHORT).show()
                            }
                        },
                        backdrop = backdrop,
                    )
                }
            }
            Text(
                text = stringResource(R.string.settings_nav_content_hint),
                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                fontSize = MiuixTheme.textStyles.body2.fontSize,
                modifier = Modifier.padding(start = 12.dp, top = 16.dp),
            )
        }
    }
}

@Composable
private fun HomeContentSheet(
    show: Boolean,
    layout: LayoutSettings,
    onLayoutChange: (LayoutSettings) -> Unit,
    onDismiss: () -> Unit,
    backdrop: Backdrop,
) {
    // Option order: show 2 / 4 / 6, then hidden (limit 0).
    val pro = LocalProUnlocked.current
    val context = LocalContext.current
    val limits = listOf(2, 4, 6, 0)
    val limitLabels = limits.map { limit ->
        if (limit == 0) stringResource(R.string.settings_hidden) else stringResource(R.string.settings_show_count, limit)
    }
    val visibilityLabels = listOf(
        stringResource(R.string.settings_shown),
        stringResource(R.string.settings_hidden),
    )
    val switchLabels = listOf(
        stringResource(R.string.settings_on),
        stringResource(R.string.settings_off),
    )
    val recentIndex = limits.indexOf(layout.homeRecentLimit).takeIf { it >= 0 } ?: limits.indexOf(LayoutSettings.DEFAULT_LIMIT)
    val favoritesIndex = limits.indexOf(layout.homeFavoritesLimit).takeIf { it >= 0 } ?: limits.indexOf(LayoutSettings.DEFAULT_LIMIT)
    val addedIndex = limits.indexOf(layout.homeAddedLimit).takeIf { it >= 0 } ?: limits.indexOf(LayoutSettings.DEFAULT_LIMIT)

    GlassBottomSheet(
        material = AppGlass.sheetMaterial(), stroke = AppGlass.sheetStroke(),
        show = show,
        onDismissRequest = onDismiss,
        backdrop = backdrop,
        title = stringResource(R.string.settings_home_content),
    ) {
        Column(
            modifier = Modifier
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 12.dp)
                .padding(bottom = 24.dp),
        ) {
            Card {
                GlassDropdownPreference(
                    title = stringResource(R.string.home_recent),
                    items = limitLabels,
                    selectedIndex = recentIndex,
                    onSelectedIndexChange = { onLayoutChange(layout.copy(homeRecentLimit = limits[it])) },
                    backdrop = backdrop,
                )
                GlassDropdownPreference(
                    title = stringResource(R.string.home_favorites),
                    items = limitLabels,
                    selectedIndex = favoritesIndex,
                    onSelectedIndexChange = { onLayoutChange(layout.copy(homeFavoritesLimit = limits[it])) },
                    backdrop = backdrop,
                )
                GlassDropdownPreference(
                    title = stringResource(R.string.home_recent_added),
                    items = limitLabels,
                    selectedIndex = addedIndex,
                    onSelectedIndexChange = { onLayoutChange(layout.copy(homeAddedLimit = limits[it])) },
                    backdrop = backdrop,
                )
                GlassDropdownPreference(
                    title = stringResource(R.string.home_library),
                    items = visibilityLabels,
                    selectedIndex = if (layout.homeLibraryVisible) 0 else 1,
                    onSelectedIndexChange = { onLayoutChange(layout.copy(homeLibraryVisible = it == 0)) },
                    backdrop = backdrop,
                )
                GlassDropdownPreference(
                    title = stringResource(R.string.home_pull_private),
                    items = switchLabels,
                    selectedIndex = if (layout.homePullPrivate) 0 else 1,
                    onSelectedIndexChange = { if (pro) onLayoutChange(layout.copy(homePullPrivate = it == 0)) else context.toastProLocked() },
                    backdrop = backdrop,
                )
            }
            Text(
                text = stringResource(R.string.settings_home_content_hint),
                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                fontSize = MiuixTheme.textStyles.body2.fontSize,
                modifier = Modifier.padding(start = 12.dp, top = 16.dp),
            )
        }
    }
}
