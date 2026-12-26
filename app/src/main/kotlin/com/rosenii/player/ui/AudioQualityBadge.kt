package com.rosenii.player.ui

import android.content.ContentResolver
import android.content.Context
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
import com.rosenii.player.library.AudioDetails
import com.rosenii.player.library.AudioFacts
import com.rosenii.player.library.AudioFileProbe
import com.rosenii.player.library.AudioFileSource
import com.rosenii.player.library.AudioProbeInfo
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
 * Works out the [AudioQuality] of a local audio file with the shared [AudioFileProbe] and remembers it: in memory
 * for the session and in `filesDir/audio_quality_v5.tsv` across launches. The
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
            File(dir, "audio_quality_v4.tsv").delete()
            val f = File(dir, "audio_quality_v5.tsv")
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

    private fun isLocal(uri: Uri) =
        uri.scheme == ContentResolver.SCHEME_CONTENT || uri.scheme == ContentResolver.SCHEME_FILE

    /** Positional reads of a local file for the shared header parser. */
    private class FileSource(private val channel: java.nio.channels.FileChannel) : AudioFileSource {
        override fun read(offset: Long, length: Int): ByteArray? {
            if (offset < 0L || length <= 0) return ByteArray(0)
            val buffer = java.nio.ByteBuffer.allocate(length)
            while (buffer.hasRemaining()) {
                if (channel.read(buffer, offset + buffer.position()) < 0) break
            }
            return buffer.array().copyOf(buffer.position())
        }
    }

    /** The header and tags of a local file; null when it cannot be opened or read. */
    private fun header(context: Context, uri: Uri, fileName: String, sizeBytes: Long, durationMs: Long): AudioProbeInfo? =
        runCatching {
            context.contentResolver.openFileDescriptor(uri, "r")?.use { descriptor ->
                java.io.FileInputStream(descriptor.fileDescriptor).use { input ->
                    AudioFileProbe.probe(FileSource(input.channel), fileName, sizeBytes, durationMs)
                }
            }
        }.getOrNull()

    /** The tier code (1..3), [NONE] when the file has no tier to show, null when it cannot be probed. */
    private fun probe(context: Context, entry: MediaEntry): Int? {
        val uri = Uri.parse(entry.uri)
        // A list must not hit the network: only local files are probed.
        if (!isLocal(uri)) return null
        val info = header(context, uri, entry.fileName, entry.sizeBytes, entry.durationMs) ?: return null
        return info.quality?.code ?: NONE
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
     * Everything the song info sheet shows about the stream, see [AudioFileProbe.details]. Size is 0 when unknown
     * (streams).
     */
    suspend fun details(context: Context, uri: Uri, durationMs: Long, playerFacts: AudioFacts?): AudioDetails =
        withContext(Dispatchers.IO) {
            val (name, size) = nameAndSize(context, uri)
            val file = if (isLocal(uri)) header(context, uri, name, size, durationMs) else null
            AudioFileProbe.details(file, playerFacts, name, size, durationMs)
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
