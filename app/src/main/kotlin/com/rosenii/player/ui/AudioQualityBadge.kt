package com.rosenii.player.ui

import android.content.ContentResolver
import android.content.Context
import android.media.MediaExtractor
import android.media.MediaFormat
import android.net.Uri
import android.provider.OpenableColumns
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
 * Sound quality tiers shown on a music card, lowest to highest (below [HQ] is standard quality: no mark):
 * - [HQ] (blue): lossy at 256 kbps or more (e.g. ogg / mp3 at 320 kbps)
 * - [SQ] (green): lossless (flac and the like) that is not Hi-Res
 * - [HR] (gold): lossless with 24 bit or more and a sample rate of 96 kHz or more (Hi-Res)
 * The codes are stored on disk; they changed meaning with the 2nd cache file, so keep them stable from here.
 */
enum class AudioQuality(val code: Int, val label: String, val color: Color) {
    HQ(1, "HQ", Color(0xFF4DA3FF)),
    SQ(2, "SQ", Color(0xFF34C759)),
    HR(3, "HR", Color(0xFFFFC53D)),
    ;

    companion object {
        fun fromCode(code: Int): AudioQuality? = entries.firstOrNull { it.code == code }
    }
}

/** What is known about an audio stream before it is judged; 0 / empty mean "not known". [bitrate] is bit/s. */
data class AudioFacts(
    val mime: String = "",
    val sampleRate: Int = 0,
    val channels: Int = 0,
    val bitrate: Int = 0,
    val bitDepth: Int = 0,
)

/** What the song info sheet shows: file size in bytes (0 = unknown), bit depth (0 = unknown), kbit/s, tier. */
data class AudioDetails(
    val sizeBytes: Long,
    val bitDepth: Int,
    val bitrateKbps: Int,
    val quality: AudioQuality?,
)

/**
 * Works out the [AudioQuality] of a local audio file from its header ([MediaExtractor]) and the file's size and
 * length, and remembers it: in memory for the session and in `filesDir/audio_quality_v4.tsv` across launches. The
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
            val dir = context.applicationContext.filesDir
            // Older files hold verdicts made by earlier Hi-Res rules: probe again.
            File(dir, "audio_quality_v2.tsv").delete()
            File(dir, "audio_quality_v3.tsv").delete()
            val f = File(dir, "audio_quality_v4.tsv")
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

    private fun isLocal(uri: Uri) =
        uri.scheme == ContentResolver.SCHEME_CONTENT || uri.scheme == ContentResolver.SCHEME_FILE

    /** The audio track header of a local file; all zeros / empty when the platform cannot open it. */
    private fun headerFacts(context: Context, uri: Uri): AudioFacts {
        val extractor = MediaExtractor()
        return try {
            extractor.setDataSource(context.applicationContext, uri, null)
            var facts = AudioFacts()
            for (i in 0 until extractor.trackCount) {
                val format = extractor.getTrackFormat(i)
                val trackMime = format.getString(MediaFormat.KEY_MIME) ?: continue
                if (trackMime.startsWith("audio/")) {
                    facts = AudioFacts(
                        mime = trackMime,
                        sampleRate = format.intOrZero(MediaFormat.KEY_SAMPLE_RATE),
                        channels = format.intOrZero(MediaFormat.KEY_CHANNEL_COUNT),
                        bitrate = format.intOrZero(MediaFormat.KEY_BIT_RATE),
                        bitDepth = bitDepthOf(format),
                    )
                    break
                }
            }
            // Not every platform extractor reports the depth of a FLAC track: its own header always does.
            if (facts.bitDepth == 0 && facts.mime == "audio/flac") facts = facts.copy(bitDepth = flacBitDepth(context, uri))
            facts
        } catch (_: Exception) {
            // Formats the platform cannot open (APE, DSD ...) still get a verdict from the extension and size.
            AudioFacts()
        } finally {
            runCatching { extractor.release() }
        }
    }

    /** Bits per sample from a FLAC file's STREAMINFO block; 0 when the file does not start with one. */
    private fun flacBitDepth(context: Context, uri: Uri): Int = runCatching {
        context.contentResolver.openInputStream(uri)?.use { input ->
            val head = ByteArray(22)
            java.io.DataInputStream(input).readFully(head)
            if (String(head, 0, 4, Charsets.US_ASCII) != "fLaC") {
                0
            } else {
                // 5 bits (stored minus one): the lowest bit of byte 20 and the upper half of byte 21.
                (((head[20].toInt() and 0x01) shl 4) or ((head[21].toInt() and 0xF0) ushr 4)) + 1
            }
        } ?: 0
    }.getOrDefault(0)

    private class Verdict(val code: Int, val kbps: Int)

    private fun judge(facts: AudioFacts, fileName: String, sizeBytes: Long, durationMs: Long): Verdict {
        val extension = fileName.substringAfterLast('.', "").lowercase()
        val lossless = facts.mime in LosslessMimes || (extension in LosslessExtensions && facts.mime != "audio/mp4a-latm")
        // Average bitrate of the whole file in kbit/s (bits per millisecond).
        val averageKbps = if (durationMs > 0L && sizeBytes > 0L) (sizeBytes * 8L / durationMs).toInt() else 0
        val kbps = if (facts.bitrate > 0) facts.bitrate / 1000 else averageKbps

        if (!lossless) {
            val code = when {
                kbps <= 0 -> NONE
                kbps >= 256 -> AudioQuality.HQ.code
                else -> NONE
            }
            return Verdict(code, kbps)
        }

        // Hi-Res needs both: 24 bit or more and 96 kHz or more.
        val hiRes = facts.bitDepth >= 24 && facts.sampleRate >= 96_000
        return Verdict(if (hiRes) AudioQuality.HR.code else AudioQuality.SQ.code, kbps)
    }

    /** The tier code (1..3), [NONE] when the file has no tier to show, null when it cannot be probed. */
    private fun probe(context: Context, entry: MediaEntry): Int? {
        val uri = Uri.parse(entry.uri)
        // A list must not hit the network: only local files are probed.
        if (!isLocal(uri)) return null
        return judge(headerFacts(context, uri), entry.fileName, entry.sizeBytes, entry.durationMs).code
    }

    private fun nameAndSize(context: Context, uri: Uri): Pair<String, Long> = when (uri.scheme) {
        ContentResolver.SCHEME_FILE -> {
            val f = File(uri.path.orEmpty())
            f.name to (if (f.isFile) f.length() else 0L)
        }

        ContentResolver.SCHEME_CONTENT -> {
            var name = uri.lastPathSegment.orEmpty()
            var size = 0L
            runCatching {
                context.contentResolver.query(
                    uri,
                    arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE),
                    null,
                    null,
                    null,
                )?.use { cursor ->
                    if (cursor.moveToFirst()) {
                        cursor.getString(0)?.let { name = it }
                        if (!cursor.isNull(1)) size = cursor.getLong(1)
                    }
                }
            }
            name to size
        }

        else -> uri.lastPathSegment.orEmpty() to 0L
    }

    /**
     * Everything the song info sheet shows about the stream. The player's own track format ([playerFacts],
     * which also covers network streams) wins where it knows a value; for a local file the header and the file
     * size fill in the rest. Size is 0 when unknown (streams); bit depth is 0 when it was not read from the file
     * (lossy formats have none); the quality is only a guess from the data we have.
     */
    suspend fun details(context: Context, uri: Uri, durationMs: Long, playerFacts: AudioFacts?): AudioDetails =
        withContext(Dispatchers.IO) {
            val (name, size) = nameAndSize(context, uri)
            val header = if (isLocal(uri)) headerFacts(context, uri) else AudioFacts()
            val facts = AudioFacts(
                mime = playerFacts?.mime?.takeIf { it.isNotEmpty() } ?: header.mime,
                sampleRate = playerFacts?.sampleRate?.takeIf { it > 0 } ?: header.sampleRate,
                channels = playerFacts?.channels?.takeIf { it > 0 } ?: header.channels,
                bitrate = playerFacts?.bitrate?.takeIf { it > 0 } ?: header.bitrate,
                bitDepth = playerFacts?.bitDepth?.takeIf { it > 0 } ?: header.bitDepth,
            )
            val verdict = judge(facts, name, size, durationMs)
            AudioDetails(size, facts.bitDepth, verdict.kbps, AudioQuality.fromCode(verdict.code))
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
        size = 13.dp,
        modifier = modifier,
    ) {
        Text(
            text = quality.label,
            color = quality.color,
            fontSize = 6.sp,
            fontWeight = FontWeight.Bold,
            maxLines = 1,
        )
    }
}
