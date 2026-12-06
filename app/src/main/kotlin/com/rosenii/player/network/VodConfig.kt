package com.rosenii.player.network

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject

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

/** What a subscription URL / file contained. */
data class VodConfig(
    val spider: String?,
    val sites: List<VodSite>,
    val lives: List<VodLive>,
)

class VodConfigException(val kind: Kind, cause: Throwable? = null) : Exception(cause) {
    enum class Kind { Fetch, Parse }
}

/**
 * Reads TVBox-style VOD configurations: a JSON object whose `sites` become stations in the 站点 tab and
 * whose `lives` become IPTV lists. Real-world files are often not strict JSON (// and /* */ comments, a
 * byte-order mark), so those are tolerated.
 */
object VodConfigParser {
    private const val MAX_BYTES = 8 * 1024 * 1024

    fun looksLikeJson(text: String): Boolean {
        val t = text.trimStart('\uFEFF', ' ', '\n', '\r', '\t')
        return t.startsWith("{") || t.startsWith("[")
    }

    /** Parses the JSON text; throws [VodConfigException] (Parse) when it is not JSON or has neither list. */
    fun parse(text: String): VodConfig {
        val root = try {
            JSONObject(stripComments(text.trimStart('\uFEFF', ' ', '\n', '\r', '\t')))
        } catch (e: Exception) {
            throw VodConfigException(VodConfigException.Kind.Parse, e)
        }
        val sites = buildList {
            val array = root.optJSONArray("sites")
            if (array != null) for (i in 0 until array.length()) {
                val o = array.optJSONObject(i) ?: continue
                val key = o.text("key").orEmpty()
                // The name is shown as is; a site without one falls back to its key.
                val name = o.text("name") ?: key.ifBlank { continue }
                add(VodSite(key = key, name = name, type = o.optInt("type", 0), api = o.text("api").orEmpty(), raw = o.toString()))
            }
        }
        val lives = buildList {
            val array = root.optJSONArray("lives")
            if (array != null) for (i in 0 until array.length()) {
                val o = array.optJSONObject(i) ?: continue
                val url = o.text("url").orEmpty()
                // name, then group, then the list's host.
                val name = o.text("name") ?: o.text("group")
                    ?: url.substringAfter("://").substringBefore('/').substringBefore('?').ifBlank { null }
                    ?: continue
                add(VodLive(name = name, url = url, type = o.optInt("type", 0), raw = o.toString()))
            }
        }
        if (sites.isEmpty() && lives.isEmpty()) throw VodConfigException(VodConfigException.Kind.Parse)
        return VodConfig(spider = root.text("spider"), sites = sites, lives = lives)
    }

    /** Downloads [url] (at most 8 MB) and parses it; Fetch errors are network / HTTP failures. */
    suspend fun fetchAndParse(url: String): VodConfig {
        val text = withContext(Dispatchers.IO) {
            try {
                val request = Request.Builder().url(url).header("User-Agent", "okhttp/4.12.0").build()
                HttpClients.forPin("").newCall(request).execute().use { response ->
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
        return parse(text)
    }

    /** Parses a subscription's address: pasted / file JSON directly, a URL by downloading it. */
    suspend fun load(address: String): VodConfig =
        if (looksLikeJson(address)) parse(address) else fetchAndParse(address.trim())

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

    private fun JSONObject.text(key: String): String? =
        if (isNull(key)) null else optString(key).trim().takeIf { it.isNotEmpty() }
}

/** A site as listed in the 站点 tab: [name] is unique across all subscriptions. */
data class VodSiteEntry(val name: String, val source: String, val site: VodSite, val order: Long)

/** An IPTV list as shown in the IPTV tab. */
data class VodLiveEntry(val name: String, val source: String, val live: VodLive, val order: Long)

object VodAggregate {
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
                    add(VodSiteEntry(name, subscription.name, site, order++))
                }
            }
        }
    }

    fun lives(subscriptions: List<Subscription>): List<VodLiveEntry> {
        var order = 0L
        return buildList {
            for (subscription in subscriptions.sortedBy { it.id }) {
                for (live in subscription.lives) add(VodLiveEntry(live.name, subscription.name, live, order++))
            }
        }
    }
}
