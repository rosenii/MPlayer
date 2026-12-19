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

/**
 * The VOD sites bound to one of the Discover page's VOD rows (音乐视频, 广播电台; one prefs file each). Separate from the
 * music page's binding: [bound] are the sites picked in the bind sheet, [active] is the one whose categories fill
 * the row (switchable from the capsule's menu without opening the sheet again).
 */
class DiscoverVideoBinding(context: Context, prefsName: String = "discover_video_binding") {
    private val prefs = context.applicationContext.getSharedPreferences(prefsName, Context.MODE_PRIVATE)

    fun bound(): Set<String> {
        val json = prefs.getString(KEY_BOUND, null) ?: return emptySet()
        return runCatching {
            val array = JSONArray(json)
            buildSet { for (i in 0 until array.length()) array.optString(i).takeIf { it.isNotBlank() }?.let(::add) }
        }.getOrDefault(emptySet())
    }

    fun active(): String? = prefs.getString(KEY_ACTIVE, null)?.takeIf { it.isNotBlank() }

    fun save(bound: Set<String>, active: String?) {
        prefs.edit()
            .putString(KEY_BOUND, JSONArray(bound.toList()).toString())
            .putString(KEY_ACTIVE, active.orEmpty())
            .apply()
    }

    private companion object {
        const val KEY_BOUND = "bound_sites"
        const val KEY_ACTIVE = "active_site"
    }
}

/** The bound sites that still exist and are switched on, in subscription order. Reads storage: call off the main thread. */
fun resolveBoundSites(context: Context, keys: Set<String>): List<VodSiteEntry> {
    if (keys.isEmpty()) return emptyList()
    return VodAggregate.sites(SubscriptionStore(context).load()).filter { it.bindKey in keys }
}
