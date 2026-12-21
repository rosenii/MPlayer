@file:JvmName("AndroidMediaBadgesKt")

package com.rosenii.player.ui

import android.content.ContentResolver
import android.content.Context
import android.media.MediaExtractor
import android.media.MediaFormat
import android.net.Uri
import androidx.media3.common.C
import androidx.media3.common.Tracks
import com.rosenii.player.library.MediaEntry
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import java.io.File
import java.util.concurrent.ConcurrentHashMap

/** The short codec name of a video track from its MIME type (and codecs string for Dolby Vision), or null. */
internal fun videoCodecLabel(mime: String?, codecs: String?): String? {
    val c = codecs?.lowercase().orEmpty()
    return when (mime?.lowercase()) {
        "video/hevc" -> "HEVC"
        "video/avc" -> "AVC"
        "video/av01" -> "AV1"
        "video/x-vnd.on2.vp9" -> "VP9"
        "video/x-vnd.on2.vp8" -> "VP8"
        "video/mp4v-es" -> "MPEG-4"
        "video/3gpp" -> "H.263"
        "video/mpeg2" -> "MPEG-2"
        "video/mpeg" -> "MPEG-1"
        "video/wvc1", "video/x-ms-wmv" -> "VC-1"
        "video/dolby-vision" -> when {
            c.startsWith("dvh1") || c.startsWith("dvhe") -> "HEVC"
            c.startsWith("dav1") -> "AV1"
            c.startsWith("dvav") || c.startsWith("dva1") -> "AVC"
            else -> null
        }
        else -> null
    }
}

/** True when a track's MIME type / codecs string says Dolby Vision. */
internal fun isDolbyVisionTrack(mime: String?, codecs: String?): Boolean =
    mime == "video/dolby-vision" ||
        codecs?.startsWith("dvh1") == true ||
        codecs?.startsWith("dvhe") == true ||
        codecs?.startsWith("dav1") == true

/**
 * The tags of the video that is playing now, read from the player's selected tracks (so it also covers streams).
 * The title / file name fills in what a container does not expose (scene-style "DV" / "Atmos" names).
 */
internal fun playerVideoTags(tracks: Tracks, videoWidth: Int, videoHeight: Int, fileName: String): VideoTags? {
    var width = videoWidth
    var height = videoHeight
    var codec: String? = null
    var dolbyVision = false
    var atmos = false
    var hasVideo = false
    for (group in tracks.groups) {
        for (i in 0 until group.length) {
            if (!group.isTrackSelected(i)) continue
            val format = group.getTrackFormat(i)
            when (group.type) {
                C.TRACK_TYPE_VIDEO -> {
                    hasVideo = true
                    if (width <= 0 || height <= 0) {
                        width = format.width.takeIf { it > 0 } ?: 0
                        height = format.height.takeIf { it > 0 } ?: 0
                    }
                    if (isDolbyVisionTrack(format.sampleMimeType, format.codecs)) dolbyVision = true
                    if (codec == null) codec = videoCodecLabel(format.sampleMimeType, format.codecs)
                }
                C.TRACK_TYPE_AUDIO -> {
                    if (format.sampleMimeType == "audio/eac3-joc" || format.codecs?.contains("ec+3") == true) atmos = true
                }
            }
        }
    }
    if (!hasVideo) return null
    if (!dolbyVision && VideoTagStore.NameDolbyVision.containsMatchIn(fileName)) dolbyVision = true
    if (!atmos && VideoTagStore.NameAtmos.containsMatchIn(fileName)) atmos = true
    return VideoTags(width, height, dolbyVision, atmos, codec)
}

/**
 * Reads the video / audio track formats of a local file ([MediaExtractor], header only) and remembers the
 * result: in memory for the session and in `filesDir/video_tags_v2.tsv` across launches. The key contains the
 * file size and the added time, so a replaced file is probed again. Network sources are never probed.
 */
object VideoTagStore {
    private val memory = ConcurrentHashMap<String, VideoTags>()
    private val unreadable = ConcurrentHashMap.newKeySet<String>()
    private val gate = Semaphore(2)
    private val fileLock = Any()
    private var file: File? = null

    @Volatile
    private var loaded = false

    internal val NameDolbyVision = Regex("(?i)(dolby[ ._-]?vision|(?<![a-z0-9])(dovi|dv)(?![a-z0-9]))")
    internal val NameAtmos = Regex("(?i)atmos")

    private fun key(entry: MediaEntry) = "${entry.uri}|${entry.sizeBytes}|${entry.dateAddedMs}"

    /** The remembered tags of [entry], or null when it has not been probed yet. */
    fun peek(entry: MediaEntry): VideoTags? = memory[key(entry)]

    suspend fun load(context: Context, entry: MediaEntry): VideoTags? = withContext(Dispatchers.IO) {
        ensureLoaded(context)
        val k = key(entry)
        val known = memory[k]
        if (known != null) {
            known
        } else if (k in unreadable) {
            null
        } else {
            val probed = gate.withPermit { probe(context, entry) }
            if (probed == null) {
                unreadable.add(k)
            } else {
                memory[k] = probed
                append(k, probed)
            }
            probed
        }
    }

    private fun ensureLoaded(context: Context) {
        if (loaded) return
        synchronized(fileLock) {
            if (loaded) return
            val f = File(context.applicationContext.filesDir, "video_tags_v2.tsv")
            file = f
            if (f.isFile) {
                runCatching {
                    f.forEachLine { line ->
                        val p = line.split('\t')
                        if (p.size == 6) {
                            val w = p[1].toIntOrNull()
                            val h = p[2].toIntOrNull()
                            if (w != null && h != null) {
                                memory[p[0]] = VideoTags(w, h, p[3] == "1", p[4] == "1", p[5].ifEmpty { null })
                            }
                        }
                    }
                }
            }
            loaded = true
        }
    }

    private fun append(k: String, tags: VideoTags) {
        synchronized(fileLock) {
            runCatching {
                file?.appendText(
                    "$k\t${tags.width}\t${tags.height}\t${if (tags.dolbyVision) 1 else 0}\t${if (tags.atmos) 1 else 0}\t${tags.codec.orEmpty()}\n",
                )
            }
        }
    }

    private fun MediaFormat.intOrZero(name: String): Int = if (containsKey(name)) getInteger(name) else 0

    private fun probe(context: Context, entry: MediaEntry): VideoTags? {
        val uri = Uri.parse(entry.uri)
        // A list must not hit the network: only local files are probed.
        if (uri.scheme != ContentResolver.SCHEME_CONTENT && uri.scheme != ContentResolver.SCHEME_FILE) return null
        val extractor = MediaExtractor()
        return try {
            extractor.setDataSource(context.applicationContext, uri, null)
            var width = 0
            var height = 0
            var dolbyVision = false
            var atmos = false
            var codec: String? = null
            for (i in 0 until extractor.trackCount) {
                val format = extractor.getTrackFormat(i)
                val mime = format.getString(MediaFormat.KEY_MIME) ?: continue
                if (mime.startsWith("video/")) {
                    if (height == 0) {
                        width = format.intOrZero(MediaFormat.KEY_WIDTH)
                        height = format.intOrZero(MediaFormat.KEY_HEIGHT)
                    }
                    val codecs = if (format.containsKey("codecs-string")) format.getString("codecs-string") else null
                    if (isDolbyVisionTrack(mime, codecs)) dolbyVision = true
                    if (codec == null) codec = videoCodecLabel(mime, codecs)
                } else if (mime.startsWith("audio/")) {
                    // Only E-AC-3 JOC is recognisable from the stream; TrueHD Atmos falls back to the file name.
                    if (mime == "audio/eac3-joc") atmos = true
                }
            }
            // Some containers (Matroska) do not expose the Dolby Vision / Atmos config; scene-style names do.
            if (!dolbyVision && NameDolbyVision.containsMatchIn(entry.fileName)) dolbyVision = true
            if (!atmos && NameAtmos.containsMatchIn(entry.fileName)) atmos = true
            VideoTags(width, height, dolbyVision, atmos, codec)
        } catch (_: Exception) {
            null
        } finally {
            runCatching { extractor.release() }
        }
    }
}


/** Android implementation of the shared [MediaVideoTagLoader], probing local files with MediaExtractor. */
class AndroidMediaVideoTagLoader(private val context: Context) : MediaVideoTagLoader {
    override fun peek(entry: MediaEntry): VideoTags? = VideoTagStore.peek(entry)
    override suspend fun load(entry: MediaEntry): VideoTags? = VideoTagStore.load(context, entry)
}
