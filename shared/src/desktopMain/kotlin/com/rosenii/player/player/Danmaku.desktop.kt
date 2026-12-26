package com.rosenii.player.player

import java.net.HttpURLConnection
import java.net.URI
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

actual suspend fun fetchDanmakuText(url: String, maxBytes: Long): String? = withContext(Dispatchers.IO) {
    runCatching {
        val connection = URI(url).toURL().openConnection() as HttpURLConnection
        connection.connectTimeout = 10_000
        connection.readTimeout = 15_000
        try {
            if (connection.responseCode !in 200..299) return@runCatching null
            val limit = maxBytes.coerceIn(0L, Int.MAX_VALUE - 1L).toInt()
            val bytes = connection.inputStream.use { it.readNBytes(limit + 1) }
            if (bytes.size > limit) null else bytes.decodeToString()
        } finally {
            connection.disconnect()
        }
    }.getOrNull()
}
