package com.rosenii.player.network

import android.net.Uri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.apache.commons.net.ftp.FTP
import org.apache.commons.net.ftp.FTPClient
import org.apache.commons.net.ftp.FTPFile
import org.apache.commons.net.ftp.FTPReply
import org.apache.commons.net.ftp.FTPSClient
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.InputStream
import java.net.Socket
import java.util.Timer
import javax.net.ssl.HttpsURLConnection
import kotlin.concurrent.timerTask

/** Account of an FTP source. An empty [username] means anonymous access. */
class FtpCredentials(val username: String, val password: String) {
    val isAnonymous: Boolean get() = username.isEmpty()
}

/**
 * A parsed FTP address: the server, how the connection is secured and the directory that browsing starts in.
 * Shared by the browser ([FtpProvider]), by [NetworkAuthRegistry] (credential lookup for playback) and by
 * [FtpDataSource].
 *
 * Accepted address forms: `ftp://host`, `ftp://user:pass@host:2121/dir`, `ftpes://host` (explicit TLS: a plain
 * connection upgraded with `AUTH TLS`, default port 21), `ftps://host` (implicit TLS, default port 990) and
 * `host[:port]` (plain FTP). The root directory of the source is appended to the address path.
 */
class FtpEndpoint private constructor(
    /** `ftp`, `ftpes` (explicit TLS) or `ftps` (implicit TLS). */
    val scheme: String,
    val host: String,
    val port: Int,
    /** Directory on the server, '/'-separated, without leading or trailing slash; \"\" is the server root. */
    val directory: String,
    val credentials: FtpCredentials,
    /** SHA-256 fingerprint (hex) of the server certificate the user chose to trust; blank when none. */
    val certSha256: String,
) {
    val tls: Boolean get() = scheme != SCHEME_FTP
    val implicitTls: Boolean get() = scheme == SCHEME_FTPS

    /** Absolute server path of [relative] (relative to the browsing root, decoded), e.g. `/movies/a b.mkv`. */
    fun remotePath(relative: String): String {
        val segments = (directory.split('/') + relative.split('/')).filter { it.isNotEmpty() }
        return "/" + segments.joinToString("/")
    }

    /** `ftp://host[:port]/dir/…` for [relative]; credentials are looked up again at playback, never put in the URL. */
    fun urlFor(relative: String): String {
        val authorityHost = if (':' in host) "[$host]" else host
        val builder = Uri.Builder()
            .scheme(scheme)
            .encodedAuthority(if (port == defaultPort(scheme)) authorityHost else "$authorityHost:$port")
        remotePath(relative).split('/').filter { it.isNotEmpty() }.forEach { builder.appendPath(it) }
        return builder.build().toString()
    }

    companion object {
        const val SCHEME_FTP = "ftp"
        const val SCHEME_FTPES = "ftpes"
        const val SCHEME_FTPS = "ftps"
        private val SCHEMES = setOf(SCHEME_FTP, SCHEME_FTPES, SCHEME_FTPS)

        fun isFtpScheme(scheme: String?): Boolean = scheme?.lowercase() in SCHEMES

        fun defaultPort(scheme: String): Int = if (scheme == SCHEME_FTPS) 990 else 21

        /** An endpoint whose browsing root is [path] on the server, for reading one file from an `ftp://` URL. */
        fun forFile(
            scheme: String,
            host: String,
            port: Int,
            path: String,
            credentials: FtpCredentials,
            certSha256: String,
        ) = FtpEndpoint(scheme.lowercase(), host, port, path.trim('/'), credentials, CertFingerprint.normalize(certSha256))

        fun parse(
            address: String,
            username: String,
            password: String,
            trustedCertSha256: String = "",
            rootPath: String = "/",
        ): FtpEndpoint {
            var text = address.trim().replace('\\', '/')
            var scheme = SCHEME_FTP
            val schemeEnd = text.indexOf("://")
            if (schemeEnd >= 0) {
                scheme = text.substring(0, schemeEnd).lowercase()
                if (scheme !in SCHEMES) throw RemoteException(RemoteException.Reason.InvalidAddress, address)
                text = text.substring(schemeEnd + 3)
            }
            text = text.trimStart('/')

            val authorityEnd = text.indexOf('/').let { if (it < 0) text.length else it }
            var authority = text.substring(0, authorityEnd)
            val pathText = text.substring(authorityEnd)

            // user[:password]@host
            var addressUser = ""
            var addressPassword = ""
            val at = authority.lastIndexOf('@')
            if (at >= 0) {
                val userInfo = authority.substring(0, at)
                authority = authority.substring(at + 1)
                addressUser = Uri.decode(userInfo.substringBefore(':'))
                addressPassword = Uri.decode(userInfo.substringAfter(':', ""))
            }

            // host[:port] or [ipv6][:port]
            val host: String
            var port = defaultPort(scheme)
            if (authority.startsWith("[")) {
                val close = authority.indexOf(']')
                if (close < 0) throw RemoteException(RemoteException.Reason.InvalidAddress, address)
                host = authority.substring(1, close)
                authority.substring(close + 1).removePrefix(":").takeIf { it.isNotEmpty() }?.let {
                    port = it.toIntOrNull()?.takeIf { p -> p in 1..65535 }
                        ?: throw RemoteException(RemoteException.Reason.InvalidAddress, address)
                }
            } else {
                host = authority.substringBeforeLast(':')
                if (':' in authority) {
                    port = authority.substringAfterLast(':').toIntOrNull()?.takeIf { it in 1..65535 }
                        ?: throw RemoteException(RemoteException.Reason.InvalidAddress, address)
                }
            }
            if (host.isBlank()) throw RemoteException(RemoteException.Reason.InvalidAddress, address)

            val segments = (pathText.split('/') + rootPath.replace('\\', '/').split('/'))
                .map { Uri.decode(it) }
                .filter { it.isNotEmpty() }

            val user = username.ifBlank { addressUser }
            val pass = if (username.isBlank()) addressPassword else password
            return FtpEndpoint(
                scheme = scheme,
                host = host,
                port = port,
                directory = segments.joinToString("/"),
                credentials = FtpCredentials(user, pass),
                certSha256 = CertFingerprint.normalize(trustedCertSha256),
            )
        }
    }
}

/**
 * Shared FTP control connections. Connecting costs a TCP handshake, an optional TLS handshake, login and a
 * few setup commands, so a connection that finished a listing is kept for a short while and handed to the
 * next request for the same server and account. A connection is never shared by two requests at once: FTP
 * runs one transfer per control connection.
 */
object FtpConnections {
    private const val IDLE_CLOSE_MS = 45_000L
    private const val MAX_IDLE_PER_KEY = 2
    private const val CONNECT_TIMEOUT_MS = 15_000
    private const val SOCKET_TIMEOUT_MS = 30_000

    class Lease internal constructor(val client: FTPClient, internal val key: String)

    private class Idle(val client: FTPClient, val key: String, val since: Long)

    private val idle = ArrayList<Idle>()
    private var timer: Timer? = null

    private fun keyOf(endpoint: FtpEndpoint): String {
        val c = endpoint.credentials
        return "${endpoint.scheme}://${endpoint.host.lowercase()}:${endpoint.port}|${c.username}|${c.password.hashCode()}|${endpoint.certSha256}"
    }

    /** Blocking: reuses a live idle connection or connects. Hand the lease back with [release] or [discard]. */
    fun acquire(endpoint: FtpEndpoint): Lease {
        val key = keyOf(endpoint)
        while (true) {
            val candidate = synchronized(this) {
                val index = idle.indexOfLast { it.key == key }
                if (index >= 0) idle.removeAt(index) else null
            } ?: break
            if (isAlive(candidate.client)) return Lease(candidate.client, key)
            close(candidate.client)
        }
        return Lease(connect(endpoint), key)
    }

    /** Returns a connection that is in a clean state (no transfer running) to the pool. */
    fun release(lease: Lease) {
        val expired = ArrayList<FTPClient>()
        synchronized(this) {
            if (!lease.client.isConnected) return
            idle.add(Idle(lease.client, lease.key, System.currentTimeMillis()))
            while (idle.count { it.key == lease.key } > MAX_IDLE_PER_KEY) {
                val oldest = idle.first { it.key == lease.key }
                idle.remove(oldest)
                expired += oldest.client
            }
            startTimer()
        }
        expired.forEach { close(it) }
    }

    /** Closes a connection that failed or was interrupted in the middle of a transfer. */
    fun discard(lease: Lease) {
        close(lease.client)
    }

    /** Runs [block] on a pooled connection; the connection goes back to the pool unless [block] fails. */
    fun <T> withClient(endpoint: FtpEndpoint, block: (FTPClient) -> T): T {
        val lease = acquire(endpoint)
        val result = try {
            block(lease.client)
        } catch (e: Throwable) {
            discard(lease)
            throw e
        }
        release(lease)
        return result
    }

    private fun isAlive(client: FTPClient): Boolean = try {
        client.isConnected && client.sendNoOp()
    } catch (e: IOException) {
        false
    }

    private fun close(client: FTPClient) {
        runCatching { client.disconnect() }
    }

    private fun newClient(endpoint: FtpEndpoint): FTPClient {
        if (!endpoint.tls) return FTPClient()
        val pin = endpoint.certSha256
        val client = FTPSClient("TLS", endpoint.implicitTls)
        // commons-net's own default only checks that a certificate is not expired; use the system trust store
        // plus the one certificate the user pinned, exactly like the HTTP clients do.
        client.setTrustManager(PinnedTrustManager(pin))
        if (pin.isNotEmpty()) {
            // NAS certificates rarely match a bare IP address: the pin also covers the host name.
            client.setEndpointCheckingEnabled(false)
            client.setHostnameVerifier(PinnedHostnameVerifier(pin, HttpsURLConnection.getDefaultHostnameVerifier()))
        }
        return client
    }

    private fun connect(endpoint: FtpEndpoint): FTPClient {
        val client = newClient(endpoint)
        try {
            client.setConnectTimeout(CONNECT_TIMEOUT_MS)
            client.setDefaultTimeout(SOCKET_TIMEOUT_MS)
            client.setDataTimeout(SOCKET_TIMEOUT_MS)
            // Names are UTF-8 on practically every server; it is also what the server confirms in FEAT.
            client.setControlEncoding("UTF-8")
            client.setAutodetectUTF8(true)
            // Servers behind NAT often open the data connection from another address.
            client.setRemoteVerificationEnabled(false)

            client.connect(endpoint.host, endpoint.port)
            if (!FTPReply.isPositiveCompletion(client.replyCode)) throw client.failure()

            val credentials = endpoint.credentials
            val user = if (credentials.isAnonymous) "anonymous" else credentials.username
            val pass = if (credentials.isAnonymous) "anonymous@" else credentials.password
            if (!client.login(user, pass)) throw client.failure()

            (client as? FTPSClient)?.let {
                // Protect the data connections too, not only the control connection.
                it.execPBSZ(0L)
                it.execPROT("P")
            }
            // Active mode cannot work behind a phone's NAT.
            client.enterLocalPassiveMode()
            if (!client.setFileType(FTP.BINARY_FILE_TYPE)) throw client.failure()
            return client
        } catch (e: Throwable) {
            runCatching { client.disconnect() }
            throw e
        }
    }

    private fun startTimer() {
        if (timer != null) return
        timer = Timer("ftp-idle", true).also { t ->
            t.schedule(timerTask { sweep() }, IDLE_CLOSE_MS / 2, IDLE_CLOSE_MS / 2)
        }
    }

    private fun sweep() {
        val expired = ArrayList<FTPClient>()
        synchronized(this) {
            val now = System.currentTimeMillis()
            val iterator = idle.iterator()
            while (iterator.hasNext()) {
                val entry = iterator.next()
                if (now - entry.since >= IDLE_CLOSE_MS) {
                    iterator.remove()
                    expired += entry.client
                }
            }
            if (idle.isEmpty()) {
                timer?.cancel()
                timer = null
            }
        }
        expired.forEach { close(it) }
    }
}

/** The failure the last reply of this connection stands for, in the terms the shared browser page shows. */
internal fun FTPClient.failure(): RemoteException {
    val code = replyCode
    val text = replyString.orEmpty().trim()
    val reason = when (code) {
        530, 532, 331, 332 -> RemoteException.Reason.Unauthorized
        550 ->
            // 550 is both "no such file" and "not permitted"; the text tells them apart on most servers.
            if (text.contains("denied", ignoreCase = true) ||
                text.contains("permission", ignoreCase = true) ||
                text.contains("not allowed", ignoreCase = true)
            ) {
                RemoteException.Reason.Forbidden
            } else {
                RemoteException.Reason.NotFound
            }

        551, 553 -> RemoteException.Reason.Forbidden
        421, 425, 426 -> RemoteException.Reason.Network
        else -> RemoteException.Reason.Server
    }
    return RemoteException(reason, text)
}

/** Maps socket, TLS and FTP failures onto the errors the shared browser page knows how to show. */
internal fun Throwable.toFtpRemoteException(): RemoteException = when {
    this is RemoteException -> this
    isCertificateProblem() -> RemoteException(RemoteException.Reason.Certificate, message, this)
    this is IOException -> RemoteException(RemoteException.Reason.Network, message, this)
    else -> RemoteException(RemoteException.Reason.Server, message, this)
}

/**
 * FTP and FTPS (explicit or implicit TLS) servers. Lists one directory at a time, preferring the machine-readable
 * `MLSD` listing and falling back to `LIST`; playback goes through [FtpDataSource].
 */
class FtpProvider(private val endpoint: FtpEndpoint) : RemoteProvider {

    override suspend fun checkConnection() {
        withClient { client -> changeDirectory(client, endpoint.remotePath("")) }
    }

    override suspend fun list(path: String): List<RemoteEntry> = withClient { client ->
        changeDirectory(client, endpoint.remotePath(path))
        listCurrentDirectory(client).mapNotNull { file ->
            val raw = file.rawListing.orEmpty()
            // MLSD may include the directory itself and its parent as entries.
            if (raw.contains("type=cdir", ignoreCase = true) || raw.contains("type=pdir", ignoreCase = true)) {
                return@mapNotNull null
            }
            val name = file.name.orEmpty().substringAfterLast('/')
            if (name.isEmpty() || name.startsWith(".")) return@mapNotNull null
            // A symbolic link's target type is not part of a LIST line: a link without an extension is taken as a folder.
            val isDir = file.isDirectory || (file.isSymbolicLink && '.' !in name)
            val childPath = if (path.isEmpty()) name else "$path/$name"
            RemoteEntry(
                name = name,
                path = childPath,
                isDirectory = isDir,
                sizeBytes = if (isDir) 0L else file.size.coerceAtLeast(0L),
                modifiedMs = file.timestamp?.timeInMillis ?: 0L,
                url = if (isDir) null else endpoint.urlFor(childPath),
            )
        }
    }

    override suspend fun inspectCertificate(): ServerCertificate? {
        if (!endpoint.tls) return null
        return if (endpoint.implicitTls) {
            fetchServerCertificate(endpoint.host, endpoint.port)
        } else {
            // Explicit TLS: the handshake only starts after the greeting and AUTH TLS, in plain text.
            fetchServerCertificate(endpoint.host, endpoint.port) { socket -> startExplicitTls(socket) }
        }
    }

    private fun changeDirectory(client: FTPClient, remote: String) {
        if (!client.changeWorkingDirectory(remote)) throw client.failure()
    }

    /** Lists the working directory. Doing it without an argument avoids servers treating spaces or `[` in a path as a pattern. */
    private fun listCurrentDirectory(client: FTPClient): List<FTPFile> {
        if (client.hasFeature("MLST")) {
            val files = client.mlistDir()
            val code = client.replyCode
            if (FTPReply.isPositiveCompletion(code)) return files.orEmpty().filterNotNull()
            // The server advertised MLSD but rejected it: LIST below is still worth a try.
            if (code !in 500..504) return emptyOrFail(client)
        }
        val files = client.listFiles()
        if (FTPReply.isPositiveCompletion(client.replyCode)) return files.orEmpty().filterNotNull()
        return emptyOrFail(client)
    }

    /** Some servers answer a listing of an empty directory with an error; that is an empty list, not a failure. */
    private fun emptyOrFail(client: FTPClient): List<FTPFile> {
        val code = client.replyCode
        if ((code == 450 || code == 550) && client.replyString.orEmpty().contains("no files", ignoreCase = true)) {
            return emptyList()
        }
        throw client.failure()
    }

    private suspend fun <T> withClient(block: (FTPClient) -> T): T = withContext(Dispatchers.IO) {
        try {
            FtpConnections.withClient(endpoint, block)
        } catch (e: Exception) {
            if (e is kotlinx.coroutines.CancellationException) throw e
            throw e.toFtpRemoteException()
        }
    }

    private fun startExplicitTls(socket: Socket) {
        val input = socket.getInputStream()
        val output = socket.getOutputStream()
        if (readReplyCode(input) != 220) throw IOException("Unexpected FTP greeting")
        output.write("AUTH TLS\r\n".toByteArray(Charsets.ISO_8859_1))
        output.flush()
        if (readReplyCode(input) != 234) throw IOException("The server does not offer TLS")
    }

    /** Reads one (possibly multi-line) FTP reply and returns its code. Reads byte by byte so no TLS data is consumed. */
    private fun readReplyCode(input: InputStream): Int {
        val first = readLine(input)
        val codeText = first.take(3)
        if (codeText.length < 3 || !codeText.all { it.isDigit() }) throw IOException("Not an FTP server")
        if (first.length > 3 && first[3] == '-') {
            while (true) {
                val line = readLine(input)
                if (line.startsWith(codeText) && (line.length == 3 || line[3] == ' ')) break
            }
        }
        return codeText.toInt()
    }

    private fun readLine(input: InputStream): String {
        val buffer = ByteArrayOutputStream()
        while (true) {
            val b = input.read()
            if (b < 0) throw IOException("Connection closed")
            if (b == '\n'.code) break
            if (b != '\r'.code) buffer.write(b)
            if (buffer.size() > 4096) throw IOException("Reply too long")
        }
        return buffer.toString(Charsets.ISO_8859_1.name())
    }
}
