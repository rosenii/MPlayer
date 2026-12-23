package com.rosenii.player.network

import kotlinx.serialization.json.*

/**
 * Reads every subscription shape the app accepts: TVBox JSON (including comments / trailing commas and hidden
 * Base64-inside-an-image configurations), single sites, warehouses (`urls` / `storeHouse`), IPTV M3U / TXT lists and
 * MusicFree plugin scripts / plugin lists. The parser is pure common code, so the Android build and the iOS build
 * recognise exactly the same sources.
 */
object SubscriptionContent {
    private const val MAX_PLUGIN_NAME = 64
    private val HIDDEN_MARKER = Regex("[A-Za-z0-9]{8}\\*\\*")
    private val PLUGIN_PLATFORM = Regex("""\bplatform\s*:\s*(["'`])(.+?)\1""")
    private val PLUGIN_VERSION = Regex("""\bversion\s*:\s*(["'`])(.+?)\1""")
    private val TXT_CHANNEL_LINE = Regex("^[^,]+,\\s*[a-zA-Z][a-zA-Z0-9+.-]*://\\S+")

    fun remote(s: String): Boolean =
        s.startsWith("https://", true) || s.startsWith("http://", true)

    fun looksLikeJson(text: String): Boolean {
        val t = text.trimStart('\uFEFF', ' ', '\n', '\r', '\t')
        return t.startsWith('{') || t.startsWith('[')
    }

    /** M3U / M3U8 channel list or the TVBox TXT form (`分组,#genre#`). An HLS stream playlist is not a channel list. */
    fun playlist(s: String): Boolean {
        val t = s.trimStart('\uFEFF', ' ', '\n', '\r', '\t')
        if (t.startsWith('{') || t.startsWith('[')) return false
        if (t.startsWith("#EXTM3U", true) || t.contains("#EXTINF")) {
            return !(t.contains("#EXT-X-TARGETDURATION") || t.contains("#EXT-X-STREAM-INF"))
        }
        for (raw in t.lineSequence()) {
            val line = raw.trim()
            if (line.isEmpty() || line.startsWith("//") || line.startsWith("#")) continue
            if (line.contains(",#genre#", true)) return true
            if (TXT_CHANNEL_LINE.containsMatchIn(line) && !line.substringBefore(',').contains("://")) return true
        }
        return false
    }

    /** One MusicFree plugin script: CommonJS module exporting an object with a `platform`. */
    fun script(s: String): Boolean {
        val t = s.trimStart('\uFEFF', ' ', '\n', '\r', '\t')
        if (t.startsWith('{') || t.startsWith('[') || t.startsWith("#EXTM3U", true)) return false
        return t.contains("module.exports") && PLUGIN_PLATFORM.containsMatchIn(t)
    }

    private fun JsonObject.field(key: String) = (this[key] as? JsonPrimitive)?.contentOrNull.orEmpty().trim()
    private fun JsonObject.objects(key: String) = (this[key] as? JsonArray).orEmpty().filterIsInstance<JsonObject>()
    private fun JsonObject.int(key: String, fallback: Int) =
        (this[key] as? JsonPrimitive)?.contentOrNull?.trim()?.toIntOrNull() ?: fallback

    private fun cleanJson(raw: String): String =
        removeTrailingCommas(stripComments(raw.trimStart('\uFEFF', ' ', '\n', '\r', '\t')))

    /** Removes `//` and `/* … */` comments outside string literals. */
    private fun stripComments(text: String): String {
        val out = StringBuilder(text.length)
        var i = 0
        var inString = false
        while (i < text.length) {
            val c = text[i]
            if (inString) {
                out.append(c)
                if (c == '\\' && i + 1 < text.length) {
                    out.append(text[i + 1])
                    i += 2
                    continue
                }
                if (c == '"') inString = false
                i++
                continue
            }
            when {
                c == '"' -> {
                    inString = true
                    out.append(c)
                    i++
                }
                c == '/' && i + 1 < text.length && text[i + 1] == '/' -> while (i < text.length && text[i] != '\n') i++
                c == '/' && i + 1 < text.length && text[i + 1] == '*' -> {
                    val end = text.indexOf("*/", i + 2)
                    i = if (end < 0) text.length else end + 2
                }
                else -> {
                    out.append(c)
                    i++
                }
            }
        }
        return out.toString()
    }

    /** Drops a comma that is directly followed (ignoring whitespace) by a closing brace or bracket. */
    private fun removeTrailingCommas(text: String): String {
        val out = StringBuilder(text.length)
        var i = 0
        var inString = false
        while (i < text.length) {
            val c = text[i]
            if (inString) {
                out.append(c)
                if (c == '\\' && i + 1 < text.length) {
                    out.append(text[i + 1])
                    i += 2
                    continue
                }
                if (c == '"') inString = false
                i++
                continue
            }
            if (c == '"') {
                inString = true
                out.append(c)
                i++
                continue
            }
            if (c == ',') {
                var j = i + 1
                while (j < text.length && text[j].isWhitespace()) j++
                if (j < text.length && (text[j] == '}' || text[j] == ']')) {
                    i++
                    continue
                }
            }
            out.append(c)
            i++
        }
        return out.toString()
    }

    /**
     * TVBox publishers hide a JSON config as 8 letters/digits, `**`, then Base64 (often appended to an image file).
     * Anything else comes back unchanged.
     */
    fun unwrap(text: String): String {
        val head = text.trimStart('\uFEFF', ' ', '\n', '\r', '\t')
        if (head.startsWith('{') || head.startsWith('[') || head.startsWith("#EXTM3U", true)) return text
        val marker = HIDDEN_MARKER.find(text) ?: return text
        val tail = text.substring(marker.range.last + 1).trim()
        if (tail.isEmpty()) return text
        val decoded = base64Decode(tail) ?: return text
        return if (looksLikeJson(decoded)) decoded else text
    }

    private fun base64Decode(text: String): String? {
        val clean = text.filterNot { it.isWhitespace() }
        if (clean.isEmpty()) return null
        val out = ArrayList<Byte>((clean.length / 4) * 3)
        var buffer = 0
        var bits = 0
        var padding = 0
        for (ch in clean) {
            if (ch == '=') {
                padding++
                if (padding > 2) return null
                continue
            }
            val value = when (ch) {
                in 'A'..'Z' -> ch - 'A'
                in 'a'..'z' -> ch - 'a' + 26
                in '0'..'9' -> ch - '0' + 52
                '+' -> 62
                '/', '-', '_' -> 63
                else -> return null
            }
            buffer = (buffer shl 6) or value
            bits += 6
            if (bits >= 8) {
                bits -= 8
                out.add(((buffer shr bits) and 0xFF).toByte())
            }
        }
        return runCatching { out.toByteArray().decodeToString() }.getOrNull()
    }

    private fun isScriptUrl(url: String): Boolean =
        url.trim().substringBefore('#').substringBefore('?').lowercase().endsWith(".js")

    private fun hostOf(url: String): String? =
        url.substringAfter("://", "").substringBefore('/').substringBefore('?').ifBlank { null }

    private fun JsonObject.plugin(base: String?, resolve: (String, String) -> String): MusicPlugin? {
        val raw = field("url")
        if (!isScriptUrl(raw)) return null
        val absolute = if (base != null && !remote(raw)) resolve(base, raw.trim()) else raw.trim()
        if (!remote(absolute)) return null
        val fallback = absolute.substringBefore('#').substringBefore('?').substringAfterLast('/')
            .substringBeforeLast('.').ifBlank { hostOf(absolute) ?: "MusicFree" }
        return MusicPlugin(
            name = field("name").ifBlank { fallback }.take(MAX_PLUGIN_NAME),
            url = absolute,
            version = field("version"),
        )
    }

    private fun pluginsFrom(array: JsonArray, base: String?, resolve: (String, String) -> String): List<MusicPlugin> =
        array.filterIsInstance<JsonObject>().mapNotNull { it.plugin(base, resolve) }.distinctBy { it.pluginKey }

    private fun isPluginArray(array: JsonArray): Boolean {
        val objects = array.filterIsInstance<JsonObject>()
        return objects.isNotEmpty() && objects.all { isScriptUrl(it.field("url")) }
    }

    private fun pluginScriptConfig(raw: String, source: String?): VodConfig {
        val platform = PLUGIN_PLATFORM.find(raw)?.groupValues?.get(2)?.trim()?.ifBlank { null }
        val name = platform ?: source?.let(::hostOf) ?: "MusicFree"
        val version = PLUGIN_VERSION.find(raw)?.groupValues?.get(2)?.trim().orEmpty()
        return VodConfig(null, emptyList(), emptyList(), listOf(MusicPlugin(name, source.orEmpty(), version)))
    }

    private fun absoluteUrl(value: String, base: String?, resolve: (String, String) -> String): String =
        if (base != null && value.isNotBlank() && !remote(value)) resolve(base, value) else value

    private fun siteFrom(
        o: JsonObject,
        defaultType: Int,
        base: String?,
        resolve: (String, String) -> String,
        parses: JsonArray? = null,
    ): VodSite? {
        val apiRaw = o.field("api")
        if (apiRaw.isBlank()) return null
        val type = o.int("type", defaultType)
        val api = if (type == 3) apiRaw else absoluteUrl(apiRaw, base, resolve)
        val name = o.field("name").ifBlank { o.field("key") }.ifBlank { hostOf(api) ?: return null }
        // As on Android: relative `ext` files are made absolute, and the configuration's `parses` travel with each
        // site so that it can resolve web-page play links.
        val extra = HashMap<String, kotlinx.serialization.json.JsonElement>(o)
        (o["ext"] as? JsonPrimitive)?.takeIf { it.isString }?.content
            ?.takeIf { it.startsWith("./") || it.startsWith("../") }
            ?.let { extra["ext"] = JsonPrimitive(absoluteUrl(it, base, resolve)) }
        if (parses != null && VOD_PARSES_KEY !in extra) extra[VOD_PARSES_KEY] = parses
        return VodSite(
            key = o.field("key").ifBlank { name },
            name = name,
            type = type,
            api = api,
            raw = JsonObject(extra).toString(),
        )
    }

    private fun JsonObject.parseConfig(
        base: String?,
        resolve: (String, String) -> String,
    ): VodConfig? {
        val plugins = ArrayList<MusicPlugin>()
        (this["plugins"] as? JsonArray)?.let { plugins += pluginsFrom(it, base, resolve) }
        val sitesArray = this["sites"] as? JsonArray
        val livesArray = this["lives"] as? JsonArray
        if (plugins.isEmpty() && sitesArray == null && livesArray == null) {
            plugin(base, resolve)?.let(plugins::add)
        }
        val sites = ArrayList<VodSite>()
        sitesArray?.filterIsInstance<JsonObject>()?.forEach { o ->
            siteFrom(o, 0, base, resolve, this["parses"] as? JsonArray)?.let(sites::add)
        }
        if (sites.isEmpty() && livesArray == null && this["api"] != null) {
            siteFrom(this, 1, base, resolve, this["parses"] as? JsonArray)?.let(sites::add)
        }
        val lives = ArrayList<VodLive>()
        livesArray?.filterIsInstance<JsonObject>()?.forEach { o ->
            val rawUrl = o.field("url")
            val inline = o["channels"] != null || o["channel"] != null
            if (rawUrl.isBlank() && !inline) return@forEach
            val url = if (rawUrl.isNotBlank()) absoluteUrl(rawUrl, base, resolve) else ""
            val name = o.field("name").ifBlank { o.field("group") }.ifBlank { hostOf(url) ?: "IPTV" }
            lives += VodLive(name = name, url = url, type = o.int("type", 0), raw = o.toString())
        }
        // The top-level shoot settings only matter to Android (web-page parsing / DNS / ad rules). Keep them in the
        // same serialised shape on both platforms so a config moved between devices behaves the same.
        val settings = this.filterKeys { it in setOf("doh", "ads", "rules", "headers") }
            .takeIf { it.isNotEmpty() }?.let { JsonObject(it).toString() }
        if (plugins.isEmpty() && sites.isEmpty() && lives.isEmpty()) return null
        return VodConfig(null, sites, lives, plugins, settings)
    }

    /** Returns a subscription's collection entries (warehouse `urls` / `storeHouse`, or an array of such entries). */
    fun collection(text: String, base: String?, resolve: (String, String) -> String): List<CollectionItem> {
        val raw = unwrap(text).removePrefix("\uFEFF").trim()
        if (!raw.startsWith('[') && !raw.startsWith('{')) return emptyList()
        val json = runCatching { Json.parseToJsonElement(cleanJson(raw)) }.getOrNull() ?: return emptyList()
        val candidates = when (json) {
            is JsonObject -> {
                if (json.field("api").isNotBlank() || listOf("sites", "plugins", "lives").any { json.objects(it).isNotEmpty() }) {
                    return emptyList()
                }
                json.objects("urls") + json.objects("storeHouse")
            }
            is JsonArray -> {
                val rows = json.filterIsInstance<JsonObject>()
                if (rows.any { it.field("api").isNotBlank() } || isPluginArray(json)) return emptyList()
                rows
            }
            else -> return emptyList()
        }
        return candidates.mapNotNull { item ->
            val address = item.field("url").ifBlank { item.field("sourceUrl") }
            if (address.isBlank()) return@mapNotNull null
            val url = absoluteUrl(address, base, resolve)
            if (!remote(url) || url == base) return@mapNotNull null
            CollectionItem(item.field("name").ifBlank { item.field("sourceName") }, url)
        }.distinctBy { it.address }
    }

    data class CollectionItem(val name: String, val address: String)

    /**
     * Parses a subscription's address / text. Accepted shapes: TVBox config (JSON with sites/lives), a single site
     * object, a bare array of sites, an IPTV M3U / TXT list, a MusicFree plugin script or a plugin JSON list.
     */
    fun parse(text: String, base: String?, resolve: (String, String) -> String): VodConfig {
        val raw = unwrap(text).removePrefix("\uFEFF").trim()
        require(raw.isNotEmpty())
        if (!raw.startsWith('{') && !raw.startsWith('[')) {
            if (script(raw)) return pluginScriptConfig(raw, base)
            require(playlist(raw))
            return VodConfig(
                spider = null,
                sites = emptyList(),
                lives = listOf(VodLive("IPTV", base.orEmpty(), 0, raw)),
            )
        }
        val value = Json.parseToJsonElement(cleanJson(raw))
        if (value is JsonArray) {
            if (isPluginArray(value)) {
                val plugins = pluginsFrom(value, base, resolve)
                require(plugins.isNotEmpty())
                return VodConfig(null, emptyList(), emptyList(), plugins)
            }
            val sites = value.filterIsInstance<JsonObject>().mapNotNull { siteFrom(it, 1, base, resolve) }
            require(sites.isNotEmpty())
            return VodConfig(null, sites, emptyList(), emptyList())
        }
        val root = value as? JsonObject ?: JsonObject(emptyMap())
        val config = root.parseConfig(base, resolve)
        requireNotNull(config) { "Unrecognised subscription" }
        return config
    }
}
