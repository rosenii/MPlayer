package com.rosenii.player.ui.pages

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.rosenii.player.AppLanguage
import com.rosenii.player.library.LibraryKind
import com.rosenii.player.resources.Res
import com.rosenii.player.resources.*
import com.rosenii.player.ui.LayoutSettings
import com.rosenii.player.ui.PageHorizontalPadding
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource
import top.yukonga.miuix.kmp.preference.ArrowPreference
import top.yukonga.miuix.kmp.basic.BasicComponent
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.ScrollBehavior
import top.yukonga.miuix.kmp.basic.SmallTitle
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextField
import top.yukonga.miuix.kmp.blur.Backdrop
import top.yukonga.miuix.kmp.glass.GlassDialog
import top.yukonga.miuix.kmp.glass.GlassDialogButton
import top.yukonga.miuix.kmp.glass.GlassDialogButtonRole
import top.yukonga.miuix.kmp.glass.GlassDropdownPreference
import top.yukonga.miuix.kmp.preference.SwitchPreference
import top.yukonga.miuix.kmp.theme.MiuixTheme

/** The M Pro card in the Android settings page. */
internal val SettingsGoldStart = Color(0xFFF4DFA9)
internal val SettingsGoldEnd = Color(0xFFE6B889)
internal val SettingsGoldText = Color(0xFF6B4A1E)

/** Values the shared settings page shows; each platform fills them from its own persisted settings. */
@Immutable
data class SettingsUiState(
    val proUnlocked: Boolean = false,
    /** The page chosen as the app's Home, or null for the normal home. */
    val activeHome: LibraryKind? = null,
    val renderMode: Int = 0,
    val resumePlayback: Boolean = true,
    val backgroundPlayback: Boolean = true,
    val autoPip: Boolean = true,
    val defaultAspect: Int = 0,
    /** 0 off, 1 time, 2 thumbnail and time. */
    val dragPreview: Int = 0,
    val defaultChannel: Int = 0,
    val filterShortAudio: Boolean = false,
    val autoFetchSongMeta: Boolean = true,
    val searchQueueMode: Int = 0,
    val netMusicQuality: Int = 0,
    val netMusicCacheMb: Int = 0,
    /** Number of songs currently cached, or null while unknown. */
    val netMusicCacheSongs: Int? = null,
    val spiderPopupMode: Int = 1,
    val customDnsChoice: Int = 0,
    val customDnsUrl: String = "",
    val privateHideMode: Int = 0,
    val media3Enabled: Boolean = false,
    val debugEnabled: Boolean = true,
)

/**
 * What the current build can actually do. The shared settings page hides rows whose backing feature does not exist
 * on a platform instead of showing an Android-only switch that only opens an "unsupported" notice on iOS.
 */
@Immutable
data class SettingsCapabilities(
    /** Pages that may be chosen as the app's Home. Empty falls back to every [LibraryKind]. */
    val homeKinds: List<LibraryKind> = LibraryKind.entries,
    val renderMode: Boolean = true,
    val autoPip: Boolean = true,
    val gestureSettings: Boolean = true,
    val subtitleStyle: Boolean = true,
    val defaultChannel: Boolean = true,
    val filterShortAudio: Boolean = true,
    val musicEffects: Boolean = true,
    val autoFetchSongMeta: Boolean = true,
    val musicSearchQueueMode: Boolean = true,
    val netMusicQuality: Boolean = true,
    val netMusicCache: Boolean = true,
    val cacheDownloads: Boolean = true,
    val spiderPopup: Boolean = true,
    val customDns: Boolean = true,
    val privateSpace: Boolean = true,
    /** Whether the private space can also really move and encrypt files, so the user chooses how to hide. */
    val privateHideMode: Boolean = true,
    val audioOutput: Boolean = true,
    val media3: Boolean = true,
    /** The advanced mpv page; only where playback goes through libmpv. */
    val mpvConfig: Boolean = false,
    val debug: Boolean = true,
    /** The drag-preview control works with the platform thumbnail reader. */
    val dragPreview: Boolean = true,
    /** The M Pro card; off where the platform has no purchase. */
    val pro: Boolean = true,
    val customHome: Boolean = true,
    val backgroundPlayback: Boolean = true,
)

/** Callbacks from the shared settings UI; platforms apply them to their own state and engine. */
interface SettingsUiActions {
    fun onOpenPro() {}
    fun onPickAppHome(kind: LibraryKind?) {}
    fun onHomePullPrivateChange(enabled: Boolean) {}
    fun onRenderModeChange(index: Int) {}
    fun onResumePlaybackChange(enabled: Boolean) {}
    fun onBackgroundPlaybackChange(enabled: Boolean) {}
    fun onAutoPipChange(enabled: Boolean) {}
    fun onOpenGestureSettings() {}
    fun onOpenSubtitleStyle() {}
    fun onDefaultAspectChange(index: Int) {}
    fun onDragPreviewChange(index: Int) {}
    fun onDefaultChannelChange(index: Int) {}
    fun onOpenSkipSettings() {}
    fun onFilterShortAudioChange(enabled: Boolean) {}
    fun onMusicFlowChange(enabled: Boolean) {}
    fun onMusicLyricsBlurChange(enabled: Boolean) {}
    fun onAutoFetchSongMetaChange(enabled: Boolean) {}
    fun onMusicMiniLyricsChange(enabled: Boolean) {}
    fun onSearchQueueModeChange(index: Int) {}
    fun onNetMusicQualityChange(index: Int) {}
    fun onNetMusicCacheChange(index: Int, megabytes: Int) {}
    fun onClearNetMusicCache() {}
    fun onOpenCacheDownloads() {}
    fun onSpiderPopupModeChange(index: Int) {}
    fun onCustomDnsChange(choice: Int, customUrl: String?) {}
    fun onPrivateHideModeChange(index: Int) {}
    fun onOpenAudioOutput() {}
    fun onOpenMedia3Settings() {}
    fun onOpenMpvConfig() {}
    fun onOpenDebug() {}
}

/** Same normalisation as Android's CustomDns: https URLs, or a bare host turned into https://host/dns-query. */
internal fun normalizeSharedCustomDns(input: String): String? {
    val text = input.trim()
    if (text.isEmpty() || text.any { it.isWhitespace() } || text.startsWith("http://", ignoreCase = true)) return null
    val withScheme = if (text.startsWith("https://", ignoreCase = true)) text else "https://$text"
    val rest = withScheme.removePrefix("https://").removePrefix("HTTPS://")
    val host = rest.substringBefore('/').substringBefore('?').substringBefore('#')
    if (host.isEmpty()) return null
    val tail = rest.removePrefix(host)
    val path = tail.substringBefore('?').substringBefore('#')
    val query = tail.substringAfter('?', "").substringBefore('#')
    val finalPath = if (path.isEmpty() || path == "/") "/dns-query" else path
    return "https://" + host + finalPath + (if (query.isNotEmpty()) "?$query" else "")
}

/**
 * The Android settings page, shared by Android and iOS. Appearance / Layout / About stay in
 * [CommonSettingsPage]; Pro, video playback, music playback, advanced and their dialogs live here.
 * [extraContent] is an optional platform-only tail; [dialogs] lets a platform keep custom dialogs
 * (subtitle style on Android, the native unavailable explanation on iOS).
 */
@Composable
fun SharedSettingsPage(
    state: SettingsUiState,
    actions: SettingsUiActions,
    stateHolder: LazyListState,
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
    onOpenGlassAppearance: () -> Unit,
    onOpenAbout: () -> Unit,
    capabilities: SettingsCapabilities = SettingsCapabilities(),
    extraContent: LazyListScope.() -> Unit = {},
    dialogs: @Composable () -> Unit = {},
) {
    val cardModifier = Modifier.padding(horizontal = PageHorizontalPadding).padding(bottom = 12.dp)
    val renderItems = listOf(
        stringResource(Res.string.settings_render_surface),
        stringResource(Res.string.settings_render_texture),
    )
    val supportedHomeKinds = capabilities.homeKinds.ifEmpty { LibraryKind.entries }
    val appHomeKinds = listOf<LibraryKind?>(null) + supportedHomeKinds
    val appHomeItems = appHomeKinds.map { kind ->
        when (kind) {
            null -> stringResource(Res.string.home_default)
            LibraryKind.Music -> stringResource(Res.string.browse_music)
            LibraryKind.Videos -> stringResource(Res.string.browse_videos)
            LibraryKind.Folders -> stringResource(Res.string.browse_folders)
            LibraryKind.Images -> stringResource(Res.string.browse_images)
            LibraryKind.Aggregate -> stringResource(Res.string.aggregate_title)
            LibraryKind.Emby -> "Emby"
        }
    }
    val appHomeSelected = appHomeKinds.indexOf(state.activeHome?.takeIf { state.proUnlocked }).coerceAtLeast(0)
    val aspectItems = listOf(
        stringResource(Res.string.player_aspect_original),
        stringResource(Res.string.player_aspect_fill),
        stringResource(Res.string.player_aspect_crop),
    )
    val channelItems = listOf(
        stringResource(Res.string.audio_channels_auto),
        stringResource(Res.string.audio_channels_stereo),
        stringResource(Res.string.audio_channels_mono),
    )
    val previewItems = listOf(
        stringResource(Res.string.media3_preview_off),
        stringResource(Res.string.media3_preview_time),
        stringResource(Res.string.media3_preview_thumbnail),
    )
    val switchLabels = listOf(stringResource(Res.string.settings_on), stringResource(Res.string.settings_off))
    val spiderPopupItems = listOf(
        stringResource(Res.string.settings_spider_popup_allow),
        stringResource(Res.string.settings_spider_popup_smart),
        stringResource(Res.string.settings_spider_popup_block),
    )
    val customDnsItems = listOf(
        stringResource(Res.string.settings_custom_dns_system),
        "Google",
        "Cloudflare",
        stringResource(Res.string.settings_custom_dns_alidns),
        stringResource(Res.string.settings_custom_dns_dnspod),
        "Quad9",
        stringResource(Res.string.settings_custom_dns_custom),
    )
    val privateHideItems = listOf(
        stringResource(Res.string.settings_private_hide_move),
        stringResource(Res.string.settings_private_hide_in_app),
    )
    val searchQueueModeItems = listOf(
        stringResource(Res.string.settings_search_queue_current),
        stringResource(Res.string.settings_search_queue_loaded),
        stringResource(Res.string.settings_search_queue_new),
    )
    val netMusicQualityItems = listOf(
        stringResource(Res.string.music_quality_low),
        stringResource(Res.string.music_quality_standard),
        stringResource(Res.string.music_quality_high),
        stringResource(Res.string.music_quality_super),
        stringResource(Res.string.music_quality_lossless),
    )
    val netMusicCacheOptions = listOf(0, 100, 200, 500, 1000)
    val netMusicCacheItems = listOf(
        stringResource(Res.string.settings_net_music_cache_off),
        "100 MB", "200 MB", "500 MB", "1 GB",
    )
    val customDnsSummary = if (state.customDnsChoice == 6 && state.customDnsUrl.isNotBlank()) {
        state.customDnsUrl
    } else {
        stringResource(Res.string.settings_custom_dns_summary)
    }
    val privateHideSummary = stringResource(
        if (state.privateHideMode == 0) Res.string.settings_private_hide_move_summary else Res.string.settings_private_hide_in_app_summary,
    )
    var showCustomDns by remember { mutableStateOf(false) }
    var customDnsInput by remember { mutableStateOf("") }
    var showClearNetMusicCache by remember { mutableStateOf(false) }

    val openBackup = LocalOpenBackup.current
    CommonSettingsPage(
        state = stateHolder,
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
        header = header@{
            if (!capabilities.pro) return@header
            item(key = "pro-title") { SmallTitle(text = stringResource(Res.string.pro_title)) }
            item(key = "pro") {
                if (state.proUnlocked) {
                    Card(modifier = cardModifier) {
                        ArrowPreference(
                            title = stringResource(Res.string.pro_title),
                            summary = stringResource(Res.string.pro_entry_summary_on),
                            onClick = actions::onOpenPro,
                        )
                    }
                } else {
                    Column(
                        modifier = cardModifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(16.dp))
                            .background(Brush.horizontalGradient(listOf(SettingsGoldStart, SettingsGoldEnd)))
                            .clickable(onClick = actions::onOpenPro)
                            .padding(horizontal = 16.dp, vertical = 16.dp),
                    ) {
                        Text(
                            text = stringResource(Res.string.pro_title),
                            color = SettingsGoldText,
                            fontSize = MiuixTheme.textStyles.headline1.fontSize,
                        )
                        Text(
                            text = stringResource(Res.string.pro_entry_summary_off),
                            color = SettingsGoldText.copy(alpha = 0.7f),
                            fontSize = MiuixTheme.textStyles.body2.fontSize,
                        )
                    }
                }
            }
        },
        layoutExtras = {
            if (capabilities.customHome && supportedHomeKinds.isNotEmpty()) {
                GlassDropdownPreference(
                    title = stringResource(Res.string.settings_custom_home),
                    summary = stringResource(Res.string.settings_custom_home_summary),
                    items = appHomeItems,
                    selectedIndex = appHomeSelected,
                    onSelectedIndexChange = { actions.onPickAppHome(appHomeKinds.getOrElse(it) { null }) },
                    backdrop = backdrop,
                )
            }
        },
        homeContentExtras = {
            if (capabilities.privateSpace) {
                GlassDropdownPreference(
                    title = stringResource(Res.string.home_pull_private),
                    items = switchLabels,
                    selectedIndex = if (layout.homePullPrivate) 0 else 1,
                    onSelectedIndexChange = { actions.onHomePullPrivateChange(it == 0) },
                    backdrop = backdrop,
                )
            }
        },
        middle = {
            item(key = "playback-title") { SmallTitle(text = stringResource(Res.string.settings_playback)) }
            item(key = "playback") {
                Card(modifier = cardModifier) {
                    if (capabilities.renderMode) {
                        GlassDropdownPreference(
                            title = stringResource(Res.string.settings_render),
                            summary = stringResource(Res.string.settings_render_summary),
                            items = renderItems,
                            selectedIndex = state.renderMode.coerceIn(0, 1),
                            onSelectedIndexChange = actions::onRenderModeChange,
                            backdrop = backdrop,
                        )
                    }
                    SwitchPreference(
                        title = stringResource(Res.string.settings_resume),
                        summary = stringResource(Res.string.settings_resume_summary),
                        checked = state.resumePlayback,
                        onCheckedChange = actions::onResumePlaybackChange,
                    )
                    if (capabilities.backgroundPlayback) {
                        SwitchPreference(
                            title = stringResource(Res.string.settings_background_play),
                            summary = stringResource(Res.string.settings_background_play_summary),
                            checked = state.backgroundPlayback,
                            onCheckedChange = actions::onBackgroundPlaybackChange,
                        )
                    }
                    if (capabilities.autoPip) {
                        SwitchPreference(
                            title = stringResource(Res.string.settings_auto_pip),
                            summary = stringResource(Res.string.settings_auto_pip_summary),
                            checked = state.autoPip,
                            onCheckedChange = actions::onAutoPipChange,
                        )
                    }
                    if (capabilities.gestureSettings) {
                        ArrowPreference(
                            title = stringResource(Res.string.gesture_title),
                            summary = stringResource(Res.string.gesture_entry_summary),
                            onClick = actions::onOpenGestureSettings,
                        )
                    }
                    if (capabilities.subtitleStyle) {
                        ArrowPreference(
                            title = stringResource(Res.string.subtitle_style),
                            onClick = actions::onOpenSubtitleStyle,
                        )
                    }
                    GlassDropdownPreference(
                        title = stringResource(Res.string.settings_default_aspect),
                        summary = stringResource(Res.string.settings_default_aspect_summary),
                        items = aspectItems,
                        selectedIndex = state.defaultAspect.coerceIn(0, 2),
                        onSelectedIndexChange = actions::onDefaultAspectChange,
                        backdrop = backdrop,
                    )
                    if (capabilities.dragPreview) {
                        GlassDropdownPreference(
                            title = stringResource(Res.string.media3_preview),
                            summary = stringResource(Res.string.media3_preview_summary),
                            items = previewItems,
                            selectedIndex = state.dragPreview.coerceIn(0, 2),
                            onSelectedIndexChange = actions::onDragPreviewChange,
                            backdrop = backdrop,
                        )
                    }
                    if (capabilities.defaultChannel) {
                        GlassDropdownPreference(
                            title = stringResource(Res.string.settings_default_channels),
                            items = channelItems,
                            selectedIndex = state.defaultChannel.coerceIn(0, 2),
                            onSelectedIndexChange = actions::onDefaultChannelChange,
                            backdrop = backdrop,
                        )
                    }
                    ArrowPreference(
                        title = stringResource(Res.string.skip_title),
                        onClick = actions::onOpenSkipSettings,
                    )
                }
            }
            item(key = "music-title") { SmallTitle(text = stringResource(Res.string.settings_music_playback)) }
            item(key = "music") {
                Card(modifier = cardModifier) {
                    if (capabilities.filterShortAudio) {
                        SwitchPreference(
                            title = stringResource(Res.string.settings_filter_short_audio),
                            summary = stringResource(Res.string.settings_filter_short_audio_summary),
                            checked = state.filterShortAudio,
                            onCheckedChange = actions::onFilterShortAudioChange,
                        )
                    }
                    if (capabilities.musicEffects) {
                        SwitchPreference(
                            title = stringResource(Res.string.settings_music_flow),
                            summary = stringResource(Res.string.settings_music_flow_summary),
                            checked = layout.musicFlowBackground,
                            onCheckedChange = actions::onMusicFlowChange,
                        )
                        SwitchPreference(
                            title = stringResource(Res.string.settings_music_lyrics_blur),
                            summary = stringResource(Res.string.settings_music_lyrics_blur_summary),
                            checked = state.proUnlocked && layout.musicLyricsBlur,
                            onCheckedChange = actions::onMusicLyricsBlurChange,
                        )
                        SwitchPreference(
                            title = stringResource(Res.string.settings_music_mini_lyrics),
                            summary = stringResource(Res.string.settings_music_mini_lyrics_summary),
                            checked = layout.musicMiniLyrics,
                            onCheckedChange = actions::onMusicMiniLyricsChange,
                        )
                    }
                    if (capabilities.autoFetchSongMeta) {
                        SwitchPreference(
                            title = stringResource(Res.string.settings_music_auto_meta),
                            summary = stringResource(Res.string.settings_music_auto_meta_summary),
                            checked = state.autoFetchSongMeta,
                            onCheckedChange = actions::onAutoFetchSongMetaChange,
                        )
                    }
                    if (capabilities.musicSearchQueueMode) {
                        GlassDropdownPreference(
                            title = stringResource(Res.string.settings_search_queue_mode),
                            summary = stringResource(Res.string.settings_search_queue_mode_summary),
                            items = searchQueueModeItems,
                            selectedIndex = state.searchQueueMode.coerceIn(0, 2),
                            onSelectedIndexChange = actions::onSearchQueueModeChange,
                            backdrop = backdrop,
                        )
                    }
                    if (capabilities.netMusicQuality) {
                        GlassDropdownPreference(
                            title = stringResource(Res.string.settings_net_music_default_quality),
                            summary = stringResource(Res.string.settings_net_music_default_quality_summary),
                            items = netMusicQualityItems,
                            selectedIndex = state.netMusicQuality.coerceIn(0, 4),
                            onSelectedIndexChange = actions::onNetMusicQualityChange,
                            backdrop = backdrop,
                        )
                    }
                    if (capabilities.netMusicCache) {
                        GlassDropdownPreference(
                            title = stringResource(Res.string.settings_net_music_cache),
                            summary = stringResource(Res.string.settings_net_music_cache_summary),
                            items = netMusicCacheItems,
                            selectedIndex = netMusicCacheOptions.indexOf(state.netMusicCacheMb).coerceAtLeast(0),
                            onSelectedIndexChange = { index ->
                                actions.onNetMusicCacheChange(index, netMusicCacheOptions.getOrElse(index) { 0 })
                            },
                            backdrop = backdrop,
                        )
                    }
                    if (capabilities.netMusicCache && state.netMusicCacheMb > 0) {
                        val songs = state.netMusicCacheSongs
                        BasicComponent(
                            title = stringResource(Res.string.settings_net_music_cache_clear),
                            summary = songs?.let { pluralStringResource(Res.plurals.media_count_music, it, it) },
                            onClick = { showClearNetMusicCache = true },
                        )
                    }
                }
            }
            val hasAdvanced = openBackup != null || capabilities.cacheDownloads || capabilities.spiderPopup || capabilities.customDns ||
                capabilities.privateHideMode || capabilities.audioOutput || capabilities.media3 || capabilities.mpvConfig || capabilities.debug
            if (hasAdvanced) {
                item(key = "advanced-title") { SmallTitle(text = stringResource(Res.string.settings_advanced)) }
                item(key = "advanced") {
                    Card(modifier = cardModifier) {
                    if (openBackup != null) {
                        ArrowPreference(
                            title = stringResource(Res.string.backup_title),
                            summary = stringResource(Res.string.backup_summary),
                            onClick = openBackup,
                        )
                    }
                    if (capabilities.cacheDownloads) {
                        ArrowPreference(
                            title = stringResource(Res.string.cache_downloads_title),
                            summary = stringResource(Res.string.cache_downloads_summary),
                            onClick = actions::onOpenCacheDownloads,
                        )
                    }
                    if (capabilities.spiderPopup) {
                        GlassDropdownPreference(
                            title = stringResource(Res.string.settings_spider_popup),
                            summary = stringResource(Res.string.settings_spider_popup_summary),
                            items = spiderPopupItems,
                            selectedIndex = state.spiderPopupMode.coerceIn(0, 2),
                            onSelectedIndexChange = actions::onSpiderPopupModeChange,
                            backdrop = backdrop,
                        )
                    }
                    if (capabilities.customDns) {
                        GlassDropdownPreference(
                            title = stringResource(Res.string.settings_custom_dns),
                            summary = customDnsSummary,
                            items = customDnsItems,
                            selectedIndex = state.customDnsChoice.coerceIn(0, 6),
                            onSelectedIndexChange = { index ->
                                if (index == 6) {
                                    customDnsInput = state.customDnsUrl
                                    showCustomDns = true
                                } else {
                                    actions.onCustomDnsChange(index, null)
                                }
                            },
                            backdrop = backdrop,
                        )
                    }
                    if (capabilities.privateHideMode) {
                        GlassDropdownPreference(
                            title = stringResource(Res.string.settings_private_hide),
                            summary = privateHideSummary,
                            items = privateHideItems,
                            selectedIndex = state.privateHideMode.coerceIn(0, 1),
                            onSelectedIndexChange = actions::onPrivateHideModeChange,
                            backdrop = backdrop,
                        )
                    }
                    if (capabilities.audioOutput) {
                        ArrowPreference(
                            title = stringResource(Res.string.audio_output_title),
                            summary = stringResource(Res.string.audio_output_entry_summary),
                            onClick = actions::onOpenAudioOutput,
                        )
                    }
                    if (capabilities.media3) {
                        ArrowPreference(
                            title = stringResource(Res.string.media3_title),
                            summary = stringResource(if (state.media3Enabled) Res.string.media3_entry_summary_on else Res.string.media3_entry_summary_off),
                            onClick = actions::onOpenMedia3Settings,
                        )
                    }
                    if (capabilities.mpvConfig) {
                        ArrowPreference(
                            title = stringResource(Res.string.mpv_title),
                            summary = stringResource(Res.string.mpv_entry_summary),
                            onClick = actions::onOpenMpvConfig,
                        )
                    }
                    if (capabilities.debug) {
                        ArrowPreference(
                            title = stringResource(Res.string.debug_title),
                            summary = stringResource(if (state.debugEnabled) Res.string.debug_entry_summary_on else Res.string.debug_entry_summary_off),
                            onClick = actions::onOpenDebug,
                        )
                    }
                    }
                }
            }
            extraContent()
        },
        dialogs = {
            val normalizedDns = normalizeSharedCustomDns(customDnsInput)
            GlassDialog(
                material = com.rosenii.player.ui.AppGlass.dialogMaterial(),
                stroke = com.rosenii.player.ui.AppGlass.dialogStroke(),
                show = showCustomDns,
                onDismissRequest = { showCustomDns = false },
                backdrop = backdrop,
                title = stringResource(Res.string.settings_custom_dns),
            ) {
                Column(modifier = Modifier.fillMaxWidth()) {
                    TextField(
                        value = customDnsInput,
                        onValueChange = { customDnsInput = it },
                        label = stringResource(Res.string.settings_custom_dns_address),
                        singleLine = true,
                        maxLines = 1,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
                        modifier = Modifier.fillMaxWidth().padding(bottom = 4.dp),
                    )
                    Text(
                        text = stringResource(Res.string.settings_custom_dns_hint),
                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                        fontSize = MiuixTheme.textStyles.footnote1.fontSize,
                        modifier = Modifier.fillMaxWidth().padding(start = 4.dp, bottom = 12.dp),
                    )
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(12.dp)) {
                        GlassDialogButton(onClick = { showCustomDns = false }, modifier = Modifier.weight(1f)) {
                            Text(text = stringResource(Res.string.action_cancel), style = MiuixTheme.textStyles.button)
                        }
                        GlassDialogButton(
                            onClick = {
                                val url = normalizedDns ?: return@GlassDialogButton
                                showCustomDns = false
                                actions.onCustomDnsChange(6, url)
                            },
                            modifier = Modifier.weight(1f),
                            role = GlassDialogButtonRole.Primary,
                            enabled = normalizedDns != null,
                        ) {
                            Text(text = stringResource(Res.string.network_save), style = MiuixTheme.textStyles.button)
                        }
                    }
                }
            }
            GlassDialog(
                material = com.rosenii.player.ui.AppGlass.dialogMaterial(),
                stroke = com.rosenii.player.ui.AppGlass.dialogStroke(),
                show = showClearNetMusicCache,
                onDismissRequest = { showClearNetMusicCache = false },
                backdrop = backdrop,
                title = stringResource(Res.string.settings_net_music_cache_clear),
                summary = stringResource(Res.string.settings_net_music_cache_clear_summary),
            ) {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(12.dp)) {
                    GlassDialogButton(onClick = { showClearNetMusicCache = false }, modifier = Modifier.weight(1f)) {
                        Text(text = stringResource(Res.string.action_cancel), style = MiuixTheme.textStyles.button)
                    }
                    GlassDialogButton(
                        onClick = {
                            showClearNetMusicCache = false
                            actions.onClearNetMusicCache()
                        },
                        modifier = Modifier.weight(1f),
                        role = GlassDialogButtonRole.Destructive,
                    ) {
                        Text(text = stringResource(Res.string.settings_net_music_cache_clear_action), style = MiuixTheme.textStyles.button)
                    }
                }
            }
            dialogs()
        },
    )
}
