package com.rosenii.player

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import com.rosenii.player.network.NetworkSource
import com.rosenii.player.network.NetworkSourceType
import com.rosenii.player.network.Subscription
import com.rosenii.player.network.VodLiveEntry
import com.rosenii.player.network.VodSiteEntry
import com.rosenii.player.network.VodSiteStatus
import com.rosenii.player.network.toggleId
import com.rosenii.player.ui.pages.NetworkKey
import com.rosenii.player.ui.pages.NetworkPagePlatform
import com.rosenii.player.ui.pages.NetworkPageState
import com.rosenii.player.ui.pages.SourceStatus
import com.rosenii.player.ui.pages.SubscriptionController
import com.rosenii.player.ui.pages.rememberNetworkPageState
import kotlinx.coroutines.CoroutineScope

/** iOS implementation of the shared Network page's platform hooks over [IosNetworkStore]. */
private class IosNetworkPagePlatform(private val state: IosAppState) : NetworkPagePlatform {
    private val network get() = state.network
    private val controller: SubscriptionController get() = network.subscriptions

    override val deferSourceLoad = false
    override val deferSubscriptionLoad = false
    override fun currentSources(): List<NetworkSource> = network.sources
    override suspend fun loadSourcesInitial(): List<NetworkSource> = network.sources
    override fun loadSourcesNow(): List<NetworkSource> = network.sources
    override fun saveSources(sources: List<NetworkSource>) = network.replaceSources(sources)
    override val sourceRevision: Int get() = network.revision
    // iOS keeps one controller for the whole app: every edit already goes through it, so there is nothing to re-read.
    override val subscriptionRevision: Int get() = 0
    override fun loadStoredSubscriptions(): List<Subscription> = controller.entries
    override fun createSubscriptions(): SubscriptionController = controller
    override fun afterInitialLoad(sources: List<NetworkSource>, subscriptions: List<Subscription>) {}
    override fun normalizeAddress(type: NetworkSourceType, raw: String): String =
        network.normalizeAddress(type, raw)

    override fun newSourceId(sources: List<NetworkSource>): Long =
        generateSequence(nowMs()) { it + 1 }.first { candidate -> sources.none { it.id == candidate } }

    override fun siteStatus(entry: VodSiteEntry): VodSiteStatus =
        controller.siteHealth[NetworkKey(entry.subscriptionId, entry.site.toggleId)].mark()

    override fun liveStatus(entry: VodLiveEntry): VodSiteStatus =
        controller.liveHealth[NetworkKey(entry.subscriptionId, entry.live.toggleId)].mark()

    private fun SourceStatus?.mark(): VodSiteStatus = when (this) {
        SourceStatus.Connected -> VodSiteStatus.Available
        SourceStatus.Failed -> VodSiteStatus.Unavailable
        null -> VodSiteStatus.Pending
    }

    override suspend fun probeHealth(live: Boolean, subscriptions: List<Subscription>) =
        controller.probeSubscriptions(live)

    override suspend fun checkSourceConnection(source: NetworkSource): Boolean {
        IosRemoteProvider(source).checkConnection()
        return true
    }
}

/** The shared Network page state for the iOS app. */
@Composable
fun rememberIosNetworkPageState(state: IosAppState, scope: CoroutineScope): NetworkPageState {
    val platform = remember(state) { IosNetworkPagePlatform(state) }
    return rememberNetworkPageState(platform, scope)
}
