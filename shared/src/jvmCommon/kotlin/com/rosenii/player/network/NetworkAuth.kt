package com.rosenii.player.network

import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.Interceptor
import java.util.concurrent.ConcurrentHashMap

/**
 * Credentials and trusted certificates of the configured sources, used by every request to them
 * (browsing and playback, see [SourceAuth], [HttpClients], [SmbDataSource] and [FtpDataSource]). Credentials are never put into the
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

    /** An SMB source: the account for URLs `smb://host:port/share/dir/…` below [directory] of [share]. */
    private class SmbRule(
        val host: String,
        val port: Int,
        val share: String,
        val directory: String,
        val credentials: SmbCredentials,
    )

    /** An FTP source: the account and pinned certificate for URLs `ftp://host:port/dir/…` below [directory]. */
    private class FtpRule(
        val scheme: String,
        val host: String,
        val port: Int,
        val directory: String,
        val access: FtpAccess,
    )

    /** An Emby source: requests below [pathPrefix] get its [X-Emby-Token][EMBY_TOKEN_HEADER] when known. */
    private class EmbyRule(val base: HttpUrl, val pathPrefix: String)

    @Volatile
    private var rules: List<Rule> = emptyList()

    @Volatile
    private var smbRules: List<SmbRule> = emptyList()

    @Volatile
    private var ftpRules: List<FtpRule> = emptyList()

    @Volatile
    private var embyRules: List<EmbyRule> = emptyList()

    /** Access token per Emby base URL; the provider writes it after login. */
    private val embyTokens = ConcurrentHashMap<String, String>()

    /** What playback of an FTP file needs besides its URL. */
    class FtpAccess(val credentials: FtpCredentials, val certSha256: String)

    fun update(sources: List<NetworkSource>) {
        rules = sources.mapNotNull { source ->
            when (source.type) {
                NetworkSourceType.WebDav -> {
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

                // OpenList plays through a signed /d/ URL, so it never gets Basic/Digest credentials here:
                // its rule only lets playback trust the certificate the user pinned for the server.
                NetworkSourceType.OpenList -> {
                    val endpoint = runCatching {
                        OpenListEndpoint.parse(
                            source.address,
                            source.username,
                            source.password,
                            source.trustedCertSha256,
                            source.rootPath,
                        )
                    }.getOrNull() ?: return@mapNotNull null
                    Rule(endpoint.base, endpoint.base.encodedPath.trimEnd('/'), null, endpoint.certSha256)
                }

                // Signed in with a session id (see SynologySessions); the rule carries the pinned certificate.
                NetworkSourceType.Synology -> {
                    val base = normalizeSynologyAddress(source.address).toHttpUrlOrNull() ?: return@mapNotNull null
                    Rule(base, base.encodedPath.trimEnd('/'), null, CertFingerprint.normalize(source.trustedCertSha256))
                }

                NetworkSourceType.Emby -> {
                    val base = runCatching { EmbyEndpoint.baseUrl(source.address) }.getOrNull() ?: return@mapNotNull null
                    Rule(base, base.encodedPath.trimEnd('/'), null, CertFingerprint.normalize(source.trustedCertSha256))
                }

                else -> null
            }
        }
        smbRules = sources.filter { it.type == NetworkSourceType.Smb }.mapNotNull { source ->
            val endpoint = runCatching {
                SmbEndpoint.parse(source.address, source.username, source.password, source.rootPath)
            }.getOrNull() ?: return@mapNotNull null
            SmbRule(endpoint.host, endpoint.port, endpoint.share, endpoint.directory, endpoint.credentials)
        }
        ftpRules = sources.filter { it.type == NetworkSourceType.Ftp }.mapNotNull { source ->
            val endpoint = runCatching {
                FtpEndpoint.parse(source.address, source.username, source.password, source.trustedCertSha256, source.rootPath)
            }.getOrNull() ?: return@mapNotNull null
            FtpRule(
                endpoint.scheme,
                endpoint.host,
                endpoint.port,
                endpoint.directory,
                FtpAccess(endpoint.credentials, endpoint.certSha256),
            )
        }
        embyRules = sources.filter { it.type == NetworkSourceType.Emby }.mapNotNull { source ->
            runCatching { EmbyEndpoint.baseUrl(source.address) }.getOrNull()
        }.map { base -> EmbyRule(base, base.encodedPath.trimEnd('/')) }
        val liveKeys = embyRules.mapTo(HashSet()) { embyKey(it.base) }
        val stale = embyTokens.keys.iterator()
        while (stale.hasNext()) {
            if (stale.next() !in liveKeys) stale.remove()
        }
    }

    /** Stores (or, with a blank [token], forgets) the access token of an Emby server. */
    fun setEmbyToken(base: HttpUrl, token: String) {
        val key = embyKey(base)
        if (token.isBlank()) embyTokens.remove(key) else embyTokens[key] = token
    }

    /** The Emby access token for [url], when the URL belongs to a configured source and a login is known. */
    fun embyTokenFor(url: HttpUrl): String? =
        embyRules.filter { rule ->
            rule.base.scheme == url.scheme &&
                rule.base.host == url.host &&
                rule.base.port == url.port &&
                (rule.pathPrefix.isEmpty() ||
                    url.encodedPath == rule.pathPrefix ||
                    url.encodedPath.startsWith(rule.pathPrefix + "/"))
        }.maxByOrNull { it.pathPrefix.length }?.let { embyTokens[embyKey(it.base)] }

    /** Adds the Emby token header to both the browser's and the player's HTTP requests. */
    val embyTokenInterceptor: Interceptor = Interceptor { chain ->
        val request = chain.request()
        // The login endpoint must not receive a stale token.
        if (request.url.encodedPath.endsWith("/Users/AuthenticateByName")) {
            chain.proceed(request)
        } else {
            val token = embyTokenFor(request.url)
            if (token.isNullOrEmpty()) {
                chain.proceed(request)
            } else {
                chain.proceed(request.newBuilder().header(EMBY_TOKEN_HEADER, token).build())
            }
        }
    }

    /** Adds the session id to reads of Synology files (artwork, downloads, playback through OkHttp). */
    val synologyInterceptor: Interceptor = Interceptor { chain ->
        val request = chain.request()
        val url = request.url.toString()
        val signed = SynologySessions.signed(url)
        chain.proceed(if (signed == url) request else request.newBuilder().url(signed).build())
    }

    private fun embyKey(base: HttpUrl): String =
        "${base.scheme}://${base.host}:${base.port}${base.encodedPath.trimEnd('/')}"

    /**
     * The account and pinned certificate for the FTP file at [path] ('/'-separated, no leading slash) of
     * [host]:[port] reached with [scheme], from the most specific configured source that contains it; null when none does.
     */
    fun ftpAccessFor(scheme: String, host: String, port: Int, path: String): FtpAccess? =
        ftpRules.filter { rule ->
            rule.scheme == scheme &&
                rule.host.equals(host, ignoreCase = true) &&
                rule.port == port &&
                (rule.directory.isEmpty() || path == rule.directory || path.startsWith(rule.directory + "/"))
        }.maxByOrNull { it.directory.length }?.access

    /**
     * The account for the SMB file at [path] (inside [share], '/'-separated) of [host]:[port], from the
     * most specific configured source that contains it; null when no source does.
     */
    fun smbCredentialsFor(host: String, port: Int, share: String, path: String): SmbCredentials? =
        smbRules.filter { rule ->
            rule.host.equals(host, ignoreCase = true) &&
                rule.port == port &&
                rule.share.equals(share, ignoreCase = true) &&
                (rule.directory.isEmpty() || path == rule.directory || path.startsWith(rule.directory + "/"))
        }.maxByOrNull { it.directory.length }?.credentials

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

    private const val EMBY_TOKEN_HEADER = "X-Emby-Token"

}
