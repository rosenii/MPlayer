package com.rosenii.player.network

import okhttp3.HttpUrl

/**
 * Credentials and trusted certificates of the configured sources, used by every request to them
 * (browsing and playback, see [SourceAuth] and [HttpClients]). Credentials are never put into the
 * media URL, so they do not end up in playback history. The player service runs in the app
 * process, so a process-wide registry is enough.
 */
object NetworkAuthRegistry {
    private class Rule(
        val base: HttpUrl,
        val pathPrefix: String,
        val credentials: SourceCredentials?,
        val trustedCertSha256: String,
    )

    @Volatile
    private var rules: List<Rule> = emptyList()

    fun update(sources: List<NetworkSource>) {
        rules = sources.filter { it.type == NetworkSourceType.WebDav }.mapNotNull { source ->
            val endpoint = runCatching {
                WebDavEndpoint.parse(
                    source.address,
                    source.username,
                    source.password,
                    source.trustedCertSha256,
                    source.rootPath,
                )
            }.getOrNull() ?: return@mapNotNull null
            val credentials = endpoint.username.takeIf { it.isNotEmpty() }?.let { SourceCredentials(it, endpoint.password) }
            Rule(endpoint.base, endpoint.base.encodedPath.trimEnd('/'), credentials, endpoint.certSha256)
        }
    }

    /** The credentials for [url], from the most specific configured source with a username that contains it. */
    fun credentialsFor(url: HttpUrl): SourceCredentials? =
        matching(url).filter { it.credentials != null }.maxByOrNull { it.pathPrefix.length }?.credentials

    /** The pinned certificate fingerprint of the most specific configured source containing [url]; "" when none. */
    fun trustedCertFor(url: HttpUrl): String =
        matching(url).filter { it.trustedCertSha256.isNotEmpty() }.maxByOrNull { it.pathPrefix.length }
            ?.trustedCertSha256.orEmpty()

    private fun matching(target: HttpUrl): List<Rule> = rules.filter { rule ->
        rule.base.scheme == target.scheme &&
            rule.base.host == target.host &&
            rule.base.port == target.port &&
            (rule.pathPrefix.isEmpty() ||
                target.encodedPath == rule.pathPrefix ||
                target.encodedPath.startsWith(rule.pathPrefix + "/"))
    }
}
