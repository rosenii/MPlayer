package com.rosenii.player.network

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

/** One subscription: [address] is either a URL or the JSON text itself (read from a file or pasted). */
data class Subscription(val id: Long, val name: String, val address: String)

/** Persists the subscriptions of the Network page's 订阅源 tab in a private preferences file. */
class SubscriptionStore(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences("network_subscriptions", Context.MODE_PRIVATE)

    fun load(): List<Subscription> {
        val json = prefs.getString(KEY, null) ?: return emptyList()
        return runCatching {
            val array = JSONArray(json)
            buildList {
                for (i in 0 until array.length()) {
                    val o = array.getJSONObject(i)
                    add(Subscription(o.getLong("id"), o.optString("name"), o.optString("address")))
                }
            }
        }.getOrDefault(emptyList())
    }

    fun save(list: List<Subscription>) {
        val array = JSONArray()
        list.forEach { array.put(JSONObject().put("id", it.id).put("name", it.name).put("address", it.address)) }
        prefs.edit().putString(KEY, array.toString()).apply()
    }

    private companion object {
        const val KEY = "subscriptions"
    }
}
