package com.rosenii.player.ui.pages

import com.rosenii.player.resources.*
import org.jetbrains.compose.resources.StringResource

/** One option of the MPV page; the first menu item ("Default") leaves it to the app. */
internal class MpvOption(val name: String, val title: StringResource, val values: List<String>)

internal class MpvGroup(val title: StringResource, vararg val options: MpvOption)

internal val MpvGroups = listOf(
    MpvGroup(
        Res.string.mpv_group_decode,
        MpvOption("hwdec", Res.string.mpv_opt_hwdec, listOf("auto-safe", "auto-copy-safe", "no")),
        MpvOption("vd-lavc-threads", Res.string.mpv_opt_vd_lavc_threads, listOf("1", "2", "4", "8")),
        MpvOption("framedrop", Res.string.mpv_opt_framedrop, listOf("vo", "decoder", "decoder+vo", "no")),
        MpvOption("video-sync", Res.string.mpv_opt_video_sync, listOf("audio", "display-resample", "display-tempo")),
        MpvOption("interpolation", Res.string.mpv_opt_interpolation, listOf("yes", "no")),
        MpvOption("deinterlace", Res.string.mpv_opt_deinterlace, listOf("yes", "no")),
    ),
    MpvGroup(
        Res.string.mpv_group_picture,
        MpvOption("scale", Res.string.mpv_opt_scale, listOf("bilinear", "spline36", "lanczos", "ewa_lanczos", "ewa_lanczossharp")),
        MpvOption("cscale", Res.string.mpv_opt_cscale, listOf("bilinear", "spline36", "lanczos")),
        MpvOption("dscale", Res.string.mpv_opt_dscale, listOf("bilinear", "hermite", "mitchell")),
        MpvOption("deband", Res.string.mpv_opt_deband, listOf("yes", "no")),
        MpvOption("dither-depth", Res.string.mpv_opt_dither_depth, listOf("auto", "no", "8", "10")),
        MpvOption("sigmoid-upscaling", Res.string.mpv_opt_sigmoid_upscaling, listOf("yes", "no")),
        MpvOption("correct-downscaling", Res.string.mpv_opt_correct_downscaling, listOf("yes", "no")),
        MpvOption("tone-mapping", Res.string.mpv_opt_tone_mapping, listOf("auto", "clip", "mobius", "hable", "reinhard", "bt.2390", "spline")),
        MpvOption("hdr-compute-peak", Res.string.mpv_opt_hdr_compute_peak, listOf("auto", "yes", "no")),
        MpvOption("target-peak", Res.string.mpv_opt_target_peak, listOf("auto", "100", "203", "400", "1000")),
    ),
    MpvGroup(
        Res.string.mpv_group_audio,
        MpvOption("audio-pitch-correction", Res.string.mpv_opt_audio_pitch_correction, listOf("yes", "no")),
        MpvOption("audio-buffer", Res.string.mpv_opt_audio_buffer, listOf("0.2", "0.5", "1.0")),
        MpvOption("audio-exclusive", Res.string.mpv_opt_audio_exclusive, listOf("yes", "no")),
        MpvOption("audio-normalize-downmix", Res.string.mpv_opt_audio_normalize_downmix, listOf("yes", "no")),
        MpvOption("audio-spdif", Res.string.mpv_opt_audio_spdif, listOf("ac3", "eac3", "ac3,eac3,dts-hd,truehd")),
    ),
    MpvGroup(
        Res.string.mpv_group_cache,
        MpvOption("cache", Res.string.mpv_opt_cache, listOf("auto", "yes", "no")),
        MpvOption("demuxer-max-bytes", Res.string.mpv_opt_demuxer_max_bytes, listOf("32MiB", "64MiB", "128MiB", "256MiB", "512MiB")),
        MpvOption("demuxer-max-back-bytes", Res.string.mpv_opt_demuxer_max_back_bytes, listOf("16MiB", "32MiB", "64MiB", "128MiB")),
        MpvOption("cache-secs", Res.string.mpv_opt_cache_secs, listOf("10", "30", "60", "300")),
        MpvOption("cache-pause-wait", Res.string.mpv_opt_cache_pause_wait, listOf("1", "3", "5", "10")),
        MpvOption("network-timeout", Res.string.mpv_opt_network_timeout, listOf("15", "30", "60")),
        MpvOption("hls-bitrate", Res.string.mpv_opt_hls_bitrate, listOf("max", "min", "no")),
    ),
    MpvGroup(
        Res.string.mpv_group_subtitle,
        MpvOption("hr-seek", Res.string.mpv_opt_hr_seek, listOf("yes", "no")),
        MpvOption("sub-auto", Res.string.mpv_opt_sub_auto, listOf("no", "exact", "fuzzy")),
        MpvOption("sub-codepage", Res.string.mpv_opt_sub_codepage, listOf("auto", "gb18030", "big5", "shift-jis")),
        MpvOption("embeddedfonts", Res.string.mpv_opt_embeddedfonts, listOf("yes", "no")),
        MpvOption("blend-subtitles", Res.string.mpv_opt_blend_subtitles, listOf("no", "yes", "video")),
        MpvOption("sub-fix-timing", Res.string.mpv_opt_sub_fix_timing, listOf("yes", "no")),
    ),
)
