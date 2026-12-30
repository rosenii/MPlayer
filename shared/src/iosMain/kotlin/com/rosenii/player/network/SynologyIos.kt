@file:OptIn(ExperimentalForeignApi::class)

package com.rosenii.player.network

import com.rosenii.player.iosHttp
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.IntVar
import kotlinx.cinterop.UIntVar
import kotlinx.cinterop.alloc
import kotlinx.cinterop.convert
import kotlinx.cinterop.memScoped
import kotlinx.cinterop.ptr
import kotlinx.cinterop.reinterpret
import kotlinx.cinterop.sizeOf
import kotlinx.cinterop.value
import platform.posix.AF_INET
import platform.posix.F_GETFL
import platform.posix.F_SETFL
import platform.posix.O_NONBLOCK
import platform.posix.POLLOUT
import platform.posix.SOCK_DGRAM
import platform.posix.SOCK_STREAM
import platform.posix.SOL_SOCKET
import platform.posix.SO_ERROR
import platform.posix.close
import platform.posix.connect
import platform.posix.fcntl
import platform.posix.getsockname
import platform.posix.getsockopt
import platform.posix.memset
import platform.posix.poll
import platform.posix.pollfd
import platform.posix.sockaddr
import platform.posix.sockaddr_in
import platform.posix.socket
import kotlin.coroutines.cancellation.CancellationException

actual fun synologyHttp(certSha256: String): SynologyHttp = object : SynologyHttp {
    // Pinned certificates are applied to every request by the app's URL session (see TlsBridge).
    override suspend fun get(url: String): String = send(url, "GET", null)

    override suspend fun post(url: String, form: String): String = send(url, "POST", form)

    private suspend fun send(url: String, method: String, body: String?): String {
        val response = try {
            val headers = if (body == null) emptyMap() else mapOf("Content-Type" to "application/x-www-form-urlencoded")
            iosHttp(url, method, headers, body)
        } catch (e: CancellationException) {
            throw e
        } catch (e: RemoteException) {
            throw e
        } catch (e: Exception) {
            throw RemoteException(RemoteException.Reason.Network, e.message, e)
        }
        if (response.status !in 200..299) throw RemoteException(RemoteException.Reason.Server, "HTTP ${response.status}")
        return response.text
    }
}

/** An IPv4 address as the four bytes in memory order (all iOS devices are little endian). */
private fun packed(host: String): UInt? {
    val parts = host.split('.').mapNotNull { it.toUIntOrNull()?.takeIf { part -> part <= 255u } }
    if (parts.size != 4) return null
    return parts[0] or (parts[1] shl 8) or (parts[2] shl 16) or (parts[3] shl 24)
}

private fun sockaddr_in.fill(address: UInt, port: Int) {
    memset(ptr, 0, sizeOf<sockaddr_in>().convert())
    sin_len = sizeOf<sockaddr_in>().convert()
    sin_family = AF_INET.convert()
    sin_port = (((port and 0xFF) shl 8) or (port shr 8)).toUShort()
    sin_addr.s_addr = address
}

/** The address of the interface that leads to a private network: connecting a UDP socket sends nothing. */
actual fun localIpv4Addresses(): List<String> = listOf("192.168.255.255", "10.255.255.255", "172.31.255.255")
    .mapNotNull { probe ->
        val target = packed(probe) ?: return@mapNotNull null
        val descriptor = socket(AF_INET, SOCK_DGRAM, 0)
        if (descriptor < 0) return@mapNotNull null
        try {
            memScoped {
                val address = alloc<sockaddr_in>()
                address.fill(target, 9)
                val size = alloc<UIntVar>()
                size.value = sizeOf<sockaddr_in>().convert()
                if (connect(descriptor, address.ptr.reinterpret<sockaddr>(), size.value) != 0) return@memScoped null
                if (getsockname(descriptor, address.ptr.reinterpret<sockaddr>(), size.ptr) != 0) return@memScoped null
                val raw = address.sin_addr.s_addr
                val bytes = (0..3).map { ((raw shr (it * 8)) and 0xFFu).toInt() }
                val private = bytes[0] == 10 || bytes[0] == 192 && bytes[1] == 168 ||
                    bytes[0] == 172 && bytes[1] in 16..31
                if (private) bytes.joinToString(".") else null
            }
        } finally {
            close(descriptor)
        }
    }.distinct()

actual fun tcpPortOpen(host: String, port: Int, timeoutMs: Int): Boolean {
    val target = packed(host) ?: return false
    val descriptor = socket(AF_INET, SOCK_STREAM, 0)
    if (descriptor < 0) return false
    try {
        fcntl(descriptor, F_SETFL, fcntl(descriptor, F_GETFL, 0) or O_NONBLOCK)
        return memScoped {
            val address = alloc<sockaddr_in>()
            address.fill(target, port)
            if (connect(descriptor, address.ptr.reinterpret<sockaddr>(), sizeOf<sockaddr_in>().convert()) == 0) {
                return@memScoped true
            }
            val waiting = alloc<pollfd>()
            waiting.fd = descriptor
            waiting.events = POLLOUT.convert()
            waiting.revents = 0
            if (poll(waiting.ptr, 1u, timeoutMs) <= 0) return@memScoped false
            val error = alloc<IntVar>()
            val size = alloc<UIntVar>()
            size.value = sizeOf<IntVar>().convert()
            getsockopt(descriptor, SOL_SOCKET, SO_ERROR, error.ptr, size.ptr) == 0 && error.value == 0
        }
    } finally {
        close(descriptor)
    }
}
