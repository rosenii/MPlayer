package com.rosenii.player.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import com.rosenii.player.resources.Res
import com.rosenii.player.resources.music_mode_repeat_one
import com.rosenii.player.resources.music_mode_sequential
import com.rosenii.player.resources.music_mode_shuffle
import org.jetbrains.compose.resources.stringResource

val DefaultBase = Color(0xFF5E8F5A)

/** Tags, artwork and the colours sampled from it for one audio file. */
@Immutable
class TrackInfo(
    val artist: String?,
    val album: String?,
    val artwork: ImageBitmap?,
    /** Saturation-weighted average colour of the artwork. */
    val base: Color,
    /** Four distinct colours taken from the artwork (always four). */
    val palette: List<Color>,
    /** Plain average colours of the artwork's bottom strip, left / middle / right. */
    val bottomEdge: List<Color>,
    /** Same for the right-hand strip, top / middle / bottom. */
    val rightEdge: List<Color>,
    val albumArtist: String? = null,
    val composer: String? = null,
    val lyricist: String? = null,
    val date: String? = null,
    val genre: String? = null,
)

/** Turns "2024", "2024-05-01" or "20240501T000000.000Z" into "2024" / "2024-05" / "2024-05-01"; null when unreadable. */
fun formatReleaseDate(raw: String?): String? {
    val m = Regex("""^\s*(\d{4})(?:[-/.]?(\d{2}))?(?:[-/.]?(\d{2}))?""").find(raw.orEmpty()) ?: return null
    val (y, mo, d) = m.destructured
    if (y == "0000") return null
    return buildString {
        append(y)
        if (mo.isNotEmpty() && mo != "00") {
            append('-').append(mo)
            if (d.isNotEmpty() && d != "00") append('-').append(d)
        }
    }
}

/** One sung word (or syllable) of a line; times are absolute, in ms. */
@Immutable
data class LyricWord(val startMs: Long, val endMs: Long, val text: String)

/** One line of lyrics. [timeMs] is 0 when the lyrics carry no timestamps. */
@Immutable
data class LyricLine(
    val timeMs: Long,
    val text: String,
    val endMs: Long = 0L,
    val words: List<LyricWord> = emptyList(),
    val translation: String? = null,
    val transliteration: String? = null,
    val background: LyricLine? = null,
    val voice: Int = 0,
)

sealed interface LyricsState {
    data object Loading : LyricsState
    data object None : LyricsState

    @Immutable
    data class Ready(val lines: List<LyricLine>, val synced: Boolean) : LyricsState {
        val hasWords: Boolean = lines.any { it.words.isNotEmpty() }
    }
}

/** How the queue continues after a track: in order (wrapping round), shuffled (looping too) or looping one track. */
enum class PlayMode { Shuffle, Sequential, RepeatOne }

val PlayMode.icon: ImageVector
    get() = when (this) {
        PlayMode.Shuffle -> ShuffleIcon
        PlayMode.Sequential -> RepeatIcon
        PlayMode.RepeatOne -> InfinityIcon
    }

@Composable
fun PlayMode.label(): String = stringResource(
    when (this) {
        PlayMode.Shuffle -> Res.string.music_mode_shuffle
        PlayMode.Sequential -> Res.string.music_mode_sequential
        PlayMode.RepeatOne -> Res.string.music_mode_repeat_one
    },
)

/** Sound quality tiers shown on a music card, lowest to highest (below HQ is standard quality: no mark). */
enum class AudioQuality(val code: Int, val label: String, val color: Color) {
    HQ(1, "HQ", Color(0xFF4DA3FF)),
    SQ(2, "SQ", Color(0xFF34C759)),
    HR(3, "HR", Color(0xFFFFC53D)),
    ;

    companion object {
        fun fromCode(code: Int): AudioQuality? = entries.firstOrNull { it.code == code }
    }
}

/** Download state passed to the shared music player screen (the platform engine owns the actual downloads). */
enum class DownloadState { Idle, Downloading, Done }

/** Paging state of the network music / site search results. */
enum class MoreResults { Idle, Loading, Failed, End }

private fun colorToHsv(color: Color): FloatArray {
    val r = color.red
    val g = color.green
    val b = color.blue
    val max = maxOf(r, g, b)
    val min = minOf(r, g, b)
    val delta = max - min
    val h = when {
        delta < 1e-6f -> 0f
        max == r -> 60f * (((g - b) / delta) % 6f)
        max == g -> 60f * (((b - r) / delta) + 2f)
        else -> 60f * (((r - g) / delta) + 4f)
    }.let { if (it < 0f) it + 360f else it }
    val s = if (max <= 1e-6f) 0f else delta / max
    return floatArrayOf(h, s, max)
}

private fun hsvToColor(hsv: FloatArray): Color {
    val h = ((hsv[0] % 360f) + 360f) % 360f
    val s = hsv[1].coerceIn(0f, 1f)
    val v = hsv[2].coerceIn(0f, 1f)
    val c = v * s
    val x = c * (1f - kotlin.math.abs((h / 60f) % 2f - 1f))
    val m = v - c
    val (r, g, b) = when ((h / 60f).toInt()) {
        0 -> Triple(c, x, 0f)
        1 -> Triple(x, c, 0f)
        2 -> Triple(0f, c, x)
        3 -> Triple(0f, x, c)
        4 -> Triple(x, 0f, c)
        else -> Triple(c, 0f, x)
    }
    return Color(r + m, g + m, b + m)
}

/** Fits the artwork colour to the theme: bright and vivid in light mode, deep and muted in dark mode. */
fun tuneAccent(base: Color, dark: Boolean): Color {
    val hsv = colorToHsv(base)
    val neutral = hsv[1] < 0.1f
    if (dark) {
        hsv[1] = if (neutral) hsv[1] else (hsv[1] * 1.2f).coerceIn(0.42f, 0.85f)
        hsv[2] = 0.22f + 0.26f * hsv[2]
    } else {
        hsv[1] = if (neutral) hsv[1] else (hsv[1] * 0.8f).coerceIn(0.28f, 0.60f)
        hsv[2] = 0.84f + 0.10f * hsv[2]
    }
    return hsvToColor(hsv)
}

/** Hue-shifted relatives of [base], so a grey or single-colour cover still gets a lively wash. */
fun variantsOf(base: Color): List<Color> {
    val hsv = colorToHsv(base)
    val neutral = hsv[1] < 0.1f
    fun shifted(dh: Float, ds: Float, dv: Float): Color {
        val out = floatArrayOf(
            (hsv[0] + dh + 360f) % 360f,
            if (neutral) hsv[1] else (hsv[1] + ds).coerceIn(0f, 1f),
            (hsv[2] + dv).coerceIn(0f, 1f),
        )
        return hsvToColor(out)
    }
    return listOf(base, shifted(28f, 0.05f, 0.08f), shifted(-32f, -0.05f, -0.06f), shifted(62f, 0f, 0.04f))
}

/** Fits one palette colour to the theme: pastel and airy in light mode, deep and glowing in dark mode. */
fun tuneBlob(color: Color, dark: Boolean): Color {
    val hsv = colorToHsv(color)
    val neutral = hsv[1] < 0.1f
    if (dark) {
        hsv[1] = if (neutral) hsv[1] else hsv[1].coerceIn(0.45f, 0.80f)
        hsv[2] = (0.30f + 0.32f * hsv[2]).coerceIn(0.30f, 0.62f)
    } else {
        hsv[1] = if (neutral) hsv[1] else (hsv[1] * 0.75f).coerceIn(0.24f, 0.62f)
        hsv[2] = (0.84f + 0.12f * hsv[2]).coerceIn(0.84f, 0.98f)
    }
    return hsvToColor(hsv)
}


/** Elapsed-time label used by the Android player (m:ss, or h:mm:ss for long media). */
fun formatTime(ms: Long): String {
    val totalSeconds = (ms / 1000).coerceAtLeast(0)
    val h = totalSeconds / 3600
    val m = (totalSeconds % 3600) / 60
    val s = totalSeconds % 60
    val ss = s.toString().padStart(2, '0')
    return if (h > 0) "$h:${m.toString().padStart(2, '0')}:$ss" else "$m:$ss"
}

/** Decodes encoded artwork bytes into a Compose bitmap (Android BitmapFactory / iOS Skia). */
expect fun decodeArtwork(bytes: ByteArray): ImageBitmap?
