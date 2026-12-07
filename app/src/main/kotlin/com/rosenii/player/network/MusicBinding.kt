package com.rosenii.player.network

import android.content.Context
import org.json.JSONArray

/**
 * Identity of a site across all subscriptions: the owning subscription's id plus the site's own toggle id.
 * Unlike [VodSiteEntry.name] it does not change when another site takes the same display name ("_1" suffix).
 */
val VodSiteEntry.bindKey: String get() = "$subscriptionId|${site.toggleId}"

/**
 * The sites bound to the music page (Music → More → Bind music sites). Their search results are listed
 * under the local ones whenever the music page is searched. Only the keys are stored; the sites themselves
 * are looked up again in the subscriptions on every search, so a removed / switched-off site just drops out.
 */
class MusicBindingStore(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences("music_binding", Context.MODE_PRIVATE)

    fun load(): Set<String> {
        val json = prefs.getString(KEY, null) ?: return emptySet()
        return runCatching {
            val array = JSONArray(json)
            buildSet { for (i in 0 until array.length()) array.optString(i).takeIf { it.isNotBlank() }?.let(::add) }
        }.getOrDefault(emptySet())
    }

    fun save(keys: Set<String>) {
        prefs.edit().putString(KEY, JSONArray(keys.toList()).toString()).apply()
    }

    private companion object {
        const val KEY = "bound_sites"
    }
}

/** The bound sites that still exist and are switched on, in subscription order. Reads storage: call off the main thread. */
fun resolveBoundSites(context: Context, keys: Set<String>): List<VodSiteEntry> {
    if (keys.isEmpty()) return emptyList()
    return VodAggregate.sites(SubscriptionStore(context).load()).filter { it.bindKey in keys }
}
