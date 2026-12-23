@file:OptIn(ExperimentalForeignApi::class, BetaInteropApi::class)

package com.rosenii.player

import com.rosenii.player.network.EmbyFeaturedPick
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

/** The headers each host asks for, shared by browsing and the player. */
internal object IosPlayHeaders {
    private val byHost = HashMap<String, Map<String, String>>()

    fun register(url: String, headers: Map<String, String>) {
        if (headers.isEmpty()) return
        val host = urlHost(url) ?: return
        byHost[host] = headers
    }

    /** As [com.rosenii.player.player.PlayerItem.headers] lines. */
    fun forUrl(url: String): List<String> =
        urlHost(url)?.let { byHost[it] }?.map { (name, value) -> "$name: $value" }.orEmpty()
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

private fun NSData.toByteArray(): ByteArray {
    val size = length.toInt()
    val result = ByteArray(size)
    if (size > 0) {
        val source = bytes ?: return result
        source.reinterpret<ByteVar>().readBytes(size).copyInto(result)
    }
    return result
}

/** The browse pages' cache: kept in memory while the app runs. */
private object IosBrowseCache : BrowseCache {
    private val items = HashMap<String, EmbyItem>()
    private val homes = HashMap<String, EmbyHome>()
    private val children = HashMap<String, List<EmbyItem>>()
    private val details = HashMap<String, EmbyDetail>()

    private fun key(source: String, id: String) = "$source\n$id"

    override suspend fun loadItem(source: String, id: String) = items[key(source, id)]
    override suspend fun saveItem(source: String, item: EmbyItem) = rememberItem(source, item)
    override fun rememberItem(source: String, item: EmbyItem) {
        items[key(source, item.id)] = item
    }

    override suspend fun loadHome(source: String) = homes[source]
    override suspend fun saveHome(source: String, home: EmbyHome) {
        homes[source] = home
    }

    override suspend fun loadChildren(source: String, parentId: String) = children[key(source, parentId)]
    override suspend fun saveChildren(source: String, parentId: String, items: List<EmbyItem>) {
        children[key(source, parentId)] = items
    }

    override suspend fun loadDetail(source: String, id: String) = details[key(source, id)]
    override suspend fun saveDetail(source: String, detail: EmbyDetail) {
        details[key(source, detail.item.id)] = detail
    }

    override suspend fun clearPages(source: String) {
        // A refresh also picks the big cover again, as on Android.
        EmbyFeaturedPick.clear(source)
        homes.remove(source)
        val prefix = "$source\n"
        children.keys.removeAll { it.startsWith(prefix) }
        details.keys.removeAll { it.startsWith(prefix) }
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
