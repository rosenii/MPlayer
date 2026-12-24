package com.rosenii.player.player

import com.rosenii.player.network.HttpClients
import kotlinx.coroutines.CancellationException
import okhttp3.Request

actual suspend fun fetchDanmakuText(url: String, maxBytes: Long): String? = try {
    val request = Request.Builder()
        .url(url)
        .header("User-Agent", "Mozilla/5.0 (Linux; Android 14; Pixel 8) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/124.0.0.0 Mobile Safari/537.36")
        .build()
    HttpClients.forPin("").newCall(request).execute().use { response ->
        if (!response.isSuccessful || response.body.contentLength() > maxBytes) return@use null
        response.body.string()
    }
} catch (e: CancellationException) {
    throw e
} catch (_: Exception) {
    null
}
