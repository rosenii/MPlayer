package com.rosenii.player.player

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.provider.OpenableColumns
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import com.rosenii.player.PlaybackService
import com.rosenii.player.network.SearchSongs

/**
 * Connects to [PlaybackService] and exposes the resulting [MediaController] as a [Player].
 * The value is null until the connection is established.
 */
@Composable
fun rememberMediaController(): State<Player?> {
    val context = LocalContext.current
    val state = remember { mutableStateOf<Player?>(null) }
    // Connecting starts the playback service (it builds the player); that waits until the first frame is drawn.
    var ready by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        withFrameNanos { }
        ready = true
    }
    DisposableEffect(context, ready) {
        if (!ready) return@DisposableEffect onDispose { }
        val token = SessionToken(context, ComponentName(context, PlaybackService::class.java))
        val future = MediaController.Builder(context, token).buildAsync()
        future.addListener(
            {
                if (future.isDone && !future.isCancelled) {
                    state.value = runCatching { future.get() }.getOrNull()
                }
            },
            ContextCompat.getMainExecutor(context),
        )
        onDispose {
            state.value = null
            MediaController.releaseFuture(future)
        }
    }
    return state
}

/** Replaces the queue with [uri] and starts playback, optionally resuming at [startPositionMs]. */
fun Player.playUri(
    context: Context,
    uri: Uri,
    title: String? = null,
    startPositionMs: Long = 0L,
    /** The item is a song from the network: it joins the network music cache. */
    networkMusic: Boolean = false,
    /** The item is a song (local or network): it starts in the saved music play mode; anything else in list order. */
    music: Boolean = networkMusic,
) {
    runCatching {
        context.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }
    val item = MediaItem.Builder()
        .setUri(uri)
        .setRequestMetadata(songRequest(uri, networkMusic))
        .setMediaMetadata(
            MediaMetadata.Builder()
                .setTitle(title ?: displayName(context, uri))
                .build(),
        )
        .build()
    if (music) applyMusicPlayMode(context) else resetPlayMode()
    setMediaItem(item)
    if (startPositionMs > 0L) seekTo(startPositionMs)
    prepare()
    play()
}

/** A freshly started video / live item plays in list order: no shuffle, no looping (the service keeps the last mode otherwise). */
private fun Player.resetPlayMode() {
    shuffleModeEnabled = false
    repeatMode = Player.REPEAT_MODE_OFF
}

/** The music play mode the user last chose (shuffle / in order / repeat one), kept across restarts. */
object MusicPlayMode {
    const val PREF = "music_play_mode"
    const val SEQUENTIAL = 0
    const val SHUFFLE = 1
    const val REPEAT_ONE = 2

    private fun prefs(context: Context) =
        context.applicationContext.getSharedPreferences("settings", Context.MODE_PRIVATE)

    fun saved(context: Context): Int = prefs(context).getInt(PREF, SEQUENTIAL).coerceIn(SEQUENTIAL, REPEAT_ONE)

    fun save(context: Context, mode: Int) {
        prefs(context).edit().putInt(PREF, mode.coerceIn(SEQUENTIAL, REPEAT_ONE)).apply()
    }
}

/** A freshly started music queue plays in the mode the user chose last, instead of falling back to in order. */
private fun Player.applyMusicPlayMode(context: Context) {
    when (MusicPlayMode.saved(context)) {
        MusicPlayMode.SHUFFLE -> {
            shuffleModeEnabled = true
            repeatMode = Player.REPEAT_MODE_ALL
        }
        MusicPlayMode.REPEAT_ONE -> {
            shuffleModeEnabled = false
            repeatMode = Player.REPEAT_MODE_ONE
        }
        else -> {
            shuffleModeEnabled = false
            repeatMode = Player.REPEAT_MODE_ALL
        }
    }
}

/** One entry of a queue handed to [playQueue]. */
data class QueueItem(val uri: Uri, val title: String, val artist: String? = null)

/** Request metadata of a song; a network one is marked so the service caches it (Settings → Network music cache). */
private fun songRequest(uri: Uri, networkMusic: Boolean): MediaItem.RequestMetadata {
    val builder = MediaItem.RequestMetadata.Builder().setMediaUri(uri)
    val scheme = uri.scheme?.lowercase()
    if (networkMusic && (scheme == "http" || scheme == "https" || scheme == com.rosenii.player.network.LazySong.SCHEME)) {
        builder.setExtras(Bundle().apply { putBoolean(com.rosenii.player.network.NetworkMusicCache.EXTRA, true) })
    }
    return builder.build()
}

private fun QueueItem.toMediaItem(): MediaItem = MediaItem.Builder()
    .setUri(uri)
    .setRequestMetadata(songRequest(uri, networkMusic = true))
    .setMediaMetadata(MediaMetadata.Builder().setTitle(title).setArtist(artist).build())
    .build()

private fun MediaItem.uriString(): String? =
    (localConfiguration?.uri ?: requestMetadata.mediaUri)?.toString()

/**
 * What makes two queue entries "the same song". A music-source song is resolved to a different stream address on
 * every play, so it is identified by its source and id (see [SearchSongs]); anything else by its address.
 */
private fun songIdentity(uri: String): String =
    SearchSongs.find(uri)?.let { "${it.siteKey}\u0000${it.itemId}" } ?: uri

private fun MediaItem.identity(): String? = uriString()?.let(::songIdentity)

/**
 * Adds [item] to the queue that is playing and plays it: right after the current song, or, when the song is already
 * queued, where it is (its entry is refreshed with [item]'s newly resolved address, an old one may have expired).
 * Tapping the song that is playing just keeps it going. The rest of the queue stays as it is. Returns false when
 * nothing is queued (or playback is over), so the caller can start a new queue instead.
 */
fun Player.playInQueue(item: QueueItem): Boolean {
    if (mediaItemCount == 0 || playbackState == Player.STATE_IDLE || playbackState == Player.STATE_ENDED) return false
    val target = songIdentity(item.uri.toString())
    val current = currentMediaItemIndex
    if (getMediaItemAt(current).identity() == target) {
        if (!isPlaying) play()
        return true
    }
    val existing = (0 until mediaItemCount).firstOrNull { getMediaItemAt(it).identity() == target }
    val index = if (existing != null) {
        replaceMediaItem(existing, item.toMediaItem())
        existing
    } else {
        addMediaItem(current + 1, item.toMediaItem())
        current + 1
    }
    seekTo(index, 0L)
    play()
    return true
}

/**
 * Puts [item] right after the playing one. An item already in the queue is moved there instead of being
 * duplicated. Returns false when nothing is queued (or playback is over), so the caller can just play it.
 */
fun Player.playNext(item: QueueItem): Boolean {
    if (mediaItemCount == 0 || playbackState == Player.STATE_IDLE || playbackState == Player.STATE_ENDED) return false
    val current = currentMediaItemIndex
    val target = songIdentity(item.uri.toString())
    if (getMediaItemAt(current).identity() == target) return true
    val existing = (0 until mediaItemCount).firstOrNull { it != current && getMediaItemAt(it).identity() == target }
    if (existing != null) {
        moveMediaItem(existing, if (existing < current) current else current + 1)
    } else {
        addMediaItem(current + 1, item.toMediaItem())
    }
    return true
}

/** Swaps the playing song's stream for [item] (the same song at another quality), keeping the position and play state. */
fun Player.replaceCurrent(item: QueueItem, positionMs: Long) {
    if (mediaItemCount == 0) return
    val index = currentMediaItemIndex
    val resume = playWhenReady
    replaceMediaItem(index, item.toMediaItem())
    seekTo(index, positionMs.coerceAtLeast(0L))
    playWhenReady = resume
}

/** [playNext] for several songs, keeping their order. Returns false when nothing is queued. */
fun Player.playNextAll(items: List<QueueItem>): Boolean {
    if (mediaItemCount == 0 || playbackState == Player.STATE_IDLE || playbackState == Player.STATE_ENDED) return false
    items.asReversed().forEach { playNext(it) }
    return true
}

/**
 * Adds [items] to the end of the queue (songs that are already queued are skipped). Returns false when nothing
 * is loaded, so the caller can try again a moment later.
 */
fun Player.appendAll(items: List<QueueItem>): Boolean {
    if (mediaItemCount == 0 || playbackState == Player.STATE_IDLE) return false
    val existing = (0 until mediaItemCount).mapNotNullTo(HashSet()) { getMediaItemAt(it).identity() }
    val fresh = items.filter { existing.add(songIdentity(it.uri.toString())) }
    if (fresh.isNotEmpty()) addMediaItems(fresh.map { it.toMediaItem() })
    return true
}

/** Replaces the queue with [items], starts at [startIndex] and optionally resumes at [startPositionMs]. */
fun Player.playQueue(
    context: Context,
    items: List<QueueItem>,
    startIndex: Int,
    startPositionMs: Long = 0L,
) {
    items.getOrNull(startIndex)?.let { first ->
        runCatching {
            context.contentResolver.takePersistableUriPermission(first.uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
    }
    val mediaItems = items.map { it.toMediaItem() }
    applyMusicPlayMode(context)
    setMediaItems(mediaItems, startIndex.coerceIn(0, mediaItems.lastIndex), startPositionMs.coerceAtLeast(0L))
    prepare()
    play()
}

private fun displayName(context: Context, uri: Uri): String? =
    runCatching {
        context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
            if (c.moveToFirst()) c.getString(0) else null
        }
    }.getOrNull() ?: uri.lastPathSegment
