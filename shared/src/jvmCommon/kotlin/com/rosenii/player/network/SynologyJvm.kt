package com.rosenii.player.network

import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.IOException
import java.net.Inet4Address
import java.net.InetSocketAddress
import java.net.NetworkInterface
import java.net.Socket

actual fun synologyHttp(certSha256: String): SynologyHttp = object : SynologyHttp {
    private val client = HttpClients.forPin(certSha256)

    override suspend fun get(url: String): String = send(Request.Builder().url(url))

    override suspend fun post(url: String, form: String): String = send(
        Request.Builder().url(url).post(form.toRequestBody("application/x-www-form-urlencoded".toMediaType())),
    )

    private suspend fun send(request: Request.Builder): String = try {
        client.newCall(request.build()).fetch { response ->
            if (!response.isSuccessful) throw RemoteException(RemoteException.Reason.Server, "HTTP ${response.code}")
            response.body?.string().orEmpty()
        }
    } catch (e: IOException) {
        if (e.isCertificateProblem()) throw RemoteException(RemoteException.Reason.Certificate, e.message, e)
        throw RemoteException(RemoteException.Reason.Network, e.message, e)
    } catch (e: IllegalArgumentException) {
        throw RemoteException(RemoteException.Reason.InvalidAddress, e.message, e)
    }
}

actual fun localIpv4Addresses(): List<String> = runCatching {
    NetworkInterface.getNetworkInterfaces().toList()
        // Mobile data, VPN tunnels and the like are no place to look for a NAS.
        .filter { it.isUp && !it.isLoopback && !it.isPointToPoint && !it.name.startsWith("rmnet") }
        .sortedBy { if (it.name.startsWith("wlan") || it.name.startsWith("eth")) 0 else 1 }
        .flatMap { it.inetAddresses.toList() }
        .filter { it is Inet4Address && it.isSiteLocalAddress }
        .mapNotNull { it.hostAddress }
}.getOrDefault(emptyList())

actual fun tcpPortOpen(host: String, port: Int, timeoutMs: Int): Boolean = try {
    Socket().use { it.connect(InetSocketAddress(host, port), timeoutMs) }
    true
} catch (_: IOException) {
    false
}

/** A Synology source for Android and Windows. */
class SynologyProvider(private val source: NetworkSource) : RemoteProvider {
    private val browser = SynologyBrowser(source)

    override suspend fun list(path: String): List<RemoteEntry> = browser.list(path)

    override suspend fun checkConnection() = browser.checkConnection()

    override fun immediatePlaybackUrl(entry: RemoteEntry): String? = browser.immediatePlaybackUrl(entry)

    override fun submitSecret(reason: RemoteException.Reason, secret: String, path: String) =
        browser.submitSecret(reason, secret, path)

    override suspend fun inspectCertificate(): ServerCertificate? {
        val url = java.net.URI(normalizeSynologyAddress(source.address))
        if (url.scheme != "https") return null
        return fetchServerCertificate(url.host, if (url.port == -1) 443 else url.port)
    }
}
