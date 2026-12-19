package com.rosenii.player.network

import android.net.Uri
import com.hierynomus.mserref.NtStatus
import com.hierynomus.smbj.SMBClient
import com.hierynomus.smbj.SmbConfig
import com.hierynomus.smbj.auth.AuthenticationContext
import com.hierynomus.smbj.common.SMBRuntimeException
import com.hierynomus.smbj.connection.Connection
import com.hierynomus.smbj.session.Session
import com.hierynomus.smbj.share.DiskShare
import com.hierynomus.mssmb2.SMBApiException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.IOException
import java.util.Timer
import java.util.TimerTask
import java.util.concurrent.TimeUnit
import kotlin.concurrent.timerTask

/** Account of an SMB source. [domain] is empty for workgroup or local accounts; an empty [username] means guest. */
class SmbCredentials(val username: String, val password: String, val domain: String) {
    fun toAuthenticationContext(): AuthenticationContext =
        if (username.isEmpty()) {
            AuthenticationContext.guest()
        } else {
            AuthenticationContext(username, password.toCharArray(), domain)
        }
}

/**
 * A parsed SMB address: the server, the share and the directory inside it that browsing starts in.
 * Shared by the browser ([SmbProvider]), by [NetworkAuthRegistry] (credential lookup for playback) and by
 * [SmbDataSource].
 *
 * Accepted address forms: `smb://host/share`, `smb://user:pass@host:445/share/dir`, `host/share`,
 * `\\host\share` and `//host/share`. The root directory of the source is appended to the address path;
 * the first segment of the combined path is the share, the rest is the directory inside it.
 */
class SmbEndpoint private constructor(
    val host: String,
    val port: Int,
    val share: String,
    /** Directory inside the share, '/'-separated, without leading or trailing slash; "" is the share root. */
    val directory: String,
    val credentials: SmbCredentials,
) {
    /** Share path of [relative] (relative to the browsing root, decoded), '/'-separated. */
    fun sharePath(relative: String): String =
        (directory.split('/') + relative.split('/')).filter { it.isNotEmpty() }.joinToString("/")

    /** `smb://host[:port]/share/dir/…` for [relative]; credentials are looked up again at playback, never put in the URL. */
    fun urlFor(relative: String): String {
        val authorityHost = if (':' in host) "[$host]" else host
        val builder = Uri.Builder()
            .scheme("smb")
            .encodedAuthority(if (port == DEFAULT_PORT) authorityHost else "$authorityHost:$port")
            .appendPath(share)
        sharePath(relative).split('/').filter { it.isNotEmpty() }.forEach { builder.appendPath(it) }
        return builder.build().toString()
    }

    companion object {
        const val DEFAULT_PORT = 445

        /** An endpoint whose browsing root is [path] inside [share], for reading one file from a `smb://` URL. */
        fun forFile(host: String, port: Int, share: String, path: String, credentials: SmbCredentials) =
            SmbEndpoint(host, port, share, path.trim('/'), credentials)

        fun parse(address: String, username: String, password: String, rootPath: String = "/"): SmbEndpoint {
            var text = address.trim().replace('\\', '/')
            val schemeEnd = text.indexOf("://")
            if (schemeEnd >= 0) {
                if (!text.substring(0, schemeEnd).equals("smb", ignoreCase = true)) {
                    throw RemoteException(RemoteException.Reason.InvalidAddress, address)
                }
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
            var port = DEFAULT_PORT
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
                .map { Uri.decode(it).trim() }
                .filter { it.isNotEmpty() }
            if (segments.isEmpty()) {
                // Listing a server's shares needs DCE/RPC, which is not supported: the share must be named. The detail is the expected form.
                throw RemoteException(RemoteException.Reason.InvalidAddress, "smb://host/share")
            }

            val rawUser = username.ifBlank { addressUser }
            val pass = if (username.isBlank()) addressPassword else password
            // "DOMAIN\user" carries the domain; "user@domain" is passed on as it is (a UPN).
            val domain = rawUser.substringBefore('\\', "")
            val user = rawUser.substringAfter('\\')
            return SmbEndpoint(
                host = host,
                port = port,
                share = segments.first(),
                directory = segments.drop(1).joinToString("/"),
                credentials = SmbCredentials(user, pass, domain),
            )
        }
    }
}

/**
 * Shared, reference-counted SMB sessions. Connecting costs several round trips (negotiate, session
 * setup, tree connect), and ExoPlayer opens a new data source on every seek, so connections are kept
 * for a short while after the last use and dropped when they fail.
 */
object SmbConnections {
    private const val IDLE_CLOSE_MS = 60_000L

    class Lease internal constructor(internal val entry: Entry) {
        val share: DiskShare get() = entry.share

        /** Largest read the server accepts in one request. */
        val maxReadSize: Int get() = entry.maxReadSize
    }

    internal class Entry(
        val key: String,
        val client: SMBClient,
        val connection: Connection,
        val session: Session,
        val share: DiskShare,
        val maxReadSize: Int,
    ) {
        var inUse = 0
        var lastUsed = System.currentTimeMillis()

        fun close() {
            runCatching { share.close() }
            runCatching { session.close() }
            runCatching { connection.close() }
            runCatching { client.close() }
        }
    }

    private val entries = HashMap<String, Entry>()
    private var timer: Timer? = null

    private val config: SmbConfig by lazy {
        SmbConfig.builder()
            .withTimeout(15, TimeUnit.SECONDS)
            .withSoTimeout(30, TimeUnit.SECONDS)
            .build()
    }

    private fun keyOf(endpoint: SmbEndpoint): String {
        val c = endpoint.credentials
        return "${endpoint.host.lowercase()}:${endpoint.port}|${c.domain}\\${c.username}|${c.password.hashCode()}|${endpoint.share.lowercase()}"
    }

    /** Blocking: connects when there is no live connection yet. Call [release] when done. */
    fun acquire(endpoint: SmbEndpoint): Lease {
        val key = keyOf(endpoint)
        synchronized(this) {
            entries[key]?.let { existing ->
                if (existing.connection.isConnected) {
                    existing.inUse++
                    existing.lastUsed = System.currentTimeMillis()
                    return Lease(existing)
                }
                entries.remove(key)
                existing.close()
            }
        }
        // Connect outside the lock so one slow server doesn't block the others.
        val created = connect(key, endpoint)
        synchronized(this) {
            val raced = entries[key]
            if (raced != null && raced.connection.isConnected) {
                created.close()
                raced.inUse++
                raced.lastUsed = System.currentTimeMillis()
                return Lease(raced)
            }
            created.inUse = 1
            entries[key] = created
            startTimer()
            return Lease(created)
        }
    }

    fun release(lease: Lease) {
        synchronized(this) {
            lease.entry.inUse = (lease.entry.inUse - 1).coerceAtLeast(0)
            lease.entry.lastUsed = System.currentTimeMillis()
        }
    }

    /** Drops a connection that failed, so the next [acquire] opens a new one. */
    fun discard(lease: Lease) {
        synchronized(this) {
            if (entries[lease.entry.key] === lease.entry) entries.remove(lease.entry.key)
        }
        lease.entry.close()
    }

    private fun connect(key: String, endpoint: SmbEndpoint): Entry {
        val client = SMBClient(config)
        try {
            val connection = client.connect(endpoint.host, endpoint.port)
            val session = connection.authenticate(endpoint.credentials.toAuthenticationContext())
            val share = session.connectShare(endpoint.share) as? DiskShare
                ?: throw RemoteException(RemoteException.Reason.InvalidAddress, "${endpoint.share} is not a file share")
            return Entry(
                key = key,
                client = client,
                connection = connection,
                session = session,
                share = share,
                maxReadSize = connection.negotiatedProtocol.maxReadSize.coerceIn(MIN_READ, MAX_READ),
            )
        } catch (e: Throwable) {
            runCatching { client.close() }
            throw e
        }
    }

    private fun startTimer() {
        if (timer != null) return
        timer = Timer("smb-idle", true).also { t ->
            t.schedule(
                timerTask { sweep() },
                IDLE_CLOSE_MS / 2,
                IDLE_CLOSE_MS / 2,
            )
        }
    }

    private fun sweep() {
        val expired = ArrayList<Entry>()
        synchronized(this) {
            val now = System.currentTimeMillis()
            val iterator = entries.values.iterator()
            while (iterator.hasNext()) {
                val e = iterator.next()
                if (e.inUse == 0 && now - e.lastUsed >= IDLE_CLOSE_MS) {
                    iterator.remove()
                    expired += e
                }
            }
            if (entries.isEmpty()) {
                timer?.cancel()
                timer = null
            }
        }
        expired.forEach { it.close() }
    }

    /**
     * Runs [block] on a pooled connection. A failure other than an SMB status (a dropped connection,
     * for example one the server closed while idle) discards the connection and tries once more on a new one.
     */
    fun <T> withShare(endpoint: SmbEndpoint, block: (Lease) -> T): T {
        var attempt = 0
        while (true) {
            val lease = acquire(endpoint)
            try {
                return block(lease)
            } catch (e: RemoteException) {
                throw e
            } catch (e: SMBApiException) {
                // An ordinary status (not found, access denied…) is the answer; a dead session is not.
                if (e.status !in SESSION_LOST) throw e
                discard(lease)
                if (attempt++ >= 1) throw e
            } catch (e: Exception) {
                discard(lease)
                if (attempt++ >= 1) throw e
            } finally {
                release(lease)
            }
        }
    }

    private val SESSION_LOST = setOf(
        NtStatus.STATUS_USER_SESSION_DELETED,
        NtStatus.STATUS_NETWORK_SESSION_EXPIRED,
        NtStatus.STATUS_NETWORK_NAME_DELETED,
        NtStatus.STATUS_CONNECTION_DISCONNECTED,
        NtStatus.STATUS_CONNECTION_RESET,
    )

    private const val MIN_READ = 64 * 1024
    private const val MAX_READ = 1024 * 1024
}

/** Maps SMBJ and socket failures onto the errors the shared browser page knows how to show. */
internal fun Throwable.toRemoteException(): RemoteException = when (this) {
    is RemoteException -> this
    is SMBApiException -> when (status) {
        NtStatus.STATUS_LOGON_FAILURE,
        NtStatus.STATUS_ACCOUNT_DISABLED,
        NtStatus.STATUS_PASSWORD_EXPIRED,
        NtStatus.STATUS_LOGON_TYPE_NOT_GRANTED,
        -> RemoteException(RemoteException.Reason.Unauthorized, null, this)

        NtStatus.STATUS_ACCESS_DENIED -> RemoteException(RemoteException.Reason.Forbidden, null, this)

        NtStatus.STATUS_BAD_NETWORK_NAME ->
            RemoteException(RemoteException.Reason.NotFound, "Share not found", this)

        NtStatus.STATUS_OBJECT_NAME_NOT_FOUND,
        NtStatus.STATUS_OBJECT_PATH_NOT_FOUND,
        NtStatus.STATUS_NO_SUCH_FILE,
        NtStatus.STATUS_NOT_A_DIRECTORY,
        -> RemoteException(RemoteException.Reason.NotFound, null, this)

        else -> RemoteException(RemoteException.Reason.Server, message, this)
    }

    is IOException -> RemoteException(RemoteException.Reason.Network, message, this)
    is SMBRuntimeException ->
        if (cause is IOException) RemoteException(RemoteException.Reason.Network, message, this)
        else RemoteException(RemoteException.Reason.Server, message, this)

    else -> RemoteException(RemoteException.Reason.Server, message, this)
}

/** SMB2/3 file shares (Windows, Samba, NAS). Lists one directory at a time; playback goes through [SmbDataSource]. */
class SmbProvider(private val endpoint: SmbEndpoint) : RemoteProvider {

    override suspend fun checkConnection() {
        withLease { lease ->
            if (endpoint.directory.isNotEmpty() && !lease.share.folderExists(endpoint.directory.toSharePath())) {
                throw RemoteException(RemoteException.Reason.NotFound)
            }
        }
    }

    override suspend fun list(path: String): List<RemoteEntry> = withLease { lease ->
        val shareDir = endpoint.sharePath(path)
        lease.share.list(shareDir.toSharePath()).mapNotNull { info ->
            val name = info.fileName
            val attributes = info.fileAttributes
            // "." and "..", dot files, and hidden/system entries ("System Volume Information", "$RECYCLE.BIN") are never media.
            if (name == "." || name == ".." || name.startsWith(".")) return@mapNotNull null
            if (attributes and ATTRIBUTE_HIDDEN != 0L || attributes and ATTRIBUTE_SYSTEM != 0L) return@mapNotNull null
            val isDir = attributes and ATTRIBUTE_DIRECTORY != 0L
            val childPath = if (path.isEmpty()) name else "$path/$name"
            RemoteEntry(
                name = name,
                path = childPath,
                isDirectory = isDir,
                sizeBytes = if (isDir) 0L else info.endOfFile,
                modifiedMs = runCatching { info.lastWriteTime.toEpochMillis() }.getOrDefault(0L),
                url = if (isDir) null else endpoint.urlFor(childPath),
            )
        }
    }

    private suspend fun <T> withLease(block: (SmbConnections.Lease) -> T): T = withContext(Dispatchers.IO) {
        try {
            SmbConnections.withShare(endpoint, block)
        } catch (e: Exception) {
            if (e is kotlinx.coroutines.CancellationException) throw e
            throw e.toRemoteException()
        }
    }

    private fun String.toSharePath(): String = replace('/', '\\')

    private companion object {
        const val ATTRIBUTE_HIDDEN = 0x2L
        const val ATTRIBUTE_SYSTEM = 0x4L
        const val ATTRIBUTE_DIRECTORY = 0x10L
    }
}
