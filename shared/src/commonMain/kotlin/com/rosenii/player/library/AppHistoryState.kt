package com.rosenii.player.library

import androidx.compose.runtime.Stable
import com.rosenii.player.KeyValueStore
import com.rosenii.player.player.PlayerItem

/**
 * The app-level playback history, shared by Android and iOS.
 *
 * Android keeps one [PlaybackHistory] for local files, streams and VOD stops; iOS keeps the imported files, the
 * played stream addresses and the VOD resume positions in three stores, all of them shared [PlaybackHistory]
 * instances. Both profiles are held here so the roots and the player share one history API.
 */
@Stable
class AppHistoryState(
    /** The main history: Android's single store, iOS's imported-files store (keyed by file name). */
    val main: PlaybackHistory,
    /** Played stream addresses, kept apart on iOS; null when [main] holds them too (Android). */
    val streams: PlaybackHistory? = null,
    /** VOD resume positions, kept apart on iOS; null when they live in [main] (Android). */
    val vod: PlaybackHistory? = null,
) {
    /** True for the iOS profile: imported files are keyed by file name and streams / VOD stops have their own stores. */
    private val splitStores: Boolean get() = streams != null || vod != null

    /** The main history entries; iOS lists imported files from here. */
    val entries: List<RecentPlay> get() = main.entries

    /** Streamed addresses (iOS); for Android the entries are already part of [entries]. */
    val streamEntries: List<RecentPlay> get() = streams?.entries.orEmpty()

    private fun storeFor(uri: String): PlaybackHistory =
        if (splitStores && streams != null && uri.startsWith("http", ignoreCase = true)) streams else main

    fun positionFor(uri: String): Long = main.positionFor(uri)

    fun positionForStream(uri: String): Long = (streams ?: main).positionFor(uri)

    fun positionForVod(key: String): Long = (vod ?: main).positionFor(key)

    fun record(entry: RecentPlay) = storeFor(entry.uri).record(entry)

    fun markOpened(
        uri: String,
        title: String,
        artist: String?,
        isVideo: Boolean = false,
        now: Long = epochMillis(),
    ) = storeFor(uri).markOpened(uri, title, artist, isVideo, now)

    fun addValidListen(uri: String, title: String, artist: String?, now: Long = epochMillis()) =
        storeFor(uri).addValidListen(uri, title, artist, now)

    fun setArtwork(uri: String, artwork: String) = storeFor(uri).setArtwork(uri, artwork)

    fun remove(uri: String) {
        main.remove(uri)
        streams?.remove(uri)
    }

    fun clear() {
        main.clear()
        streams?.clear()
    }

    fun clear(video: Boolean) {
        main.clear(video)
        streams?.clear(video)
    }

    fun removeWhere(predicate: (RecentPlay) -> Boolean) {
        main.removeWhere(predicate)
        streams?.removeWhere(predicate)
    }

    fun retarget(oldUri: String, newUri: String, newTitle: String) {
        main.retarget(oldUri, newUri, newTitle)
        streams?.retarget(oldUri, newUri, newTitle)
    }

    // ---- imported local files (iOS profile, keyed by file name) ----------------------------

    fun localPosition(fileName: String): Long = main.positionFor(fileName)

    /** Moves [fileName] to the top. A file played to (nearly) its end is stored as finished (position 0). */
    fun recordLocal(fileName: String, positionMs: Long, durationMs: Long, now: Long, isVideo: Boolean) {
        val finished = durationMs > 0L && positionMs >= durationMs - FINISHED_MARGIN_MS
        main.markOpened(fileName, fileName, artist = null, isVideo = isVideo, now = now)
        main.record(
            RecentPlay(
                uri = fileName,
                title = fileName,
                isVideo = isVideo,
                durationMs = durationMs.coerceAtLeast(0L),
                positionMs = if (finished) 0L else positionMs.coerceAtLeast(0L),
                updatedAt = now,
            ),
        )
    }

    /** One more completed listen; first adds the file to the history when it is not there yet. */
    fun addLocalListen(fileName: String, now: Long) =
        main.addValidListen(fileName, fileName, artist = null, now = now)

    fun renameLocal(oldName: String, newName: String) = main.retarget(oldName, newName, newName)

    fun removeLocal(fileName: String) = main.remove(fileName)

    fun clearLocal(predicate: (RecentPlay) -> Boolean) = main.removeWhere(predicate)

    /** The address of a played item that can be reopened later; null for live / LAN / online songs. */
    fun replayableAddress(track: PlayerItem): String? = track.url.takeIf {
        track.localFileName == null &&
            isReplayableStream(
                it,
                live = track.live != null,
                lan = track.lanRequest != null,
                onlineSong = track.metaKey != null || track.pluginLyric != null || track.resolve != null,
            )
    }

    /** Stable history key of an online song (its favorite identity), so it can be resolved again when tapped. */
    private fun onlineHistoryUri(item: FavoriteItem): String = "online:${item.key}"

    // ---- player callbacks used by the shared playback state --------------------------------

    /** Records where playback is in the history. Called from the shared [PlayerController] position callback. */
    fun recordPosition(track: PlayerItem, positionMs: Long, durationMs: Long, now: Long) {
        if (track.live != null) return
        if (!splitStores) {
            // Android's single store keeps the address (content URI / stream URL) as the key.
            markOpened(track.url, track.title, track.artist, track.isVideo, now)
            record(
                RecentPlay(
                    uri = track.url,
                    title = track.title,
                    isVideo = track.isVideo,
                    durationMs = durationMs.coerceAtLeast(0L),
                    positionMs = positionMs.coerceAtLeast(0L),
                    updatedAt = now,
                    artist = track.artist,
                    artwork = track.artworkUrl,
                ),
            )
            return
        }
        val name = track.localFileName
        if (name != null) {
            recordLocal(name, positionMs, durationMs, now, track.isVideo)
            return
        }
        val online = track.favoriteItem?.takeIf { it.kind == FavoriteKind.NetworkSong }
        if (online != null) {
            streams?.record(
                RecentPlay(
                    uri = onlineHistoryUri(online),
                    title = track.title,
                    isVideo = track.isVideo,
                    durationMs = durationMs.coerceAtLeast(0L),
                    positionMs = 0L,
                    updatedAt = now,
                    artist = track.artist,
                    artwork = track.artworkUrl,
                    siteKey = online.siteKey,
                    itemId = online.target,
                    extra = online.extra,
                ),
            )
            return
        }
        val resumeKey = track.resumeKey
        if (resumeKey != null && positionMs > 0L && durationMs > 0L) {
            val finished = positionMs >= durationMs - FINISHED_MARGIN_MS
            vod?.record(
                RecentPlay(resumeKey, track.title, true, durationMs, if (finished) 0L else positionMs, now),
            )
            return
        }
        val address = replayableAddress(track) ?: return
        if (positionMs > 0L) {
            val finished = durationMs > 0L && positionMs >= durationMs - FINISHED_MARGIN_MS
            streams?.record(
                RecentPlay(
                    uri = address,
                    title = track.title,
                    isVideo = track.isVideo,
                    durationMs = durationMs.coerceAtLeast(0L),
                    positionMs = if (finished) 0L else positionMs,
                    updatedAt = now,
                    artist = track.artist,
                    artwork = track.artworkUrl,
                ),
            )
        }
    }

    /** One completed listen (videos are never counted). Called from the shared [PlayerController] listen callback. */
    fun recordListen(track: PlayerItem, now: Long) {
        if (track.isVideo || track.live != null) return
        if (!splitStores) {
            addValidListen(track.url, track.title, track.artist, now)
            return
        }
        val name = track.localFileName
        if (name != null) {
            addLocalListen(name, now)
            return
        }
        val online = track.favoriteItem?.takeIf { it.kind == FavoriteKind.NetworkSong }
        if (online != null) {
            streams?.addValidListen(
                onlineHistoryUri(online),
                track.title,
                track.artist,
                now,
                siteKey = online.siteKey,
                itemId = online.target,
                extra = online.extra,
            )
            return
        }
        replayableAddress(track)?.let { addValidListen(it, track.title, track.artist, now) }
    }

    companion object {
        const val FINISHED_MARGIN_MS = 3_000L

        /** Android's profile: one store holds every played item. */
        fun android(history: PlaybackHistory): AppHistoryState = AppHistoryState(history)

        /** iOS's profile: imported files, played streams and VOD resume positions in their own stores. */
        fun ios(store: KeyValueStore): AppHistoryState = AppHistoryState(
            main = localHistory(store),
            streams = PlaybackHistory(store, storeKey = "stream_history"),
            vod = PlaybackHistory(store, storeKey = "vod_resume"),
        )
    }
}
