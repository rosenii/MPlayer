package com.rosenii.player.ui

import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.rosenii.player.resources.*
import org.jetbrains.compose.resources.stringResource
import top.yukonga.miuix.kmp.basic.DropdownEntry
import top.yukonga.miuix.kmp.basic.DropdownItem
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.Add
import top.yukonga.miuix.kmp.icon.symbol.DisplayBrightness
import top.yukonga.miuix.kmp.icon.symbol.Info
import top.yukonga.miuix.kmp.icon.symbol.Search
import top.yukonga.miuix.kmp.icon.symbol.Sleep
import top.yukonga.miuix.kmp.icon.symbol.Tune
import top.yukonga.miuix.kmp.symbol.VariableSymbol
import top.yukonga.miuix.kmp.symbol.toImageVector
import top.yukonga.miuix.kmp.theme.MiuixTheme

/** The sleep timer lengths offered before "Custom". */
val SleepTimerMinutes = listOf(15, 30, 45, 60, 90)

val PlayerSpeedChoices = listOf(0.5f, 0.75f, 1f, 1.25f, 1.5f, 2f, 3f, 4f)

fun playerSpeedLabel(speed: Float): String =
    if (speed % 1f == 0f) "${speed.toInt()}x" else "${speed}x"

/** A submenu where one of [options] is selected. */
class MenuPicker(val options: List<String>, val selected: Int, val onSelect: (Int) -> Unit)

/** A row with a check mark. */
class MenuToggle(val checked: Boolean, val onClick: () -> Unit)

/** A plain row, usually opening a dialog. */
class MenuLink(val summary: String? = null, val onClick: () -> Unit)

/** The strings of the player menus, loaded once so the builders below can run inside `remember`. */
data class PlayerMenuLabels(
    val aspect: String,
    val audio: String,
    val audioTrack: String,
    val audioChannels: String,
    val audioDelay: String,
    val subtitles: String,
    val primarySubtitle: String,
    val secondarySubtitle: String,
    val subtitleStyle: String,
    val primaryTrack: String,
    val secondaryTrack: String,
    val subtitleDelay: String,
    val danmaku: String,
    val danmakuShow: String,
    val danmakuSettings: String,
    val decoder: String,
    val speed: String,
    val volume: String,
    val playMode: String,
    val colorEqualizer: String,
    val skipIntroOutro: String,
    val keepScreenOn: String,
    val listenOnly: String,
    val loopVideo: String,
    val queue: String,
    val liveChannels: String,
    val sleep: String,
    val sleepCustom: String,
    val sleepOff: String,
    val info: String,
    val fetchMeta: String,
    val refetchMeta: String,
    val addToPlaylist: String,
    val lyricsOffset: String,
)

@Composable
fun playerMenuLabels(): PlayerMenuLabels = PlayerMenuLabels(
    aspect = stringResource(Res.string.player_aspect_ratio),
    audio = stringResource(Res.string.player_audio),
    audioTrack = stringResource(Res.string.audio_track),
    audioChannels = stringResource(Res.string.audio_channels),
    audioDelay = stringResource(Res.string.audio_delay),
    subtitles = stringResource(Res.string.player_subtitles),
    primarySubtitle = stringResource(Res.string.subtitle_primary),
    secondarySubtitle = stringResource(Res.string.subtitle_secondary),
    subtitleStyle = stringResource(Res.string.subtitle_style),
    primaryTrack = stringResource(Res.string.subtitle_primary_track),
    secondaryTrack = stringResource(Res.string.subtitle_secondary_track),
    subtitleDelay = stringResource(Res.string.player_subtitles) + " ± s",
    danmaku = stringResource(Res.string.danmaku),
    danmakuShow = stringResource(Res.string.danmaku_show),
    danmakuSettings = stringResource(Res.string.danmaku_settings),
    decoder = stringResource(Res.string.player_decoder),
    speed = stringResource(Res.string.player_speed),
    volume = stringResource(Res.string.player_volume),
    playMode = stringResource(Res.string.player_play_mode),
    colorEqualizer = stringResource(Res.string.player_color_equalizer),
    skipIntroOutro = stringResource(Res.string.player_skip_intro_outro),
    keepScreenOn = stringResource(Res.string.player_keep_screen_on),
    listenOnly = stringResource(Res.string.player_audio_only),
    loopVideo = stringResource(Res.string.ios_loop_video),
    queue = stringResource(Res.string.music_queue),
    liveChannels = stringResource(Res.string.live_channels),
    sleep = stringResource(Res.string.music_sleep_timer),
    sleepCustom = stringResource(Res.string.music_sleep_custom),
    sleepOff = stringResource(Res.string.music_sleep_off),
    info = stringResource(Res.string.music_info),
    fetchMeta = stringResource(Res.string.music_fetch_meta),
    refetchMeta = stringResource(Res.string.music_refetch_meta),
    addToPlaylist = stringResource(Res.string.playlists_pick_title),
    lyricsOffset = stringResource(Res.string.music_lyrics_offset),
)

private fun parent(text: String, vararg children: DropdownItem?): DropdownItem? =
    children.filterNotNull().takeIf { it.isNotEmpty() }?.let { DropdownItem(text = text, children = it) }

private fun MenuPicker.item(text: String) = DropdownItem(
    text = text,
    summary = options.getOrNull(selected),
    children = options.mapIndexed { index, label ->
        DropdownItem(text = label, selected = index == selected, onClick = { onSelect(index) })
    },
)

private fun MenuToggle.item(text: String) = DropdownItem(text = text, selected = checked, onClick = onClick)

private fun MenuLink.item(text: String) = DropdownItem(text = text, summary = summary, onClick = onClick)

/** What the video "more" menu holds. A platform leaves out (null) what its player cannot do. */
class VideoMoreMenu(
    val aspect: MenuPicker? = null,
    val audioTrack: MenuLink? = null,
    val audioChannels: MenuLink? = null,
    val audioDelay: MenuLink? = null,
    val primarySubtitle: MenuToggle? = null,
    val secondarySubtitle: MenuToggle? = null,
    val subtitleStyle: MenuLink? = null,
    val primaryTrack: MenuLink? = null,
    val secondaryTrack: MenuLink? = null,
    val subtitleDelay: MenuLink? = null,
    val danmakuShow: MenuToggle? = null,
    val danmakuSettings: MenuLink? = null,
    val decoder: MenuPicker? = null,
    val speed: MenuPicker? = null,
    val volume: MenuPicker? = null,
    val playMode: MenuPicker? = null,
    val colorEqualizer: MenuLink? = null,
    val skipIntroOutro: MenuToggle? = null,
    val keepScreenOn: MenuToggle? = null,
    val listenOnly: MenuToggle? = null,
    val loopVideo: MenuToggle? = null,
    val queue: MenuLink? = null,
    val queueIsLive: Boolean = false,
    val sleep: DropdownItem? = null,
    val info: MenuLink? = null,
    val addToPlaylist: MenuLink? = null,
)

/**
 * Groups: aspect ratio, audio, subtitles, danmaku, decoder, speed, volume, play mode | picture and playback switches |
 * queue, sleep timer, info, add to playlist.
 */
fun videoMoreEntries(labels: PlayerMenuLabels, menu: VideoMoreMenu): List<DropdownEntry> = with(menu) {
    listOf(
        listOfNotNull(
            aspect?.item(labels.aspect),
            parent(
                labels.audio,
                audioTrack?.item(labels.audioTrack),
                audioChannels?.item(labels.audioChannels),
                audioDelay?.item(labels.audioDelay),
            ),
            parent(
                labels.subtitles,
                primarySubtitle?.item(labels.primarySubtitle),
                secondarySubtitle?.item(labels.secondarySubtitle),
                subtitleStyle?.item(labels.subtitleStyle),
                primaryTrack?.item(labels.primaryTrack),
                secondaryTrack?.item(labels.secondaryTrack),
                subtitleDelay?.item(labels.subtitleDelay),
            ),
            parent(
                labels.danmaku,
                danmakuShow?.item(labels.danmakuShow),
                danmakuSettings?.item(labels.danmakuSettings),
            ),
            decoder?.item(labels.decoder),
            speed?.item(labels.speed),
            volume?.item(labels.volume),
            playMode?.item(labels.playMode),
        ),
        listOfNotNull(
            colorEqualizer?.item(labels.colorEqualizer),
            skipIntroOutro?.item(labels.skipIntroOutro),
            keepScreenOn?.item(labels.keepScreenOn),
            listenOnly?.item(labels.listenOnly),
            loopVideo?.item(labels.loopVideo),
        ),
        listOfNotNull(
            queue?.item(if (queueIsLive) labels.liveChannels else labels.queue),
            sleep,
            info?.item(labels.info),
            addToPlaylist?.item(labels.addToPlaylist),
        ),
    ).filter { it.isNotEmpty() }.map { DropdownEntry(it) }
}

/** The leading icon of a music "more" row. */
fun playerMenuIcon(symbol: VariableSymbol): @Composable (Modifier) -> Unit = { modifier ->
    Icon(
        imageVector = symbol.toImageVector(),
        contentDescription = null,
        tint = MiuixTheme.colorScheme.onSurface,
        modifier = modifier.size(22.dp),
    )
}

/** The sleep timer state and actions. [selectedMinutes] is null while no timer runs. */
class SleepMenu(
    val minuteLabels: List<String>,
    val selectedMinutes: Int?,
    val onStart: (Int) -> Unit,
    val onCustom: () -> Unit,
    val onCancel: () -> Unit,
)

private fun SleepMenu.choices(labels: PlayerMenuLabels): List<DropdownItem> =
    SleepTimerMinutes.mapIndexed { i, minutes ->
        DropdownItem(text = minuteLabels[i], selected = selectedMinutes == minutes, onClick = { onStart(minutes) })
    } + DropdownItem(
        text = labels.sleepCustom,
        selected = selectedMinutes != null && selectedMinutes !in SleepTimerMinutes,
        onClick = onCustom,
    )

/** The menu behind the timer button. */
fun sleepTimerEntries(labels: PlayerMenuLabels, sleep: SleepMenu): List<DropdownEntry> = listOf(
    DropdownEntry(sleep.choices(labels)),
    DropdownEntry(listOf(DropdownItem(text = labels.sleepOff, onClick = sleep.onCancel))),
)

/** The sleep timer as a submenu of a "more" menu; "Off" is listed only while a timer runs. */
fun sleepTimerItem(
    labels: PlayerMenuLabels,
    sleep: SleepMenu,
    runningSummary: String?,
    withIcon: Boolean = true,
) = DropdownItem(
    text = labels.sleep,
    summary = runningSummary,
    icon = if (withIcon) playerMenuIcon(MiuixIcons.Symbol.Sleep) else null,
    children = sleep.choices(labels) + listOfNotNull(
        sleep.selectedMinutes?.let { DropdownItem(text = labels.sleepOff, onClick = sleep.onCancel) },
    ),
)

/** What the music "more" menu holds. [cast] is built by the platform (output devices differ). */
class MusicMoreMenu(
    val info: MenuLink,
    val fetchMeta: MenuLink? = null,
    /** The song has cover and lyrics already: the item fetches them again. */
    val refetchMeta: Boolean = false,
    val addToPlaylist: MenuLink? = null,
    val cast: DropdownItem? = null,
    val sleep: DropdownItem? = null,
    val lyricsOffset: MenuLink? = null,
    val keepScreenOn: MenuToggle? = null,
    /** Set while a video is played as audio only: the way back to the picture, and its audio track. */
    val listenOnly: MenuToggle? = null,
    val audioTrack: MenuLink? = null,
)

fun musicMoreEntries(labels: PlayerMenuLabels, menu: MusicMoreMenu): List<DropdownEntry> = with(menu) {
    fun MenuLink.row(text: String, symbol: VariableSymbol) =
        DropdownItem(text = text, summary = summary, icon = playerMenuIcon(symbol), onClick = onClick)
    listOf(
        listOfNotNull(
            info.row(labels.info, MiuixIcons.Symbol.Info),
            fetchMeta?.row(if (refetchMeta) labels.refetchMeta else labels.fetchMeta, MiuixIcons.Symbol.Search),
            addToPlaylist?.row(labels.addToPlaylist, MiuixIcons.Symbol.Add),
        ),
        listOfNotNull(
            listenOnly?.item(labels.listenOnly),
            audioTrack?.item(labels.audioTrack),
            cast,
            sleep,
            lyricsOffset?.row(labels.lyricsOffset, MiuixIcons.Symbol.Tune),
            keepScreenOn?.let {
                DropdownItem(
                    text = labels.keepScreenOn,
                    selected = it.checked,
                    icon = playerMenuIcon(MiuixIcons.Symbol.DisplayBrightness),
                    onClick = it.onClick,
                )
            },
        ),
    ).filter { it.isNotEmpty() }.map { DropdownEntry(it) }
}

/** One group of choices: the speed and play mode menus. */
fun choiceEntries(options: List<String>, selected: Int, onSelect: (Int) -> Unit): List<DropdownEntry> = listOf(
    DropdownEntry(
        options.mapIndexed { index, label ->
            DropdownItem(text = label, selected = index == selected, onClick = { onSelect(index) })
        },
    ),
)
