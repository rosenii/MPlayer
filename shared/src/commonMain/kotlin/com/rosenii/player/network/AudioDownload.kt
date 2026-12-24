package com.rosenii.player.network

/** Naming helpers shared by the song downloaders of both platforms. */
object AudioDownload {
    private val AUDIO_EXTENSION = Regex("\\.(mp3|m4a|aac|flac|wav|ogg|opus|wma|ape)$", RegexOption.IGNORE_CASE)

    /** File extension for a song stream: from its address when it has one, else from the Content-Type. */
    fun extensionOf(url: String, contentType: String?): String {
        val path = url.substringBefore('?').substringBefore('#')
        AUDIO_EXTENSION.find(path)?.let { return it.groupValues[1].lowercase() }
        val type = contentType?.substringBefore(';')?.trim()?.lowercase().orEmpty()
        return when {
            "mpeg" in type || "mp3" in type -> "mp3"
            "flac" in type -> "flac"
            "aac" in type -> "aac"
            "mp4" in type || "m4a" in type -> "m4a"
            "ogg" in type -> "ogg"
            "wav" in type -> "wav"
            else -> "mp3"
        }
    }

    fun mimeOf(extension: String): String = when (extension) {
        "mp3" -> "audio/mpeg"
        "m4a" -> "audio/mp4"
        "aac" -> "audio/aac"
        "flac" -> "audio/flac"
        "wav" -> "audio/x-wav"
        "ogg", "opus" -> "audio/ogg"
        "wma" -> "audio/x-ms-wma"
        else -> "audio/*"
    }

    fun safeName(name: String): String =
        name.replace(Regex("[\\\\/:*?\"<>|\\u0000-\\u001f]"), "_").trim().take(120).ifEmpty { "song" }
}
