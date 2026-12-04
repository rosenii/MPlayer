package com.rosenii.player.network

import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

/**
 * Credentials of the configured sources, used by the player to authenticate requests to them.
 * Credentials are never put into the media URL, so they do not end up in playback history. The
 * player service runs in the app process, so a process-wide registry is enough.
 */
object NetworkAuthRegistry {
    private class Rule(val base: HttpUrl, val pathPrefix: String, val authorization: String)

    @Volatile
    private var rules: List<Rule> = emptyList()

    fun update(sources: List<NetworkSource>) {
        rules = sources.filter { it.type == NetworkSourceType.WebDav }.mapNotNull { source ->
            val endpoint = runCatching {
                WebDavEndpoint.parse(source.address, source.username, source.password)
            }.getOrNull() ?: return@mapNotNull null
            val header = endpoint.authorization ?: return@mapNotNull null
            Rule(endpoint.base, endpoint.base.encodedPath.trimEnd('/'), header)
        }
    }

    /** The Authorization header for [url], from the most specific configured source that contains it. */
    fun authorizationFor(url: String): String? {
        val target = url.toHttpUrlOrNull() ?: return null
        return rules
            .filter { rule ->
                rule.base.scheme == target.scheme &&
                    rule.base.host == target.host &&
                    rule.base.port == target.port &&
                    (rule.pathPrefix.isEmpty() ||
                        target.encodedPath == rule.pathPrefix ||
                        target.encodedPath.startsWith(rule.pathPrefix + "/"))
            }
            .maxByOrNull { it.pathPrefix.length }
            ?.authorization
    }
}
