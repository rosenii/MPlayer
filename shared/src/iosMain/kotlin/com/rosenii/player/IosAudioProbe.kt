@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class)

package com.rosenii.player

import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.rosenii.player.library.AudioFileProbe
import com.rosenii.player.library.AudioFileSource
import com.rosenii.player.library.AudioProbeInfo
import com.rosenii.player.library.MediaEntry
import com.rosenii.player.ui.AudioQuality
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import platform.Foundation.NSApplicationSupportDirectory
import platform.Foundation.NSFileHandle
import platform.Foundation.NSURL
import platform.Foundation.closeFile
import platform.Foundation.fileHandleForReadingAtPath
import platform.Foundation.readDataOfLength
import platform.Foundation.seekToFileOffset
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.glass.GlassIconButton

/** Reads only the header / tag blocks of a local file (a few KB), never the whole song. */
private class IosAudioFileSource(path: String) : AudioFileSource {
    private val handle: NSFileHandle? = NSFileHandle.fileHandleForReadingAtPath(path)

    override fun read(offset: Long, length: Int): ByteArray? {
        val h = handle ?: return null
        if (offset < 0L || length <= 0) return ByteArray(0)
        return try {
            h.seekToFileOffset(offset.toULong())
            h.readDataOfLength(length.toULong())?.toByteArray()
        } catch (_: Exception) {
            null
        }
    }

    fun close() {
        runCatching { handle?.closeFile() }
    }
}

/** Audio quality / extended tags of a local file, off the main thread. Videos and streams return null. */
internal suspend fun probeIosAudio(entry: MediaEntry): AudioProbeInfo? = withContext(Dispatchers.Default) {
    if (entry.isVideo) return@withContext null
    val path = if (entry.uri.startsWith("file://")) NSURL.URLWithString(entry.uri)?.path else entry.uri
    val source = path?.let(::IosAudioFileSource)?.takeIf { it.read(0, 4) != null } ?: return@withContext null
    try {
        AudioFileProbe.probe(source, entry.fileName, entry.sizeBytes, entry.durationMs)
    } catch (_: Exception) {
        null
    } finally {
        source.close()
    }
}

/** The small SQ / HQ / HR mark on a music row, like Android's AudioQualityBadge. */
@Composable
fun IosAudioQualityBadge(entry: MediaEntry, onClick: () -> Unit, modifier: Modifier = Modifier) {
    if (entry.isVideo) return
    val quality by produceState<AudioQuality?>(initialValue = null, entry.uri, entry.sizeBytes, entry.dateAddedMs) {
        value = probeIosAudio(entry)?.quality
    }
    val shown = quality ?: return
    GlassIconButton(onClick = onClick, size = 13.dp, modifier = modifier) {
        Text(
            text = shown.label,
            color = shown.color,
            fontSize = 6.sp,
            fontWeight = FontWeight.Bold,
            maxLines = 1,
        )
    }
}
