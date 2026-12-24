package com.rosenii.player.ui.pages

import android.content.Context
import android.widget.Toast
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.platform.LocalContext
import com.rosenii.player.KeyValueStore
import com.rosenii.player.R
import com.rosenii.player.SharedPreferencesStore
import com.rosenii.player.network.NetworkSource
import com.rosenii.player.network.NetworkSourceStore
import com.rosenii.player.network.NetworkSourceType
import com.rosenii.player.network.Subscription
import com.rosenii.player.network.SubscriptionStore
import com.rosenii.player.network.VodConfigParser
import com.rosenii.player.network.VodLiveEntry
import com.rosenii.player.network.VodSiteEntry
import com.rosenii.player.network.VodSiteStatus
import com.rosenii.player.network.createRemoteProvider
import com.rosenii.player.network.NetworkAuthRegistry
import com.rosenii.player.network.SourceHealth
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.withContext
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.launch

/** The preferences the shared subscription/view state writes, kept in the Android files they have always lived in. */
private class AndroidNetworkViewStore(private val context: Context) : KeyValueStore {
    private val app = context.applicationContext
    private val fallback: KeyValueStore by lazy {
        SharedPreferencesStore(app.getSharedPreferences("settings", Context.MODE_PRIVATE))
    }

    private fun isSpecial(key: String) = key == "hide_non_media" || key == "hide_invalid" || key == "group_sites"

    private fun groupSitesPrefs() =
        app.getSharedPreferences("network_subscription_view", Context.MODE_PRIVATE)

    override fun getInt(key: String, default: Int): Int = fallback.getInt(key, default)
    override fun getLong(key: String, default: Long): Long = fallback.getLong(key, default)
    override fun getFloat(key: String, default: Float): Float = fallback.getFloat(key, default)

    override fun getBoolean(key: String, default: Boolean): Boolean = when (key) {
        "hide_non_media" -> com.rosenii.player.network.NetworkBrowseSettings.hideNonMedia(app)
        "hide_invalid" -> HideInvalidSources.get(app)
        "group_sites" -> groupSitesPrefs().getBoolean("group_sites", default)
        else -> fallback.getBoolean(key, default)
    }

    override fun getString(key: String, default: String?): String? = fallback.getString(key, default)
    override fun contains(key: String): Boolean = if (isSpecial(key)) true else fallback.contains(key)

    override fun edit(): KeyValueStore.Editor = object : KeyValueStore.Editor {
        private val other = fallback.edit()
        private val special = LinkedHashMap<String, Boolean>()

        override fun putInt(key: String, value: Int) = apply { other.putInt(key, value) }
        override fun putLong(key: String, value: Long) = apply { other.putLong(key, value) }
        override fun putFloat(key: String, value: Float) = apply { other.putFloat(key, value) }
        override fun putBoolean(key: String, value: Boolean) = apply {
            if (isSpecial(key)) special[key] = value else other.putBoolean(key, value)
        }

        override fun putString(key: String, value: String?) = apply { other.putString(key, value) }
        override fun remove(key: String) = apply {
            if (isSpecial(key)) special[key] = false else other.remove(key)
        }

        override fun apply() {
            for ((key, value) in special) when (key) {
                "hide_non_media" -> com.rosenii.player.network.NetworkBrowseSettings.setHideNonMedia(app, value)
                "hide_invalid" -> HideInvalidSources.set(app, value)
                "group_sites" -> groupSitesPrefs().edit().putBoolean("group_sites", value).apply()
            }
            special.clear()
            other.apply()
        }
    }
}

/** Android implementation of the shared Network page's platform hooks. */
class AndroidNetworkPagePlatform(context: Context) : NetworkPagePlatform {
    private val app = context.applicationContext
    private val sourceStore = NetworkSourceStore(app)
    private val subscriptionStore = SubscriptionStore(app)
    private val viewStore = AndroidNetworkViewStore(app)

    override val deferSourceLoad = true
    override val deferSubscriptionLoad = true
    override val backgroundDispatcher = Dispatchers.IO
    override fun currentSources(): List<NetworkSource> = emptyList()
    override suspend fun loadSourcesInitial(): List<NetworkSource> = withContext(Dispatchers.IO) { sourceStore.load() }
    override fun loadSourcesNow(): List<NetworkSource> = sourceStore.load()
    override fun saveSources(sources: List<NetworkSource>) = sourceStore.save(sources)
    override val sourceRevision: Int get() = NetworkSourceStore.revision
    override val subscriptionRevision: Int get() = SubscriptionStore.revision
    override fun loadStoredSubscriptions(): List<Subscription> = subscriptionStore.load()

    override fun createSubscriptions(): SubscriptionController = SubscriptionController(
        store = viewStore,
        fetch = { VodConfigParser.loader.download(it) },
        // The loader below has Android's URL resolution; this one is only the controller's fallback.
        resolve = { _, ref -> ref },
        probeSite = null,
        externalRepository = subscriptionStore,
        externalLoader = VodConfigParser.loader,
        initialSubscriptions = emptyList(),
    )

    override fun afterInitialLoad(sources: List<NetworkSource>, subscriptions: List<Subscription>) {
        NetworkAuthRegistry.update(sources)
        SourceHealth.checkOnColdStart(app, subscriptions)
    }

    override fun onSourcesChanged(sources: List<NetworkSource>) = NetworkAuthRegistry.update(sources)

    override fun onSubscriptionsChanged(subscriptions: List<Subscription>) = SourceHealth.checkMissing(app, subscriptions)

    override fun showCollectionToast(added: Int, skipped: Int) {
        Toast.makeText(app, app.getString(R.string.subscription_collection_added, added, skipped), Toast.LENGTH_SHORT).show()
    }

    override fun showSubscriptionUpdated(name: String) {
        Toast.makeText(app, app.getString(R.string.subscription_updated, name), Toast.LENGTH_SHORT).show()
    }

    override fun showSubscriptionUpdateFailed(name: String) {
        Toast.makeText(app, app.getString(R.string.subscription_update_failed, name), Toast.LENGTH_SHORT).show()
    }

    override fun showSelectionDisabled(count: Int) {
        Toast.makeText(app, app.getString(R.string.selection_disabled_toast, count), Toast.LENGTH_SHORT).show()
    }

    override fun siteStatus(entry: VodSiteEntry): VodSiteStatus = SourceHealth.siteStatus(entry)

    override fun liveStatus(entry: VodLiveEntry): VodSiteStatus = SourceHealth.liveStatus(entry)

    override suspend fun probeHealth(live: Boolean, subscriptions: List<Subscription>) {
        SourceHealth.checkMissing(app, subscriptions)
    }

    override suspend fun checkSourceConnection(source: NetworkSource): Boolean {
        val provider = createRemoteProvider(source) ?: return false
        provider.checkConnection()
        return true
    }

    override fun normalizeAddress(type: NetworkSourceType, raw: String): String = raw
}

/** Scope of subscription work started from a page that may be left right after. */
private val AppSubscriptionScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

/** Android side of the shared [NetworkPageState]: keeps the stored tabs and uses the app-wide subscription scope. */
@Composable
fun rememberNetworkPageState(appScope: Boolean = false): NetworkPageState {
    val context = LocalContext.current.applicationContext
    val platform = remember(context) { AndroidNetworkPagePlatform(context) }
    val composeScope = rememberCoroutineScope()
    val scope = if (appScope) AppSubscriptionScope else composeScope
    var savedTab by rememberSaveable { mutableIntStateOf(0) }
    var savedSubTab by rememberSaveable { mutableIntStateOf(SUBTAB_SITES) }
    val state = rememberNetworkPageState(platform, scope)
    LaunchedEffect(state) {
        state.tab = savedTab
        state.subTab = savedSubTab
        snapshotFlow { state.tab to state.subTab }.collect { (tab, subTab) ->
            savedTab = tab
            savedSubTab = subTab
        }
    }
    return state
}
