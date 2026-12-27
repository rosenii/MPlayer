package com.rosenii.player.player

import kotlin.math.roundToInt

// The player settings (Android is the reference for their meaning) expressed for libmpv, shared by every platform that uses it.

fun audioTweakOptions(channelMode: Int, delayMs: Long): Map<String, String> = mapOf(
    "audio-channels" to when (channelMode) {
        ChannelMode.STEREO -> "stereo"
        ChannelMode.MONO -> "mono"
        else -> "auto-safe"
    },
    // As on Android, a positive delay makes the sound later.
    "audio-delay" to (delayMs / 1000.0).toString(),
)

/**
 * [lift] is the fraction of the screen height the subtitles move up by while the control bar is shown.
 * `sub-pos` 100 is the bottom edge; [SubtitleStyle.position] counts from the bottom in half screen heights.
 */
fun SubtitleStyle.mpvOptions(lift: Float = 0f): Map<String, String> = mapOf(
    "sub-visibility" to if (primaryOn) "yes" else "no",
    "secondary-sub-visibility" to if (secondaryOn) "yes" else "no",
    "sub-ass-override" to if (forceOverride) "force" else "scale",
    "sub-color" to mpvColor(textColor),
    "sub-border-color" to mpvColor(borderColor),
    "sub-border-size" to borderWidth.toString(),
    // As on Android: a soft shadow only while there is no outline.
    "sub-shadow-offset" to if (borderWidth > 0f) "0" else "2",
    "sub-back-color" to "#CC000000",
    "sub-scale" to sizeScale.toString(),
    "sub-pos" to (100 - (primaryPosition() * 50f + lift * 100f).roundToInt()).coerceIn(0, 150).toString(),
    "secondary-sub-pos" to (100 - (secondaryPosition * 50f + lift * 100f).roundToInt()).coerceIn(0, 150).toString(),
)

/** Keeps the primary at least one line above a secondary track placed under it. */
private fun SubtitleStyle.primaryPosition(): Float =
    if (secondaryOn && secondaryPosition <= position) maxOf(position, secondaryPosition + 0.14f) else position

/** "#AARRGGBB". */
internal fun mpvColor(argb: Int): String = "#" + argb.toUInt().toString(16).uppercase().padStart(8, '0')

/**
 * The colour equalizer as an mpv user shader, in the order Android applies its effects (brightness, contrast,
 * saturation, red / green / blue). Null when nothing is changed, so that no shader runs.
 */
fun VideoColor.mpvShader(): String? {
    if (isNeutral) return null
    val factor = (1f + contrast) / (1.0001f - contrast)
    return """
        //!HOOK OUTPUT
        //!BIND HOOKED
        //!DESC MPlayer colour equalizer
        vec4 hook() {
            vec4 color = HOOKED_tex(HOOKED_pos);
            vec3 c = color.rgb + vec3(${brightness * 0.5f});
            c = clamp((c - 0.5) * ${factor} + 0.5, 0.0, 1.0);
            float hi = max(c.r, max(c.g, c.b));
            float lo = min(c.r, min(c.g, c.b));
            float l = (hi + lo) * 0.5;
            float range = hi - lo;
            if (range > 0.0) {
                float s = range / (1.0 - abs(2.0 * l - 1.0) + 0.00001);
                float next = clamp(s + ${saturation}, 0.0, 1.0);
                c = vec3(l) + (c - vec3(l)) * (next / max(s, 0.00001));
            }
            c *= vec3(${1f + red * 0.5f}, ${1f + green * 0.5f}, ${1f + blue * 0.5f});
            return vec4(clamp(c, 0.0, 1.0), color.a);
        }
    """.trimIndent() + "\n"
}

private val NameDolbyVision = Regex("(?i)(dolby[ ._-]?vision|(?<![a-z0-9])(dovi|dv)(?![a-z0-9]))")
private val NameAtmos = Regex("(?i)atmos")

/** mpv's `video-format` as the short codec name shown on the badges. */
fun mpvCodecLabel(format: String?): String? = when (format?.lowercase()) {
    "hevc", "h265" -> "HEVC"
    "h264", "avc" -> "AVC"
    "av1" -> "AV1"
    "vp9" -> "VP9"
    "vp8" -> "VP8"
    "mpeg4", "mpeg-4" -> "MPEG-4"
    "h263", "h.263" -> "H.263"
    "mpeg2video", "mpeg-2" -> "MPEG-2"
    "mpeg1video", "mpeg-1" -> "MPEG-1"
    "vc1", "wmv3", "vc-1" -> "VC-1"
    else -> null
}

/** As on Android, scene-style file names fill in Dolby Vision / Atmos when the stream does not say. */
fun namesDolbyVision(fileName: String): Boolean = NameDolbyVision.containsMatchIn(fileName)

fun namesAtmos(fileName: String): Boolean = NameAtmos.containsMatchIn(fileName)
