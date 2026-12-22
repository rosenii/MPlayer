package com.rosenii.player.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.rosenii.player.formatFixed
import com.rosenii.player.network.EmbyMediaInfo
import com.rosenii.player.network.EmbyStream
import com.rosenii.player.resources.Res
import com.rosenii.player.resources.emby_media_aspect
import com.rosenii.player.resources.emby_media_audio
import com.rosenii.player.resources.emby_media_bitdepth
import com.rosenii.player.resources.emby_media_bitrate
import com.rosenii.player.resources.emby_media_channels
import com.rosenii.player.resources.emby_media_codec
import com.rosenii.player.resources.emby_media_default
import com.rosenii.player.resources.emby_media_external
import com.rosenii.player.resources.emby_media_forced
import com.rosenii.player.resources.emby_media_framerate
import com.rosenii.player.resources.emby_media_hours_minutes
import com.rosenii.player.resources.emby_media_info
import com.rosenii.player.resources.emby_media_interlaced
import com.rosenii.player.resources.emby_media_language
import com.rosenii.player.resources.emby_media_layout
import com.rosenii.player.resources.emby_media_level
import com.rosenii.player.resources.emby_media_minutes
import com.rosenii.player.resources.emby_media_no
import com.rosenii.player.resources.emby_media_pixfmt
import com.rosenii.player.resources.emby_media_primaries
import com.rosenii.player.resources.emby_media_profile
import com.rosenii.player.resources.emby_media_range
import com.rosenii.player.resources.emby_media_refframes
import com.rosenii.player.resources.emby_media_resolution
import com.rosenii.player.resources.emby_media_samplerate
import com.rosenii.player.resources.emby_media_space
import com.rosenii.player.resources.emby_media_subtitle
import com.rosenii.player.resources.emby_media_title
import com.rosenii.player.resources.emby_media_transfer
import com.rosenii.player.resources.emby_media_video
import com.rosenii.player.resources.emby_media_yes
import kotlinx.coroutines.flow.filter
import org.jetbrains.compose.resources.stringResource
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.theme.MiuixTheme

private fun icon(name: String, path: String): ImageVector =
    ImageVector.Builder(name, 24.dp, 24.dp, 24f, 24f).apply {
        addPath(PathParser().parsePathString(path).toNodes(), fill = SolidColor(Color.Black))
    }.build()

private val VideoIcon: ImageVector by lazy {
    icon("MediaVideo", "M17,10.5V7c0,-0.55 -0.45,-1 -1,-1H4c-0.55,0 -1,0.45 -1,1v10c0,0.55 0.45,1 1,1h12c0.55,0 1,-0.45 1,-1v-3.5l4,4v-11l-4,4z")
}

private val AudioIcon: ImageVector by lazy {
    icon("MediaAudio", "M12,3v10.55c-0.59,-0.34 -1.27,-0.55 -2,-0.55 -2.21,0 -4,1.79 -4,4s1.79,4 4,4 4,-1.79 4,-4V7h4V3h-6z")
}

private val SubtitleIcon: ImageVector by lazy {
    icon(
        "MediaSubtitle",
        "M19,4H5c-1.11,0 -2,0.9 -2,2v12c0,1.1 0.89,2 2,2h14c1.1,0 2,-0.9 2,-2V6c0,-1.1 -0.9,-2 -2,-2zM11,11H9.5v-0.5h-2v3h2V13H11v1c0,0.55 -0.45,1 -1,1H7c-0.55,0 -1,-0.45 -1,-1v-4c0,-0.55 0.45,-1 1,-1h3c0.55,0 1,0.45 1,1v1zM18,11h-1.5v-0.5h-2v3h2V13H18v1c0,0.55 -0.45,1 -1,1h-3c-0.55,0 -1,-0.45 -1,-1v-4c0,-0.55 0.45,-1 1,-1h3c0.55,0 1,0.45 1,1v1z",
    )
}

/**
 * "Audio, video & subtitle info" for a playable item: a horizontally scrolling row of cards (the video
 * stream, then every audio and subtitle stream) and a summary card with the file name, length, size and
 * the video's quality.
 */
@Composable
fun EmbyMediaInfoSection(media: EmbyMediaInfo, runtimeMs: Long) {
    val onSurface = MiuixTheme.colorScheme.onSurface
    val video = media.streams.filter { it.type == "Video" }.take(1)
    val audio = media.streams.filter { it.type == "Audio" }
    val subtitles = media.streams.filter { it.type == "Subtitle" }
    val cards = video + audio + subtitles
    Column(modifier = Modifier.fillMaxWidth().padding(top = 24.dp)) {
        Text(
            text = stringResource(Res.string.emby_media_info),
            color = onSurface,
            fontSize = 18.sp,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.padding(horizontal = PageHorizontalPadding).padding(bottom = 10.dp),
        )
        LazyRow(
            contentPadding = PaddingValues(horizontal = PageHorizontalPadding),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            itemsIndexed(cards, key = { index, stream -> "media-${stream.type}-$index" }) { _, stream ->
                EmbyStreamCard(stream)
            }
        }
        val summary = summaryLine(media, runtimeMs, video.firstOrNull())
        if (media.fileName != null || summary.isNotEmpty()) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = PageHorizontalPadding)
                    .padding(top = 16.dp)
                    .infoCardStyle()
                    .padding(horizontal = 20.dp, vertical = 16.dp),
            ) {
                media.fileName?.let {
                    Text(text = it, color = onSurface, fontSize = 15.sp, textAlign = TextAlign.Center, lineHeight = 22.sp)
                }
                if (summary.isNotEmpty()) {
                    if (media.fileName != null) Spacer(Modifier.height(4.dp))
                    Text(text = summary, color = onSurface, fontSize = 15.sp, textAlign = TextAlign.Center)
                }
            }
        }
    }
}

@Composable
private fun Modifier.infoCardStyle(): Modifier {
    val onSurface = MiuixTheme.colorScheme.onSurface
    val shape = RoundedCornerShape(24.dp)
    return this
        .background(onSurface.copy(alpha = 0.08f), shape)
        .border(1.dp, onSurface.copy(alpha = 0.12f), shape)
}

@Composable
private fun EmbyStreamCard(stream: EmbyStream) {
    val onSurface = MiuixTheme.colorScheme.onSurface
    val (imageVector, header) = when (stream.type) {
        "Video" -> VideoIcon to stringResource(Res.string.emby_media_video)
        "Audio" -> AudioIcon to stringResource(Res.string.emby_media_audio)
        else -> SubtitleIcon to stringResource(Res.string.emby_media_subtitle)
    }
    val rows = streamRows(stream)
    Column(
        modifier = Modifier
            .widthIn(min = 240.dp, max = 340.dp)
            .infoCardStyle()
            .padding(horizontal = 20.dp, vertical = 18.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(bottom = 2.dp)) {
            Icon(
                imageVector = imageVector,
                contentDescription = null,
                tint = onSurface,
                modifier = Modifier.size(24.dp),
            )
            Text(
                text = header,
                color = onSurface,
                fontSize = 18.sp,
                fontWeight = FontWeight.Medium,
                modifier = Modifier.padding(start = 10.dp),
            )
        }
        rows.forEach { (label, value) ->
            Text(
                text = "$label: $value",
                color = onSurface.copy(alpha = 0.9f),
                fontSize = 15.sp,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

/** The label / value pairs shown on one stream's card; fields the server did not report are left out. */
@Composable
private fun streamRows(s: EmbyStream): List<Pair<String, String>> {
    val yes = stringResource(Res.string.emby_media_yes)
    val no = stringResource(Res.string.emby_media_no)
    fun flag(value: Boolean) = if (value) yes else no
    val lTitle = stringResource(Res.string.emby_media_title)
    val lLanguage = stringResource(Res.string.emby_media_language)
    val lCodec = stringResource(Res.string.emby_media_codec)
    val lBitrate = stringResource(Res.string.emby_media_bitrate)
    val lDefault = stringResource(Res.string.emby_media_default)
    val rows = ArrayList<Pair<String, String>>()
    fun row(label: String, value: String?) {
        if (!value.isNullOrBlank()) rows.add(label to value)
    }
    when (s.type) {
        "Video" -> {
            row(lTitle, s.title)
            row(lCodec, s.codec)
            row(stringResource(Res.string.emby_media_profile), s.profile)
            row(stringResource(Res.string.emby_media_level), s.level)
            row(
                stringResource(Res.string.emby_media_resolution),
                if (s.width > 0 && s.height > 0) "${s.width}x${s.height}" else null,
            )
            row(stringResource(Res.string.emby_media_aspect), s.aspectRatio)
            row(stringResource(Res.string.emby_media_interlaced), s.interlaced?.let(::flag))
            row(
                stringResource(Res.string.emby_media_framerate),
                if (s.frameRate > 0f) formatFixed(s.frameRate, 3).trimEnd('0').trimEnd('.') else null,
            )
            row(lBitrate, kbps(s.bitRate))
            row(stringResource(Res.string.emby_media_range), s.videoRange)
            row(stringResource(Res.string.emby_media_primaries), s.colorPrimaries)
            row(stringResource(Res.string.emby_media_space), s.colorSpace)
            row(stringResource(Res.string.emby_media_transfer), s.colorTransfer)
            row(stringResource(Res.string.emby_media_bitdepth), if (s.bitDepth > 0) "${s.bitDepth} bit" else null)
            row(stringResource(Res.string.emby_media_pixfmt), s.pixelFormat)
            row(stringResource(Res.string.emby_media_refframes), if (s.refFrames > 0) s.refFrames.toString() else null)
        }

        "Audio" -> {
            row(lTitle, s.title)
            row(lLanguage, s.language)
            row(lCodec, s.codec)
            row(stringResource(Res.string.emby_media_layout), s.channelLayout)
            row(stringResource(Res.string.emby_media_channels), if (s.channels > 0) "${s.channels} ch" else null)
            row(stringResource(Res.string.emby_media_samplerate), if (s.sampleRate > 0) "${s.sampleRate} Hz" else null)
            row(lBitrate, kbps(s.bitRate))
            row(lDefault, flag(s.isDefault))
        }

        else -> {
            row(lTitle, s.title)
            row(lLanguage, s.language)
            row(lCodec, s.codec)
            row(lDefault, flag(s.isDefault))
            row(stringResource(Res.string.emby_media_forced), flag(s.isForced))
            row(stringResource(Res.string.emby_media_external), flag(s.isExternal))
        }
    }
    return rows
}

private fun kbps(bitRate: Long): String? = if (bitRate > 0L) "${bitRate / 1000} kbps" else null

/** "53 min 1.76 GB 1080p H264": length, file size and the video stream's own title. */
@Composable
private fun summaryLine(media: EmbyMediaInfo, runtimeMs: Long, video: EmbyStream?): String {
    val minutes = (runtimeMs / 60_000L).toInt()
    val duration = when {
        runtimeMs <= 0L -> null
        minutes >= 60 -> stringResource(Res.string.emby_media_hours_minutes, minutes / 60, minutes % 60)
        else -> stringResource(Res.string.emby_media_minutes, minutes.coerceAtLeast(1))
    }
    val size = media.sizeBytes.takeIf { it > 0L }?.let { bytes ->
        val gb = bytes / 1_073_741_824.0
        if (gb >= 1.0) "${formatFixed(gb, 2)} GB" else "${formatFixed(bytes / 1_048_576.0, 0)} MB"
    }
    return listOfNotNull(duration, size, video?.title).joinToString(" ")
}
