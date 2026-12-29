package com.rosenii.player.desktop

import com.rosenii.player.AppLog
import kotlinx.serialization.json.Json
import androidx.compose.runtime.*
import com.rosenii.player.DesktopStore
import com.rosenii.player.network.*
import com.rosenii.player.resources.*
import com.rosenii.player.ui.pages.BrowseCache
import com.rosenii.player.ui.pages.BrowseHost
import com.rosenii.player.ui.pages.NetworkKey
import com.rosenii.player.ui.pages.NetworkPagePlatform
import com.rosenii.player.ui.pages.SourceStatus
import com.rosenii.player.ui.pages.SubscriptionController
import com.rosenii.player.ui.pages.SubscriptionRepository
import com.sun.jna.platform.win32.Crypt32Util
import kotlinx.coroutines.*
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.Request
import org.jetbrains.compose.resources.getString
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.util.Base64
import java.util.concurrent.TimeUnit

private val dataDir: File
    get() = File(System.getenv("APPDATA") ?: System.getProperty("user.home"), "MPlayer")

internal val desktopCacheDir: File
    get() = File(System.getenv("LOCALAPPDATA") ?: System.getProperty("user.home"), "MPlayer/cache")

/** Source passwords are protected with DPAPI, so only this Windows account can read them. */
internal object DpapiCipher : CredentialCipher {
    override fun encrypt(sourceId: Long, plain: String): String {
        if (plain.isEmpty()) return ""
        return runCatching {
            Base64.getEncoder().encodeToString(Crypt32Util.cryptProtectData(plain.toByteArray(Charsets.UTF_8)))
        }.getOrDefault("")
    }

    override fun decrypt(sourceId: Long, stored: String): String {
        if (stored.isEmpty()) return ""
        return runCatching {
            String(Crypt32Util.cryptUnprotectData(Base64.getDecoder().decode(stored)), Charsets.UTF_8)
        }.getOrDefault("")
    }
}

/** A file of its own: a subscription list can be megabytes, and the settings file is rewritten during playback. */
private object DesktopSubscriptionRepository : SubscriptionRepository {
    private val file get() = File(dataDir, "subscriptions.json")

    override fun load(): List<Subscription> {
        val loaded = readRecovering(file) { Json.parseToJsonElement(it.decodeToString()); true }
        if (loaded.recovered) AppLog.other("subscriptions.json", "Damaged file set aside as .corrupt")
        return runCatching { SubscriptionJson.decode(loaded.bytes!!.decodeToString()) }.getOrDefault(emptyList())
    }

    override fun save(list: List<Subscription>) {
        runCatching { writeAtomically(file, SubscriptionJson.encode(list).toByteArray()) }
            .onFailure { AppLog.other("subscriptions.json", it) }
        ConfigNetwork.apply(list)
    }
}

private object DesktopSourceHttp : SourceHttp {
    private val client get() = HttpClients.forPin("")

    private fun request(url: String, headers: Map<String, String>): Request.Builder =
        Request.Builder().url(url).apply { headers.forEach { (name, value) -> header(name, value) } }

    private suspend fun <T> io(block: suspend () -> T): T = withContext(Dispatchers.IO) {
        try {
            block()
        } catch (e: RemoteException) {
            throw e
        } catch (e: CancellationException) {
            throw e
        } catch (e: IOException) {
            throw RemoteException(RemoteException.Reason.Network, e.message, e)
        } catch (e: IllegalArgumentException) {
            throw RemoteException(RemoteException.Reason.InvalidAddress, e.message, e)
        }
    }

    override suspend fun text(url: String, headers: Map<String, String>, timeoutMs: Long, maxBytes: Long): String = io {
        val caller = client.let { base ->
            if (timeoutMs > base.readTimeoutMillis) base.newBuilder().readTimeout(timeoutMs, TimeUnit.MILLISECONDS).build() else base
        }
        caller.newCall(request(url, headers).build()).fetch { response ->
            if (!response.isSuccessful) {
                throw RemoteException(
                    when (response.code) {
                        401 -> RemoteException.Reason.Unauthorized
                        403 -> RemoteException.Reason.Forbidden
                        404 -> RemoteException.Reason.NotFound
                        else -> RemoteException.Reason.Server
                    },
                    "HTTP ${response.code}",
                )
            }
            val body = response.body ?: throw RemoteException(RemoteException.Reason.InvalidResponse)
            if (maxBytes > 0L) {
                val source = body.source()
                source.request(maxBytes + 1)
                if (source.buffer.size > maxBytes) throw RemoteException(RemoteException.Reason.InvalidResponse)
            }
            body.string()
        }
    }

    override suspend fun bytes(url: String, headers: Map<String, String>): ByteArray? = try {
        io {
            client.newCall(request(url, headers).build()).fetch { response ->
                if (response.isSuccessful) response.body?.bytes() else null
            }
        }
    } catch (e: CancellationException) {
        throw e
    } catch (_: Exception) {
        null
    }

    override suspend fun peek(url: String, headers: Map<String, String>, length: Int): HttpPeek = io {
        client.newCall(request(url, headers).header("Range", "bytes=0-${length - 1}").build()).fetch { response ->
            val head = ByteArrayOutputStream()
            if (response.isSuccessful) {
                val input = response.body?.byteStream()
                val buffer = ByteArray(length)
                val n = input?.read(buffer) ?: -1
                if (n > 0) head.write(buffer, 0, n)
            }
            HttpPeek(response.code, response.header("Content-Type").orEmpty(), head.toString("UTF-8"))
        }
    }
}

/** No spider jars (Android code) and no web sniffer on Windows yet. */
internal object DesktopSourcePlatform : SourcePlatform {
    override val http: SourceHttp = DesktopSourceHttp
    override fun registerHeaders(url: String, headers: Map<String, String>) = PlayHeaders.register(url, headers)
    override fun registerLiveHeaders(urls: List<String>, headers: Map<String, String>) = PlayHeaders.registerLive(urls, headers)
    override fun registerHls(url: String) = PlayMime.register(url, PlayMime.HLS)
}

/** The stored sources and subscriptions, the providers made from them and the short messages of their pages. */
internal class DesktopNetwork : NetworkPagePlatform {
    private val repository = NetworkSourceRepository(DesktopStore, DpapiCipher)
    private val scope = MainScope()
    private val providers = HashMap<NetworkSource, RemoteProvider>()
    private var revision by mutableIntStateOf(0)

    var message by mutableStateOf<String?>(null)

    val subscriptionController = SubscriptionController(
        store = DesktopStore,
        fetch = { VodConfigParser.loader.download(it) },
        resolve = { base, ref -> base.toHttpUrlOrNull()?.resolve(ref)?.toString() ?: ref },
        probeSite = { site ->
            VodProvider(DesktopSourcePlatform, site, null, VodLabels("", "", "", "")).probe()
            true
        },
        externalRepository = DesktopSubscriptionRepository,
        externalLoader = VodConfigParser.loader,
    )

    init {
        // Needed before the first playback, which may come from the history rather than the network page.
        NetworkAuthRegistry.update(repository.load())
        ConfigNetwork.apply(subscriptionController.entries)
    }

    fun provider(source: NetworkSource): RemoteProvider? =
        providers[source] ?: createRemoteProvider(source)?.also { providers[source] = it }

    fun trustCertificate(id: Long, sha256: String) =
        saveSources(repository.load().map { if (it.id == id) it.copy(trustedCertSha256 = sha256) else it })

    fun removeSources(ids: Set<Long>) = saveSources(repository.load().filterNot { it.id in ids })

    override val deferSourceLoad = false
    override val deferSubscriptionLoad = false
    override fun currentSources(): List<NetworkSource> = repository.load()
    override suspend fun loadSourcesInitial(): List<NetworkSource> = repository.load()
    override fun loadSourcesNow(): List<NetworkSource> = repository.load()

    override fun saveSources(sources: List<NetworkSource>) {
        repository.save(sources)
        NetworkAuthRegistry.update(sources)
        revision++
    }

    override val sourceRevision: Int get() = revision
    override val subscriptionRevision: Int get() = 0
    override fun loadStoredSubscriptions(): List<Subscription> = subscriptionController.entries
    override fun createSubscriptions(): SubscriptionController = subscriptionController
    override fun afterInitialLoad(sources: List<NetworkSource>, subscriptions: List<Subscription>) {}

    private fun show(text: suspend () -> String) {
        scope.launch { message = text() }
    }

    override fun showCollectionToast(added: Int, skipped: Int) =
        show { getString(Res.string.subscription_collection_added, added, skipped) }

    override fun showSubscriptionUpdated(name: String) = show { getString(Res.string.subscription_updated, name) }

    override fun showSubscriptionUpdateFailed(name: String) =
        show { getString(Res.string.subscription_update_failed, name) }

    override fun showSelectionDisabled(count: Int) = show { getString(Res.string.selection_disabled_toast, count) }

    override fun siteStatus(entry: VodSiteEntry): VodSiteStatus =
        subscriptionController.siteHealth[NetworkKey(entry.subscriptionId, entry.site.toggleId)].mark()

    override fun liveStatus(entry: VodLiveEntry): VodSiteStatus =
        subscriptionController.liveHealth[NetworkKey(entry.subscriptionId, entry.live.toggleId)].mark()

    private fun SourceStatus?.mark(): VodSiteStatus = when (this) {
        SourceStatus.Connected -> VodSiteStatus.Available
        SourceStatus.Failed -> VodSiteStatus.Unavailable
        null -> VodSiteStatus.Pending
    }

    override suspend fun probeHealth(live: Boolean, subscriptions: List<Subscription>) =
        subscriptionController.probeSubscriptions(live)

    override suspend fun checkSourceConnection(source: NetworkSource): Boolean {
        val provider = provider(source) ?: return false
        provider.checkConnection()
        return true
    }
}

/** The browse pages' cache: memory, and one JSON file per page so they survive a restart. */
private object DesktopBrowseCache : BrowseCache {
    private val items = HashMap<String, EmbyItem>()
    private val homes = HashMap<String, EmbyHome>()
    private val children = HashMap<String, List<EmbyItem>>()
    private val details = HashMap<String, EmbyDetail>()

    private fun key(source: String, id: String) = "$source\n$id"
    private fun name(value: String) = value.hashCode().toUInt().toString(16)
    private fun dir(source: String) = File(desktopCacheDir, "emby_pages/${name(source)}")
    private fun file(source: String, page: String) = File(dir(source), "${name(page)}.json")

    private fun read(source: String, page: String): String? = runCatching { file(source, page).readText() }.getOrNull()

    private fun write(source: String, page: String, text: String) {
        runCatching {
            dir(source).mkdirs()
            file(source, page).writeText(text)
        }
    }

    override suspend fun loadItem(source: String, id: String): EmbyItem? =
        items[key(source, id)]
            ?: read(source, "item:$id")?.let(EmbyCacheCodec::decodeItem)
            ?: loadDetail(source, id)?.item

    override suspend fun saveItem(source: String, item: EmbyItem) = rememberItem(source, item)

    override fun rememberItem(source: String, item: EmbyItem) {
        items[key(source, item.id)] = item
        write(source, "item:${item.id}", EmbyCacheCodec.encodeItem(item))
    }

    override suspend fun loadHome(source: String): EmbyHome? =
        homes[source] ?: read(source, "home")?.let(EmbyCacheCodec::decodeHome)?.also { homes[source] = it }

    override suspend fun saveHome(source: String, home: EmbyHome) {
        homes[source] = home
        write(source, "home", EmbyCacheCodec.encodeHome(home))
    }

    override suspend fun loadChildren(source: String, parentId: String): List<EmbyItem>? =
        children[key(source, parentId)]
            ?: read(source, "children:$parentId")?.let(EmbyCacheCodec::decodeChildren)
                ?.also { children[key(source, parentId)] = it }

    override suspend fun saveChildren(source: String, parentId: String, items: List<EmbyItem>) {
        children[key(source, parentId)] = items
        write(source, "children:$parentId", EmbyCacheCodec.encodeChildren(items))
    }

    override suspend fun loadDetail(source: String, id: String): EmbyDetail? =
        details[key(source, id)]
            ?: read(source, "detail:$id")?.let(EmbyCacheCodec::decodeDetail)?.also { details[key(source, id)] = it }

    override suspend fun saveDetail(source: String, detail: EmbyDetail) {
        details[key(source, detail.item.id)] = detail
        write(source, "detail:${detail.item.id}", EmbyCacheCodec.encodeDetail(detail))
    }

    override suspend fun clearPages(source: String) {
        // A refresh also picks the big cover again, as on Android.
        EmbyFeaturedPick.clear(source)
        homes.remove(source)
        val prefix = "$source\n"
        children.keys.removeAll { it.startsWith(prefix) }
        details.keys.removeAll { it.startsWith(prefix) }
        items.keys.removeAll { it.startsWith(prefix) }
        dir(source).deleteRecursively()
    }
}

internal class DesktopBrowseHost(private val network: DesktopNetwork) : BrowseHost {
    override val cache: BrowseCache = DesktopBrowseCache

    override fun toast(message: String) {
        network.message = message
    }

    @Composable
    override fun StatusBarIcons(darkBackground: Boolean) = Unit
}
