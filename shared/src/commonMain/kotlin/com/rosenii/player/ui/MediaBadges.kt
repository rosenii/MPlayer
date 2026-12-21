package com.rosenii.player.ui

import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.rosenii.player.library.MediaEntry
import com.rosenii.player.resources.Res
import com.rosenii.player.resources.badge_atmos
import com.rosenii.player.resources.badge_dolby_vision
import com.rosenii.player.resources.media_unknown_artist
import com.rosenii.player.resources.media_unknown_folder
import org.jetbrains.compose.resources.stringResource
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.theme.MiuixTheme
import kotlin.math.max
import kotlin.math.min

/** What a video card shows next to its description: the picture size, the video codec and the Dolby flags. */
@Immutable
data class VideoTags(
    val width: Int,
    val height: Int,
    val dolbyVision: Boolean,
    val atmos: Boolean,
    val codec: String? = null,
) {
    /** "4K", "1080P" ... or null when the size is unknown. */
    val resolution: String?
        get() {
            if (width <= 0 || height <= 0) return null
            val long = max(width, height)
            val short = min(width, height)
            return when {
                long >= 7600 || short >= 4300 -> "8K"
                long >= 3800 || short >= 2100 -> "4K"
                long >= 2500 || short >= 1400 -> "2K"
                long >= 1900 || short >= 1000 -> "1080P"
                long >= 1260 || short >= 700 -> "720P"
                short >= 460 -> "480P"
                else -> "SD"
            }
        }

    val hasBadges: Boolean get() = resolution != null || codec != null || dolbyVision || atmos
}

/** Platform probe for the tags of a local video file; null/unregistered simply hides the badges. */
interface MediaVideoTagLoader {
    fun peek(entry: MediaEntry): VideoTags? = null
    suspend fun load(entry: MediaEntry): VideoTags?
}

val LocalMediaVideoTagLoader = staticCompositionLocalOf<MediaVideoTagLoader?> { null }

@Composable
private fun rememberVideoTags(entry: MediaEntry): VideoTags? {
    if (!entry.isVideo) return null
    val loader = LocalMediaVideoTagLoader.current ?: return null
    var tags by remember(entry.uri, entry.sizeBytes, entry.dateAddedMs, loader) { mutableStateOf(loader.peek(entry)) }
    LaunchedEffect(entry.uri, entry.sizeBytes, entry.dateAddedMs, loader) {
        if (tags == null) tags = loader.load(entry)
    }
    return tags
}

@Composable
private fun TextBadge(text: String, tint: Color? = null) {
    val color = tint ?: MiuixTheme.colorScheme.onSurfaceVariantSummary
    Box(
        modifier = Modifier
            .border(0.8.dp, color.copy(alpha = 0.6f), RoundedCornerShape(3.dp))
            .padding(horizontal = 3.dp, vertical = 1.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = text,
            color = color,
            fontSize = 9.sp,
            fontWeight = FontWeight.Bold,
            maxLines = 1,
        )
    }
}

/** Picture size, video codec and the Dolby marks (plain text badges); draws only what the file actually has. */
@Composable
fun VideoBadges(tags: VideoTags, modifier: Modifier = Modifier, color: Color? = null) {
    Row(
        modifier = modifier,
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        tags.resolution?.let { TextBadge(it, color) }
        tags.codec?.let { TextBadge(it, color) }
        if (tags.dolbyVision) TextBadge(stringResource(Res.string.badge_dolby_vision), color)
        if (tags.atmos) TextBadge(stringResource(Res.string.badge_atmos), color)
    }
}

/** The fallback line used when a caller has no recent/history-specific description. */
@Composable
private fun defaultDescription(entry: MediaEntry): String {
    if (!entry.isVideo) return entry.artist ?: stringResource(Res.string.media_unknown_artist)
    val primary = entry.folderName.ifBlank { stringResource(Res.string.media_unknown_folder) }
    return if (entry.durationMs > 0L) "$primary · ${formatDuration(entry.durationMs)}" else primary
}

/**
 * The second line of a media card: the description, then (for local videos) the badges. The description
 * gives way first, so the line stays one line tall and rows keep the same height as before.
 */
@Composable
fun MediaDescriptionLine(entry: MediaEntry, description: String?, modifier: Modifier = Modifier) {
    val tags = rememberVideoTags(entry)
    Row(modifier = modifier, verticalAlignment = Alignment.CenterVertically) {
        Text(
            text = description ?: defaultDescription(entry),
            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
            fontSize = MiuixTheme.textStyles.body2.fontSize,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f, fill = false),
        )
        if (tags != null && tags.hasBadges) {
            Spacer(modifier = Modifier.width(6.dp))
            VideoBadges(tags)
        }
    }
}
