package com.rosenii.player.ui

import android.content.ContentResolver
import android.content.Context
import android.media.MediaExtractor
import android.media.MediaFormat
import android.net.Uri
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.rosenii.player.library.MediaEntry
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.glass.GlassIconButton
import java.io.File
import java.util.concurrent.ConcurrentHashMap

/**
 * Sound quality tiers shown on a music card, lowest to highest:
 * - [SQ]: lossy below 256 kbps
 * - [HQ]: lossy at 256 kbps or more, or lossless up to CD quality
 * - [HR]: lossless with 24-bit depth or a sample rate of 88.2 kHz and up (Hi-Res)
 */
enum class AudioQuality(val code: Int, val label: String, val color: Color) {
    SQ(1, "SQ", Color(0xFF4DA3FF)),
    HQ(2, "HQ", Color(0xFF34C759)),
    HR(3, "HR", Color(0xFFFFC53D)),
    ;

    companion object {
        fun fromCode(code: Int): AudioQuality? = entries.firstOrNull { it.code == code }
    }
}

/**
 * Works out the [AudioQuality] of a local audio file from its header ([MediaExtractor]) and the file's size and
 * length, and remembers it: in memory for the session and in `filesDir/audio_quality.tsv` across launches. The
 * key holds size and added time, so a replaced file is probed again. Network sources are never probed.
 */
object AudioQualityStore {
    private const val NONE = 0

    private val memory = ConcurrentHashMap<String, Int>()
    private val unreadable = ConcurrentHashMap.newKeySet<String>()
    private val gate = Semaphore(2)
    private val fileLock = Any()
    private var file: File? = null

    @Volatile
    private var loaded = false

    private val LosslessExtensions = setOf("flac", "wav", "wave", "aif", "aiff", "ape", "wv", "tta", "alac", "dsf", "dff")
    private val LosslessMimes = setOf(
        "audio/flac", "audio/x-flac", "audio/alac", "audio/raw", "audio/x-wav", "audio/wav",
        "audio/ape", "audio/x-ape", "audio/aiff", "audio/x-aiff",
    )

    private fun key(entry: MediaEntry) = "${entry.uri}|${entry.sizeBytes}|${entry.dateAddedMs}"

    /** The remembered tier of [entry]; null when not probed yet or when there is no tier to show. */
    fun peek(entry: MediaEntry): AudioQuality? = memory[key(entry)]?.let(AudioQuality::fromCode)

    suspend fun load(context: Context, entry: MediaEntry): AudioQuality? = withContext(Dispatchers.IO) {
        ensureLoaded(context)
        val k = key(entry)
        val known = memory[k]
        val code = if (known != null) {
            known
        } else if (k in unreadable) {
            NONE
        } else {
            val probed = gate.withPermit { probe(context, entry) }
            if (probed == null) {
                unreadable.add(k)
                NONE
            } else {
                memory[k] = probed
                append(k, probed)
                probed
            }
        }
        AudioQuality.fromCode(code)
    }

    private fun ensureLoaded(context: Context) {
        if (loaded) return
        synchronized(fileLock) {
            if (loaded) return
            val f = File(context.applicationContext.filesDir, "audio_quality.tsv")
            file = f
            if (f.isFile) {
                runCatching {
                    f.forEachLine { line ->
                        val p = line.split('\t')
                        val code = p.getOrNull(1)?.toIntOrNull()
                        if (p.size == 2 && code != null) memory[p[0]] = code
                    }
                }
            }
            loaded = true
        }
    }

    private fun append(k: String, code: Int) {
        synchronized(fileLock) { runCatching { file?.appendText("$k\t$code\n") } }
    }

    private fun MediaFormat.intOrZero(name: String): Int = if (containsKey(name)) getInteger(name) else 0

    /** Bits per sample from the track format; 0 when the extractor does not say. */
    private fun bitDepthOf(format: MediaFormat): Int {
        val direct = format.intOrZero("bits-per-sample")
        if (direct > 0) return direct
        // AudioFormat.ENCODING_PCM_*: 3 = 8 bit, 2 = 16 bit, 21 = 24 bit packed, 22 = 32 bit, 4 = float.
        return when (format.intOrZero("pcm-encoding")) {
            3 -> 8
            2 -> 16
            21 -> 24
            22, 4 -> 32
            else -> 0
        }
    }

    /** The tier code (1..3), [NONE] when the file has no tier to show, null when it cannot be read. */
    private fun probe(context: Context, entry: MediaEntry): Int? {
        val uri = Uri.parse(entry.uri)
        // A list must not hit the network: only local files are probed.
        if (uri.scheme != ContentResolver.SCHEME_CONTENT && uri.scheme != ContentResolver.SCHEME_FILE) return null

        var mime = ""
        var sampleRate = 0
        var channels = 0
        var streamBitrate = 0
        var bitDepth = 0
        val extractor = MediaExtractor()
        try {
            extractor.setDataSource(context.applicationContext, uri, null)
            for (i in 0 until extractor.trackCount) {
                val format = extractor.getTrackFormat(i)
                val trackMime = format.getString(MediaFormat.KEY_MIME) ?: continue
                if (trackMime.startsWith("audio/")) {
                    mime = trackMime
                    sampleRate = format.intOrZero(MediaFormat.KEY_SAMPLE_RATE)
                    channels = format.intOrZero(MediaFormat.KEY_CHANNEL_COUNT)
                    streamBitrate = format.intOrZero(MediaFormat.KEY_BIT_RATE)
                    bitDepth = bitDepthOf(format)
                    break
                }
            }
        } catch (_: Exception) {
            // Formats the platform cannot open (APE, DSD ...) still get a tier from the extension and size.
        } finally {
            runCatching { extractor.release() }
        }

        val extension = entry.fileName.substringAfterLast('.', "").lowercase()
        val lossless = mime in LosslessMimes || (extension in LosslessExtensions && mime != "audio/mp4a-latm")
        // Average bitrate of the whole file in kbit/s (bits per millisecond).
        val averageKbps = if (entry.durationMs > 0L && entry.sizeBytes > 0L) {
            (entry.sizeBytes * 8L / entry.durationMs).toInt()
        } else {
            0
        }

        if (!lossless) {
            val kbps = if (streamBitrate > 0) streamBitrate / 1000 else averageKbps
            return when {
                kbps <= 0 -> NONE
                kbps >= 256 -> AudioQuality.HQ.code
                else -> AudioQuality.SQ.code
            }
        }

        if (bitDepth == 0 && sampleRate > 0 && channels > 0 && averageKbps > 0) {
            // Bits per sample actually stored: exact for PCM, a rough guide for compressed lossless
            // (16-bit FLAC settles around 7-11 bits, 24-bit FLAC around 13-18 bits).
            val storedBits = averageKbps * 1000.0 / (sampleRate.toDouble() * channels)
            val raw = mime == "audio/raw" || extension == "wav" || extension == "wave" || extension == "aif" || extension == "aiff"
            bitDepth = if (storedBits >= (if (raw) 20.0 else 12.5)) 24 else 16
        }
        val hiRes = bitDepth >= 24 || sampleRate >= 88_200
        return if (hiRes) AudioQuality.HR.code else AudioQuality.HQ.code
    }
}

@Composable
private fun rememberAudioQuality(entry: MediaEntry): AudioQuality? {
    if (entry.isVideo) return null
    val context = LocalContext.current
    var quality by remember(entry.uri, entry.sizeBytes, entry.dateAddedMs) {
        mutableStateOf(AudioQualityStore.peek(entry))
    }
    LaunchedEffect(entry.uri, entry.sizeBytes, entry.dateAddedMs) {
        if (quality == null) quality = AudioQualityStore.load(context, entry)
    }
    return quality
}

/**
 * The small "SQ" / "HQ" / "HR" mark in the bottom-right corner of a music cover: coloured letters
 * (blue / green / gold) inside a small round glass button. Taps are passed to [onClick] (the card's own click),
 * so the badge never swallows a tap meant for the card.
 */
@Composable
fun AudioQualityBadge(entry: MediaEntry, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val quality = rememberAudioQuality(entry) ?: return
    GlassIconButton(
        onClick = onClick,
        size = 22.dp,
        modifier = modifier,
    ) {
        Text(
            text = quality.label,
            color = quality.color,
            fontSize = 8.sp,
            fontWeight = FontWeight.Bold,
            maxLines = 1,
        )
    }
}
