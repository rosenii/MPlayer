package com.rosenii.player.network

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.Request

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

    private const val MAX_BYTES = 8 * 1024 * 1024

    /** Resolves a relative reference against the configuration's address; parsing itself is shared with iOS. */
    private val resolveUrl = { base: String, ref: String -> base.toHttpUrlOrNull()?.resolve(ref)?.toString() ?: ref }

    /** Downloading, parsing and warehouse merging are shared with iOS; only the HTTP download is Android's. */
    val loader = SubscriptionLoader(::download, resolveUrl)

    /** True for the text of an IPTV channel list (M3U / M3U8 or TVBox TXT). */
    fun looksLikeIptv(text: String): Boolean = SubscriptionContent.playlist(text)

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
}
