package com.rosenii.player

import com.rosenii.player.network.ServerCertificate
import com.rosenii.player.network.parseCertificateFields
import com.rosenii.player.library.urlOrigin
import kotlin.io.encoding.Base64
import kotlin.io.encoding.ExperimentalEncodingApi
import kotlinx.coroutines.suspendCancellableCoroutine
import platform.Foundation.NSURLSession

interface CertificateResult {
    fun complete(derBase64: String?, sha256: String?)
}

/** Implemented in Swift (NativeTrust): NSURLSession's server trust challenge. */
interface TlsBridge {
    val session: NSURLSession

    /** "https://host:port" to the accepted SHA-256 fingerprints, separated by spaces. */
    fun setPins(pins: Map<String, String>)

    fun inspect(url: String, result: CertificateResult)
}

internal fun applyCertificatePins(sources: List<IosNetworkSource>) {
    val pins = sources.filter { it.trustedCertSha256.isNotEmpty() }
        .mapNotNull { source -> urlOrigin(source.address)?.let { it to source.trustedCertSha256 } }
        .groupBy({ it.first }, { it.second })
        .mapValues { it.value.joinToString(" ") }
    PlayerEngineBridge.trust?.setPins(pins)
}

/** The certificate an https source presents; null for other addresses or when the handshake gave none. */
@OptIn(ExperimentalEncodingApi::class)
internal suspend fun inspectIosCertificate(address: String): ServerCertificate? {
    val bridge = PlayerEngineBridge.trust ?: return null
    if (!address.startsWith("https://", ignoreCase = true)) return null
    return suspendCancellableCoroutine { continuation ->
        bridge.inspect(
            address,
            object : CertificateResult {
                override fun complete(derBase64: String?, sha256: String?) {
                    val fields = derBase64?.let { parseCertificateFields(Base64.decode(it)) }
                    val certificate = if (fields != null && sha256 != null) {
                        ServerCertificate(sha256, fields.subject, fields.issuer, fields.notAfterMs, fields.selfSigned)
                    } else {
                        null
                    }
                    if (continuation.isActive) continuation.resumeWith(Result.success(certificate))
                }
            },
        )
    }
}
