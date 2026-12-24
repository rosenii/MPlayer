@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class)

package com.rosenii.player.player

import com.rosenii.player.iosHttp
import kotlinx.coroutines.CancellationException

actual suspend fun fetchDanmakuText(url: String, maxBytes: Long): String? = try {
    val response = iosHttp(
        url = url,
        headers = mapOf(
            "User-Agent" to
                "Mozilla/5.0 (Linux; Android 14; Pixel 8) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/124.0.0.0 Mobile Safari/537.36",
        ),
        timeoutSeconds = 30.0,
    )
    if (response.status !in 200..299 || (response.data?.length?.toLong() ?: 0L) > maxBytes) null else response.text
} catch (e: CancellationException) {
    throw e
} catch (_: Exception) {
    null
}
