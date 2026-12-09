package com.rosenii.player.network

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import org.json.JSONArray
import org.json.JSONObject

/**
 * One subscription. [address] is either a URL or the JSON text itself (read from a file or pasted);
 * [sites] and [lives] are what the last successful parse found in it.
 */
data class Subscription(
    val id: Long,
    val name: String,
    val address: String,
    val spider: String? = null,
    val sites: List<VodSite> = emptyList(),
    val lives: List<VodLive> = emptyList(),
    /** Off: the subscription is not loaded and its sites / IPTV lists are left out everywhere. */
    val enabled: Boolean = true,
    /** [toggleId]s of the sites / IPTV lists the user switched off inside this subscription. */
    val disabledSites: Set<String> = emptySet(),
    val disabledLives: Set<String> = emptySet(),
    /** MusicFree plugins the last successful parse found: a subscription with some is a 音源订阅. */
    val plugins: List<MusicPlugin> = emptyList(),
    /** Added as a music-source subscription: listed under 音源订阅 even before its address has been parsed. */
    val audio: Boolean = false,
    /** [MusicPlugin.pluginKey]s of the plugins the user switched off inside this subscription. */
    val disabledPlugins: Set<String> = emptySet(),
    /** The configuration's network-wide settings (`doh`, `ads`, `rules`, `headers`) as a JSON object, see [ConfigNetwork]. */
    val settings: String? = null,
)

/** Identity of a plugin inside its subscription, for the per-item switches. */
val MusicPlugin.pluginKey: String get() = url.ifBlank { name }

/** True for a music-source subscription (MusicFree plugins), as opposed to a VOD / IPTV one. */
val Subscription.isAudio: Boolean get() = audio || plugins.isNotEmpty()

/** Identity of a site / IPTV list inside its subscription, for the per-item switches. */
val VodSite.toggleId: String get() = key.ifBlank { name }
val VodLive.toggleId: String get() = url.ifBlank { name }

/** Persists the subscriptions of the Network page's 订阅源 tab, with their parsed sites and lives. */
class SubscriptionStore(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences("network_subscriptions", Context.MODE_PRIVATE)

    fun load(): List<Subscription> {
        val json = prefs.getString(KEY, null) ?: return emptyList()
        return runCatching {
            val array = JSONArray(json)
            buildList {
                for (i in 0 until array.length()) {
                    val o = array.getJSONObject(i)
                    add(
                        Subscription(
                            id = o.getLong("id"),
                            name = o.optString("name"),
                            address = o.optString("address"),
                            spider = if (o.isNull("spider")) null else o.optString("spider").takeIf { it.isNotBlank() },
                            sites = o.optJSONArray("sites").mapObjects { s ->
                                VodSite(s.optString("key"), s.optString("name"), s.optInt("type"), s.optString("api"), s.optString("raw"))
                            },
                            lives = o.optJSONArray("lives").mapObjects { l ->
                                VodLive(l.optString("name"), l.optString("url"), l.optInt("type"), l.optString("raw"))
                            },
                            enabled = o.optBoolean("enabled", true),
                            disabledSites = o.optJSONArray("disabledSites").strings().toSet(),
                            disabledLives = o.optJSONArray("disabledLives").strings().toSet(),
                            plugins = o.optJSONArray("plugins").mapObjects { p ->
                                MusicPlugin(p.optString("name"), p.optString("url"), p.optString("version"))
                            },
                            audio = o.optBoolean("audio", false),
                            disabledPlugins = o.optJSONArray("disabledPlugins").strings().toSet(),
                            settings = if (o.isNull("settings")) null else o.optString("settings").takeIf { it.isNotBlank() },
                        ),
                    )
                }
            }
        }.getOrDefault(emptyList())
    }

    fun save(list: List<Subscription>) {
        val array = JSONArray()
        list.forEach { s ->
            array.put(
                JSONObject()
                    .put("id", s.id).put("name", s.name).put("address", s.address)
                    .put("spider", s.spider ?: JSONObject.NULL)
                    .put("enabled", s.enabled)
                    .put("disabledSites", JSONArray(s.disabledSites.toList()))
                    .put("disabledLives", JSONArray(s.disabledLives.toList()))
                    .put("audio", s.audio)
                    .put("disabledPlugins", JSONArray(s.disabledPlugins.toList()))
                    .put("settings", s.settings ?: JSONObject.NULL)
                    .put(
                        "plugins",
                        JSONArray().also { a ->
                            s.plugins.forEach { a.put(JSONObject().put("name", it.name).put("url", it.url).put("version", it.version)) }
                        },
                    )
                    .put(
                        "sites",
                        JSONArray().also { a ->
                            s.sites.forEach {
                                a.put(JSONObject().put("key", it.key).put("name", it.name).put("type", it.type).put("api", it.api).put("raw", it.raw))
                            }
                        },
                    )
                    .put(
                        "lives",
                        JSONArray().also { a ->
                            s.lives.forEach {
                                a.put(JSONObject().put("name", it.name).put("url", it.url).put("type", it.type).put("raw", it.raw))
                            }
                        },
                    ),
            )
        }
        prefs.edit().putString(KEY, array.toString()).apply()
        // Network-wide settings follow the enabled subscriptions, whatever changed (added, refreshed, switched off, deleted).
        ConfigNetwork.apply(list)
        revision++
    }

    private fun JSONArray?.strings(): List<String> = buildList {
        if (this@strings != null) for (i in 0 until this@strings.length()) add(this@strings.optString(i))
    }

    private fun <T> JSONArray?.mapObjects(transform: (JSONObject) -> T): List<T> = buildList {
        if (this@mapObjects != null) for (i in 0 until this@mapObjects.length()) {
            this@mapObjects.optJSONObject(i)?.let { add(transform(it)) }
        }
    }

    companion object {
        private const val KEY = "subscriptions"

        /**
         * Bumped on every [save]. The 网络 page and the music page each hold their own copy of the list, so a copy
         * that sees the revision move reloads it (see [com.rosenii.player.ui.pages.NetworkPageState.syncSubscriptions]).
         */
        var revision by mutableIntStateOf(0)
            private set
    }
}
