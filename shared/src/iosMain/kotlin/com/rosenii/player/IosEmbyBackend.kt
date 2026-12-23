@file:OptIn(ExperimentalForeignApi::class)

package com.rosenii.player

import com.rosenii.player.network.EmbyClient
import com.rosenii.player.network.EmbyHttp
import com.rosenii.player.network.EmbyHttpResponse
import com.rosenii.player.network.EmbyItem
import com.rosenii.player.network.EmbySession
import com.rosenii.player.network.RemoteException
import com.rosenii.player.network.ServerCertificate
import com.rosenii.player.network.normalizeEmbyAddress
import kotlinx.cinterop.ByteVar
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.readBytes
import kotlinx.cinterop.reinterpret
import kotlinx.coroutines.CancellationException
import platform.Foundation.*

/** One backend per server, so its sign-in and caches are reused between pages, lists and reports. */
private val Backends = mutableMapOf<IosNetworkSource, IosEmbyBackend>()

internal fun embyBackend(source: IosNetworkSource): IosEmbyBackend = Backends.getOrPut(source) { IosEmbyBackend(source) }

private val IosEmbyHttp = EmbyHttp { url, json, headers ->
    val response = try {
        if (json == null) {
            iosHttp(url, headers = headers)
        } else {
            iosHttp(url, "POST", headers + ("Content-Type" to "application/json"), json)
        }
    } catch (e: CancellationException) {
        throw e
    } catch (e: RemoteException) {
        throw e
    } catch (e: Exception) {
        throw RemoteException(RemoteException.Reason.Network, e.message, e)
    }
    EmbyHttpResponse(response.status, response.text)
}

/** The iOS side of [EmbyClient]: NSURLSession, an image cache on disk, and the token in the stream URL. */
class IosEmbyBackend(private val source: IosNetworkSource) : EmbyClient(
    base = normalizeEmbyAddress(source.address),
    username = source.username,
    password = source.password,
    // The raw address, as before, so cached images stay valid.
    cacheKey = "${source.address.trimEnd('/')}|${source.username}",
    device = "iOS",
    deviceId = "mplayer-ios",
    http = IosEmbyHttp,
) {
    override suspend fun inspectCertificate(): ServerCertificate? = inspectIosCertificate(source.address)

    override val pagedChildren: Boolean get() = true

    /** AVPlayer gets no custom headers here, so the token goes into the address. */
    fun authorizedStreamUrl(id: String, audio: Boolean, session: EmbySession): String =
        streamUrl(id, audio) + "&api_key=" + percentEncode(session.token)

    override fun playUrl(item: EmbyItem, session: EmbySession): String =
        authorizedStreamUrl(item.id, item.mediaType == "Audio" || item.type == "Audio" || item.type == "AudioBook", session)

    /** In Caches, so the system may purge it. The URL carries the image tag, so a changed image gets a new file. */
    private fun cacheFile(url: String): String {
        val root = NSSearchPathForDirectoriesInDomains(NSCachesDirectory, NSUserDomainMask, true).first() as String
        val dir = "$root/emby-images"
        NSFileManager.defaultManager.createDirectoryAtPath(dir, true, null, null)
        val key = "$cacheKey|$url"
        return "$dir/${key.hashCode()}_${key.reversed().hashCode()}"
    }

    private fun NSData.toBytes(): ByteArray? =
        takeIf { it.length.toInt() > 0 }?.bytes?.reinterpret<ByteVar>()?.readBytes(length.toInt())

    override suspend fun imageBytes(url: String): ByteArray? = try {
        val file = cacheFile(url)
        NSData.dataWithContentsOfFile(file)?.toBytes() ?: run {
            val response = iosHttp(url, headers = mapOf("X-Emby-Token" to session().token))
            response.data?.takeIf { response.status in 200..299 }?.let { data ->
                data.toBytes()?.also { data.writeToFile(file, true) }
            }
        }
    } catch (e: CancellationException) {
        throw e
    } catch (_: Exception) {
        null
    }
}
