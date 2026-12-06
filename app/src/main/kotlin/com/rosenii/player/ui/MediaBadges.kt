package com.rosenii.player.ui

import android.content.ContentResolver
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.media.MediaExtractor
import android.media.MediaFormat
import android.net.Uri
import androidx.compose.foundation.Image
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.caverock.androidsvg.SVG
import com.rosenii.player.library.MediaEntry
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.theme.MiuixTheme
import java.io.File
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/** What a video card shows next to its description: the picture size and the Dolby flags. */
@Immutable
data class VideoTags(
    val width: Int,
    val height: Int,
    val dolbyVision: Boolean,
    val atmos: Boolean,
) {
    /** "4K", "1080P" ... or null when the size is unknown. */
    val resolution: String?
        get() {
            if (width <= 0 || height <= 0) return null
            val long = max(width, height)
            val short = min(width, height)
            return when {
                long >= 7600 || short >= 4300 -> "8K"
                long >= 3800 || short >= 2100 -> "4K"
                long >= 2500 || short >= 1400 -> "2K"
                long >= 1900 || short >= 1000 -> "1080P"
                long >= 1260 || short >= 700 -> "720P"
                short >= 460 -> "480P"
                else -> "SD"
            }
        }

    val hasBadges: Boolean get() = resolution != null || dolbyVision || atmos
}

/**
 * Reads the video / audio track formats of a local file ([MediaExtractor], header only) and remembers the
 * result: in memory for the session and in `filesDir/video_tags.tsv` across launches. The key contains the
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

    private val NameDolbyVision = Regex("(?i)(dolby[ ._-]?vision|(?<![a-z0-9])(dovi|dv)(?![a-z0-9]))")
    private val NameAtmos = Regex("(?i)atmos")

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
            val f = File(context.applicationContext.filesDir, "video_tags.tsv")
            file = f
            if (f.isFile) {
                runCatching {
                    f.forEachLine { line ->
                        val p = line.split('\t')
                        if (p.size == 5) {
                            val w = p[1].toIntOrNull()
                            val h = p[2].toIntOrNull()
                            if (w != null && h != null) {
                                memory[p[0]] = VideoTags(w, h, p[3] == "1", p[4] == "1")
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
                    "$k\t${tags.width}\t${tags.height}\t${if (tags.dolbyVision) 1 else 0}\t${if (tags.atmos) 1 else 0}\n",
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
            for (i in 0 until extractor.trackCount) {
                val format = extractor.getTrackFormat(i)
                val mime = format.getString(MediaFormat.KEY_MIME) ?: continue
                if (mime.startsWith("video/")) {
                    if (height == 0) {
                        width = format.intOrZero(MediaFormat.KEY_WIDTH)
                        height = format.intOrZero(MediaFormat.KEY_HEIGHT)
                    }
                    val codecs = if (format.containsKey("codecs-string")) format.getString("codecs-string") else null
                    if (mime == "video/dolby-vision" ||
                        codecs?.startsWith("dvh1") == true ||
                        codecs?.startsWith("dvhe") == true ||
                        codecs?.startsWith("dav1") == true
                    ) {
                        dolbyVision = true
                    }
                } else if (mime.startsWith("audio/")) {
                    // Only E-AC-3 JOC is recognisable from the stream; TrueHD Atmos falls back to the file name.
                    if (mime == "audio/eac3-joc") atmos = true
                }
            }
            // Some containers (Matroska) do not expose the Dolby Vision / Atmos config; scene-style names do.
            if (!dolbyVision && NameDolbyVision.containsMatchIn(entry.fileName)) dolbyVision = true
            if (!atmos && NameAtmos.containsMatchIn(entry.fileName)) atmos = true
            VideoTags(width, height, dolbyVision, atmos)
        } catch (_: Exception) {
            null
        } finally {
            runCatching { extractor.release() }
        }
    }
}

/** A badge logo; [urls] are tried in order, the first that returns a valid SVG is cached for good. */
internal enum class DolbyBadge(val id: String, val urls: List<String>, val fallback: String) {
    DolbyVision(
        "dolby-vision",
        listOf(
            "https://brandlogos.sgp1.digitaloceanspaces.com/svg/cbi/dolby-vision.svg",
            "https://cdn.worldvectorlogo.com/logos/dolby-vision-square-.svg",
        ),
        "DV",
    ),
    DolbyAtmos(
        "dolby-atmos",
        listOf("https://brandlogos.sgp1.digitaloceanspaces.com/svg/cbi/dolby-atmos.svg"),
        "Atmos",
    ),
}

internal class BadgeImage(val bitmap: ImageBitmap, val aspect: Float)

/**
 * Downloads the badge SVGs once, stores the text under `filesDir/badge_icons` (kept across launches and not
 * purged by the system) and renders it to a bitmap with AndroidSVG. Offline or on a failed download the card
 * shows a plain text badge instead and the download is retried after a minute.
 */
internal object BadgeIcons {
    private const val RENDER_HEIGHT_PX = 72
    private const val RETRY_MS = 60_000L

    private val memory = ConcurrentHashMap<DolbyBadge, BadgeImage>()
    private val failedAt = ConcurrentHashMap<DolbyBadge, Long>()
    private val mutex = Mutex()
    private val client by lazy {
        OkHttpClient.Builder()
            .connectTimeout(8, TimeUnit.SECONDS)
            .readTimeout(10, TimeUnit.SECONDS)
            .build()
    }

    fun peek(badge: DolbyBadge): BadgeImage? = memory[badge]

    suspend fun load(context: Context, badge: DolbyBadge): BadgeImage? = withContext(Dispatchers.IO) {
        mutex.withLock {
            memory[badge] ?: run {
                val dir = File(context.applicationContext.filesDir, "badge_icons").apply { mkdirs() }
                val cached = File(dir, badge.id + ".svg")
                var image: BadgeImage? = null
                if (cached.isFile) {
                    image = runCatching { render(cached.readText()) }.getOrNull()
                    if (image == null) cached.delete()
                }
                val now = System.currentTimeMillis()
                if (image == null && now - (failedAt[badge] ?: 0L) > RETRY_MS) {
                    for (url in badge.urls) {
                        val text = download(url) ?: continue
                        val rendered = runCatching { render(text) }.getOrNull() ?: continue
                        runCatching { cached.writeText(text) }
                        image = rendered
                        break
                    }
                    if (image == null) failedAt[badge] = now
                }
                image?.also { memory[badge] = it }
            }
        }
    }

    private fun download(url: String): String? = try {
        client.newCall(Request.Builder().url(url).build()).execute().use { response ->
            if (response.isSuccessful) response.body.string().takeIf { it.contains("<svg") } else null
        }
    } catch (_: Exception) {
        null
    }

    private fun render(text: String): BadgeImage? {
        val svg = SVG.getFromString(text)
        var w = svg.getDocumentWidth()
        var h = svg.getDocumentHeight()
        val box = svg.getDocumentViewBox()
        if ((w <= 0f || h <= 0f) && box != null) {
            w = box.width()
            h = box.height()
        }
        if (w <= 0f || h <= 0f) return null
        if (box == null) svg.setDocumentViewBox(0f, 0f, w, h)
        val aspect = w / h
        val targetW = (RENDER_HEIGHT_PX * aspect).roundToInt().coerceIn(1, 640)
        svg.setDocumentWidth(targetW.toFloat())
        svg.setDocumentHeight(RENDER_HEIGHT_PX.toFloat())
        val bitmap = Bitmap.createBitmap(targetW, RENDER_HEIGHT_PX, Bitmap.Config.ARGB_8888)
        svg.renderToCanvas(Canvas(bitmap))
        return BadgeImage(bitmap.asImageBitmap(), aspect)
    }
}

@Composable
private fun rememberVideoTags(entry: MediaEntry): VideoTags? {
    if (!entry.isVideo) return null
    val context = LocalContext.current
    var tags by remember(entry.uri, entry.sizeBytes, entry.dateAddedMs) { mutableStateOf(VideoTagStore.peek(entry)) }
    LaunchedEffect(entry.uri, entry.sizeBytes, entry.dateAddedMs) {
        if (tags == null) tags = VideoTagStore.load(context, entry)
    }
    return tags
}

@Composable
private fun TextBadge(text: String) {
    val color = MiuixTheme.colorScheme.onSurfaceVariantSummary
    Box(
        modifier = Modifier
            .border(0.8.dp, color.copy(alpha = 0.6f), RoundedCornerShape(3.dp))
            .padding(horizontal = 3.dp, vertical = 1.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = text,
            color = color,
            fontSize = 9.sp,
            fontWeight = FontWeight.Bold,
            maxLines = 1,
        )
    }
}

@Composable
private fun DolbyBadgeIcon(badge: DolbyBadge) {
    val context = LocalContext.current
    var image by remember(badge) { mutableStateOf(BadgeIcons.peek(badge)) }
    LaunchedEffect(badge) {
        if (image == null) image = BadgeIcons.load(context, badge)
    }
    val loaded = image
    if (loaded != null) {
        Image(
            bitmap = loaded.bitmap,
            contentDescription = null,
            contentScale = ContentScale.Fit,
            modifier = Modifier.height(12.dp).aspectRatio(loaded.aspect),
        )
    } else {
        TextBadge(badge.fallback)
    }
}

/** Picture size plus "Dolby Vision" / "Dolby Atmos" logos; draws only what the file actually has. */
@Composable
private fun VideoBadges(tags: VideoTags) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        tags.resolution?.let { TextBadge(it) }
        if (tags.dolbyVision) DolbyBadgeIcon(DolbyBadge.DolbyVision)
        if (tags.atmos) DolbyBadgeIcon(DolbyBadge.DolbyAtmos)
    }
}

/**
 * The second line of a media card: the description, then (for local videos) the badges. The description
 * gives way first, so the line stays one line tall and rows keep the same height as before.
 */
@Composable
fun MediaDescriptionLine(entry: MediaEntry, description: String?, modifier: Modifier = Modifier) {
    val tags = rememberVideoTags(entry)
    Row(modifier = modifier, verticalAlignment = Alignment.CenterVertically) {
        Text(
            text = description ?: mediaDescription(entry),
            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
            fontSize = MiuixTheme.textStyles.body2.fontSize,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f, fill = false),
        )
        if (tags != null && tags.hasBadges) {
            Spacer(modifier = Modifier.width(6.dp))
            VideoBadges(tags)
        }
    }
}
