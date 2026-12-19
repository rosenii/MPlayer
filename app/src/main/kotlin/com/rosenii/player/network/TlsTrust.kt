package com.rosenii.player.network

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.Call
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.IOException
import java.net.InetSocketAddress
import java.net.Socket
import java.security.KeyStore
import java.security.MessageDigest
import java.security.cert.CertPathValidatorException
import java.security.cert.CertificateException
import java.security.cert.X509Certificate
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicReference
import javax.net.ssl.HostnameVerifier
import javax.net.ssl.SSLContext
import javax.net.ssl.SSLPeerUnverifiedException
import javax.net.ssl.SSLSession
import javax.net.ssl.SSLSocket
import javax.net.ssl.TrustManager
import javax.net.ssl.TrustManagerFactory
import javax.net.ssl.X509TrustManager

/** SHA-256 fingerprints of certificates, as upper-case hex without separators. */
object CertFingerprint {
    fun sha256(cert: X509Certificate): String =
        MessageDigest.getInstance("SHA-256").digest(cert.encoded).joinToString("") { "%02X".format(it) }

    /** Strips separators and case, so "ab:cd" and "ABCD" compare equal. */
    fun normalize(text: String): String = text.filter { it.isLetterOrDigit() }.uppercase()

    /** "AB:CD:EF…" for display. */
    fun pretty(hex: String): String = normalize(hex).chunked(2).joinToString(":")
}

/** What the server presented during the TLS handshake, shown to the user before they trust it. */
data class ServerCertificate(
    /** SHA-256 fingerprint, upper-case hex without separators. */
    val sha256: String,
    val subject: String,
    val issuer: String,
    val notAfterMs: Long,
    val selfSigned: Boolean,
)

/**
 * OkHttp clients for network sources. A source the user chose to trust gets a client that, besides
 * the normal system trust store, accepts exactly one certificate: the one whose SHA-256 fingerprint
 * was pinned. Nothing else is relaxed, so this is not "trust everything": a different certificate
 * (for example from a man-in-the-middle) still fails.
 */
object HttpClients {
    private val base: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(30, TimeUnit.SECONDS)
            // The subscription's `doh` list (system DNS when it has none or none answers).
            .dns(ConfigDns)
            // Cookies a site sets (some VOD hosts refuse a request without their session cookie), replayed per host.
            .cookieJar(SessionCookies)
            .addInterceptor(SessionCookies.retryChallenge)
            // Headers a VOD site asked for (Referer, User-Agent, …); shared by browsing and playback.
            .addInterceptor(PlayHeaders.interceptor)
            // The subscription's `ads` / `rules`: ad segments are cut out of HLS playlists.
            .addInterceptor(M3u8AdFilter.interceptor)
            // Basic/Digest authentication for configured sources; shared by derived (pinned) clients.
            .addInterceptor(SourceAuth.interceptor)
            .addInterceptor(NetworkAuthRegistry.embyTokenInterceptor)
            .authenticator(SourceAuth.authenticator)
            .build()
    }

    private val pinned = ConcurrentHashMap<String, OkHttpClient>()

    /** The client for a source with the given pinned fingerprint; blank means the plain client. */
    fun forPin(pin: String): OkHttpClient {
        val fingerprint = CertFingerprint.normalize(pin)
        if (fingerprint.isEmpty()) return base
        return pinned.getOrPut(fingerprint) {
            val trustManager = PinnedTrustManager(fingerprint)
            val context = SSLContext.getInstance("TLS").apply { init(null, arrayOf<TrustManager>(trustManager), null) }
            // newBuilder() shares the connection pool and dispatcher with the base client.
            base.newBuilder()
                .sslSocketFactory(context.socketFactory, trustManager)
                .hostnameVerifier(PinnedHostnameVerifier(fingerprint, base.hostnameVerifier))
                .build()
        }
    }
}

/**
 * Picks the client per request, so ExoPlayer (through OkHttpDataSource) trusts the same
 * certificates as the file browser. Requests to hosts of sources without a pin use the plain client.
 */
object SourceCallFactory : Call.Factory {
    override fun newCall(request: Request): Call =
        HttpClients.forPin(NetworkAuthRegistry.trustedCertFor(request.url)).newCall(request)
}

private fun platformTrustManager(): X509TrustManager {
    val factory = TrustManagerFactory.getInstance(TrustManagerFactory.getDefaultAlgorithm())
    factory.init(null as KeyStore?)
    return factory.trustManagers.filterIsInstance<X509TrustManager>().first()
}

/** The system trust store first; only if that rejects the chain is the pinned leaf certificate accepted. */
internal class PinnedTrustManager(private val pin: String) : X509TrustManager {
    private val delegate = platformTrustManager()

    override fun checkClientTrusted(chain: Array<X509Certificate>, authType: String) =
        delegate.checkClientTrusted(chain, authType)

    override fun checkServerTrusted(chain: Array<X509Certificate>, authType: String) {
        try {
            delegate.checkServerTrusted(chain, authType)
        } catch (e: CertificateException) {
            val leaf = chain.firstOrNull() ?: throw e
            if (CertFingerprint.sha256(leaf) != pin) throw e
        }
    }

    override fun getAcceptedIssuers(): Array<X509Certificate> = delegate.acceptedIssuers
}

/** NAS certificates rarely match the address they are reached by (often a bare IP), so the pin also covers the host name. */
internal class PinnedHostnameVerifier(
    private val pin: String,
    private val fallback: HostnameVerifier,
) : HostnameVerifier {
    override fun verify(hostname: String, session: SSLSession): Boolean {
        val leaf = runCatching { session.peerCertificates.firstOrNull() as? X509Certificate }.getOrNull()
        if (leaf != null && CertFingerprint.sha256(leaf) == pin) return true
        return fallback.verify(hostname, session)
    }
}

/** True when this failure is about the server certificate (untrusted, expired, wrong host) rather than the network. */
fun Throwable.isCertificateProblem(): Boolean {
    var current: Throwable? = this
    var depth = 0
    while (current != null && depth++ < 8) {
        if (current is CertificateException ||
            current is CertPathValidatorException ||
            current is SSLPeerUnverifiedException
        ) {
            return true
        }
        current = current.cause
    }
    return false
}

/**
 * Reads the certificate a server presents, so the user can compare its fingerprint before trusting it.
 * Only the TLS handshake is performed (nothing is sent over it), so no credentials are exposed to an
 * untrusted server. The certificate is not validated here: validation is exactly what the user decides.
 *
 * [prepare] runs on the connected plain socket before the handshake, for protocols that upgrade to TLS
 * in-band (FTP's `AUTH TLS`).
 */
suspend fun fetchServerCertificate(
    host: String,
    port: Int,
    prepare: ((Socket) -> Unit)? = null,
): ServerCertificate = withContext(Dispatchers.IO) {
    val captured = AtomicReference<Array<X509Certificate>?>(null)
    val recorder = object : X509TrustManager {
        override fun checkClientTrusted(chain: Array<X509Certificate>, authType: String) = Unit
        override fun checkServerTrusted(chain: Array<X509Certificate>, authType: String) {
            captured.set(chain)
        }

        override fun getAcceptedIssuers(): Array<X509Certificate> = emptyArray()
    }
    val context = SSLContext.getInstance("TLS").apply { init(null, arrayOf<TrustManager>(recorder), null) }
    Socket().use { plain ->
        plain.connect(InetSocketAddress(host, port), 10_000)
        plain.soTimeout = 10_000
        prepare?.invoke(plain)
        (context.socketFactory.createSocket(plain, host, port, true) as SSLSocket).use { it.startHandshake() }
    }
    val leaf = captured.get()?.firstOrNull() ?: throw IOException("No certificate presented")
    ServerCertificate(
        sha256 = CertFingerprint.sha256(leaf),
        subject = leaf.subjectX500Principal.name,
        issuer = leaf.issuerX500Principal.name,
        notAfterMs = leaf.notAfter.time,
        selfSigned = leaf.subjectX500Principal == leaf.issuerX500Principal,
    )
}
