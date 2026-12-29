package com.rosenii.player.desktop

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import com.rosenii.player.library.MetaFiles
import java.io.File
import java.nio.file.Files
import java.nio.file.StandardCopyOption.REPLACE_EXISTING

/** Bumped when lyrics or a cover were stored, so the music page reads them again. */
internal var desktopSongMetaVersion by mutableIntStateOf(0)

/**
 * %APPDATA%\MPlayer\song_meta: lyrics and covers fetched for local songs. The song's folder is never written to.
 * No .bak copies (unlike [writeAtomically]): a lost file is only fetched again.
 */
internal class DirectoryMetaFiles(
    private val dir: File = File(System.getenv("APPDATA") ?: System.getProperty("user.home"), "MPlayer/song_meta"),
) : MetaFiles {
    override fun read(name: String): ByteArray? = File(dir, name).takeIf { it.isFile }?.readBytes()

    override fun write(name: String, bytes: ByteArray) {
        dir.mkdirs()
        val temp = File.createTempFile("write", ".tmp", dir)
        try {
            temp.writeBytes(bytes)
            Files.move(temp.toPath(), File(dir, name).toPath(), REPLACE_EXISTING)
        } finally {
            temp.delete()
        }
    }

    override fun oldestFirst(): List<String> {
        val files = dir.listFiles().orEmpty()
        // Reading every date is only worth it once the directory is large enough to be trimmed.
        if (files.size <= 3000) return files.map { it.name }
        return files.map { it.name to it.lastModified() }.sortedBy { it.second }.map { it.first }
    }

    override fun delete(name: String) {
        File(dir, name).delete()
    }
}
