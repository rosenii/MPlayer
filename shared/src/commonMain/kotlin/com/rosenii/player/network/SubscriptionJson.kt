package com.rosenii.player.network

import kotlinx.serialization.json.*

/** Same wire format as the original Android network_subscriptions preferences. */
object SubscriptionJson {
    private fun JsonObject.text(key: String) = (get(key) as? JsonPrimitive)?.contentOrNull.orEmpty()
    private fun JsonObject.objects(key: String) = (get(key) as? JsonArray).orEmpty().filterIsInstance<JsonObject>()
    private fun JsonObject.keysOf(key: String) = (get(key) as? JsonArray).orEmpty()
        .mapNotNull { (it as? JsonPrimitive)?.contentOrNull }.toSet()

    fun decode(text: String): List<Subscription> = Json.parseToJsonElement(text).jsonArray.mapNotNull { item ->
        val o = item as? JsonObject ?: return@mapNotNull null
        Subscription(
            id = o.text("id").toLongOrNull() ?: return@mapNotNull null,
            name = o.text("name"), address = o.text("address"),
            spider = o.text("spider").takeIf { it.isNotBlank() },
            settings = o.text("settings").takeIf { it.isNotBlank() },
            enabled = o.text("enabled").toBooleanStrictOrNull() ?: true,
            audio = o.text("audio").toBoolean(),
            disabledSites = o.keysOf("disabledSites"), disabledLives = o.keysOf("disabledLives"),
            disabledPlugins = o.keysOf("disabledPlugins"),
            sites = o.objects("sites").map { VodSite(it.text("key"), it.text("name"), it.text("type").toIntOrNull() ?: 0, it.text("api"), it.text("raw")) },
            lives = o.objects("lives").map { VodLive(it.text("name"), it.text("url"), it.text("type").toIntOrNull() ?: 0, it.text("raw")) },
            plugins = o.objects("plugins").map { MusicPlugin(it.text("name"), it.text("url"), it.text("version")) },
        )
    }

    fun encode(list: List<Subscription>): String = buildJsonArray {
        for (s in list) addJsonObject {
            put("id", s.id); put("name", s.name); put("address", s.address)
            put("spider", s.spider); put("settings", s.settings)
            put("enabled", s.enabled); put("audio", s.audio)
            put("disabledSites", JsonArray(s.disabledSites.map { JsonPrimitive(it) }))
            put("disabledLives", JsonArray(s.disabledLives.map { JsonPrimitive(it) }))
            put("disabledPlugins", JsonArray(s.disabledPlugins.map { JsonPrimitive(it) }))
            putJsonArray("sites") {
                for (site in s.sites) addJsonObject {
                    put("key", site.key); put("name", site.name); put("type", site.type)
                    put("api", site.api); put("raw", site.raw)
                }
            }
            putJsonArray("lives") {
                for (live in s.lives) addJsonObject {
                    put("name", live.name); put("url", live.url); put("type", live.type); put("raw", live.raw)
                }
            }
            putJsonArray("plugins") {
                for (plugin in s.plugins) addJsonObject {
                    put("name", plugin.name); put("url", plugin.url); put("version", plugin.version)
                }
            }
        }
    }.toString()
}
