package com.rosenii.player.network

/** Key under which a site's raw JSON carries the configuration's `parses` array. */
const val VOD_PARSES_KEY = "__parses"

/**
 * How a 站点 / IPTV card is marked in the 订阅源 list. The order of the entries is the order of the list:
 * usable ones first, then the ones still being checked, then the broken ones, and last the sites whose
 * type this app cannot run at all.
 */
enum class VodSiteStatus { Available, Pending, Unavailable, Unsupported }

/** A site as listed in the 站点 tab: [name] is unique across all subscriptions. */
data class VodSiteEntry(
    val name: String,
    val source: String,
    val site: VodSite,
    val order: Long,
    /** The owning subscription's spider jar as an absolute URL, when it has one. */
    val spider: String? = null,
    /** Id of the owning subscription, for grouping the 站点 tab by subscription. */
    val subscriptionId: Long = 0L,
)

/**
 * Identity of a site across all subscriptions: the owning subscription's id plus the site's own toggle id.
 * Unlike [VodSiteEntry.name] it does not change when another site takes the same display name ("_1" suffix).
 */
val VodSiteEntry.bindKey: String get() = "$subscriptionId|${site.toggleId}"

/** An IPTV list as shown in the IPTV tab. */
data class VodLiveEntry(
    val name: String,
    val source: String,
    val live: VodLive,
    val order: Long,
    /** Id of the owning subscription, for switching the list off from the select bar. */
    val subscriptionId: Long = 0L,
) {
    /** Identity of the list: `name|url`. */
    val listKey: String get() = "$name|${live.url}"
}

object VodAggregate {
    /** `url[;md5;…]` as the subscription's `spider`, made absolute against the subscription's own URL. */
    private fun spiderUrl(subscription: Subscription): String? {
        val url = subscription.spider?.substringBefore(';')?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        if (url.startsWith("http://") || url.startsWith("https://")) return url
        if (url.startsWith("img+")) return null
        return resolveUrl(subscription.address.trim(), url)
    }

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
                    // Names and order are assigned before filtering, so switching one off never renames the rest.
                    val shown = subscription.enabled && site.toggleId !in subscription.disabledSites
                    if (shown) add(VodSiteEntry(name, subscription.name, site, order, spiderUrl(subscription), subscription.id))
                    order++
                }
            }
        }
    }

    /** The sites whose [bindKey] is in [keys] and that still exist and are switched on. */
    fun bound(subscriptions: List<Subscription>, keys: Set<String>): List<VodSiteEntry> =
        if (keys.isEmpty()) emptyList() else sites(subscriptions).filter { it.bindKey in keys }

    fun lives(subscriptions: List<Subscription>): List<VodLiveEntry> {
        var order = 0L
        return buildList {
            for (subscription in subscriptions.sortedBy { it.id }) {
                for (live in subscription.lives) {
                    val shown = subscription.enabled && live.toggleId !in subscription.disabledLives
                    if (shown) add(VodLiveEntry(live.name, subscription.name, live, order, subscription.id))
                    order++
                }
            }
        }
    }
}
