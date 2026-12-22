package com.rosenii.player.network

import kotlinx.serialization.json.*

object SubscriptionContent {
    fun remote(s: String) = s.startsWith("https://", true) || s.startsWith("http://", true)
    fun playlist(s: String) = s.startsWith("#EXTM3U", true) || s.startsWith("#EXTINF", true) ||
        s.lineSequence().take(12).any { it.contains(",#genre#", true) || remote(it.substringAfter(',', "").trim()) }
    fun script(s: String) = "module.exports" in s && "platform" in s
    private fun JsonObject.field(key: String) = (this[key] as? JsonPrimitive)?.contentOrNull.orEmpty().trim()
    private fun JsonObject.objects(key: String) = (this[key] as? JsonArray).orEmpty().filterIsInstance<JsonObject>()

    data class CollectionItem(val name: String, val address: String)

    /** A bare array of JS links belongs to MusicFree, never expand it into separate subscriptions. */
    fun collection(text: String, base: String?, resolve: (String, String) -> String): List<CollectionItem> {
        val raw = text.removePrefix("\uFEFF").trim()
        if (!raw.startsWith('[') && !raw.startsWith('{')) return emptyList()
        val json = runCatching { Json.parseToJsonElement(raw) }.getOrNull() ?: return emptyList()
        val candidates = when (json) {
            is JsonObject -> {
                if (json.field("api").isNotBlank() || listOf("sites", "plugins", "lives").any { json.objects(it).isNotEmpty() }) return emptyList()
                json.objects("urls") + json.objects("storeHouse")
            }
            is JsonArray -> {
                val rows = json.filterIsInstance<JsonObject>()
                if (rows.any { it.field("api").isNotBlank() } || rows.all {
                    it.field("url").substringBefore('?').substringBefore('#').endsWith(".js", true)
                }) return emptyList()
                rows
            }
            else -> return emptyList()
        }
        return candidates.mapNotNull { item ->
            val address = item.field("url").ifBlank { item.field("sourceUrl") }
            if (address.isBlank()) return@mapNotNull null
            val url = if (base != null && !remote(address)) resolve(base, address) else address
            if (!remote(url) || url == base) return@mapNotNull null
            CollectionItem(item.field("name").ifBlank { item.field("sourceName") }, url)
        }.distinctBy { it.address }
    }

    /** Parses metadata only. No script or JAR is executed during import. */
    fun parse(text: String, base: String?, resolve: (String, String) -> String): VodConfig {
        val raw = text.removePrefix("\uFEFF").trim()
        require(raw.isNotEmpty())
        fun absolute(value: String) = if (base != null && value.isNotBlank() && !remote(value)) resolve(base, value) else value
        if (!raw.startsWith('{') && !raw.startsWith('[')) {
            if (script(raw)) {
                fun prop(key: String) = Regex("""["']?\b$key["']?\s*:\s*["']([^"'\r\n]+)["']""").find(raw)?.groupValues?.get(1).orEmpty()
                return VodConfig(null, emptyList(), emptyList(), listOf(MusicPlugin(prop("platform").ifBlank { "MusicFree" }, base.orEmpty(), prop("version"))))
            }
            require(playlist(raw))
            return VodConfig(null, emptyList(), listOf(VodLive("IPTV", base.orEmpty(), 0, raw)))
        }
        val value = Json.parseToJsonElement(raw)
        val root = value as? JsonObject ?: JsonObject(emptyMap())
        val bare = when {
            value is JsonArray -> value.filterIsInstance<JsonObject>().filter { it.field("api").isNotEmpty() }
            root.field("api").isNotEmpty() -> listOf(root)
            else -> emptyList()
        }
        val sites = root.objects("sites").ifEmpty { bare }.mapNotNull { o ->
            val api = o.field("api")
            val type = o.field("type").toIntOrNull() ?: if (bare.isNotEmpty()) 1 else 0
            if (api.isEmpty() || type == 3 || api.startsWith("csp_", true) || o.field("jar").isNotEmpty()) return@mapNotNull null
            val name = o.field("name").ifBlank { o.field("key").ifBlank { api } }
            VodSite(o.field("key"), name, type, absolute(api), o.toString())
        }
        val lives = root.objects("lives").mapNotNull { o ->
            val url = absolute(o.field("url"))
            if (url.isBlank() && o["channels"] == null) return@mapNotNull null
            VodLive(o.field("name").ifBlank { "IPTV" }, url, o.field("type").toIntOrNull() ?: 0, o.toString())
        }
        val candidates = when {
            bare.isNotEmpty() -> emptyList()
            value is JsonArray -> value.filterIsInstance<JsonObject>()
            "plugins" in root -> root.objects("plugins")
            "sites" !in root && "lives" !in root -> listOf(root)
            else -> emptyList()
        }
        val plugins = candidates.mapNotNull { o ->
            val url = absolute(o.field("url"))
            if (!remote(url)) return@mapNotNull null
            MusicPlugin(o.field("name").ifBlank { url.substringBefore('?').substringAfterLast('/') }, url, o.field("version"))
        }.distinctBy { it.pluginKey }
        require(sites.isNotEmpty() || lives.isNotEmpty() || plugins.isNotEmpty())
        val settings = root.filterKeys { it in setOf("doh", "ads", "rules", "headers") }
        return VodConfig(null, sites, lives, plugins, settings.takeIf { it.isNotEmpty() }?.let { JsonObject(it).toString() })
    }
}
