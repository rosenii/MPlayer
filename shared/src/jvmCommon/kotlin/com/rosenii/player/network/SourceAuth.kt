package com.rosenii.player.network

import okhttp3.Authenticator
import okhttp3.Challenge
import okhttp3.Credentials
import okhttp3.HttpUrl
import okhttp3.Interceptor
import okhttp3.Request
import okhttp3.Response
import okhttp3.Route
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger

/** Username and password of a configured source, looked up by request URL. */
class SourceCredentials(val username: String, val password: String)

/**
 * HTTP authentication for network sources: Basic and Digest (RFC 7616 / 2617: MD5, MD5-sess, SHA-256,
 * SHA-256-sess, with qop=auth or the legacy form without qop).
 *
 * Both browsing (WebDAV) and playback (ExoPlayer's OkHttp data source) use the same OkHttp client,
 * so they share this. The scheme is learned from the server's 401 challenge and remembered per
 * server and user, so later requests are authenticated straight away. Credentials are only ever
 * sent to URLs that belong to a configured source, never to the hosts a redirect leads to.
 */
object SourceAuth {
    private sealed interface Learned
    private data object LearnedBasic : Learned
    private class LearnedDigest(val challenge: DigestChallenge) : Learned

    private class DigestChallenge(
        val realm: String,
        val nonce: String,
        val opaque: String?,
        /** The algorithm token as the server sent it, echoed back; null when the server sent none. */
        val algorithmToken: String?,
        val hash: String,
        val sessionVariant: Boolean,
        val qopAuth: Boolean,
        val stale: Boolean,
    ) {
        /** Number of requests made with this nonce (the `nc` value). */
        val nonceCount = AtomicInteger(0)
    }

    private val learned = ConcurrentHashMap<String, Learned>()
    private val random = SecureRandom()

    private fun sessionKey(url: HttpUrl, credentials: SourceCredentials) =
        "${url.scheme}://${url.host}:${url.port}|${credentials.username}"

    /** Adds the Authorization header up front once the scheme is known, so most requests need no 401 round trip. */
    val interceptor: Interceptor = object : Interceptor {
        override fun intercept(chain: Interceptor.Chain): Response {
            val request = chain.request()
            if (request.header("Authorization") != null) return chain.proceed(request)
            val credentials = NetworkAuthRegistry.credentialsFor(request.url) ?: return chain.proceed(request)
            val header = when (val known = learned[sessionKey(request.url, credentials)]) {
                is LearnedBasic -> basicHeader(credentials)
                is LearnedDigest -> digestHeader(known.challenge, credentials, request)
                // Unknown server: over TLS Basic is safe and works with most servers; over plain http nothing
                // is sent until the server's challenge says whether it wants Basic or Digest, so a
                // Digest-only server never receives the password in the clear.
                null -> if (request.url.isHttps) basicHeader(credentials) else null
            } ?: return chain.proceed(request)
            return chain.proceed(request.newBuilder().header("Authorization", header).build())
        }
    }

    /** Answers a 401 by picking a scheme from the server's challenges. */
    val authenticator: Authenticator = object : Authenticator {
        override fun authenticate(route: Route?, response: Response): Request? {
            if (responseCount(response) >= 3) return null
            val request = response.request
            val credentials = NetworkAuthRegistry.credentialsFor(request.url) ?: return null
            val challenges = response.challenges()
            val sent = request.header("Authorization").orEmpty()

            val basicOffered = challenges.any { it.scheme.equals("Basic", ignoreCase = true) }
            val digest = challenges
                .filter { it.scheme.equals("Digest", ignoreCase = true) }
                .mapNotNull(::parseDigest)
                .maxByOrNull { if (it.hash == "SHA-256") 1 else 0 }

            // Over TLS prefer Basic when offered (simplest, fewest server quirks); otherwise prefer Digest.
            val useBasic = basicOffered && (request.url.isHttps || digest == null)
            val header = when {
                useBasic -> {
                    // Already sent Basic and still rejected: the credentials are wrong.
                    if (sent.startsWith("Basic ", ignoreCase = true)) return null
                    learned[sessionKey(request.url, credentials)] = LearnedBasic
                    basicHeader(credentials)
                }

                digest != null -> {
                    // Already sent Digest and rejected for a reason other than an expired nonce: wrong credentials.
                    if (sent.startsWith("Digest ", ignoreCase = true) && !digest.stale) return null
                    learned[sessionKey(request.url, credentials)] = LearnedDigest(digest)
                    digestHeader(digest, credentials, request)
                }

                else -> return null
            }
            return request.newBuilder().header("Authorization", header).build()
        }
    }

    private fun responseCount(response: Response): Int {
        var count = 1
        var prior = response.priorResponse
        while (prior != null) {
            count++
            prior = prior.priorResponse
        }
        return count
    }

    private fun basicHeader(credentials: SourceCredentials): String =
        Credentials.basic(credentials.username, credentials.password, Charsets.UTF_8)

    private fun parseDigest(challenge: Challenge): DigestChallenge? {
        val params = challenge.authParams
        val realm = params["realm"] ?: return null
        val nonce = params["nonce"] ?: return null
        val algorithmToken = params["algorithm"]
        val algorithm = (algorithmToken ?: "MD5").uppercase()
        val hash = when (algorithm.removeSuffix("-SESS")) {
            "MD5" -> "MD5"
            "SHA-256" -> "SHA-256"
            else -> return null
        }
        val qops = params["qop"]?.split(',')?.map { it.trim().lowercase() }.orEmpty()
        // auth-int would need a hash of the request body; only qop=auth (or no qop at all) is supported.
        if (qops.isNotEmpty() && "auth" !in qops) return null
        return DigestChallenge(
            realm = realm,
            nonce = nonce,
            opaque = params["opaque"],
            algorithmToken = algorithmToken,
            hash = hash,
            sessionVariant = algorithm.endsWith("-SESS"),
            qopAuth = qops.isNotEmpty(),
            stale = params["stale"].equals("true", ignoreCase = true),
        )
    }

    private fun digestHeader(c: DigestChallenge, credentials: SourceCredentials, request: Request): String {
        val uri = request.url.encodedPath + (request.url.encodedQuery?.let { "?$it" } ?: "")
        val cnonce = ByteArray(8).also(random::nextBytes).joinToString("") { "%02x".format(it) }
        val nc = "%08x".format(c.nonceCount.incrementAndGet())

        var ha1 = hash(c.hash, "${credentials.username}:${c.realm}:${credentials.password}")
        if (c.sessionVariant) ha1 = hash(c.hash, "$ha1:${c.nonce}:$cnonce")
        val ha2 = hash(c.hash, "${request.method}:$uri")
        val response = if (c.qopAuth) {
            hash(c.hash, "$ha1:${c.nonce}:$nc:$cnonce:auth:$ha2")
        } else {
            hash(c.hash, "$ha1:${c.nonce}:$ha2")
        }

        return buildString {
            append("Digest username=").append(quote(credentials.username))
            append(", realm=").append(quote(c.realm))
            append(", nonce=").append(quote(c.nonce))
            append(", uri=").append(quote(uri))
            append(", response=").append(quote(response))
            c.algorithmToken?.let { append(", algorithm=").append(it) }
            if (c.qopAuth) append(", qop=auth, nc=").append(nc).append(", cnonce=").append(quote(cnonce))
            c.opaque?.let { append(", opaque=").append(quote(it)) }
        }
    }

    private fun hash(algorithm: String, text: String): String =
        MessageDigest.getInstance(algorithm).digest(text.toByteArray(Charsets.UTF_8))
            .joinToString("") { "%02x".format(it) }

    private fun quote(value: String): String = "\"" + value.replace("\\", "\\\\").replace("\"", "\\\"") + "\""
}
