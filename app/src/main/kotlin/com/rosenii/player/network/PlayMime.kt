package com.rosenii.player.network

import java.util.Collections

/**
 * Stream types found out by looking at a VOD link (an HLS playlist behind a link with no `.m3u8` in it). ExoPlayer
 * only recognises HLS by the extension or an explicit MIME type, so the playback service asks here.
 */
object PlayMime {
    const val HLS = "application/x-mpegURL"
    private const val MAX = 128

    private val byUrl: MutableMap<String, String> = Collections.synchronizedMap(
        object : LinkedHashMap<String, String>(16, 0.75f, true) {
            override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, String>?): Boolean = size > MAX
        },
    )

    fun register(url: String, mime: String) {
        byUrl[url] = mime
    }

    fun of(url: String?): String? = url?.let { byUrl[it] }
}
