package com.rosenii.player.network

import android.content.Context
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
)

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
    }

    private fun <T> JSONArray?.mapObjects(transform: (JSONObject) -> T): List<T> = buildList {
        if (this@mapObjects != null) for (i in 0 until this@mapObjects.length()) {
            this@mapObjects.optJSONObject(i)?.let { add(transform(it)) }
        }
    }

    private companion object {
        const val KEY = "subscriptions"
    }
}
