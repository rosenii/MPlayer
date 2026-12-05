package com.rosenii.player.network

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.Request
import org.json.JSONObject

/** Intro and credits positions an Emby server marked on a video, in milliseconds. Any of them may be missing. */
data class SkipMarkers(val introStartMs: Long?, val introEndMs: Long?, val creditsStartMs: Long?) {
    val hasIntro: Boolean get() = introEndMs != null
    val isEmpty: Boolean get() = introEndMs == null && creditsStartMs == null
}

/**
 * Reads Emby's chapter markers (MarkerType IntroStart / IntroEnd / CreditsStart) for a playback URL the app
 * built (`<server>/Videos/<id>/stream`). Anything else, or any failure, gives null. The Emby token is added
 * by the shared HTTP client for the source's own address.
 */
object EmbySkipMarkers {
    private const val TICKS_PER_MS = 10_000L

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
            client.newCall(Request.Builder().url(itemsUrl).get().build()).execute().use { reply ->
                if (!reply.isSuccessful) return@withContext null
                val item = JSONObject(reply.body?.string() ?: return@withContext null)
                    .optJSONArray("Items")?.optJSONObject(0) ?: return@withContext null
                val chapters = item.optJSONArray("Chapters") ?: return@withContext null
                var introStart: Long? = null
                var introEnd: Long? = null
                var credits: Long? = null
                for (i in 0 until chapters.length()) {
                    val chapter = chapters.optJSONObject(i) ?: continue
                    val ms = chapter.optLong("StartPositionTicks", -1L).takeIf { it >= 0 }?.div(TICKS_PER_MS) ?: continue
                    when (chapter.optString("MarkerType")) {
                        "IntroStart" -> introStart = ms
                        "IntroEnd" -> introEnd = ms
                        "CreditsStart" -> credits = ms
                    }
                }
                SkipMarkers(introStart, introEnd, credits).takeUnless { it.isEmpty }
            }
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            null
        }
    }
}
