package com.rosenii.player.desktop

import com.rosenii.player.AppLog
import com.rosenii.player.library.PlaylistStorage
import java.io.File

/** %APPDATA%\MPlayer\playlists.json, the file a backup restore writes too. */
internal object DesktopPlaylistStorage : PlaylistStorage {
    private val file = File(System.getenv("APPDATA") ?: System.getProperty("user.home"), "MPlayer/playlists.json")

    @Volatile
    private var latest: (() -> String)? = null

    // Only the newest snapshot is worth writing: it holds everything before it.
    private val writer = CoalescingWriter(
        write = { latest?.let { writeAtomically(file, it().toByteArray()) } },
        onError = { AppLog.other("playlists.json", it) },
    )

    override fun <T> load(parse: (String?) -> T, deliver: (T) -> Unit) {
        val loaded = readRecovering(file) {
            val text = it.decodeToString().trim()
            text.startsWith("[") && text.endsWith("]")
        }
        if (loaded.recovered) AppLog.other("playlists.json", "Damaged file set aside as .corrupt")
        deliver(parse(loaded.bytes?.decodeToString()))
    }

    override fun save(produce: () -> String) {
        latest = produce
        writer.schedule()
    }

    fun flush(): Boolean = writer.flush()
}
