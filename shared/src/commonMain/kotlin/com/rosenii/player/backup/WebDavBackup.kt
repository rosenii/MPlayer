package com.rosenii.player.backup

import com.rosenii.player.network.WebDavListing
import com.rosenii.player.network.WebDavResource
import kotlin.io.encoding.Base64
import kotlin.io.encoding.ExperimentalEncodingApi
import kotlin.time.Clock
import kotlin.time.Instant

/** HTTP status of a failed WebDAV step. */
class WebDavBackupException(val status: Int) : Exception("HTTP $status")

/** Backups in the `MPlayerBackup` folder under the user's WebDAV address. */
class WebDavBackup(
    private val platform: BackupPlatform,
    address: String,
    private val username: String,
    private val password: String,
) {
    private val base = address.trim().trimEnd('/')
        .let { if ("://" in it) it else "https://$it" } + "/"
    private val folder = "$base$FOLDER/"

    @OptIn(ExperimentalEncodingApi::class)
    private fun headers(extra: Map<String, String> = emptyMap()): Map<String, String> =
        if (username.isEmpty() && password.isEmpty()) {
            extra
        } else {
            extra + ("Authorization" to "Basic " + Base64.encode("$username:$password".encodeToByteArray()))
        }

    /**
     * Throws unless the address itself answers as WebDAV with these credentials. [list] cannot tell: it takes a 404
     * for "nothing uploaded yet". Nothing is written on the server.
     */
    suspend fun test() {
        val response = platform.http("PROPFIND", base, headers(mapOf("Depth" to "0")), null)
        if (response.status != 207) throw WebDavBackupException(response.status)
    }

    /** File names, newest first (they start with their UTC time). Empty when nothing was uploaded yet. */
    suspend fun list(): List<String> {
        val response = platform.http("PROPFIND", folder, headers(mapOf("Depth" to "1")), null)
        if (response.status == 404) return emptyList()
        if (response.status !in 200..299) throw WebDavBackupException(response.status)
        val self = WebDavResource(folder, "", 0L, 0L, null, true).path
        return WebDavListing.children(response.body.orEmpty(), self)
            .filter { (name, item) -> !item.isCollection && name.startsWith(PREFIX) && name.endsWith(".json") }
            .map { it.name }
            .sortedDescending()
    }

    suspend fun upload(text: String) {
        // Fails harmlessly when the folder is already there; the PUT reports a real problem.
        platform.http("MKCOL", folder, headers(), null)
        val name = fileName(platform.storage.platform)
        val response = platform.http("PUT", folder + name, headers(mapOf("Content-Type" to "application/json")), text)
        if (response.status !in 200..299) throw WebDavBackupException(response.status)
    }

    /** [name] is one returned by [list], so it only holds characters that need no escaping. */
    suspend fun download(name: String): String {
        val response = platform.http("GET", folder + name, headers(), null)
        if (response.status !in 200..299) throw WebDavBackupException(response.status)
        return response.body.orEmpty()
    }

    companion object {
        private const val FOLDER = "MPlayerBackup"
        private const val PREFIX = "mplayer-"

        /** e.g. `mplayer-20261228-093000-android.json` (UTC). */
        fun fileName(platform: String): String {
            val iso = Instant.fromEpochMilliseconds(Clock.System.now().toEpochMilliseconds()).toString()
            val stamp = iso.take(10).replace("-", "") + "-" + iso.substring(11, 19).replace(":", "")
            return "$PREFIX$stamp-$platform.json"
        }
    }
}
