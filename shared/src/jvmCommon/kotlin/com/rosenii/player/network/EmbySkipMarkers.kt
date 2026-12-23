package com.rosenii.player.network

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.Request

/**
 * Reads Emby's chapter markers (MarkerType IntroStart / IntroEnd / CreditsStart) for a playback URL the app
 * built (`<server>/Videos/<id>/stream`). Anything else, or any failure, gives null. The Emby token is added
 * by the shared HTTP client for the source's own address.
 */
object EmbySkipMarkers {
    suspend fun fetch(playUrl: String): SkipMarkers? = withContext(Dispatchers.IO) {
        try {
            val url = playUrl.toHttpUrlOrNull() ?: return@withContext null
            val segments = url.pathSegments
            val at = segments.indexOfLast { it.equals("Videos", ignoreCase = true) }
            if (at < 0 || at + 2 >= segments.size || segments[at + 2] != "stream") return@withContext null
            val id = segments[at + 1]
            // <server>/<prefix>/Videos/<id>/stream  ->  <server>/<prefix>/Items?Ids=<id>&Fields=Chapters
            val itemsUrl = url.newBuilder().apply {
                repeat(segments.size - at) { removePathSegment(at) }
                addPathSegment("Items")
                query(null)
                addQueryParameter("Ids", id)
                addQueryParameter("Fields", "Chapters")
            }.build()
            val client = HttpClients.forPin("")
            client.newCall(Request.Builder().url(itemsUrl).get().build()).fetch { reply ->
                if (!reply.isSuccessful) return@fetch null
                parseSkipMarkers(reply.body?.string() ?: return@fetch null)
            }
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            null
        }
    }
}
