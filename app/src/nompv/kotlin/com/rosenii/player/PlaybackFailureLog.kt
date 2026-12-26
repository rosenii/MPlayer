package com.rosenii.player

import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.HttpDataSource
import java.io.PrintWriter
import java.io.StringWriter

/** The player reported [error] while playing [item]; Android's Media3 details are added to the shared log. */
@UnstableApi
fun logPlaybackFailure(item: MediaItem?, positionMs: Long, error: PlaybackException) {
    if (!AppLog.enabled) return
    val detail = buildString {
        val name = item?.mediaMetadata?.title?.toString()
        if (!name.isNullOrBlank()) appendLine("title: $name")
        item?.localConfiguration?.uri?.let { appendLine("uri: ${AppLog.redact(it.toString())}") }
        item?.localConfiguration?.mimeType?.let { appendLine("mime: $it") }
        appendLine("position: ${positionMs}ms")
        appendLine("error: ${error.errorCodeName} (${error.errorCode})")
        // A refused request: what the server answered (a "referer not allowed" page, a CDN block, ...) says why.
        generateSequence<Throwable>(error) { it.cause }
            .filterIsInstance<HttpDataSource.InvalidResponseCodeException>()
            .firstOrNull()
            ?.let { http ->
                appendLine("http: ${http.responseCode} ${http.responseMessage.orEmpty()}")
                http.headerFields.forEach { (k, v) -> if (k != null) appendLine("  $k: ${v.joinToString(", ").take(200)}") }
                val body = runCatching { String(http.responseBody, Charsets.UTF_8).trim().take(300) }.getOrDefault("")
                if (body.isNotEmpty()) appendLine("body: ${AppLog.redact(body)}")
            }
        appendLine()
        append(StringWriter().also { error.printStackTrace(PrintWriter(it)) }.toString())
    }
    AppLog.playback("${error.errorCodeName}: ${error.message ?: error.javaClass.simpleName}", detail)
}
