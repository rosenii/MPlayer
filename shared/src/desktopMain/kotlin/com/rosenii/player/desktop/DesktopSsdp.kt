package com.rosenii.player.desktop

import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.Inet4Address
import java.net.InetSocketAddress
import java.net.MulticastSocket
import java.net.NetworkInterface
import java.net.SocketTimeoutException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext

private val SSDP_TARGET = InetSocketAddress("239.255.255.250", 1900)

private fun searchMessage(): ByteArray = (
    "M-SEARCH * HTTP/1.1\r\n" +
        "HOST: 239.255.255.250:1900\r\n" +
        "MAN: \"ssdp:discover\"\r\n" +
        "MX: 2\r\n" +
        "ST: urn:schemas-upnp-org:service:AVTransport:1\r\n\r\n"
    ).toByteArray()

/**
 * The IPv4 address of every network that is up. A PC often has several (Ethernet, Wi-Fi, VPN, virtual machines), and
 * a multicast search only leaves through the one its socket is bound to.
 */
private fun localAddresses(): List<Pair<NetworkInterface, Inet4Address>> = runCatching {
    NetworkInterface.getNetworkInterfaces().toList()
        .filter { it.isUp && !it.isLoopback && it.supportsMulticast() }
        .flatMap { network ->
            network.inetAddresses.toList().filterIsInstance<Inet4Address>().map { network to it }
        }
}.getOrDefault(emptyList())

private fun openSockets(): List<DatagramSocket> = localAddresses().mapNotNull { (network, address) ->
    runCatching {
        MulticastSocket(null as java.net.SocketAddress?).apply {
            reuseAddress = true
            bind(InetSocketAddress(address, 0))
            networkInterface = network
            timeToLive = 4
        }
    }.getOrNull()
}.ifEmpty { listOf(DatagramSocket()) }

/**
 * Asks the local networks for DLNA renderers for [durationMs]; [onLocation] is called once for every device
 * description address. Cancelling the caller ends the search early.
 */
internal suspend fun searchRenderers(
    durationMs: Long = 5_000L,
    target: InetSocketAddress = SSDP_TARGET,
    sockets: () -> List<DatagramSocket> = ::openSockets,
    onLocation: suspend (String) -> Unit,
) = withContext(Dispatchers.IO) {
    val open = sockets()
    try {
        val message = searchMessage()
        fun send() = open.forEach { runCatching { it.send(DatagramPacket(message, message.size, target)) } }
        open.forEach { it.soTimeout = (300 / open.size).coerceAtLeast(20) }
        val seen = HashSet<String>()
        val buffer = ByteArray(4096)
        val start = System.nanoTime()
        fun elapsed() = (System.nanoTime() - start) / 1_000_000
        var sent = 0
        while (elapsed() < durationMs) {
            currentCoroutineContext().ensureActive()
            // UDP is easily lost: the search goes out three times.
            if (sent < 3 && elapsed() >= sent * 1_000L) {
                send()
                sent++
            }
            for (socket in open) {
                val packet = DatagramPacket(buffer, buffer.size)
                try {
                    socket.receive(packet)
                } catch (_: SocketTimeoutException) {
                    continue
                } catch (_: java.io.IOException) {
                    // An adapter that went away, or a Windows "port unreachable" from an earlier send.
                    continue
                }
                val location = ssdpLocation(String(packet.data, 0, packet.length, Charsets.UTF_8)) ?: continue
                if (seen.add(location)) onLocation(location)
            }
        }
    } finally {
        open.forEach { runCatching { it.close() } }
    }
}

internal fun ssdpLocation(response: String): String? = response.lineSequence()
    .firstOrNull { it.startsWith("LOCATION:", ignoreCase = true) }
    ?.substringAfter(':')?.trim()
    ?.takeIf { it.startsWith("http://", true) || it.startsWith("https://", true) }
