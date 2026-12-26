package com.rosenii.player

import com.rosenii.player.network.AuthChoice
import com.rosenii.player.network.DigestChallenge
import com.rosenii.player.network.HttpAuth
import com.rosenii.player.network.SourceCredentials
import com.rosenii.player.player.PlayerEngine
import com.rosenii.player.player.PlayerMedia
import platform.Foundation.NSLock
import platform.Foundation.NSUUID

/** What each server asked for, remembered per server and user like Android's SourceAuth. */
internal object IosHttpAuth {
    /** A null [challenge] means the server wants Basic. */
    private class Learned(val challenge: DigestChallenge?) {
        var nonceCount = 0
    }

    private val lock = NSLock()
    private val learned = HashMap<String, Learned>()

    private fun key(url: String, credentials: SourceCredentials) = "${HttpAuth.origin(url)}|${credentials.username}"

    private fun <T> locked(block: () -> T): T {
        lock.lock()
        try {
            return block()
        } finally {
            lock.unlock()
        }
    }

    fun usesDigest(url: String, credentials: SourceCredentials): Boolean =
        locked { learned[key(url, credentials)]?.challenge != null }

    /**
     * The header to send up front. Null for a server not heard from over plain http: nothing is sent until its
     * challenge says whether it wants Basic or Digest.
     */
    fun preemptive(url: String, method: String, credentials: SourceCredentials): String? = locked {
        val known = learned[key(url, credentials)]
        when {
            known?.challenge != null -> digest(known, url, method, credentials)
            known != null || url.startsWith("https://", ignoreCase = true) -> basic(credentials)
            else -> null
        }
    }

    /** The header answering a 401, or null when there is nothing left to try. */
    fun answer(url: String, method: String, credentials: SourceCredentials, authenticate: String, sent: String): String? =
        locked {
            val secure = url.startsWith("https://", ignoreCase = true)
            when (val choice = HttpAuth.choose(HttpAuth.parseChallenges(authenticate), secure, sent)) {
                null -> null
                AuthChoice.Basic -> {
                    learned[key(url, credentials)] = Learned(null)
                    basic(credentials)
                }

                is AuthChoice.Digest -> {
                    val known = Learned(choice.challenge)
                    learned[key(url, credentials)] = known
                    digest(known, url, method, credentials)
                }
            }
        }

    private fun basic(credentials: SourceCredentials) = basicAuth(credentials.username, credentials.password)

    private fun digest(known: Learned, url: String, method: String, credentials: SourceCredentials): String? {
        val cnonce = NSUUID().UUIDString.replace("-", "").take(16).lowercase()
        return known.challenge?.authorization(credentials, method, HttpAuth.requestUri(url), cnonce, ++known.nonceCount)
    }
}

/**
 * Queue items carry a Basic header for password protected WebDAV files. For a server known to want Digest, mpv
 * (FFmpeg) gets the account in the address instead and answers the challenge itself. Only the engine sees that
 * address: history and resume keys keep the plain one.
 */
internal class DigestAwareEngine(private val base: PlayerEngine) : PlayerEngine by base {
    override fun load(media: PlayerMedia) {
        val header = media.headers.firstOrNull { it.startsWith("Authorization: Basic ", ignoreCase = true) }
        val credentials = header?.let { HttpAuth.basicCredentials(it.substringAfter(": ")) }
        base.load(
            if (header != null && credentials != null && IosHttpAuth.usesDigest(media.url, credentials)) {
                media.copy(url = HttpAuth.withUserInfo(media.url, credentials), headers = media.headers - header)
            } else {
                media
            },
        )
    }
}
