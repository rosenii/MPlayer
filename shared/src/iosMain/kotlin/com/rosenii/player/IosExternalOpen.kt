@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class)

package com.rosenii.player

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.rosenii.player.library.LocalMediaTypes
import platform.Foundation.NSApplicationSupportDirectory
import platform.Foundation.NSURL

/** Files and links handed to the app by another app ("Open with", share sheet, Files app). */
object IosExternalOpen {
    var pending by mutableStateOf<ExternalOpen?>(null)
        private set

    /** Called from Swift's `.onOpenURL`; the composition handles and consumes the request. */
    fun open(url: NSURL) {
        val address = url.absoluteString ?: return
        val name = url.lastPathComponent
        val title = name?.substringBeforeLast('.')?.takeIf { it.isNotBlank() } ?: name
        val extension = name?.substringAfterLast('.', "")?.lowercase().orEmpty()
        val mime = when (LocalMediaTypes.isVideo(name.orEmpty())) {
            true -> "video/*"
            false -> "audio/*"
            null -> when (extension) {
                "jpg", "jpeg", "png", "webp", "gif", "bmp", "heic" -> "image/*"
                else -> null
            }
        }
        pending = ExternalOpen(listOf(ExternalItem(address, title, mime)))
    }

    fun consume() {
        pending = null
    }
}
