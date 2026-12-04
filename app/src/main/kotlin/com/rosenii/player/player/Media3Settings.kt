package com.rosenii.player.player

import android.content.SharedPreferences
import androidx.compose.runtime.Immutable

/** Which decoders MediaCodec tries first. */
enum class DecoderMode { Auto, HardwareFirst, SoftwareFirst }

/** Tri-state for options where "leave Media3 alone" is a valid choice. */
enum class TriState { Auto, On, Off }

/** What the player window does for HDR video. */
enum class HdrStrategy { Auto, Hdr, Sdr }

/** Maps to Media3 `SeekParameters`. */
enum class SeekPrecision { Exact, ClosestSync, PreviousSync, NextSync }

/** How the progress bar seeks while it is being dragged. */
enum class DragSeek { OnRelease, Live, LiveScrubbing }

/** What is shown above the progress bar while it is being dragged. */
enum class DragPreview { Off, Time, Thumbnail }

/** The values each dropdown offers. Stored values that are not in a list fall back to the default. */
object Media3Options {
    val maxBufferMs = listOf(15_000, 30_000, 50_000, 60_000, 120_000, 300_000)
    val startBufferMs = listOf(250, 500, 1_000, 2_500, 5_000)
    val rebufferMs = listOf(1_000, 2_500, 5_000, 10_000)
    val backBufferMs = listOf(0, 10_000, 30_000, 60_000, 120_000)

    /** 0 = let Media3 decide. */
    val bufferMegabytes = listOf(0, 16, 32, 64, 128, 256)
    val connectTimeoutMs = listOf(5_000, 10_000, 15_000, 30_000, 60_000)
    val readTimeoutMs = listOf(10_000, 15_000, 30_000, 60_000, 120_000)
    val loadRetries = listOf(0, 1, 3, 6, 10)

    /** 0 = Media3's own default. */
    val stuckTimeoutMs = listOf(0, 15_000, 30_000, 60_000, 120_000, 300_000)
}

/**
 * Media3 player-engine preferences, persisted in the shared "settings" SharedPreferences file.
 *
 * [enabled] is the master switch: while it is off the player is built exactly like before this page
 * existed and every other value is ignored (see [effective]). All defaults match Media3's own defaults
 * (except [decoderFallback], which is the safer choice once the user opts in).
 */
@Immutable
data class Media3Settings(
    val enabled: Boolean = false,
    // Basics
    val audioFocus: Boolean = true,
    val pauseOnNoisy: Boolean = true,
    val decoderFallback: Boolean = true,
    // Decoding
    val decoderMode: DecoderMode = DecoderMode.Auto,
    val tunneling: Boolean = false,
    val asyncQueue: TriState = TriState.Auto,
    val audioFloatOutput: Boolean = false,
    // HDR
    val hdrStrategy: HdrStrategy = HdrStrategy.Auto,
    // Buffering
    val maxBufferMs: Int = 50_000,
    val startBufferMs: Int = 2_500,
    val rebufferMs: Int = 5_000,
    val backBufferMs: Int = 0,
    val bufferMegabytes: Int = 0,
    val prioritizeTime: Boolean = false,
    // Seeking
    val seekPrecision: SeekPrecision = SeekPrecision.Exact,
    val dragSeek: DragSeek = DragSeek.OnRelease,
    val dragPreview: DragPreview = DragPreview.Off,
    // Timeouts & retry
    val connectTimeoutMs: Int = 15_000,
    val readTimeoutMs: Int = 30_000,
    val loadRetries: Int = 3,
    // Stuck detection
    val stuckTimeoutMs: Int = 0,
    val stuckRecover: Boolean = true,
    // Experimental
    val dynamicScheduling: Boolean = false,
    val syncCodecInteractions: Boolean = false,
) {
    /** The settings the player should actually use: Media3 defaults while the master switch is off. */
    fun effective(): Media3Settings = if (enabled) this else Media3Settings()

    /**
     * Only the options that change how the ExoPlayer instance in the playback service is built.
     * Window / progress-bar options are applied by the UI and must not trigger a player rebuild.
     */
    fun engineKey(): Media3Settings = effective().copy(
        hdrStrategy = HdrStrategy.Auto,
        dragSeek = DragSeek.OnRelease,
        dragPreview = DragPreview.Off,
    )

    companion object {
        private const val P = "m3_"

        private fun pick(prefs: SharedPreferences, key: String, options: List<Int>, default: Int): Int {
            val v = prefs.getInt(P + key, default)
            return if (v in options) v else default
        }

        private inline fun <reified E : Enum<E>> enumPref(prefs: SharedPreferences, key: String, default: E): E =
            enumValues<E>().getOrElse(prefs.getInt(P + key, default.ordinal)) { default }

        fun read(prefs: SharedPreferences): Media3Settings {
            val d = Media3Settings()
            return Media3Settings(
                enabled = prefs.getBoolean(P + "enabled", d.enabled),
                audioFocus = prefs.getBoolean(P + "audio_focus", d.audioFocus),
                pauseOnNoisy = prefs.getBoolean(P + "noisy", d.pauseOnNoisy),
                decoderFallback = prefs.getBoolean(P + "decoder_fallback", d.decoderFallback),
                decoderMode = enumPref(prefs, "decoder_mode", d.decoderMode),
                tunneling = prefs.getBoolean(P + "tunneling", d.tunneling),
                asyncQueue = enumPref(prefs, "async_queue", d.asyncQueue),
                audioFloatOutput = prefs.getBoolean(P + "audio_float", d.audioFloatOutput),
                hdrStrategy = enumPref(prefs, "hdr", d.hdrStrategy),
                maxBufferMs = pick(prefs, "buf_max", Media3Options.maxBufferMs, d.maxBufferMs),
                startBufferMs = pick(prefs, "buf_start", Media3Options.startBufferMs, d.startBufferMs),
                rebufferMs = pick(prefs, "buf_rebuffer", Media3Options.rebufferMs, d.rebufferMs),
                backBufferMs = pick(prefs, "buf_back", Media3Options.backBufferMs, d.backBufferMs),
                bufferMegabytes = pick(prefs, "buf_mb", Media3Options.bufferMegabytes, d.bufferMegabytes),
                prioritizeTime = prefs.getBoolean(P + "buf_prioritize_time", d.prioritizeTime),
                seekPrecision = enumPref(prefs, "seek_precision", d.seekPrecision),
                dragSeek = enumPref(prefs, "drag_seek", d.dragSeek),
                dragPreview = enumPref(prefs, "drag_preview", d.dragPreview),
                connectTimeoutMs = pick(prefs, "connect_timeout", Media3Options.connectTimeoutMs, d.connectTimeoutMs),
                readTimeoutMs = pick(prefs, "read_timeout", Media3Options.readTimeoutMs, d.readTimeoutMs),
                loadRetries = pick(prefs, "load_retries", Media3Options.loadRetries, d.loadRetries),
                stuckTimeoutMs = pick(prefs, "stuck_timeout", Media3Options.stuckTimeoutMs, d.stuckTimeoutMs),
                stuckRecover = prefs.getBoolean(P + "stuck_recover", d.stuckRecover),
                dynamicScheduling = prefs.getBoolean(P + "dynamic_scheduling", d.dynamicScheduling),
                syncCodecInteractions = prefs.getBoolean(P + "sync_codec", d.syncCodecInteractions),
            )
        }

        fun write(prefs: SharedPreferences, s: Media3Settings) {
            prefs.edit()
                .putBoolean(P + "enabled", s.enabled)
                .putBoolean(P + "audio_focus", s.audioFocus)
                .putBoolean(P + "noisy", s.pauseOnNoisy)
                .putBoolean(P + "decoder_fallback", s.decoderFallback)
                .putInt(P + "decoder_mode", s.decoderMode.ordinal)
                .putBoolean(P + "tunneling", s.tunneling)
                .putInt(P + "async_queue", s.asyncQueue.ordinal)
                .putBoolean(P + "audio_float", s.audioFloatOutput)
                .putInt(P + "hdr", s.hdrStrategy.ordinal)
                .putInt(P + "buf_max", s.maxBufferMs)
                .putInt(P + "buf_start", s.startBufferMs)
                .putInt(P + "buf_rebuffer", s.rebufferMs)
                .putInt(P + "buf_back", s.backBufferMs)
                .putInt(P + "buf_mb", s.bufferMegabytes)
                .putBoolean(P + "buf_prioritize_time", s.prioritizeTime)
                .putInt(P + "seek_precision", s.seekPrecision.ordinal)
                .putInt(P + "drag_seek", s.dragSeek.ordinal)
                .putInt(P + "drag_preview", s.dragPreview.ordinal)
                .putInt(P + "connect_timeout", s.connectTimeoutMs)
                .putInt(P + "read_timeout", s.readTimeoutMs)
                .putInt(P + "load_retries", s.loadRetries)
                .putInt(P + "stuck_timeout", s.stuckTimeoutMs)
                .putBoolean(P + "stuck_recover", s.stuckRecover)
                .putBoolean(P + "dynamic_scheduling", s.dynamicScheduling)
                .putBoolean(P + "sync_codec", s.syncCodecInteractions)
                .apply()
        }
    }
}
