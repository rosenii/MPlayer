package com.rosenii.player.network

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.withContext
import kotlin.coroutines.cancellation.CancellationException

/** A service found on the local network, ready to be added as a source. */
data class NasDevice(val host: String, val type: NetworkSourceType, val address: String)

/** This device's private IPv4 addresses; empty when it is on no local network. */
expect fun localIpv4Addresses(): List<String>

/** Whether a TCP connection to [host]:[port] opens within [timeoutMs]. Blocking. */
expect fun tcpPortOpen(host: String, port: Int, timeoutMs: Int): Boolean

private const val DSM_HTTP = 5000
private const val DSM_HTTPS = 5001
private const val PARALLEL = 48
private const val CONNECT_TIMEOUT_MS = 700

/** The other hosts of the /24 networks of [own] addresses (at most two networks). */
internal fun scanTargets(own: List<String>): List<String> = own
    .map { it.substringBeforeLast('.') }.distinct().take(2)
    .flatMap { prefix -> (1..254).map { "$prefix.$it" } }
    .filterNot { it in own }

/**
 * Looks through the local network for Synology DSM and for SMB, WebDAV and FTP servers. [found] is called for
 * each as soon as it answers.
 */
suspend fun discoverNas(own: List<String>, found: (NasDevice) -> Unit) {
    val permits = Semaphore(PARALLEL)
    coroutineScope {
        for (host in scanTargets(own)) {
            launch {
                suspend fun open(port: Int) = permits.withPermit {
                    withContext(Dispatchers.IO) { tcpPortOpen(host, port, CONNECT_TIMEOUT_MS) }
                }
                if (open(DSM_HTTP)) {
                    synologyAt(host, open(DSM_HTTPS))?.let(found)
                }
                if (open(445)) found(NasDevice(host, NetworkSourceType.Smb, "smb://$host/"))
                if (open(5005)) found(NasDevice(host, NetworkSourceType.WebDav, "http://$host:5005"))
                if (open(21)) found(NasDevice(host, NetworkSourceType.Ftp, "ftp://$host"))
            }
        }
    }
}

/** Port 5000 is used by other things too (AirPlay, development servers), so DSM has to say that it is DSM. */
private suspend fun synologyAt(host: String, https: Boolean): NasDevice? = try {
    val info = withTimeoutOrNull(4_000) {
        synologyHttp("").get("http://$host:$DSM_HTTP/webapi/query.cgi?api=SYNO.API.Info&version=1&method=query&query=SYNO.API.Auth")
    }
    if (info != null && "SYNO.API.Auth" in info) {
        NasDevice(host, NetworkSourceType.Synology, "http://$host:$DSM_HTTP")
    } else {
        null
    }
} catch (e: CancellationException) {
    throw e
} catch (e: RemoteException) {
    // DSM set to redirect http to https, with its self-signed certificate.
    if (https && e.reason == RemoteException.Reason.Certificate) {
        NasDevice(host, NetworkSourceType.Synology, "https://$host:$DSM_HTTPS")
    } else {
        null
    }
}
