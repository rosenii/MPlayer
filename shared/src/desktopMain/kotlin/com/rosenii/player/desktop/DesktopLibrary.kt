package com.rosenii.player.desktop

import com.rosenii.player.library.MediaEntry
import com.rosenii.player.library.MediaFolder
import com.rosenii.player.library.MediaLibrary
import java.awt.Desktop
import java.awt.FileDialog
import java.awt.Frame
import java.io.File
import java.net.URI
import javax.swing.JFileChooser

private val videoTypes = setOf("mp4", "mkv", "avi", "mov", "webm", "flv", "ts", "m2ts", "wmv", "m4v", "mpg", "mpeg", "rmvb", "3gp")
private val musicTypes = setOf("mp3", "flac", "m4a", "aac", "wav", "ogg", "opus", "wma", "ape", "alac", "aiff", "dsf", "dff")

/** Every video and song below [root]. Folders that cannot be read are skipped. Call off the UI thread. */
internal fun scanLibrary(root: File): MediaLibrary {
    var id = 0L
    val items = root.walkTopDown()
        .onEnter { !it.isHidden || it == root }
        .filter { it.isFile }
        .mapNotNull { file ->
            val type = file.extension.lowercase()
            val isVideo = type in videoTypes
            if (!isVideo && type !in musicTypes) return@mapNotNull null
            val folder = file.parentFile
            MediaEntry(
                id = ++id,
                uri = file.toURI().toString(),
                fileName = file.name,
                title = file.nameWithoutExtension,
                artist = null,
                album = null,
                durationMs = 0L,
                dateAddedMs = file.lastModified(),
                sizeBytes = file.length(),
                mimeType = null,
                folderPath = folder.absolutePath,
                folderName = folder.name.ifEmpty { folder.absolutePath },
                isVideo = isVideo,
            )
        }
        .toList()
        .sortedByDescending { it.dateAddedMs }
    return MediaLibrary(
        items = items,
        videos = items.filter { it.isVideo },
        music = items.filterNot { it.isVideo },
        folders = items.groupBy { it.folderPath }.map { (path, files) -> MediaFolder(path, files.first().folderName, files) },
    )
}

internal fun chooseFolder(): File? {
    val chooser = JFileChooser().apply { fileSelectionMode = JFileChooser.DIRECTORIES_ONLY }
    return if (chooser.showOpenDialog(null) == JFileChooser.APPROVE_OPTION) chooser.selectedFile else null
}

internal fun chooseFile(): File? {
    val dialog = FileDialog(null as Frame?)
    dialog.isVisible = true
    return dialog.file?.let { File(dialog.directory, it) }
}

internal fun trash(entry: MediaEntry) {
    runCatching { Desktop.getDesktop().moveToTrash(File(URI(entry.uri))) }
}

internal fun rename(entry: MediaEntry, newName: String) {
    runCatching {
        val file = File(URI(entry.uri))
        val name = newName.trim()
        if (name.isEmpty() || name.any { it in "\\/:*?\"<>|" }) return
        val suffix = ".${file.extension}"
        val target = File(file.parentFile, if (name.endsWith(suffix, ignoreCase = true)) name else name + suffix)
        if (!target.exists()) file.renameTo(target)
    }
}
