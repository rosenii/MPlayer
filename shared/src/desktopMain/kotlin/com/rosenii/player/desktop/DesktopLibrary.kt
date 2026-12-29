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

internal val videoTypes = setOf("mp4", "mkv", "avi", "mov", "webm", "flv", "ts", "m2ts", "wmv", "m4v", "mpg", "mpeg", "rmvb", "3gp")
internal val musicTypes = setOf("mp3", "flac", "m4a", "aac", "wav", "ogg", "opus", "wma", "ape", "alac", "aiff", "dsf", "dff")

private val imageTypes = setOf("jpg", "jpeg", "png", "gif", "bmp", "webp")

private const val SHORT_AUDIO_LIMIT_MS = 60_000L

/** Stops a directory junction that points back to a parent from being followed for ever. */
private const val MAX_SCAN_DEPTH = 32

/** Never holds the user's media; only skipped below a chosen folder. */
private val systemFolders = setOf("\$recycle.bin", "system volume information")

/** Every video, song and picture below [roots]. Folders that cannot be read are skipped. Call off the UI thread. */
internal fun scanLibrary(
    roots: List<File>,
    filterShortAudio: Boolean = false,
    checkCancelled: () -> Unit = {},
): MediaLibrary {
    var id = 0L
    val local = System.getenv("LOCALAPPDATA") ?: System.getProperty("user.home")
    val cache = TagCache(File(local, "MPlayer/tags.cache"))
    val windows = System.getenv("SystemRoot")?.let(::File)
    val all = roots.asSequence()
        // A drive root counts as hidden on Windows, so a chosen folder is always entered.
        .flatMap { root ->
            root.walkTopDown()
                .maxDepth(MAX_SCAN_DEPTH)
                .onEnter {
                    checkCancelled()
                    it == root || (!it.isHidden && it.name.lowercase() !in systemFolders && it != windows)
                }
        }
        .filter { it.isFile }
        // Chosen folders may lie inside one another.
        .distinctBy { it.absolutePath }
        .mapNotNull { file ->
            checkCancelled()
            // One bad file must not lose the whole library.
            runCatching {
                val type = file.extension.lowercase()
                val isVideo = type in videoTypes
                val isImage = type in imageTypes
                if (!isVideo && !isImage && type !in musicTypes) return@runCatching null
                val folder = file.parentFile
                val tags = if (isVideo || isImage) AudioTags() else cache.get(file)
                // Unknown lengths are kept.
                if (!isVideo && !isImage && filterShortAudio && tags.durationMs in 1..SHORT_AUDIO_LIMIT_MS) return@runCatching null
                MediaEntry(
                    id = ++id,
                    uri = file.toURI().toString(),
                    fileName = file.name,
                    title = tags.title ?: file.nameWithoutExtension,
                    artist = tags.artist,
                    album = tags.album,
                    durationMs = tags.durationMs,
                    dateAddedMs = file.lastModified(),
                    sizeBytes = file.length(),
                    mimeType = null,
                    folderPath = folder.absolutePath,
                    folderName = folder.name.ifEmpty { folder.absolutePath },
                    isVideo = isVideo,
                )
            }.getOrNull()
        }
        .toList()
        .sortedByDescending { it.dateAddedMs }
    cache.save()
    // Pictures are kept apart: [MediaLibrary.items] are the playable files.
    val (images, items) = all.partition { it.fileName.substringAfterLast('.').lowercase() in imageTypes }
    return MediaLibrary(
        items = items,
        videos = items.filter { it.isVideo },
        music = items.filterNot { it.isVideo },
        images = images,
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
