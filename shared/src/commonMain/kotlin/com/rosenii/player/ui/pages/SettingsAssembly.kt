package com.rosenii.player.ui.pages

import com.rosenii.player.library.LibraryKind
import com.rosenii.player.ui.LayoutSettings

/** The choices of the settings page that are not part of the layout or of a player; each platform stores them. */
data class SettingsChoices(
    val autoPip: Boolean = true,
    val defaultAspect: Int = 0,
    val dragPreview: Int = 0,
    val defaultChannel: Int = 0,
    val autoFetchSongMeta: Boolean = true,
    val searchQueueMode: Int = 0,
    val netMusicQuality: Int = 0,
    val netMusicCacheMb: Int = 0,
    val spiderPopupMode: Int = 1,
    val customDnsChoice: Int = 0,
    val customDnsUrl: String = "",
    val privateHideMode: Int = 0,
)

/** What the shared settings page shows: the stored [choices] plus what the platform's engines report. */
fun settingsUiState(
    choices: SettingsChoices,
    proUnlocked: Boolean,
    activeHome: LibraryKind?,
    renderMode: Int,
    resumePlayback: Boolean,
    backgroundPlayback: Boolean,
    filterShortAudio: Boolean,
    media3Enabled: Boolean,
    debugEnabled: Boolean,
    netMusicCacheSongs: Int? = null,
) = SettingsUiState(
    proUnlocked = proUnlocked,
    activeHome = activeHome,
    renderMode = renderMode,
    resumePlayback = resumePlayback,
    backgroundPlayback = backgroundPlayback,
    autoPip = choices.autoPip,
    defaultAspect = choices.defaultAspect,
    dragPreview = choices.dragPreview,
    defaultChannel = choices.defaultChannel,
    filterShortAudio = filterShortAudio,
    autoFetchSongMeta = choices.autoFetchSongMeta,
    searchQueueMode = choices.searchQueueMode,
    netMusicQuality = choices.netMusicQuality,
    netMusicCacheMb = choices.netMusicCacheMb,
    netMusicCacheSongs = netMusicCacheSongs,
    spiderPopupMode = choices.spiderPopupMode,
    customDnsChoice = choices.customDnsChoice,
    customDnsUrl = choices.customDnsUrl,
    privateHideMode = choices.privateHideMode,
    media3Enabled = media3Enabled,
    debugEnabled = debugEnabled,
)

/** Index of "Custom" in the custom DNS menu, the last entry. */
private const val CUSTOM_DNS = 6

/**
 * The rules both platforms apply to the settings page: which rows need M Pro and which values are accepted.
 * A platform adds its own pages and engine switches by overriding the remaining [SettingsUiActions].
 *
 * @param choices reads the stored choices at the time of a tap
 */
abstract class SharedSettingsActions(
    private val proUnlocked: Boolean,
    private val layout: LayoutSettings,
    private val onLayoutChange: (LayoutSettings) -> Unit,
    private val choices: () -> SettingsChoices,
    private val onChoicesChange: (SettingsChoices) -> Unit,
) : SettingsUiActions {
    /** Tells the user that the tapped row needs M Pro. */
    protected abstract fun onProLocked()

    protected fun requirePro(action: () -> Unit) {
        if (proUnlocked) action() else onProLocked()
    }

    private fun change(transform: SettingsChoices.() -> SettingsChoices) = onChoicesChange(choices().transform())

    override fun onHomePullPrivateChange(enabled: Boolean) =
        requirePro { onLayoutChange(layout.copy(homePullPrivate = enabled)) }

    override fun onMusicFlowChange(enabled: Boolean) = onLayoutChange(layout.copy(musicFlowBackground = enabled))

    override fun onMusicLyricsBlurChange(enabled: Boolean) =
        requirePro { onLayoutChange(layout.copy(musicLyricsBlur = enabled)) }

    override fun onMusicMiniLyricsChange(enabled: Boolean) = onLayoutChange(layout.copy(musicMiniLyrics = enabled))

    override fun onAutoPipChange(enabled: Boolean) = change { copy(autoPip = enabled) }

    override fun onDefaultAspectChange(index: Int) = change { copy(defaultAspect = index.coerceIn(0, 2)) }

    override fun onDragPreviewChange(index: Int) = change { copy(dragPreview = index.coerceIn(0, 2)) }

    override fun onDefaultChannelChange(index: Int) = change { copy(defaultChannel = index.coerceIn(0, 2)) }

    override fun onAutoFetchSongMetaChange(enabled: Boolean) = change { copy(autoFetchSongMeta = enabled) }

    override fun onSearchQueueModeChange(index: Int) = change { copy(searchQueueMode = index.coerceIn(0, 2)) }

    override fun onNetMusicQualityChange(index: Int) = change { copy(netMusicQuality = index.coerceIn(0, 4)) }

    override fun onNetMusicCacheChange(index: Int, megabytes: Int) = change { copy(netMusicCacheMb = megabytes) }

    override fun onSpiderPopupModeChange(index: Int) = change { copy(spiderPopupMode = index.coerceIn(0, 2)) }

    override fun onCustomDnsChange(choice: Int, customUrl: String?) {
        // "Custom" only takes effect together with an address.
        if (choice !in 0..CUSTOM_DNS || (choice == CUSTOM_DNS && customUrl == null)) return
        change { copy(customDnsChoice = choice, customDnsUrl = if (choice == CUSTOM_DNS) customUrl.orEmpty() else customDnsUrl) }
    }

    override fun onPrivateHideModeChange(index: Int) {
        if (index in 0..1) change { copy(privateHideMode = index) }
    }
}
