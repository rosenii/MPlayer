package com.rosenii.player.network

import android.content.Context
import androidx.compose.runtime.mutableStateMapOf
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.Request
import java.util.concurrent.atomic.AtomicBoolean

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
    private const val MAX_TIMEOUT_MS = 120_000L

    /** The check's time limit: 15 s, or the site's own `timeout` when that is longer (at most 120 s). */
    fun timeoutMs(entry: VodSiteEntry): Long = maxOf(TIMEOUT_MS, minOf(entry.site.timeoutMs() ?: 0L, MAX_TIMEOUT_MS))

    /**
     * Whether this app can run the site at all: the CMS types 0 / 1 / 4 and type 3 sites with a `csp_<n>`
     * spider. Script sites (cat js, drpy2 js and py scripts) and unknown types are not supported.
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
            withTimeoutOrNull(timeoutMs(entry)) {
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

/** Availability checks of the IPTV lists, the counterpart of [VodSiteChecker]. */
object VodLiveChecker {
    private const val TIMEOUT_MS = 15_000L
    private const val PROBE_BYTES = 4096

    /**
     * Only plain http(s) lists can be fetched. Script lists (type 3), relative paths and addresses that
     * point at a TVBox box's own local server (127.0.0.1:9978 …) cannot work here.
     */
    fun isSupported(entry: VodLiveEntry): Boolean {
        val live = entry.live
        if (live.type == 3) return false
        val url = live.url.trim().toHttpUrlOrNull() ?: return false
        val host = url.host.lowercase()
        return host != "localhost" && host != "0.0.0.0" && host != "::1" && !host.startsWith("127.")
    }

    fun key(entry: VodLiveEntry): String = "${entry.name}|${entry.live.url}"

    fun signature(entry: VodLiveEntry): String = "${entry.live.type}|${entry.live.url}|${entry.live.raw.hashCode()}"

    /** True when the address answers with a non-empty body; any failure or timeout counts as unavailable. */
    suspend fun isAvailable(entry: VodLiveEntry): Boolean {
        val headers = entry.live.requestHeaders()
        val request = try {
            Request.Builder().url(entry.live.url.trim()).header("User-Agent", "okhttp/4.12.0")
                .apply { headers.forEach { (name, value) -> header(name, value) } }
                .header("Range", "bytes=0-${PROBE_BYTES - 1}").build()
        } catch (e: IllegalArgumentException) {
            return false
        }
        return try {
            withTimeoutOrNull(TIMEOUT_MS) {
                HttpClients.forPin("").newCall(request).fetch { response ->
                    if (!response.isSuccessful) return@fetch false
                    val source = response.body?.source() ?: return@fetch false
                    source.request(1L)
                    source.buffer.size > 0L
                }
            } ?: false
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            false
        }
    }
}

/**
 * Availability of every 站点 and IPTV card, kept for the life of the process. Checks run in the
 * background: once for everything after a cold start, and afterwards only for what a newly added (or
 * changed) subscription brings in. A card without a current result is "pending".
 */
object SourceHealth {
    private const val PARALLELISM = 4

    private val sites = mutableStateMapOf<String, VodSiteHealth>()
    private val lives = mutableStateMapOf<String, VodSiteHealth>()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val gate = Semaphore(PARALLELISM)
    private val inFlight = HashSet<String>()
    private val coldStarted = AtomicBoolean(false)

    fun siteStatus(entry: VodSiteEntry): VodSiteStatus {
        if (!VodSiteChecker.isSupported(entry)) return VodSiteStatus.Unsupported
        return status(sites[entry.name], VodSiteChecker.signature(entry))
    }

    fun liveStatus(entry: VodLiveEntry): VodSiteStatus {
        if (!VodLiveChecker.isSupported(entry)) return VodSiteStatus.Unsupported
        return status(lives[VodLiveChecker.key(entry)], VodLiveChecker.signature(entry))
    }

    private fun status(health: VodSiteHealth?, signature: String): VodSiteStatus = when {
        health == null || health.signature != signature -> VodSiteStatus.Pending
        health.available -> VodSiteStatus.Available
        else -> VodSiteStatus.Unavailable
    }

    /** How long after the start-up the check of the saved sites and IPTV lists waits: it is network and CPU work. */
    private const val COLD_START_DELAY_MS = 4_000L

    /**
     * The app's one check after a cold start, in the background and a few seconds after the start-up is done (the
     * sites' list is only worked out then too); later calls do nothing.
     */
    fun checkOnColdStart(context: Context, subscriptions: List<Subscription>) {
        if (!coldStarted.compareAndSet(false, true)) return
        val app = context.applicationContext
        scope.launch {
            kotlinx.coroutines.delay(COLD_START_DELAY_MS)
            runCatching { checkMissing(app, subscriptions) }
        }
    }

    /**
     * Checks every supported site / IPTV list that has no result for its current configuration yet.
     * Results that are already there are kept, so adding a subscription only checks what it added.
     */
    fun checkMissing(context: Context, subscriptions: List<Subscription>) {
        val app = context.applicationContext
        val siteEntries = VodAggregate.sites(subscriptions)
        val liveEntries = VodAggregate.lives(subscriptions)
        sites.keys.retainAll(siteEntries.map { it.name }.toSet())
        lives.keys.retainAll(liveEntries.map { VodLiveChecker.key(it) }.toSet())
        val siteJobs = siteEntries.filter {
            VodSiteChecker.isSupported(it) &&
                sites[it.name]?.signature != VodSiteChecker.signature(it) &&
                claim("site|${it.name}|${VodSiteChecker.signature(it)}")
        }
        val liveJobs = liveEntries.filter {
            VodLiveChecker.isSupported(it) &&
                lives[VodLiveChecker.key(it)]?.signature != VodLiveChecker.signature(it) &&
                claim("live|${VodLiveChecker.key(it)}|${VodLiveChecker.signature(it)}")
        }
        if (siteJobs.isEmpty() && liveJobs.isEmpty()) return
        scope.launch {
            coroutineScope {
                siteJobs.forEach { entry ->
                    launch {
                        val claimKey = "site|${entry.name}|${VodSiteChecker.signature(entry)}"
                        try {
                            gate.withPermit {
                                val ok = VodSiteChecker.isAvailable(app, entry)
                                sites[entry.name] = VodSiteHealth(VodSiteChecker.signature(entry), ok)
                            }
                        } finally {
                            release(claimKey)
                        }
                    }
                }
                liveJobs.forEach { entry ->
                    launch {
                        val claimKey = "live|${VodLiveChecker.key(entry)}|${VodLiveChecker.signature(entry)}"
                        try {
                            gate.withPermit {
                                val ok = VodLiveChecker.isAvailable(entry)
                                lives[VodLiveChecker.key(entry)] = VodSiteHealth(VodLiveChecker.signature(entry), ok)
                            }
                        } finally {
                            release(claimKey)
                        }
                    }
                }
            }
        }
    }

    private fun claim(key: String): Boolean = synchronized(inFlight) { inFlight.add(key) }

    private fun release(key: String) {
        synchronized(inFlight) { inFlight.remove(key) }
    }
}
