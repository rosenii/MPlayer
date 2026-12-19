package com.rosenii.player.network

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import org.json.JSONTokener

/** One entry of a VOD configuration's `sites` array. [raw] keeps the whole JSON object for later playback work. */
data class VodSite(
    val key: String,
    val name: String,
    val type: Int,
    val api: String,
    val raw: String,
)

/** One entry of a VOD configuration's `lives` array (an IPTV list). */
data class VodLive(
    val name: String,
    val url: String,
    val type: Int,
    val raw: String,
)

/** One MusicFree plugin of a music-source subscription: [url] is where its script lives (blank for pasted script text). */
data class MusicPlugin(
    val name: String,
    val url: String,
    val version: String = "",
)

/** What a subscription URL / file contained. */
data class VodConfig(
    val spider: String?,
    val sites: List<VodSite>,
    val lives: List<VodLive>,
    /** MusicFree plugins (music-source subscription); empty for VOD / IPTV configurations. */
    val plugins: List<MusicPlugin> = emptyList(),
    /**
     * The configuration's network-wide settings as a JSON object with the arrays `doh`, `ads`, `rules` and `headers`
     * (only those it has); null when it has none. Applied app-wide by [ConfigNetwork].
     */
    val settings: String? = null,
)

/**
 * The site's `timeout` (seconds, a number or a numeric string) as milliseconds, or null when it has none.
 * Limited to 1..300 s so a typo cannot make a check or a request hang for ever.
 */
fun VodSite.timeoutMs(): Long? {
    val value = runCatching { JSONObject(raw).opt("timeout") }.getOrNull()
    val seconds = when (value) {
        is Number -> value.toDouble()
        is String -> value.trim().toDoubleOrNull()
        else -> null
    } ?: return null
    return if (seconds > 0.0) (seconds.coerceIn(1.0, 300.0) * 1000).toLong() else null
}

/**
 * Headers an IPTV list asks for: `ua`, `referer`, `origin` and a `header` object (which wins). They are used to
 * download the list, to check it and to play its channels.
 */
fun VodLive.requestHeaders(): Map<String, String> {
    val o = runCatching { JSONObject(raw) }.getOrNull() ?: return emptyMap()
    val out = LinkedHashMap<String, String>()
    fun put(name: String, key: String) {
        if (!o.isNull(key)) o.optString(key).trim().takeIf { it.isNotEmpty() }?.let { out[name] = it }
    }
    put("User-Agent", "ua")
    put("Referer", "referer")
    put("Origin", "origin")
    val extra = when (val h = o.opt("header")) {
        is JSONObject -> h
        is String -> runCatching { JSONObject(h) }.getOrNull()
        else -> null
    }
    if (extra != null) for (k in extra.keys()) out[k] = extra.optString(k)
    return PlayHeaders.clean(out)
}

class VodConfigException(val kind: Kind, cause: Throwable? = null) : Exception(cause) {
    enum class Kind { Fetch, Parse }
}

/**
 * Reads VOD subscriptions. Accepted shapes:
 *  - a TVBox-style configuration: an object with `sites` (stations for the 站点 tab) and / or `lives`
 *    (IPTV lists);
 *  - a warehouse: `{"urls": [{"name": …, "url": …}, …]}` (or `storeHouse` / a plain array of such entries)
 *    whose entries are downloaded and merged;
 *  - single sites: an array of `{"name": …, "api": …}` objects, or one such object;
 *  - an IPTV channel list: M3U / M3U8 (`#EXTM3U`, `#EXTINF`) or TXT (`分组,#genre#` followed by `名称,地址`
 *    lines), which becomes one entry of the IPTV tab;
 *  - a MusicFree music-source subscription: `{"plugins": [{"name", "url", "version"}, …]}`, a plain array of such
 *    entries whose urls are `.js` scripts, one plugin object, or a single plugin script (a `.js` link or pasted code
 *    with `module.exports` / `platform`). Their plugins are listed under 订阅 → 音源订阅.
 * Real-world files are often not strict JSON (// and slash-star comments, trailing commas, a byte-order
 * mark), so those are tolerated.
 */
object VodConfigParser {
    /** Key under which a site's raw JSON carries the configuration's `parses` array. */
    internal const val PARSES_KEY = "__parses"

    /** Older versions kept the configuration's top-level `headers` in every site's raw JSON; [ConfigNetwork] still reads them. */
    internal const val HEADERS_KEY = "__headers"

    /** Older versions kept the configuration's top-level `rules` in every site's raw JSON; [ConfigNetwork] still reads them. */
    internal const val RULES_KEY = "__rules"

    /** The top-level arrays that apply to the whole app rather than to one site (see [VodConfig.settings]). */
    internal val SETTINGS_KEYS = listOf("doh", "ads", "rules", "headers")

    /** Concatenates the arrays of several settings objects (a warehouse merges its configurations); null when there are none. */
    internal fun mergeSettings(all: List<String?>): String? {
        val out = JSONObject()
        for (text in all) {
            val o = text?.let { runCatching { JSONObject(it) }.getOrNull() } ?: continue
            for (key in SETTINGS_KEYS) {
                val source = o.optJSONArray(key) ?: continue
                val target = out.optJSONArray(key) ?: JSONArray().also { out.put(key, it) }
                for (i in 0 until source.length()) target.put(source.get(i))
            }
        }
        return if (out.length() > 0) out.toString() else null
    }

    private const val MAX_BYTES = 8 * 1024 * 1024
    private const val MAX_DEPTH = 2
    private const val MAX_WAREHOUSE_ENTRIES = 50
    private const val PARALLEL_DOWNLOADS = 4

    private data class WarehouseEntry(val name: String?, val url: String)

    private sealed interface Parsed {
        data class Config(val config: VodConfig) : Parsed
        data class Warehouse(val entries: List<WarehouseEntry>) : Parsed
    }

    fun looksLikeJson(text: String): Boolean {
        val t = text.trimStart('\uFEFF', ' ', '\n', '\r', '\t')
        return t.startsWith("{") || t.startsWith("[")
    }

    private val TXT_CHANNEL_LINE = Regex("^[^,]+,\\s*[a-zA-Z][a-zA-Z0-9+.-]*://\\S+")

    /**
     * True for the text of an IPTV channel list: M3U / M3U8, or TXT with `分组,#genre#` group lines or
     * `名称,地址` channel lines. An HLS stream playlist (segments / variants) is not a channel list.
     */
    fun looksLikeIptv(text: String): Boolean {
        val t = text.trimStart('\uFEFF', ' ', '\n', '\r', '\t')
        if (t.startsWith("{") || t.startsWith("[")) return false
        if (t.startsWith("#EXTM3U") || t.contains("#EXTINF")) {
            return !(t.contains("#EXT-X-TARGETDURATION") || t.contains("#EXT-X-STREAM-INF"))
        }
        for (line in t.lineSequence()) {
            val l = line.trim()
            if (l.isEmpty() || l.startsWith("//") || l.startsWith("#")) continue
            if (l.contains(",#genre#", ignoreCase = true)) return true
            if (TXT_CHANNEL_LINE.containsMatchIn(l) && !l.substringBefore(',').contains("://")) return true
        }
        return false
    }

    /** A plugin address: a `.js` script, ignoring any query / fragment. */
    private fun isScriptUrl(url: String): Boolean =
        url.trim().substringBefore('#').substringBefore('?').lowercase().endsWith(".js")

    private val PLUGIN_PLATFORM = Regex("""\bplatform\s*:\s*(["'`])(.+?)\1""")
    private val PLUGIN_VERSION = Regex("""\bversion\s*:\s*(["'`])(.+?)\1""")

    /** True for the text of one MusicFree plugin script (CommonJS module exporting an object with a `platform`). */
    fun looksLikePluginScript(text: String): Boolean {
        val t = text.trimStart('\uFEFF', ' ', '\n', '\r', '\t')
        if (t.startsWith("{") || t.startsWith("[") || t.startsWith("#EXTM3U")) return false
        return t.contains("module.exports") && PLUGIN_PLATFORM.containsMatchIn(t)
    }

    /** One plugin read from a script; [source] is the URL it was downloaded from, null for pasted / file text. */
    private fun pluginScriptConfig(text: String, source: String?): VodConfig {
        val name = PLUGIN_PLATFORM.find(text)?.groupValues?.get(2)?.trim()?.ifBlank { null }
            ?: source?.let(::hostOf) ?: "MusicFree"
        val version = PLUGIN_VERSION.find(text)?.groupValues?.get(2)?.trim().orEmpty()
        return VodConfig(null, emptyList(), emptyList(), listOf(MusicPlugin(name, source.orEmpty(), version)))
    }

    /** A MusicFree plugin entry: needs a `.js` [url]; a blank name falls back to the file name. */
    private fun pluginFrom(o: JSONObject, base: String?): MusicPlugin? {
        val url = o.text("url") ?: return null
        if (!isScriptUrl(url)) return null
        val absolute = absoluteUrl(base, url.trim()) ?: return null
        val name = o.text("name")
            ?: absolute.substringBefore('#').substringBefore('?').substringAfterLast('/').substringBeforeLast('.').ifBlank { null }
            ?: hostOf(absolute) ?: return null
        return MusicPlugin(name, absolute, o.text("version").orEmpty())
    }

    /** The plugins of a `plugins` array, an array of plugin objects, or a single plugin object. */
    private fun pluginsFrom(array: JSONArray, base: String?): List<MusicPlugin> = buildList {
        for (i in 0 until array.length()) array.optJSONObject(i)?.let { o -> pluginFrom(o, base)?.let(::add) }
    }.distinctBy { it.url }

    /** An array of objects that all point at `.js` scripts: a MusicFree plugin list (a warehouse points at configurations). */
    private fun isPluginArray(array: JSONArray): Boolean {
        val objects = (0 until array.length()).mapNotNull { array.optJSONObject(it) }
        return objects.isNotEmpty() && objects.all { o -> o.text("url")?.let(::isScriptUrl) == true }
    }

    /** True when [text] is a music-source subscription (MusicFree JSON or a plugin script) rather than a VOD / IPTV one. */
    fun looksLikeMusicPlugins(text: String): Boolean {
        if (looksLikePluginScript(text)) return true
        val unwrapped = unwrap(text)
        if (!looksLikeJson(unwrapped)) return false
        return try {
            val value = JSONTokener(removeTrailingCommas(stripComments(unwrapped.trimStart('\uFEFF', ' ', '\n', '\r', '\t')))).nextValue()
            when (value) {
                is JSONObject -> value.optJSONArray("plugins")?.let { pluginsFrom(it, null).isNotEmpty() } == true ||
                    (value.optJSONArray("sites") == null && value.optJSONArray("lives") == null && pluginFrom(value, null) != null)
                is JSONArray -> isPluginArray(value)
                else -> false
            }
        } catch (_: Exception) {
            false
        }
    }

    /** Parses configuration JSON / IPTV text; throws [VodConfigException] (Parse) for a warehouse or unusable text. */
    fun parse(text: String): VodConfig =
        (parseAny(text, null) as? Parsed.Config)?.config ?: throw VodConfigException(VodConfigException.Kind.Parse)

    /** One entry of a subscription collection: [name] may be blank, [url] is as written in the file. */
    data class CollectionEntry(val name: String, val url: String)

    /**
     * If [text] is a subscription collection (a warehouse: `{"urls": [{"name", "url"}, …]}`, `storeHouse`, or an
     * array of such entries) returns its entries, de-duplicated by URL; null for anything else (a configuration
     * with sites / lives, IPTV text, not JSON). Only absolute http(s) URLs are returned.
     */
    fun collectionEntries(text: String, base: String? = null): List<CollectionEntry>? {
        if (!looksLikeJson(unwrap(text))) return null
        val parsed = try {
            parseAny(text, base)
        } catch (_: Exception) {
            return null
        }
        val warehouse = parsed as? Parsed.Warehouse ?: return null
        val list = warehouse.entries
            .mapNotNull { e -> absoluteUrl(base, e.url.trim())?.let { CollectionEntry(e.name?.trim().orEmpty(), it) } }
            .distinctBy { it.url }
        return list.takeIf { it.isNotEmpty() }
    }

    /** Downloads [url] and returns its collection entries (relative ones resolved against it); null if it is not a collection or cannot be read. */
    suspend fun fetchCollection(url: String): List<CollectionEntry>? =
        try {
            collectionEntries(download(url), url)
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (_: Exception) {
            null
        }

    /** A whole channel list is one IPTV entry; [source] is the URL it came from, null for pasted / file text. */
    private fun iptvConfig(text: String, source: String?): VodConfig {
        val fileName = source?.substringAfter("://", "")?.substringBefore('?')?.substringBefore('#')
            ?.substringAfter('/', "")?.substringAfterLast('/')?.substringBeforeLast('.')?.ifBlank { null }
        val name = fileName ?: source?.let(::hostOf) ?: "IPTV"
        val raw = JSONObject().put("name", name).put("url", source.orEmpty()).put("type", 0)
            .also { if (source == null) it.put("content", text.trim()) }
            .toString()
        return VodConfig(null, emptyList(), listOf(VodLive(name = name, url = source.orEmpty(), type = 0, raw = raw)))
    }

    /** A configuration hidden the way TVBox publishers do: 8 letters / digits, `**`, then the JSON in Base64. */
    private val HIDDEN_MARKER = Regex("[A-Za-z0-9]{8}\\*\\*")

    /**
     * Returns the JSON of a hidden configuration, in plain text or appended to an image (the Base64 sits at the
     * end of the file, so reading the bytes as text is enough). Anything else, or a payload that does not decode
     * to JSON, comes back unchanged.
     */
    internal fun unwrap(text: String): String {
        val head = text.trimStart('﻿', ' ', '\n', '\r', '\t')
        if (head.startsWith("{") || head.startsWith("[") || head.startsWith("#EXTM3U")) return text
        val marker = HIDDEN_MARKER.find(text) ?: return text
        val tail = text.substring(marker.range.last + 1).trim()
        if (tail.isEmpty()) return text
        val decoded = try {
            String(android.util.Base64.decode(tail, android.util.Base64.DEFAULT), Charsets.UTF_8)
        } catch (_: IllegalArgumentException) {
            return text
        }
        return if (looksLikeJson(decoded)) decoded else text
    }

    /**
     * [ref] made absolute against the configuration's own URL [base] when it is a relative path (`./a.json`,
     * `../a.jar`, and `/a.json` when [allowRoot]); a `;md5;…` suffix is kept. Anything else is returned as is.
     */
    internal fun absolutize(base: String?, ref: String, allowRoot: Boolean): String {
        if (base == null) return ref
        val head = ref.substringBefore(';')
        val relative = head.startsWith("./") || head.startsWith("../") || (allowRoot && head.startsWith("/"))
        if (!relative) return ref
        val absolute = base.toHttpUrlOrNull()?.resolve(head)?.toString() ?: return ref
        return absolute + ref.substring(head.length)
    }

    private fun parseAny(input: String, source: String?): Parsed {
        val text = unwrap(input)
        if (looksLikePluginScript(text)) return Parsed.Config(pluginScriptConfig(text, source))
        if (looksLikeIptv(text)) return Parsed.Config(iptvConfig(text, source))
        val cleaned = removeTrailingCommas(stripComments(text.trimStart('\uFEFF', ' ', '\n', '\r', '\t')))
        val value = try {
            JSONTokener(cleaned).nextValue()
        } catch (e: Exception) {
            throw VodConfigException(VodConfigException.Kind.Parse, e)
        }
        val sites = ArrayList<VodSite>()
        val lives = ArrayList<VodLive>()
        val entries = ArrayList<WarehouseEntry>()
        val plugins = ArrayList<MusicPlugin>()
        var spider: String? = null
        var settings: String? = null
        when (value) {
            is JSONObject -> {
                // MusicFree: {"plugins": [{"name", "url", "version"}, …]}; one plugin object is a one-plugin subscription.
                value.optJSONArray("plugins")?.let { plugins += pluginsFrom(it, source) }
                if (plugins.isEmpty() && value.optJSONArray("sites") == null && value.optJSONArray("lives") == null) {
                    pluginFrom(value, source)?.let(plugins::add)
                }
                spider = value.text("spider")?.let { absolutize(source, it, allowRoot = true) }
                // The parse services (`parses`) belong to the whole configuration; every site carries a copy so a
                // site can resolve web-page play links on its own (see VodProvider).
                val shared = JSONObject().also { extras ->
                    value.optJSONArray("parses")?.let { extras.put(PARSES_KEY, it) }
                }
                // `doh`, `ads`, `rules` and `headers` are not per site: they are kept once, with the subscription.
                settings = JSONObject().also { s ->
                    for (key in SETTINGS_KEYS) value.optJSONArray(key)?.let { s.put(key, it) }
                }.takeIf { it.length() > 0 }?.toString()
                value.optJSONArray("sites")?.forEachObject { siteFrom(it, 0, source, shared)?.let(sites::add) }
                value.optJSONArray("lives")?.forEachObject { liveFrom(it)?.let(lives::add) }
                // A bare site object ({"name": …, "api": …}) is a one-site subscription.
                if (sites.isEmpty() && lives.isEmpty() && value.text("api") != null) siteFrom(value, 1, source, null)?.let(sites::add)
                value.optJSONArray("urls")?.let { collectEntries(it, entries, "url", "name") }
                value.optJSONArray("storeHouse")?.let { collectEntries(it, entries, "sourceUrl", "sourceName") }
            }

            is JSONArray -> {
                // An array whose entries are all `.js` plugin links is a MusicFree plugin list, not a warehouse.
                if (isPluginArray(value)) {
                    plugins += pluginsFrom(value, source)
                } else {
                    // Entries with an api are single sites; ones with only a url point at other configurations.
                    value.forEachObject { o -> if (o.text("api") != null) siteFrom(o, 1, source, null)?.let(sites::add) }
                    collectEntries(value, entries, "url", "name")
                }
            }

            else -> throw VodConfigException(VodConfigException.Kind.Parse)
        }
        if (sites.isNotEmpty() || lives.isNotEmpty() || plugins.isNotEmpty()) return Parsed.Config(VodConfig(spider, sites, lives, plugins, settings))
        if (entries.isNotEmpty()) return Parsed.Warehouse(entries)
        throw VodConfigException(VodConfigException.Kind.Parse)
    }

    /** [defaultType] is used when the entry has no `type`: 0 for TVBox sites, 1 (JSON CMS API) for bare api entries. */
    private fun siteFrom(o: JSONObject, defaultType: Int, base: String?, shared: JSONObject?): VodSite? {
        val key = o.text("key").orEmpty()
        val type = o.optInt("type", defaultType)
        // Relative addresses ("./a.json") are relative to the configuration's own URL. A spider class
        // (csp_Name) is not an address.
        val api = o.text("api").orEmpty().let { if (type == 3) it else absolutize(base, it, allowRoot = true) }
        // The name is shown as is; a site without one falls back to its key, then to its api's host.
        val name = o.text("name") ?: key.ifBlank { null } ?: hostOf(api) ?: return null
        val raw = JSONObject(o.toString())
        if (api.isNotEmpty()) raw.put("api", api)
        o.text("jar")?.let { raw.put("jar", absolutize(base, it, allowRoot = true)) }
        (o.opt("ext") as? String)?.takeIf { it.isNotBlank() }?.let { raw.put("ext", absolutize(base, it, allowRoot = false)) }
        // The site's own copy of the shared settings wins.
        if (shared != null) {
            for (name2 in shared.keys()) if (!raw.has(name2)) raw.put(name2, shared.get(name2))
        }
        return VodSite(key.ifBlank { name }, name, type, api, raw.toString())
    }

    private fun liveFrom(o: JSONObject): VodLive? {
        val url = o.text("url").orEmpty()
        // name, then group, then the list's host.
        val name = o.text("name") ?: o.text("group") ?: hostOf(url) ?: return null
        return VodLive(name = name, url = url, type = o.optInt("type", 0), raw = o.toString())
    }

    private fun hostOf(url: String): String? =
        url.substringAfter("://", "").substringBefore('/').substringBefore('?').ifBlank { null }

    private fun collectEntries(array: JSONArray, into: MutableList<WarehouseEntry>, urlKey: String, nameKey: String) {
        for (i in 0 until array.length()) {
            when (val item = array.opt(i)) {
                is JSONObject -> if (item.text("api") == null) {
                    item.text(urlKey)?.let { into += WarehouseEntry(item.text(nameKey), it) }
                }

                is String -> item.trim().takeIf { it.startsWith("http") || it.startsWith(".") || it.startsWith("/") }
                    ?.let { into += WarehouseEntry(null, it) }
            }
        }
    }

    private inline fun JSONArray.forEachObject(block: (JSONObject) -> Unit) {
        for (i in 0 until length()) optJSONObject(i)?.let(block)
    }

    /** Downloads [url] (at most 8 MB) as text; Fetch errors are network / HTTP failures. */
    private suspend fun download(url: String): String = withContext(Dispatchers.IO) {
        try {
            val request = Request.Builder().url(url).header("User-Agent", "okhttp/4.12.0").build()
            HttpClients.forPin("").newCall(request).fetch { response ->
                if (!response.isSuccessful) throw VodConfigException(VodConfigException.Kind.Fetch)
                val input = response.body?.byteStream() ?: throw VodConfigException(VodConfigException.Kind.Fetch)
                val out = java.io.ByteArrayOutputStream()
                val buffer = ByteArray(16 * 1024)
                while (true) {
                    val n = input.read(buffer)
                    if (n < 0) break
                    out.write(buffer, 0, n)
                    if (out.size() > MAX_BYTES) throw VodConfigException(VodConfigException.Kind.Fetch)
                }
                out.toString(Charsets.UTF_8.name())
            }
        } catch (e: VodConfigException) {
            throw e
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            throw VodConfigException(VodConfigException.Kind.Fetch, e)
        }
    }

    /** Downloads and parses [url]; Fetch errors are network / HTTP failures. */
    suspend fun fetchAndParse(url: String): VodConfig = resolve(parseAny(download(url), url), url, 0)

    /** True for a subscription that is a URL (it can be downloaded again); pasted / file content cannot. */
    fun isRemote(address: String): Boolean = !looksLikeJson(address) && !looksLikeIptv(address) && !looksLikePluginScript(address)

    /** Parses a subscription's address: pasted / file JSON or IPTV text directly, a URL by downloading it. */
    suspend fun load(address: String): VodConfig =
        if (!isRemote(address)) resolve(parseAny(address, null), null, 0) else fetchAndParse(address.trim())

    /** A configuration as is; a warehouse becomes the merge of every entry that could be downloaded. */
    private suspend fun resolve(parsed: Parsed, base: String?, depth: Int): VodConfig {
        if (parsed is Parsed.Config) return parsed.config
        parsed as Parsed.Warehouse
        if (depth >= MAX_DEPTH) throw VodConfigException(VodConfigException.Kind.Parse)
        val urls = parsed.entries.mapNotNull { absoluteUrl(base, it.url) }.distinct().take(MAX_WAREHOUSE_ENTRIES)
        if (urls.isEmpty()) throw VodConfigException(VodConfigException.Kind.Parse)
        val gate = Semaphore(PARALLEL_DOWNLOADS)
        val results = coroutineScope {
            urls.map { url ->
                async {
                    gate.withPermit {
                        try {
                            Result.success(resolve(parseAny(download(url), url), url, depth + 1))
                        } catch (e: kotlinx.coroutines.CancellationException) {
                            throw e
                        } catch (e: Exception) {
                            Result.failure(e)
                        }
                    }
                }
            }.awaitAll()
        }
        val configs = results.mapNotNull { it.getOrNull() }
        if (configs.isEmpty()) {
            val fetchFailed = results.any { (it.exceptionOrNull() as? VodConfigException)?.kind == VodConfigException.Kind.Fetch }
            throw VodConfigException(if (fetchFailed) VodConfigException.Kind.Fetch else VodConfigException.Kind.Parse)
        }
        return VodConfig(
            spider = configs.firstNotNullOfOrNull { it.spider },
            sites = configs.flatMap { it.sites },
            lives = configs.flatMap { it.lives },
            plugins = configs.flatMap { it.plugins }.distinctBy { it.url.ifBlank { it.name } },
            settings = mergeSettings(configs.map { it.settings }),
        )
    }

    /** Warehouse entries may be relative to the warehouse's own URL ("./a.json"). */
    private fun absoluteUrl(base: String?, ref: String): String? = when {
        ref.startsWith("http://") || ref.startsWith("https://") -> ref
        base == null -> null
        else -> base.toHttpUrlOrNull()?.resolve(ref)?.toString()
    }

    /** Removes // line and slash-star block comments that are outside string literals. */
    internal fun stripComments(text: String): String {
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

                c == '/' && i + 1 < text.length && text[i + 1] == '/' -> {
                    while (i < text.length && text[i] != '\n') i++
                }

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
    internal fun removeTrailingCommas(text: String): String {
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
            } else if (c == ',') {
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

    private fun JSONObject.text(key: String): String? =
        if (isNull(key)) null else optString(key).trim().takeIf { it.isNotEmpty() }
}

/** A site as listed in the 站点 tab: [name] is unique across all subscriptions. */
data class VodSiteEntry(
    val name: String,
    val source: String,
    val site: VodSite,
    val order: Long,
    /** The owning subscription's spider jar as an absolute URL, when it has one. */
    val spider: String? = null,
    /** Id of the owning subscription, for grouping the 站点 tab by subscription. */
    val subscriptionId: Long = 0L,
)

/** An IPTV list as shown in the IPTV tab. */
data class VodLiveEntry(
    val name: String,
    val source: String,
    val live: VodLive,
    val order: Long,
    /** Id of the owning subscription, for switching the list off from the select bar. */
    val subscriptionId: Long = 0L,
)

object VodAggregate {
    /** `url[;md5;…]` as the subscription's `spider`, made absolute against the subscription's own URL. */
    private fun spiderUrl(subscription: Subscription): String? {
        val url = subscription.spider?.substringBefore(';')?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        if (url.startsWith("http://") || url.startsWith("https://")) return url
        if (url.startsWith("img+")) return null
        return subscription.address.trim().toHttpUrlOrNull()?.resolve(url)?.toString()
    }

    /**
     * Every subscription's sites in subscription order. A name that was already used (by another
     * subscription or by an earlier site of the same one) gets "_1", "_2", … appended: 抠抠, 抠抠_1.
     */
    fun sites(subscriptions: List<Subscription>): List<VodSiteEntry> {
        val used = HashSet<String>()
        val counters = HashMap<String, Int>()
        var order = 0L
        return buildList {
            for (subscription in subscriptions.sortedBy { it.id }) {
                for (site in subscription.sites) {
                    var name = site.name
                    if (!used.add(name)) {
                        var n = counters[site.name] ?: 0
                        do {
                            n++
                            name = "${site.name}_$n"
                        } while (!used.add(name))
                        counters[site.name] = n
                    }
                    // Names and order are assigned before filtering, so switching one off never renames the rest.
                    val shown = subscription.enabled && site.toggleId !in subscription.disabledSites
                    if (shown) add(VodSiteEntry(name, subscription.name, site, order, spiderUrl(subscription), subscription.id))
                    order++
                }
            }
        }
    }

    fun lives(subscriptions: List<Subscription>): List<VodLiveEntry> {
        var order = 0L
        return buildList {
            for (subscription in subscriptions.sortedBy { it.id }) {
                for (live in subscription.lives) {
                    val shown = subscription.enabled && live.toggleId !in subscription.disabledLives
                    if (shown) add(VodLiveEntry(live.name, subscription.name, live, order, subscription.id))
                    order++
                }
            }
        }
    }
}
