package com.rosenii.player.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.rosenii.player.resources.*
import com.rosenii.player.ui.pages.NetworkTextField
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource
import top.yukonga.miuix.kmp.basic.BasicComponent
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.blur.Backdrop
import top.yukonga.miuix.kmp.glass.GlassBottomSheet
import top.yukonga.miuix.kmp.glass.GlassDialog
import top.yukonga.miuix.kmp.glass.GlassDialogButton
import top.yukonga.miuix.kmp.glass.GlassDialogButtonRole
import top.yukonga.miuix.kmp.theme.MiuixTheme
import kotlin.math.abs

/** Longest custom sleep timer, in minutes (12 hours). */
private const val MAX_SLEEP_MINUTES = 720

/** Glass dialog where the sleep timer length is typed in minutes. [onConfirm] gets a value in 1..720. */
@Composable
fun SleepCustomDialog(
    show: Boolean,
    onDismiss: () -> Unit,
    backdrop: Backdrop?,
    onConfirm: (Int) -> Unit,
) {
    // Starts empty every time the dialog opens.
    var text by remember(show) { mutableStateOf("") }
    val minutes = text.toIntOrNull()?.takeIf { it in 1..MAX_SLEEP_MINUTES }
    GlassDialog(
        material = AppGlass.dialogMaterial(), stroke = AppGlass.dialogStroke(),
        show = show,
        onDismissRequest = onDismiss,
        backdrop = backdrop,
        title = stringResource(Res.string.music_sleep_custom),
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            NetworkTextField(
                label = stringResource(Res.string.music_sleep_custom_hint),
                value = text,
                onValueChange = { new -> text = new.filter { it.isDigit() }.take(3) },
                keyboardType = KeyboardType.Number,
            )
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                GlassDialogButton(onClick = onDismiss, modifier = Modifier.weight(1f)) {
                    Text(text = stringResource(Res.string.action_cancel), style = MiuixTheme.textStyles.button)
                }
                GlassDialogButton(
                    onClick = { minutes?.let(onConfirm) },
                    modifier = Modifier.weight(1f),
                    role = GlassDialogButtonRole.Primary,
                    enabled = minutes != null,
                ) {
                    Text(text = stringResource(Res.string.action_confirm), style = MiuixTheme.textStyles.button)
                }
            }
        }
    }
}

/** "+0.5" / "-1.2": a millisecond offset in seconds with one decimal. */
private fun signedSeconds(ms: Long): String {
    val tenths = (abs(ms) + 50L) / 100L
    return (if (ms < 0L) "-" else "+") + "${tenths / 10L}.${tenths % 10L}"
}

/** Glass dialog that nudges a time offset with +/- buttons: lyrics calibration, audio and subtitle delay. */
@Composable
fun OffsetAdjustDialog(
    show: Boolean,
    onDismiss: () -> Unit,
    backdrop: Backdrop?,
    title: String,
    offsetMs: Long,
    onOffsetChange: (Long) -> Unit,
    steps: List<Long> = listOf(-500L, -100L, 100L, 500L),
    valueText: (Long) -> String = { signedSeconds(it) + " s" },
    stepText: (Long) -> String = { signedSeconds(it) },
) {
    GlassDialog(material = AppGlass.dialogMaterial(), stroke = AppGlass.dialogStroke(), show = show, onDismissRequest = onDismiss, backdrop = backdrop, title = title) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Text(
                text = valueText(offsetMs),
                color = MiuixTheme.colorScheme.onSurface,
                fontSize = 28.sp,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.align(Alignment.CenterHorizontally).padding(vertical = 12.dp),
            )
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                steps.forEach { step ->
                    GlassDialogButton(
                        onClick = { onOffsetChange((offsetMs + step).coerceIn(-10_000L, 10_000L)) },
                        modifier = Modifier.weight(1f),
                    ) {
                        // Unbounded width: the button's inner padding is tight and the text got clipped.
                        Text(
                            text = stepText(step),
                            maxLines = 1,
                            softWrap = false,
                            fontSize = 15.sp,
                            modifier = Modifier.wrapContentWidth(unbounded = true),
                        )
                    }
                }
            }
            Row(modifier = Modifier.fillMaxWidth().padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                GlassDialogButton(onClick = { onOffsetChange(0L) }, modifier = Modifier.weight(1f)) {
                    Text(text = stringResource(Res.string.music_reset))
                }
                GlassDialogButton(onClick = onDismiss, modifier = Modifier.weight(1f)) {
                    Text(text = stringResource(Res.string.action_done))
                }
            }
        }
    }
}

/** Glass dialog with a short list of choices; tapping one selects it. */
@Composable
fun ChoiceDialog(
    show: Boolean,
    onDismiss: () -> Unit,
    backdrop: Backdrop?,
    title: String,
    options: List<String>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
) {
    GlassDialog(material = AppGlass.dialogMaterial(), stroke = AppGlass.dialogStroke(), show = show, onDismissRequest = onDismiss, backdrop = backdrop, title = title) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 320.dp)
                    .verticalScroll(rememberScrollState()),
            ) {
                options.forEachIndexed { index, label ->
                    val selected = index == selectedIndex
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onSelect(index) }
                            .padding(horizontal = 4.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = label,
                            color = if (selected) MiuixTheme.colorScheme.primary else MiuixTheme.colorScheme.onSurface,
                            fontSize = 16.sp,
                            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                            modifier = Modifier.weight(1f),
                        )
                        if (selected) {
                            Text(text = "\u2713", color = MiuixTheme.colorScheme.primary, fontSize = 16.sp)
                        }
                    }
                }
            }
            GlassDialogButton(onClick = onDismiss, modifier = Modifier.fillMaxWidth().padding(top = 8.dp)) {
                Text(text = stringResource(Res.string.action_done))
            }
        }
    }
}

/** What the song info sheet shows. A null (or zero) field has no row. */
class PlayerInfo(
    val title: String,
    val artist: String? = null,
    /** With [onArtistOpen], each of these names is its own link. */
    val artistLinks: List<String> = emptyList(),
    val onArtistOpen: ((String) -> Unit)? = null,
    val album: String? = null,
    val onAlbumOpen: ((String) -> Unit)? = null,
    val albumArtist: String? = null,
    val released: String? = null,
    val lyricist: String? = null,
    val composer: String? = null,
    val genre: String? = null,
    val duration: String? = null,
    val size: String? = null,
    val bitDepth: Int = 0,
    val quality: String? = null,
    val qualityColor: Color = Color.Unspecified,
    val bitrateKbps: Int = 0,
    val source: String? = null,
    val fileName: String? = null,
)

/** The "song info" bottom sheet. */
@Composable
fun PlayerInfoSheet(
    show: Boolean,
    onDismiss: () -> Unit,
    backdrop: Backdrop?,
    info: PlayerInfo,
) {
    @Composable
    fun InfoRow(label: String, value: String, color: Color = MiuixTheme.colorScheme.onSurface, bold: Boolean = false) {
        Column(modifier = Modifier.fillMaxWidth().padding(bottom = 10.dp)) {
            Text(text = label, color = MiuixTheme.colorScheme.onSurfaceVariantSummary, fontSize = 13.sp)
            Text(text = value, color = color, fontSize = 15.sp, fontWeight = if (bold) FontWeight.Bold else FontWeight.Normal)
        }
    }

    // A row whose value opens a page: each name is its own link ("A、B" has two).
    @Composable
    fun LinkRow(label: String, names: List<String>, onOpen: (String) -> Unit) {
        Column(modifier = Modifier.fillMaxWidth().padding(bottom = 10.dp)) {
            Text(text = label, color = MiuixTheme.colorScheme.onSurfaceVariantSummary, fontSize = 13.sp)
            Row(modifier = Modifier.horizontalScroll(rememberScrollState())) {
                names.forEachIndexed { i, name ->
                    if (i > 0) Text(text = "、", color = MiuixTheme.colorScheme.onSurface, fontSize = 15.sp)
                    Text(
                        text = name,
                        color = MiuixTheme.colorScheme.primary,
                        fontSize = 15.sp,
                        modifier = Modifier.clickable { onOpen(name) },
                    )
                }
            }
        }
    }

    GlassBottomSheet(
        material = AppGlass.sheetMaterial(), stroke = AppGlass.sheetStroke(),
        show = show,
        onDismissRequest = onDismiss,
        backdrop = backdrop,
        title = stringResource(Res.string.music_info),
    ) {
        Column(
            modifier = Modifier
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 24.dp)
                .padding(bottom = 24.dp),
        ) {
            InfoRow(stringResource(Res.string.music_info_title), info.title)
            info.artist?.let { text ->
                val open = info.onArtistOpen
                if (open != null && info.artistLinks.isNotEmpty()) {
                    LinkRow(stringResource(Res.string.music_info_artist), info.artistLinks, open)
                } else {
                    InfoRow(stringResource(Res.string.music_info_artist), text)
                }
            }
            info.album?.let { text ->
                val open = info.onAlbumOpen
                if (open != null) {
                    LinkRow(stringResource(Res.string.music_info_album), listOf(text), open)
                } else {
                    InfoRow(stringResource(Res.string.music_info_album), text)
                }
            }
            info.albumArtist?.let { InfoRow(stringResource(Res.string.music_info_album_artist), it) }
            info.released?.let { InfoRow(stringResource(Res.string.music_info_release_date), it) }
            info.lyricist?.let { InfoRow(stringResource(Res.string.music_info_lyricist), it) }
            info.composer?.let { InfoRow(stringResource(Res.string.music_info_composer), it) }
            info.genre?.let { InfoRow(stringResource(Res.string.music_info_genre), it) }
            info.duration?.let { InfoRow(stringResource(Res.string.music_info_duration), it) }
            info.size?.let { InfoRow(stringResource(Res.string.music_info_size), it) }
            if (info.bitDepth > 0) InfoRow(stringResource(Res.string.music_info_bit_depth), "${info.bitDepth} bit")
            info.quality?.let { InfoRow(stringResource(Res.string.music_info_quality), it, info.qualityColor, bold = true) }
            if (info.bitrateKbps > 0) InfoRow(stringResource(Res.string.music_info_bitrate), "${info.bitrateKbps} kbps")
            info.source?.let { InfoRow(stringResource(Res.string.music_info_source), it) }
            info.fileName?.let { InfoRow(stringResource(Res.string.media_rename_label), it) }
        }
    }
}

/**
 * "Add to playlist": a glass bottom sheet listing the playlists; tapping one adds the song that is playing.
 * A playlist that already holds the song ([holdsSong]) says so and is not picked again.
 * [onCreate], when given, adds a "New playlist" row.
 */
@Composable
fun <T> PlaylistPickSheet(
    show: Boolean,
    onDismiss: () -> Unit,
    backdrop: Backdrop?,
    playlists: List<T>,
    key: (T) -> Any,
    name: (T) -> String,
    songCount: (T) -> Int,
    holdsSong: (T) -> Boolean,
    onPick: (T) -> Unit,
    cover: (@Composable (T) -> Unit)? = null,
    onCreate: (() -> Unit)? = null,
) {
    GlassBottomSheet(
        material = AppGlass.sheetMaterial(), stroke = AppGlass.sheetStroke(),
        show = show,
        onDismissRequest = onDismiss,
        backdrop = backdrop,
        title = stringResource(Res.string.playlists_pick_title),
    ) {
        Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp).padding(bottom = 24.dp)) {
            if (onCreate != null) {
                Card(modifier = Modifier.padding(bottom = 12.dp)) {
                    BasicComponent(title = stringResource(Res.string.playlists_create), onClick = onCreate)
                }
            }
            if (playlists.isEmpty()) {
                Box(modifier = Modifier.fillMaxWidth().padding(vertical = 32.dp), contentAlignment = Alignment.Center) {
                    Text(
                        text = stringResource(Res.string.playlists_pick_empty),
                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                        fontSize = MiuixTheme.textStyles.body2.fontSize,
                    )
                }
            } else {
                Card {
                    LazyColumn(modifier = Modifier.fillMaxWidth().heightIn(max = 360.dp)) {
                        items(playlists, key = key) { playlist ->
                            val already = holdsSong(playlist)
                            val count = songCount(playlist)
                            BasicComponent(
                                title = name(playlist),
                                summary = if (already) {
                                    stringResource(Res.string.playlists_add_already)
                                } else {
                                    pluralStringResource(Res.plurals.media_count_music, count, count)
                                },
                                startAction = cover?.let { draw -> { draw(playlist) } },
                                onClick = { if (!already) onPick(playlist) },
                            )
                        }
                    }
                }
            }
        }
    }
}
