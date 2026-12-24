package com.rosenii.player.player

import com.rosenii.player.KeyValueStore
import kotlinx.coroutines.CancellationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull

/** One bullet comment. [mode]: [SCROLL], [TOP] or [BOTTOM]. [color] is RGB (alpha is ignored). */
class DanmakuItem(val timeMs: Long, val mode: Int, val color: Int, val text: String) {
    companion object {
        const val SCROLL = 0
        const val TOP = 1
        const val BOTTOM = 2
    }
}

/**
 * How bullet comments are drawn. Saved in the shared "settings" store. [alpha] 0.1..1, [size] and [speed] 0.5..2
 * (1 = default), [area] is the part of the picture height the comments may use, 0.2..1.
 */
data class DanmakuSettings(
    val on: Boolean = true,
    val alpha: Float = 0.85f,
    val size: Float = 1f,
    val speed: Float = 1f,
    val area: Float = 0.5f,
) {
    fun save(prefs: KeyValueStore) {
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

        fun read(prefs: KeyValueStore): DanmakuSettings {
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
 * style: a link, a list of links, or `{name, url}` objects). Kept per play address, like PlayMime.
 */
object DanmakuRegistry {
    private const val MAX = 128
    private val byUrl = LinkedHashMap<String, String>()

    fun register(playUrl: String, danmakuUrl: String?) {
        if (danmakuUrl.isNullOrBlank()) return
        byUrl.remove(playUrl)
        byUrl[playUrl] = danmakuUrl
        while (byUrl.size > MAX) byUrl.remove(byUrl.keys.first())
    }

    fun of(playUrl: String?): String? = playUrl?.let { byUrl[it] }

    /** Registers the comment link of a play answer, if it has one. */
    fun registerFromAnswer(playUrl: String, answer: String) {
        val json = runCatching { Json.parseToJsonElement(answer.trim().trimStart('\uFEFF')) }.getOrNull() ?: return
        register(playUrl, fromAnswer(json))
    }

    /** The first comment link in a play answer (`danmaku`, or `danmu`), null when it has none. */
    fun fromAnswer(answer: JsonElement): String? {
        val obj = answer as? JsonObject ?: return null
        for (key in listOf("danmaku", "danmu")) {
            firstLink(obj[key])?.let { return it }
        }
        return null
    }

    private fun firstLink(value: JsonElement?): String? = when (value) {
        is JsonPrimitive -> value.contentOrNull?.trim()
            ?.takeIf { it.startsWith("http://") || it.startsWith("https://") }

        is JsonArray -> value.asSequence().mapNotNull(::firstLink).firstOrNull()
        is JsonObject -> firstLink(value["url"]) ?: firstLink(value["danmaku"])
        else -> null
    }
}

/** The platform HTTP request behind [DanmakuLoader.load] (null on any failure). */
expect suspend fun fetchDanmakuText(url: String, maxBytes: Long): String?

/** Downloads and parses a comment file: Bilibili XML (`<d p="time,mode,size,color,…">text</d>`) or a DanDanPlay-style JSON. */
object DanmakuLoader {
    private const val MAX_BYTES = 30L * 1024 * 1024
    private const val MAX_ITEMS = 200_000
    private val XML_ITEM = Regex("<d\\s+p=\"([^\"]*)\"[^>]*>(.*?)</d>", RegexOption.DOT_MATCHES_ALL)
    private val NUMERIC_ENTITY = Regex("&#(x?)([0-9a-fA-F]+);")

    suspend fun load(url: String): List<DanmakuItem> {
        val text = try {
            fetchDanmakuText(url, MAX_BYTES)
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            null
        } ?: return emptyList()
        return parse(text)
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
        val root = runCatching { Json.parseToJsonElement(text) }.getOrNull() ?: return emptyList()
        val array = when (root) {
            is JsonArray -> root
            is JsonObject -> (root["comments"] as? JsonArray) ?: (root["data"] as? JsonArray)
            else -> null
        } ?: return emptyList()
        val out = ArrayList<DanmakuItem>()
        for (element in array.take(MAX_ITEMS)) {
            val o = element as? JsonObject ?: continue
            fun text(key: String) = (o[key] as? JsonPrimitive)?.contentOrNull.orEmpty()
            val p = text("p").split(',')
            val time = p.getOrNull(0)?.toDoubleOrNull() ?: continue
            val mode = mode(p.getOrNull(1)?.toIntOrNull() ?: 1) ?: continue
            val color = p.getOrNull(2)?.toLongOrNull()?.toInt() ?: 0xFFFFFF
            val body = (text("m").ifEmpty { text("text") }).trim()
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
            if (code != null && code in 0..0x10FFFF) {
                if (code <= 0xFFFF) code.toChar().toString() else {
                    val v = code - 0x10000
                    charArrayOf((0xD800 + (v shr 10)).toChar(), (0xDC00 + (v and 0x3FF)).toChar()).concatToString()
                }
            } else {
                m.value
            }
        }
        return numeric.replace("&amp;", "&")
    }
}
