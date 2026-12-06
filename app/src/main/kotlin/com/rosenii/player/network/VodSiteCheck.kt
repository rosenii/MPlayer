package com.rosenii.player.network

import android.content.Context
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.withTimeoutOrNull

/**
 * How a 站点 card is marked in the 订阅源 list. The order of the entries is the order of the list:
 * usable sites first, then the ones still being checked, then the broken ones, and last the sites whose
 * type this app cannot run at all.
 */
enum class VodSiteStatus { Available, Pending, Unavailable, Unsupported }

/** Result of one finished check; [signature] ties it to the site as it was configured when checked. */
class VodSiteHealth(val signature: String, val available: Boolean)

object VodSiteChecker {
    private const val TIMEOUT_MS = 15_000L

    /**
     * Whether this app can run the site at all: the CMS types 0 / 1 / 4 and type 3 sites with a `csp_<n>`
     * spider. Script sites (`./cat/*.js`, drpy2 `*.js`, `*.py`) and unknown types are not supported.
     */
    fun isSupported(entry: VodSiteEntry): Boolean = when (entry.site.type) {
        0, 1, 4 -> true
        3 -> entry.site.api.startsWith("csp_")
        else -> false
    }

    /** Changes whenever something that decides the check's outcome changes. */
    fun signature(entry: VodSiteEntry): String =
        "${entry.site.type}|${entry.site.api}|${entry.spider.orEmpty()}|${entry.site.raw.hashCode()}"

    /**
     * True when the site answers with something listable. Unreachable hosts, invalid addresses, bad
     * responses, missing spiders and timeouts all count as unavailable.
     */
    suspend fun isAvailable(context: Context, entry: VodSiteEntry): Boolean {
        val provider = VodProvider(context, entry.site, entry.spider, VodLabels("", "", "", ""))
        return try {
            withTimeoutOrNull(TIMEOUT_MS) {
                provider.probe()
                true
            } ?: false
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            false
        }
    }
}
