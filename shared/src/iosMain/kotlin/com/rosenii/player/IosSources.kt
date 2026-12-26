@file:OptIn(ExperimentalForeignApi::class, BetaInteropApi::class)

package com.rosenii.player

import com.rosenii.player.network.EmbyFeaturedPick
import com.rosenii.player.network.EmbyCacheCodec
import com.rosenii.player.network.ConfigHeaders
import androidx.compose.runtime.Composable
import com.rosenii.player.network.EmbyDetail
import com.rosenii.player.network.EmbyHome
import com.rosenii.player.network.EmbyItem
import com.rosenii.player.network.HttpPeek
import com.rosenii.player.network.PageSniffer
import com.rosenii.player.network.RemoteException
import com.rosenii.player.network.SourceHttp
import com.rosenii.player.network.SourcePlatform
import com.rosenii.player.network.urlHost
import com.rosenii.player.ui.pages.BrowseCache
import com.rosenii.player.ui.pages.BrowseHost
import kotlinx.cinterop.BetaInteropApi
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.ByteVar
import kotlinx.cinterop.readBytes
import kotlinx.cinterop.reinterpret
import kotlinx.coroutines.CancellationException
import platform.Foundation.NSData
import platform.Foundation.NSCachesDirectory
import platform.Foundation.NSFileManager
import platform.Foundation.NSSearchPathForDirectoriesInDomains
import platform.Foundation.NSString
import platform.Foundation.NSUTF8StringEncoding
import platform.Foundation.NSUserDomainMask
import platform.Foundation.create
import platform.Foundation.writeToFile

/** The headers each host asks for, shared by browsing and the player. */
internal object IosPlayHeaders {
    private val byHost = HashMap<String, Map<String, String>>()

    fun register(url: String, headers: Map<String, String>) {
        if (headers.isEmpty()) return
        val host = urlHost(url) ?: return
        byHost[host] = headers
    }

    /** As [com.rosenii.player.player.PlayerItem.headers] lines. */
    fun forUrl(url: String): List<String> {
        val host = urlHost(url) ?: return emptyList()
        val merged = LinkedHashMap<String, String>()
        merged.putAll(ConfigHeaders.headersForHost(host))
        byHost[host]?.let(merged::putAll)
        return merged.map { (name, value) -> "$name: $value" }
    }
}

/**
 * The shared VOD / IPTV sources on iOS. There are no spider jars, so type 3 sites are reported as unsupported;
 * web pages are sniffed by [IosWebSniffer].
 */
internal object IosSourcePlatform : SourcePlatform {
    override val http: SourceHttp = IosSourceHttp
    override val sniffer: PageSniffer = IosWebSniffer

    override fun registerHeaders(url: String, headers: Map<String, String>) = IosPlayHeaders.register(url, headers)

    override fun registerLiveHeaders(urls: List<String>, headers: Map<String, String>) =
        urls.forEach { IosPlayHeaders.register(it, headers) }

    override fun onPlayAnswer(playUrl: String, answer: String) =
        com.rosenii.player.player.DanmakuRegistry.registerFromAnswer(playUrl, answer)
}

private object IosSourceHttp : SourceHttp {
    private suspend fun request(url: String, headers: Map<String, String>, timeoutMs: Long = 0L): IosHttpResponse = try {
        // The site's `timeout` raises the limit, never lowers it.
        iosHttp(url, headers = headers, timeoutSeconds = maxOf(20.0, timeoutMs / 1000.0))
    } catch (e: CancellationException) {
        throw e
    } catch (e: IllegalArgumentException) {
        throw RemoteException(RemoteException.Reason.InvalidAddress, e.message, e)
    } catch (e: Exception) {
        throw RemoteException(RemoteException.Reason.Network, e.message, e)
    }

    override suspend fun text(url: String, headers: Map<String, String>, timeoutMs: Long, maxBytes: Long): String {
        val response = request(url, headers, timeoutMs)
        if (response.status !in 200..299) {
            throw RemoteException(
                when (response.status) {
                    401 -> RemoteException.Reason.Unauthorized
                    403 -> RemoteException.Reason.Forbidden
                    404 -> RemoteException.Reason.NotFound
                    else -> RemoteException.Reason.Server
                },
                "HTTP ${response.status}",
            )
        }
        if (maxBytes > 0L && (response.data?.length?.toLong() ?: 0L) > maxBytes) {
            throw RemoteException(RemoteException.Reason.InvalidResponse)
        }
        return response.text
    }

    override suspend fun bytes(url: String, headers: Map<String, String>): ByteArray? = try {
        val response = request(url, headers)
        response.data?.takeIf { response.status in 200..299 }?.toByteArray()
    } catch (e: CancellationException) {
        throw e
    } catch (_: Exception) {
        null
    }

    /** A server that ignores Range keeps sending; the caller's own time limit cancels the request then. */
    override suspend fun peek(url: String, headers: Map<String, String>, length: Int): HttpPeek {
        val response = request(url, headers + ("Range" to "bytes=0-${length - 1}"))
        return HttpPeek(response.status, response.contentType, response.text.take(length))
    }
}

/** Disk storage of the Emby browse pages: one JSON file per source/page under Caches/emby_pages. */
private object IosBrowseDisk {
    private val fm get() = NSFileManager.defaultManager
    private val root: String by lazy {
        val base = NSSearchPathForDirectoriesInDomains(NSCachesDirectory, NSUserDomainMask, true)
            .firstOrNull() as? String ?: ""
        val dir = "$base/emby_pages"
        fm.createDirectoryAtPath(dir, withIntermediateDirectories = true, attributes = null, error = null)
        dir
    }

    private fun keyName(value: String): String = value.hashCode().toUInt().toString(16)

    private fun sourceDir(source: String): String = "$root/${keyName(source)}"

    private fun path(source: String, page: String): String = "${sourceDir(source)}/${keyName(page)}.json"

    fun read(source: String, page: String): String? = runCatching {
        NSString.create(contentsOfFile = path(source, page), encoding = NSUTF8StringEncoding, error = null)?.toString()
    }.getOrNull()

    fun write(source: String, page: String, text: String) {
        runCatching {
            val dir = sourceDir(source)
            fm.createDirectoryAtPath(dir, withIntermediateDirectories = true, attributes = null, error = null)
            (text as NSString).writeToFile(path(source, page), atomically = true, encoding = NSUTF8StringEncoding, error = null)
        }
    }

    fun clear(source: String) {
        runCatching { fm.removeItemAtPath(sourceDir(source), error = null) }
    }
}

/** The browse pages' cache: memory for the open session, disk so the last pages survive a restart. */
private object IosBrowseCache : BrowseCache {
    private val items = HashMap<String, EmbyItem>()
    private val homes = HashMap<String, EmbyHome>()
    private val children = HashMap<String, List<EmbyItem>>()
    private val details = HashMap<String, EmbyDetail>()

    private fun key(source: String, id: String) = "$source\n$id"

    override suspend fun loadItem(source: String, id: String): EmbyItem? {
        items[key(source, id)]?.let { return it }
        IosBrowseDisk.read(source, "item:$id")?.let(EmbyCacheCodec::decodeItem)?.let {
            items[key(source, id)] = it
            return it
        }
        return loadDetail(source, id)?.item ?: loadHome(source)?.let { home ->
            home.libraries.firstOrNull { it.id == id }
                ?: home.sections.firstOrNull { it.library.id == id }?.library
        }
    }
    override suspend fun saveItem(source: String, item: EmbyItem) = rememberItem(source, item)
    override fun rememberItem(source: String, item: EmbyItem) {
        items[key(source, item.id)] = item
        IosBrowseDisk.write(source, "item:${item.id}", EmbyCacheCodec.encodeItem(item))
    }

    override suspend fun loadHome(source: String): EmbyHome? {
        homes[source]?.let { return it }
        return IosBrowseDisk.read(source, "home")?.let(EmbyCacheCodec::decodeHome)?.also { homes[source] = it }
    }
    override suspend fun saveHome(source: String, home: EmbyHome) {
        homes[source] = home
        IosBrowseDisk.write(source, "home", EmbyCacheCodec.encodeHome(home))
    }

    override suspend fun loadChildren(source: String, parentId: String): List<EmbyItem>? {
        children[key(source, parentId)]?.let { return it }
        return IosBrowseDisk.read(source, "children:$parentId")?.let(EmbyCacheCodec::decodeChildren)?.also {
            children[key(source, parentId)] = it
        }
    }
    override suspend fun saveChildren(source: String, parentId: String, items: List<EmbyItem>) {
        children[key(source, parentId)] = items
        IosBrowseDisk.write(source, "children:$parentId", EmbyCacheCodec.encodeChildren(items))
    }

    override suspend fun loadDetail(source: String, id: String): EmbyDetail? {
        details[key(source, id)]?.let { return it }
        return IosBrowseDisk.read(source, "detail:$id")?.let(EmbyCacheCodec::decodeDetail)?.also {
            details[key(source, id)] = it
        }
    }
    override suspend fun saveDetail(source: String, detail: EmbyDetail) {
        details[key(source, detail.item.id)] = detail
        IosBrowseDisk.write(source, "detail:${detail.item.id}", EmbyCacheCodec.encodeDetail(detail))
    }

    override suspend fun clearPages(source: String) {
        // A refresh also picks the big cover again, as on Android.
        EmbyFeaturedPick.clear(source)
        homes.remove(source)
        val prefix = "$source\n"
        children.keys.removeAll { it.startsWith(prefix) }
        details.keys.removeAll { it.startsWith(prefix) }
        items.keys.removeAll { it.startsWith(prefix) }
        IosBrowseDisk.clear(source)
    }
}

internal class IosBrowseHost(private val state: IosAppState) : BrowseHost {
    override val cache: BrowseCache = IosBrowseCache

    override fun toast(message: String) {
        state.toast = IosToast(message)
    }

    @Composable
    override fun StatusBarIcons(darkBackground: Boolean) = Unit
}
