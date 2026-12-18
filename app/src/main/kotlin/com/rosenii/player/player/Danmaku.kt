package com.rosenii.player.player

import android.content.SharedPreferences
import com.rosenii.player.network.SourceCallFactory
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.util.Collections
import kotlin.coroutines.cancellation.CancellationException

/** One bullet comment. [mode]: [SCROLL], [TOP] or [BOTTOM]. [color] is RGB (alpha is ignored). */
class DanmakuItem(val timeMs: Long, val mode: Int, val color: Int, val text: String) {
    companion object {
        const val SCROLL = 0
        const val TOP = 1
        const val BOTTOM = 2
    }
}

/**
 * How bullet comments are drawn. Saved in the "settings" prefs. [alpha] 0.1..1, [size] and [speed] 0.5..2 (1 = default),
 * [area] is the part of the picture height the comments may use, 0.2..1.
 */
data class DanmakuSettings(
    val on: Boolean = true,
    val alpha: Float = 0.85f,
    val size: Float = 1f,
    val speed: Float = 1f,
    val area: Float = 0.5f,
) {
    fun save(prefs: SharedPreferences) {
        prefs.edit()
            .putBoolean(K_ON, on)
            .putFloat(K_ALPHA, alpha)
            .putFloat(K_SIZE, size)
            .putFloat(K_SPEED, speed)
            .putFloat(K_AREA, area)
            .apply()
    }

    companion object {
        private const val K_ON = "danmaku_on"
        private const val K_ALPHA = "danmaku_alpha"
        private const val K_SIZE = "danmaku_size"
        private const val K_SPEED = "danmaku_speed"
        private const val K_AREA = "danmaku_area"

        fun read(prefs: SharedPreferences): DanmakuSettings {
            val d = DanmakuSettings()
            return DanmakuSettings(
                on = prefs.getBoolean(K_ON, d.on),
                alpha = prefs.getFloat(K_ALPHA, d.alpha).coerceIn(0.1f, 1f),
                size = prefs.getFloat(K_SIZE, d.size).coerceIn(0.5f, 2f),
                speed = prefs.getFloat(K_SPEED, d.speed).coerceIn(0.5f, 2f),
                area = prefs.getFloat(K_AREA, d.area).coerceIn(0.2f, 1f),
            )
        }
    }
}

/**
 * The bullet-comment file a subscription site announced for a stream: the `danmaku` of its play answer (TVBox
 * style: a link, a list of links, or `{name, url}` objects). Kept per play address, like [com.rosenii.player.network.PlayMime].
 */
object DanmakuRegistry {
    private const val MAX = 128
    private val byUrl: MutableMap<String, String> = Collections.synchronizedMap(
        object : LinkedHashMap<String, String>(16, 0.75f, true) {
            override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, String>?): Boolean = size > MAX
        },
    )

    fun register(playUrl: String, danmakuUrl: String?) {
        if (danmakuUrl.isNullOrBlank()) return
        byUrl[playUrl] = danmakuUrl
    }

    fun of(playUrl: String?): String? = playUrl?.let { byUrl[it] }

    /** The first comment link in a play answer (`danmaku`, or `danmu`), null when it has none. */
    fun fromAnswer(answer: JSONObject): String? {
        for (key in listOf("danmaku", "danmu")) {
            firstLink(answer.opt(key))?.let { return it }
        }
        return null
    }

    private fun firstLink(value: Any?): String? = when (value) {
        is String -> value.trim().takeIf { it.startsWith("http://") || it.startsWith("https://") }
        is JSONArray -> (0 until value.length()).firstNotNullOfOrNull { firstLink(value.opt(it)) }
        is JSONObject -> firstLink(value.opt("url")) ?: firstLink(value.opt("danmaku"))
        else -> null
    }
}

/** Downloads and parses a comment file: Bilibili XML (`<d p="time,mode,size,color,…">text</d>`) or a DanDanPlay-style JSON. */
object DanmakuLoader {
    private const val MAX_BYTES = 30L * 1024 * 1024
    private const val MAX_ITEMS = 200_000
    private const val USER_AGENT =
        "Mozilla/5.0 (Linux; Android 14; Pixel 8) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/124.0.0.0 Mobile Safari/537.36"
    private val XML_ITEM = Regex("<d\\s+p=\"([^\"]*)\"[^>]*>(.*?)</d>", RegexOption.DOT_MATCHES_ALL)
    private val NUMERIC_ENTITY = Regex("&#(x?)([0-9a-fA-F]+);")

    suspend fun load(url: String): List<DanmakuItem> = withContext(Dispatchers.IO) {
        try {
            val request = Request.Builder().url(url).header("User-Agent", USER_AGENT).build()
            SourceCallFactory.newCall(request).execute().use { response ->
                if (!response.isSuccessful || response.body.contentLength() > MAX_BYTES) return@use emptyList()
                parse(response.body.string())
            }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            emptyList()
        }
    }

    fun parse(text: String): List<DanmakuItem> {
        val head = text.trimStart('\uFEFF', ' ', '\n', '\r', '\t')
        val items = if (head.startsWith("{") || head.startsWith("[")) parseJson(head) else parseXml(head)
        return items.sortedBy { it.timeMs }
    }

    private fun mode(code: Int): Int? = when (code) {
        1, 2, 3, 6 -> DanmakuItem.SCROLL
        4 -> DanmakuItem.BOTTOM
        5 -> DanmakuItem.TOP
        else -> null // 7 (positioned) and 8 (code) comments are not drawn
    }

    private fun parseXml(text: String): List<DanmakuItem> {
        val out = ArrayList<DanmakuItem>()
        for (m in XML_ITEM.findAll(text)) {
            if (out.size >= MAX_ITEMS) break
            val p = m.groupValues[1].split(',')
            val time = p.getOrNull(0)?.toDoubleOrNull() ?: continue
            val mode = mode(p.getOrNull(1)?.toIntOrNull() ?: 1) ?: continue
            val color = p.getOrNull(3)?.toLongOrNull()?.toInt() ?: 0xFFFFFF
            val body = unescape(m.groupValues[2]).trim()
            if (body.isEmpty()) continue
            out += DanmakuItem((time * 1000).toLong().coerceAtLeast(0L), mode, color and 0xFFFFFF, body)
        }
        return out
    }

    /** `{"comments":[{"p":"time,mode,color,user","m":"text"}]}` or a bare array of such objects. */
    private fun parseJson(text: String): List<DanmakuItem> {
        val array = runCatching {
            if (text.startsWith("[")) JSONArray(text) else JSONObject(text).let { it.optJSONArray("comments") ?: it.optJSONArray("data") }
        }.getOrNull() ?: return emptyList()
        val out = ArrayList<DanmakuItem>()
        for (i in 0 until minOf(array.length(), MAX_ITEMS)) {
            val o = array.optJSONObject(i) ?: continue
            val p = o.optString("p").split(',')
            val time = p.getOrNull(0)?.toDoubleOrNull() ?: continue
            val mode = mode(p.getOrNull(1)?.toIntOrNull() ?: 1) ?: continue
            val color = p.getOrNull(2)?.toLongOrNull()?.toInt() ?: 0xFFFFFF
            val body = (o.optString("m").ifEmpty { o.optString("text") }).trim()
            if (body.isEmpty()) continue
            out += DanmakuItem((time * 1000).toLong().coerceAtLeast(0L), mode, color and 0xFFFFFF, body)
        }
        return out
    }

    private fun unescape(text: String): String {
        if (!text.contains('&')) return text
        val named = text.replace("&lt;", "<").replace("&gt;", ">").replace("&quot;", "\"").replace("&apos;", "'")
        val numeric = NUMERIC_ENTITY.replace(named) { m ->
            val code = m.groupValues[2].toIntOrNull(if (m.groupValues[1].isEmpty()) 10 else 16)
            if (code != null && Character.isValidCodePoint(code)) String(Character.toChars(code)) else m.value
        }
        return numeric.replace("&amp;", "&")
    }
}
