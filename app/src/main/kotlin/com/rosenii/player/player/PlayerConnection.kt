package com.rosenii.player.player

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.OpenableColumns
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import com.rosenii.player.PlaybackService

/**
 * Connects to [PlaybackService] and exposes the resulting [MediaController] as a [Player].
 * The value is null until the connection is established.
 */
@Composable
fun rememberMediaController(): State<Player?> {
    val context = LocalContext.current
    val state = remember { mutableStateOf<Player?>(null) }
    DisposableEffect(context) {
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
) {
    runCatching {
        context.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }
    val item = MediaItem.Builder()
        .setUri(uri)
        .setRequestMetadata(MediaItem.RequestMetadata.Builder().setMediaUri(uri).build())
        .setMediaMetadata(
            MediaMetadata.Builder()
                .setTitle(title ?: displayName(context, uri))
                .build(),
        )
        .build()
    setMediaItem(item)
    if (startPositionMs > 0L) seekTo(startPositionMs)
    prepare()
    play()
}

private fun displayName(context: Context, uri: Uri): String? =
    runCatching {
        context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
            if (c.moveToFirst()) c.getString(0) else null
        }
    }.getOrNull() ?: uri.lastPathSegment
