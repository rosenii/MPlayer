package com.rosenii.player

import androidx.compose.ui.graphics.ImageBitmap
import com.rosenii.player.ui.RemoteImageLoader
import com.rosenii.player.ui.decodeCardArtwork
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** iOS implementation of the shared [RemoteImageLoader]: iosHttp plus the shared decoder. */
internal object IosRemoteImageLoader : RemoteImageLoader {
    override suspend fun load(url: String): ImageBitmap? = try {
        val response = iosHttp(url, timeoutSeconds = 20.0, decodeText = false)
        val data = response.data
        if (response.status !in 200..299 || data == null || data.length.toLong() > 8L * 1024 * 1024) {
            null
        } else {
            withContext(Dispatchers.Default) { decodeCardArtwork(data.toByteArray()) }
        }
    } catch (e: CancellationException) {
        throw e
    } catch (_: Exception) {
        null
    }
}
