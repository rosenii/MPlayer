package com.rosenii.player.network

import kotlin.io.encoding.Base64
import kotlin.io.encoding.ExperimentalEncodingApi

/*
 * HTTP authentication of network sources, shared by Android (OkHttp, see SourceAuth) and iOS (NSURLSession):
 * which scheme answers a server's challenge, and the Digest header itself (RFC 7616 / 2617: MD5, MD5-sess,
 * SHA-256, SHA-256-sess, with qop=auth or the legacy form without qop).
 */

/** Username and password of a configured source. */
class SourceCredentials(val username: String, val password: String)

/** One challenge of a `WWW-Authenticate` header; parameter names are lower case. */
class AuthChallenge(val scheme: String, val params: Map<String, String>)

class DigestChallenge private constructor(
    private val realm: String,
    private val nonce: String,
    private val opaque: String?,
    /** The algorithm token as the server sent it, echoed back; null when the server sent none. */
    private val algorithmToken: String?,
    private val sha256: Boolean,
    private val sessionVariant: Boolean,
    private val qopAuth: Boolean,
    /** The server only rejected an expired nonce: the same password is worth another try. */
    val stale: Boolean,
) {
    /** Which challenge is preferred when a server offers several. */
    val strength: Int get() = if (sha256) 1 else 0

    /**
     * The `Authorization` value for one request. [uri] is the path and query as sent, [cnonce] is random and
     * [nonceCount] counts the requests made with this challenge, starting at 1.
     */
    fun authorization(
        credentials: SourceCredentials,
        method: String,
        uri: String,
        cnonce: String,
        nonceCount: Int,
    ): String {
        fun hash(text: String) = if (sha256) Hashes.sha256Hex(text) else Hashes.md5Hex(text)
        val nc = nonceCount.toString(16).padStart(8, '0')
        var ha1 = hash("${credentials.username}:$realm:${credentials.password}")
        if (sessionVariant) ha1 = hash("$ha1:$nonce:$cnonce")
        val ha2 = hash("$method:$uri")
        val response = if (qopAuth) hash("$ha1:$nonce:$nc:$cnonce:auth:$ha2") else hash("$ha1:$nonce:$ha2")
        return buildString {
            append("Digest username=").append(quote(credentials.username))
            append(", realm=").append(quote(realm))
            append(", nonce=").append(quote(nonce))
            append(", uri=").append(quote(uri))
            append(", response=").append(quote(response))
            algorithmToken?.let { append(", algorithm=").append(it) }
            if (qopAuth) append(", qop=auth, nc=").append(nc).append(", cnonce=").append(quote(cnonce))
            opaque?.let { append(", opaque=").append(quote(it)) }
        }
    }

    private fun quote(value: String): String = "\"" + value.replace("\\", "\\\\").replace("\"", "\\\"") + "\""

    companion object {
        /** Null when the challenge is incomplete or asks for something that is not supported. */
        fun from(params: Map<String, String>): DigestChallenge? {
            val realm = params["realm"] ?: return null
            val nonce = params["nonce"] ?: return null
            val algorithmToken = params["algorithm"]
            val algorithm = (algorithmToken ?: "MD5").uppercase()
            val sha256 = when (algorithm.removeSuffix("-SESS")) {
                "MD5" -> false
                "SHA-256" -> true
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
                sha256 = sha256,
                sessionVariant = algorithm.endsWith("-SESS"),
                qopAuth = qops.isNotEmpty(),
                stale = params["stale"].equals("true", ignoreCase = true),
            )
        }
    }
}

/** How to answer a 401. */
sealed interface AuthChoice {
    data object Basic : AuthChoice
    class Digest(val challenge: DigestChallenge) : AuthChoice
}

object HttpAuth {
    /**
     * The answer to a server's [challenges]; [sent] is the `Authorization` value of the refused request (empty when
     * none). Null when there is nothing left to try: wrong password or an unsupported scheme. Over TLS Basic is
     * preferred (simplest, fewest server quirks); otherwise Digest, so the password does not travel in the clear.
     */
    fun choose(challenges: List<AuthChallenge>, secure: Boolean, sent: String): AuthChoice? {
        val basicOffered = challenges.any { it.scheme.equals("Basic", ignoreCase = true) }
        val digest = challenges
            .filter { it.scheme.equals("Digest", ignoreCase = true) }
            .mapNotNull { DigestChallenge.from(it.params) }
            .maxByOrNull { it.strength }
        return when {
            basicOffered && (secure || digest == null) ->
                if (sent.startsWith("Basic ", ignoreCase = true)) null else AuthChoice.Basic
            digest != null ->
                if (sent.startsWith("Digest ", ignoreCase = true) && !digest.stale) null else AuthChoice.Digest(digest)
            else -> null
        }
    }

    /**
     * Splits the value of a `WWW-Authenticate` header into its challenges. Platforms that join several headers into
     * one comma separated value (NSURLSession) are covered.
     */
    fun parseChallenges(header: String): List<AuthChallenge> {
        val result = ArrayList<Pair<String, LinkedHashMap<String, String>>>()
        var i = 0
        fun skip(separators: String) {
            while (i < header.length && header[i] in separators) i++
        }
        fun token(): String {
            val start = i
            while (i < header.length && header[i] !in " \t,=\"") i++
            return header.substring(start, i)
        }
        while (i < header.length) {
            skip(" \t,")
            val name = token()
            if (name.isEmpty()) {
                i++
                continue
            }
            skip(" \t")
            if (i < header.length && header[i] == '=') {
                i++
                skip(" \t")
                val value = if (i < header.length && header[i] == '"') {
                    i++
                    val out = StringBuilder()
                    while (i < header.length && header[i] != '"') {
                        if (header[i] == '\\' && i + 1 < header.length) i++
                        out.append(header[i++])
                    }
                    i++
                    out.toString()
                } else {
                    // Unquoted values (and the padding of a token68 blob) run to the next separator.
                    val start = i
                    while (i < header.length && header[i] !in " \t,") i++
                    header.substring(start, i)
                }
                result.lastOrNull()?.second?.put(name.lowercase(), value)
            } else {
                result += name to LinkedHashMap()
            }
        }
        return result.map { AuthChallenge(it.first, it.second) }
    }

    /** The account in a `Basic …` header value, or null. */
    @OptIn(ExperimentalEncodingApi::class)
    fun basicCredentials(value: String): SourceCredentials? {
        if (!value.startsWith("Basic ", ignoreCase = true)) return null
        val decoded = runCatching { Base64.Default.decode(value.substring(6).trim()).decodeToString() }.getOrNull()
            ?: return null
        val colon = decoded.indexOf(':')
        if (colon < 0) return null
        return SourceCredentials(decoded.substring(0, colon), decoded.substring(colon + 1))
    }

    /** `scheme://authority` of [url] in lower case (user info removed), for remembering what a server asked for. */
    fun origin(url: String): String {
        val schemeAt = url.indexOf("://")
        if (schemeAt <= 0) return ""
        val authority = url.substring(schemeAt + 3).takeWhile { it != '/' && it != '?' && it != '#' }
        return url.substring(0, schemeAt + 3).lowercase() + authority.substringAfterLast('@').lowercase()
    }

    /** The request-target of [url] (path and query, as sent), which Digest signs. */
    fun requestUri(url: String): String {
        val schemeAt = url.indexOf("://")
        val rest = if (schemeAt > 0) url.substring(schemeAt + 3) else url
        val start = rest.indexOfFirst { it == '/' || it == '?' || it == '#' }
        val tail = if (start < 0) "" else rest.substring(start).substringBefore('#')
        return if (tail.startsWith("/")) tail else "/$tail"
    }

    /** [url] with the account as user info, for players (FFmpeg) that answer the challenge themselves. */
    fun withUserInfo(url: String, credentials: SourceCredentials): String {
        val schemeAt = url.indexOf("://")
        if (schemeAt <= 0) return url
        val rest = url.substring(schemeAt + 3)
        val end = rest.indexOfFirst { it == '/' || it == '?' || it == '#' }.let { if (it < 0) rest.length else it }
        val host = rest.substring(0, end).substringAfterLast('@')
        return url.substring(0, schemeAt + 3) + escape(credentials.username) + ":" + escape(credentials.password) +
            "@" + host + rest.substring(end)
    }

    private fun escape(text: String): String = buildString {
        for (byte in text.encodeToByteArray()) {
            val value = byte.toInt() and 0xFF
            val c = value.toChar()
            if (c in 'a'..'z' || c in 'A'..'Z' || c in '0'..'9' || c in "-._~") {
                append(c)
            } else {
                append('%').append(value.toString(16).padStart(2, '0').uppercase())
            }
        }
    }
}
