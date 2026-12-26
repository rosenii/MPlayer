package com.rosenii.player.network

import android.content.Context
import androidx.media3.datasource.DataSource
import java.io.File

/** mpv build: whole songs as files, filled by [MpvStreamProxy]. */
internal fun musicAudioStore(context: Context, maxBytes: () -> Long, onRemoved: (String) -> Unit): MusicAudioStore {
    // The Media3 build's cache has another format: after switching builds it would only take up space.
    File(context.cacheDir, "net_music").deleteRecursively()
    return MpvFileCache(File(context.cacheDir, "net_music_mpv"), maxBytes, onRemoved)
}

// PlaybackService still builds an idle ExoPlayer; goes away when that moves to src/nompv.
fun musicCacheSources(@Suppress("UNUSED_PARAMETER") context: Context, upstream: DataSource.Factory): DataSource.Factory =
    upstream
