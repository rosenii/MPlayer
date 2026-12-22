package com.rosenii.player.library

import android.content.Context
import android.os.Handler
import android.os.Looper
import java.io.File
import java.util.concurrent.Executors

private val writer = Executors.newSingleThreadExecutor { Thread(it, "playlist-writer").apply { isDaemon = true } }

/** The shared [PlaylistStore] over filesDir/playlists.json: too large for SharedPreferences. */
fun PlaylistStore(context: Context): PlaylistStore = PlaylistStore(FilePlaylistStorage(context.applicationContext.filesDir))

private class FilePlaylistStorage(private val dir: File) : PlaylistStorage {
    private val file = File(dir, "playlists.json")

    override fun <T> load(parse: (String?) -> T, deliver: (T) -> Unit) {
        writer.execute {
            val value = parse(runCatching { if (file.exists()) file.readText() else null }.getOrNull())
            Handler(Looper.getMainLooper()).post { deliver(value) }
        }
    }

    override fun save(produce: () -> String) {
        // The file is replaced as a whole, so a crash never leaves half of it.
        writer.execute {
            runCatching {
                val text = produce()
                val temp = File(dir, "${file.name}.tmp")
                temp.writeText(text)
                if (!temp.renameTo(file)) {
                    file.writeText(text)
                    temp.delete()
                }
            }
        }
    }
}
