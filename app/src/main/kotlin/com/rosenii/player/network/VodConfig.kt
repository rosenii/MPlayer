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
    internal const val PARSES_KEY = VOD_PARSES_KEY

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

    private data class WarehouseEntry(val name: String, val url: String)

    private sealed interface Parsed {
        data class Config(val config: VodConfig) : Parsed
        data class Warehouse(val entries: List<WarehouseEntry>) : Parsed
    }

    /** Resolves a relative reference against the configuration's address; parsing itself is shared with iOS. */
    private val resolveUrl = { base: String, ref: String -> base.toHttpUrlOrNull()?.resolve(ref)?.toString() ?: ref }

    fun looksLikeJson(text: String): Boolean = SubscriptionContent.looksLikeJson(text)

    /** True for the text of an IPTV channel list (M3U / M3U8 or TVBox TXT). */
    fun looksLikeIptv(text: String): Boolean = SubscriptionContent.playlist(text)

    /** True for the text of one MusicFree plugin script. */
    fun looksLikePluginScript(text: String): Boolean = SubscriptionContent.script(text)

    /** True when [text] is a music-source subscription rather than a VOD / IPTV one. */
    fun looksLikeMusicPlugins(text: String): Boolean = SubscriptionContent.musicPlugins(text)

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
        if (!looksLikeJson(SubscriptionContent.unwrap(text))) return null
        val warehouse = try {
            parseAny(text, base) as? Parsed.Warehouse
        } catch (_: Exception) {
            null
        } ?: return null
        return warehouse.entries.map { CollectionEntry(it.name, it.url) }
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

    private fun parseAny(text: String, source: String?): Parsed {
        val failure = try {
            return Parsed.Config(SubscriptionContent.parse(text, source, resolveUrl))
        } catch (e: IllegalArgumentException) {
            e
        }
        // Not a configuration: it may be a warehouse pointing at configurations.
        val entries = SubscriptionContent.collection(text, source, resolveUrl)
        if (entries.isEmpty()) throw VodConfigException(VodConfigException.Kind.Parse, failure)
        return Parsed.Warehouse(entries.map { WarehouseEntry(it.name, it.address) })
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
    suspend fun fetchAndParse(url: String): VodConfig = resolve(parseAny(download(url), url), 0)

    /** True for a subscription that is a URL (it can be downloaded again); pasted / file content cannot. */
    fun isRemote(address: String): Boolean = !looksLikeJson(address) && !looksLikeIptv(address) && !looksLikePluginScript(address)

    /** Parses a subscription's address: pasted / file JSON or IPTV text directly, a URL by downloading it. */
    suspend fun load(address: String): VodConfig =
        if (!isRemote(address)) resolve(parseAny(address, null), 0) else fetchAndParse(address.trim())

    /** A configuration as is; a warehouse becomes the merge of every entry that could be downloaded. */
    private suspend fun resolve(parsed: Parsed, depth: Int): VodConfig {
        if (parsed is Parsed.Config) return parsed.config
        parsed as Parsed.Warehouse
        if (depth >= MAX_DEPTH) throw VodConfigException(VodConfigException.Kind.Parse)
        val urls = parsed.entries.map { it.url }.distinct().take(MAX_WAREHOUSE_ENTRIES)
        if (urls.isEmpty()) throw VodConfigException(VodConfigException.Kind.Parse)
        val gate = Semaphore(PARALLEL_DOWNLOADS)
        val results = coroutineScope {
            urls.map { url ->
                async {
                    gate.withPermit {
                        try {
                            Result.success(resolve(parseAny(download(url), url), depth + 1))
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
}
