package com.rosenii.player.network

import okhttp3.Authenticator
import okhttp3.Credentials
import okhttp3.HttpUrl
import okhttp3.Interceptor
import okhttp3.Request
import okhttp3.Response
import okhttp3.Route
import java.security.SecureRandom
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger

/**
 * HTTP authentication for network sources: Basic and Digest (the scheme choice and the Digest header are shared
 * with iOS, see [HttpAuth] in commonMain).
 *
 * Both browsing (WebDAV) and playback (ExoPlayer's OkHttp data source) use the same OkHttp client,
 * so they share this. The scheme is learned from the server's 401 challenge and remembered per
 * server and user, so later requests are authenticated straight away. Credentials are only ever
 * sent to URLs that belong to a configured source, never to the hosts a redirect leads to.
 */
object SourceAuth {
    private sealed interface Learned
    private data object LearnedBasic : Learned
    private class LearnedDigest(val challenge: DigestChallenge) : Learned {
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
                is LearnedDigest -> digestHeader(known, credentials, request)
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
            val challenges = response.challenges().map { challenge ->
                AuthChallenge(
                    challenge.scheme,
                    challenge.authParams.entries.mapNotNull { (key, value) -> key?.let { it.lowercase() to value } }.toMap(),
                )
            }
            val sent = request.header("Authorization").orEmpty()
            val header = when (val choice = HttpAuth.choose(challenges, request.url.isHttps, sent) ?: return null) {
                AuthChoice.Basic -> {
                    learned[sessionKey(request.url, credentials)] = LearnedBasic
                    basicHeader(credentials)
                }

                is AuthChoice.Digest -> {
                    val digest = LearnedDigest(choice.challenge)
                    learned[sessionKey(request.url, credentials)] = digest
                    digestHeader(digest, credentials, request)
                }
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

    private fun digestHeader(known: LearnedDigest, credentials: SourceCredentials, request: Request): String {
        val uri = request.url.encodedPath + (request.url.encodedQuery?.let { "?$it" } ?: "")
        val cnonce = ByteArray(8).also(random::nextBytes).joinToString("") { "%02x".format(it) }
        return known.challenge.authorization(credentials, request.method, uri, cnonce, known.nonceCount.incrementAndGet())
    }
}
