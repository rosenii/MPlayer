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
    private val SETTINGS_KEYS = listOf("doh", "ads", "rules", "headers")
    private val LENIENT = Json { isLenient = true }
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

    /** Parses the loose JSON found in the wild: comments, trailing commas, unquoted words, text after the end. */
    private fun parseJson(raw: String): JsonElement {
        val clean = removeTrailingCommas(stripComments(raw.trimStart('\uFEFF', ' ', '\n', '\r', '\t')))
        return try {
            LENIENT.parseToJsonElement(clean)
        } catch (e: IllegalArgumentException) {
            val end = maxOf(clean.lastIndexOf('}'), clean.lastIndexOf(']'))
            if (end < 0 || end == clean.lastIndex) throw e
            LENIENT.parseToJsonElement(clean.substring(0, end + 1))
        }
    }

    /** Removes `//`, `#` and `/* … */` comments outside string literals. */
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
                c == '#' || c == '/' && i + 1 < text.length && text[i + 1] == '/' -> while (i < text.length && text[i] != '\n') i++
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

    /**
     * [ref] made absolute against the configuration's own address when it is a relative path (`./a.json`,
     * `../a.jar`, and `/a.json` when [allowRoot]); a `;md5;…` suffix is kept. Anything else is returned as is.
     */
    private fun absolutize(ref: String, base: String?, allowRoot: Boolean, resolve: (String, String) -> String): String {
        if (base == null) return ref
        val head = ref.substringBefore(';')
        val relative = head.startsWith("./") || head.startsWith("../") || (allowRoot && head.startsWith("/"))
        return if (relative) resolve(base, head) + ref.substring(head.length) else ref
    }

    private fun siteFrom(
        o: JsonObject,
        defaultType: Int,
        base: String?,
        resolve: (String, String) -> String,
        parses: JsonElement? = null,
    ): VodSite? {
        val key = o.field("key")
        val type = o.int("type", defaultType)
        // A spider class (csp_Name) is not an address.
        val api = o.field("api").let { if (type == 3) it else absolutize(it, base, true, resolve) }
        val name = o.field("name").ifBlank { key }.ifBlank { hostOf(api) ?: return null }
        val raw = LinkedHashMap<String, JsonElement>(o)
        if (api.isNotEmpty()) raw["api"] = JsonPrimitive(api)
        o.field("jar").takeIf { it.isNotEmpty() }?.let { raw["jar"] = JsonPrimitive(absolutize(it, base, true, resolve)) }
        (o["ext"] as? JsonPrimitive)?.takeIf { it.isString && it.content.isNotBlank() }
            ?.let { raw["ext"] = JsonPrimitive(absolutize(it.content, base, false, resolve)) }
        // The configuration's parse services travel with each site; the site's own copy wins.
        if (parses != null && VOD_PARSES_KEY !in raw) raw[VOD_PARSES_KEY] = parses
        return VodSite(key.ifBlank { name }, name, type, api, JsonObject(raw).toString())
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
        val parses = this["parses"] as? JsonArray
        val sites = ArrayList<VodSite>()
        sitesArray?.filterIsInstance<JsonObject>()?.forEach { o ->
            siteFrom(o, 0, base, resolve, parses)?.let(sites::add)
        }
        val lives = ArrayList<VodLive>()
        livesArray?.filterIsInstance<JsonObject>()?.forEach { o ->
            val url = o.field("url")
            val name = o.field("name").ifBlank { o.field("group") }.ifBlank { hostOf(url) ?: return@forEach }
            lives += VodLive(name = name, url = url, type = o.int("type", 0), raw = o.toString())
        }
        // A bare site object ({"name": …, "api": …}) is a one-site subscription.
        if (sites.isEmpty() && lives.isEmpty() && field("api").isNotEmpty()) {
            siteFrom(this, 1, base, resolve)?.let(sites::add)
        }
        val spider = field("spider").takeIf { it.isNotEmpty() }?.let { absolutize(it, base, true, resolve) }
        // These apply to the whole app, so they are kept once with the subscription.
        val settings = SETTINGS_KEYS.mapNotNull { key -> (this[key] as? JsonArray)?.let { key to it } }.toMap()
            .takeIf { it.isNotEmpty() }?.let { JsonObject(it).toString() }
        if (plugins.isEmpty() && sites.isEmpty() && lives.isEmpty()) return null
        return VodConfig(spider, sites, lives, plugins, settings)
    }

    /** Returns a subscription's collection entries (warehouse `urls` / `storeHouse`, or an array of such entries). */
    fun collection(text: String, base: String?, resolve: (String, String) -> String): List<CollectionItem> {
        val raw = unwrap(text).removePrefix("\uFEFF").trim()
        if (!raw.startsWith('[') && !raw.startsWith('{')) return emptyList()
        val json = runCatching { parseJson(raw) }.getOrNull() ?: return emptyList()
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
        // A list may also hold bare addresses.
        val strings = when (json) {
            is JsonObject -> listOf("urls", "storeHouse").flatMap { (json[it] as? JsonArray).orEmpty() }
            is JsonArray -> json.toList()
            else -> emptyList()
        }.filterIsInstance<JsonPrimitive>().filter { it.isString }.map { it.content.trim() }
            .filter { it.startsWith("http") || it.startsWith(".") || it.startsWith("/") }
            .map { JsonObject(mapOf("url" to JsonPrimitive(it))) }
        return (candidates + strings).mapNotNull { item ->
            val address = item.field("url").ifBlank { item.field("sourceUrl") }
            if (address.isBlank()) return@mapNotNull null
            val url = absoluteUrl(address, base, resolve)
            if (!remote(url) || url == base) return@mapNotNull null
            CollectionItem(item.field("name").ifBlank { item.field("sourceName") }, url)
        }.distinctBy { it.address }
    }

    data class CollectionItem(val name: String, val address: String)

    /** A whole channel list is one IPTV entry; pasted text (no [source]) travels in `content`. */
    private fun playlistConfig(text: String, source: String?): VodConfig {
        val fileName = source?.substringAfter("://", "")?.substringBefore('?')?.substringBefore('#')
            ?.substringAfter('/', "")?.substringAfterLast('/')?.substringBeforeLast('.')?.ifBlank { null }
        val name = fileName ?: source?.let(::hostOf) ?: "IPTV"
        val raw = LinkedHashMap<String, JsonElement>()
        raw["name"] = JsonPrimitive(name)
        raw["url"] = JsonPrimitive(source.orEmpty())
        raw["type"] = JsonPrimitive(0)
        if (source == null) raw["content"] = JsonPrimitive(text.trim())
        return VodConfig(null, emptyList(), listOf(VodLive(name, source.orEmpty(), 0, JsonObject(raw).toString())))
    }

    /** The channel list text a [live] entry carries itself; null when it has to be downloaded. */
    fun pastedPlaylist(live: VodLive): String? {
        val raw = live.raw.trim()
        if (!raw.startsWith('{')) return raw.takeIf { playlist(it) }
        val json = runCatching { parseJson(raw) }.getOrNull() as? JsonObject
        return json?.field("content")?.takeIf { it.isNotEmpty() }
    }

    /** True when [text] is a music-source subscription (MusicFree JSON or a plugin script). */
    fun musicPlugins(text: String): Boolean {
        if (script(text)) return true
        val unwrapped = unwrap(text)
        if (!looksLikeJson(unwrapped)) return false
        val value = runCatching { parseJson(unwrapped) }.getOrNull()
        val asIs = { _: String, ref: String -> ref }
        return when (value) {
            is JsonObject -> (value["plugins"] as? JsonArray)?.let { pluginsFrom(it, null, asIs).isNotEmpty() } == true ||
                (value["sites"] !is JsonArray && value["lives"] !is JsonArray && value.plugin(null, asIs) != null)
            is JsonArray -> isPluginArray(value)
            else -> false
        }
    }

    /**
     * Parses a subscription's address / text. Accepted shapes: TVBox config (JSON with sites/lives), a single site
     * object, a bare array of sites, an IPTV M3U / TXT list, a MusicFree plugin script or a plugin JSON list.
     * Throws for anything else, including a collection (see [collection]).
     */
    fun parse(text: String, base: String?, resolve: (String, String) -> String): VodConfig {
        val raw = unwrap(text).removePrefix("\uFEFF").trim()
        require(raw.isNotEmpty())
        if (script(raw)) return pluginScriptConfig(raw, base)
        if (playlist(raw)) return playlistConfig(raw, base)
        require(raw.startsWith('{') || raw.startsWith('[') || raw.startsWith('/') || raw.startsWith('#'))
        val value = parseJson(raw)
        if (value is JsonArray) {
            if (isPluginArray(value)) {
                val plugins = pluginsFrom(value, base, resolve)
                require(plugins.isNotEmpty())
                return VodConfig(null, emptyList(), emptyList(), plugins)
            }
            val sites = value.filterIsInstance<JsonObject>().filter { it.field("api").isNotEmpty() }
                .mapNotNull { siteFrom(it, 1, base, resolve) }
            require(sites.isNotEmpty())
            return VodConfig(null, sites, emptyList(), emptyList())
        }
        val root = value as? JsonObject ?: JsonObject(emptyMap())
        val config = root.parseConfig(base, resolve)
        requireNotNull(config) { "Unrecognised subscription" }
        return config
    }
}
