package com.rosenii.player.player

import android.net.Uri
import android.os.Looper
import android.os.Bundle
import android.view.Surface
import android.view.SurfaceHolder
import android.view.SurfaceView
import android.view.TextureView
import androidx.media3.common.C
import androidx.media3.common.Format
import androidx.media3.common.TrackGroup
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.PlaybackException
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.common.SimpleBasePlayer
import androidx.media3.common.Timeline
import androidx.media3.common.Tracks
import androidx.media3.common.VideoSize
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import com.rosenii.player.library.LocalMediaTypes
import com.rosenii.player.network.SearchSongs
import com.rosenii.player.network.NetworkMusicCache

/**
 * The Media3 [Player] the session exposes to the UI while [PlayerController] owns the queue and playback state.
 * Calls from the app's player pages are translated to controller operations in the same process (no MediaController
 * binder), and the controller's state is presented back as a Media3 playlist. The ExoPlayer behind
 * [Media3PlayerEngine] is only the decoder and video surface; track selection and video output are forwarded to it.
 */
@OptIn(UnstableApi::class)
class ControllerPlayer(
    private val controller: PlayerController,
    exoPlayer: ExoPlayer,
) : SimpleBasePlayer(Looper.getMainLooper()) {
    private var enginePlayer: ExoPlayer = exoPlayer
    private val mediaItems = mutableListOf<MediaItem>()
    private var repeatRequested: Int = repeatOf(controller.playMode)
    private var shuffleRequested: Boolean = controller.playMode == QueueMode.Shuffle

    private val availableCommands = Player.Commands.Builder()
        .addAllReadOnlyCommands()
        .add(Player.COMMAND_PLAY_PAUSE)
        .add(Player.COMMAND_PREPARE)
        .add(Player.COMMAND_STOP)
        .add(Player.COMMAND_RELEASE)
        .add(Player.COMMAND_SEEK_TO_DEFAULT_POSITION)
        .add(Player.COMMAND_SEEK_IN_CURRENT_MEDIA_ITEM)
        .add(Player.COMMAND_SEEK_TO_PREVIOUS_MEDIA_ITEM)
        .add(Player.COMMAND_SEEK_TO_PREVIOUS)
        .add(Player.COMMAND_SEEK_TO_NEXT_MEDIA_ITEM)
        .add(Player.COMMAND_SEEK_TO_NEXT)
        .add(Player.COMMAND_SEEK_TO_MEDIA_ITEM)
        .add(Player.COMMAND_SET_SPEED_AND_PITCH)
        .add(Player.COMMAND_SET_REPEAT_MODE)
        .add(Player.COMMAND_SET_SHUFFLE_MODE)
        .add(Player.COMMAND_SET_MEDIA_ITEM)
        .add(Player.COMMAND_CHANGE_MEDIA_ITEMS)
        .add(Player.COMMAND_SET_VOLUME)
        .add(Player.COMMAND_SET_TRACK_SELECTION_PARAMETERS)
        .add(Player.COMMAND_SET_VIDEO_SURFACE)
        .build()

    private val exoListener = object : Player.Listener {
        override fun onTracksChanged(tracks: Tracks) {
            if (tracks.containsType(C.TRACK_TYPE_VIDEO)) controller.setCurrentTrackIsVideo(true)
            invalidateState()
        }

        override fun onTrackSelectionParametersChanged(parameters: androidx.media3.common.TrackSelectionParameters) {
            controller.updateVideoTrackDisabled(parameters.disabledTrackTypes.contains(C.TRACK_TYPE_VIDEO))
            invalidateState()
        }

        override fun onVideoSizeChanged(videoSize: VideoSize) = invalidateState()

        override fun onAudioSessionIdChanged(audioSessionId: Int) = invalidateState()

        override fun onPlaybackParametersChanged(playbackParameters: PlaybackParameters) = invalidateState()

        override fun onMediaMetadataChanged(mediaMetadata: MediaMetadata) {
            mediaMetadata.artworkUri?.toString()?.let { controller.updateCurrentArtwork(it) }
            invalidateState()
        }

        override fun onTimelineChanged(timeline: Timeline, reason: Int) = invalidateState()

        override fun onPlayerError(error: PlaybackException) = invalidateState()
    }

    init {
        controller.onChange = { invalidateState() }
        enginePlayer.addListener(exoListener)
    }

    /** The service rebuilt its ExoPlayer (Settings → Media3 / Audio output); follow it. */
    fun updateEnginePlayer(newPlayer: ExoPlayer) {
        enginePlayer.removeListener(exoListener)
        enginePlayer = newPlayer
        newPlayer.addListener(exoListener)
        invalidateState()
    }

    override fun getState(): State {
        val queue = controller.queue
        while (mediaItems.size > queue.size) mediaItems.removeAt(mediaItems.lastIndex)
        while (mediaItems.size < queue.size) mediaItems.add(fallbackMediaItem(queue[mediaItems.size]))

        val builder = State.Builder()
            .setAvailableCommands(availableCommands)
            .setPlayWhenReady(controller.playWhenReady, Player.PLAY_WHEN_READY_CHANGE_REASON_USER_REQUEST)
            .setRepeatMode(repeatOf(controller.playMode))
            .setShuffleModeEnabled(controller.playMode == QueueMode.Shuffle)
            .setVolume(controller.volume)
            .setPlaybackParameters(enginePlayer.playbackParameters)
            .setTrackSelectionParameters(enginePlayer.trackSelectionParameters)
            .setAudioAttributes(enginePlayer.audioAttributes)
            .setAudioSessionId(enginePlayer.audioSessionId)
            .setVideoSize(enginePlayer.videoSize)
            .setPlaylistMetadata(MediaMetadata.EMPTY)

        if (queue.isEmpty()) {
            return builder.setPlaybackState(Player.STATE_IDLE).build()
        }

        val current = controller.currentIndex.coerceIn(0, queue.lastIndex)
        val playlist = ArrayList<SimpleBasePlayer.MediaItemData>(queue.size)
        val seen = HashSet<String>()
        for (index in queue.indices) {
            val item = queue[index]
            // The cache is by index, and the controller replaces or reorders its queue without telling this player:
            // an entry left over from another song would keep that song's title and cover in the notification.
            val cached = mediaItems[index].takeIf { describes(it, item) } ?: fallbackMediaItem(item)
            val mediaItem = withLateMetadata(cached, item).also { mediaItems[index] = it }
            val isCurrent = index == current
            val uidBase = item.id.ifBlank { "item-$index" }
            val uid = if (seen.add(uidBase)) uidBase else "$uidBase#$index"
            val exoItem = if (isCurrent) enginePlayer.currentMediaItem else null
            val metadata = exoItem?.mediaMetadata?.takeIf { it.title != null || it.artworkUri != null }
                ?: mediaItem.mediaMetadata
            val durationMs = if (isCurrent && controller.durationMs > 0L) controller.durationMs else item.durationMs
            playlist += SimpleBasePlayer.MediaItemData.Builder(uid)
                .setMediaItem(mediaItem)
                .setMediaMetadata(metadata)
                .setTracks(if (isCurrent) currentTracks() else Tracks.EMPTY)
                .setDurationUs(if (durationMs > 0L) durationMs * 1000L else C.TIME_UNSET)
                .setDefaultPositionUs(0L)
                .setIsSeekable(true)
                .build()
        }

        val failure = controller.failure
        val playbackState = when {
            controller.status == PlayStatus.Failed -> Player.STATE_IDLE
            controller.status == PlayStatus.Loading || controller.buffering -> Player.STATE_BUFFERING
            controller.status == PlayStatus.Playing || controller.status == PlayStatus.Paused -> Player.STATE_READY
            controller.status == PlayStatus.Ended -> Player.STATE_ENDED
            else -> Player.STATE_IDLE
        }
        builder.setPlaylist(playlist)
            .setCurrentMediaItemIndex(current)
            .setContentPositionMs(controller.positionMs)
            .setContentBufferedPositionMs(SimpleBasePlayer.PositionSupplier.getConstant(controller.bufferedMs))
            .setTotalBufferedDurationMs(
                SimpleBasePlayer.PositionSupplier.getConstant(
                    (controller.bufferedMs - controller.positionMs).coerceAtLeast(0L),
                ),
            )
            .setPlaybackState(playbackState)
            .setIsLoading(playbackState == Player.STATE_BUFFERING)
        if (playbackState == Player.STATE_IDLE && failure != null) {
            val code = when (failure.kind) {
                PlayerErrorKind.Network -> PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED
                else -> PlaybackException.ERROR_CODE_UNSPECIFIED
            }
            builder.setPlayerError(PlaybackException(failure.message.ifBlank { "Playback failed" }, null, code))
        }
        return builder.build()
    }

    /** ExoPlayer's tracks; while mpv plays a song it has none, so the song's audio stream is described from mpv's. */
    private fun currentTracks(): Tracks {
        val own = enginePlayer.currentTracks
        if (!own.isEmpty || controller.currentTrack?.isVideo == true) return own
        val audio = controller.tracks.firstOrNull { it.kind == TrackKind.Audio && it.selected } ?: return own
        val format = Format.Builder()
            .setSampleMimeType(audio.mimeType)
            .setSampleRate(audio.sampleRate.takeIf { it > 0 } ?: Format.NO_VALUE)
            .setChannelCount(audio.channels.takeIf { it > 0 } ?: Format.NO_VALUE)
            .setAverageBitrate(audio.bitrate.takeIf { it > 0 } ?: Format.NO_VALUE)
            .setPcmEncoding(
                when (audio.bitDepth) {
                    16 -> C.ENCODING_PCM_16BIT
                    24 -> C.ENCODING_PCM_24BIT
                    else -> Format.NO_VALUE
                },
            )
            .build()
        return Tracks(
            com.google.common.collect.ImmutableList.of(
                Tracks.Group(TrackGroup(format), false, intArrayOf(C.FORMAT_HANDLED), booleanArrayOf(true)),
            ),
        )
    }

    override fun handleSetPlayWhenReady(playWhenReady: Boolean): ListenableFuture<*> {
        if (playWhenReady) controller.play() else controller.pause()
        return done()
    }

    override fun handlePrepare(): ListenableFuture<*> {
        controller.prepare()
        return done()
    }

    override fun handleStop(): ListenableFuture<*> {
        controller.stop()
        return done()
    }

    override fun handleRelease(): ListenableFuture<*> {
        controller.onChange = null
        enginePlayer.removeListener(exoListener)
        controller.release()
        return done()
    }

    override fun handleSetRepeatMode(repeatMode: Int): ListenableFuture<*> {
        repeatRequested = repeatMode
        applyControllerMode()
        return done()
    }

    override fun handleSetShuffleModeEnabled(shuffleModeEnabled: Boolean): ListenableFuture<*> {
        shuffleRequested = shuffleModeEnabled
        applyControllerMode()
        return done()
    }

    private fun applyControllerMode() {
        controller.playMode = when {
            repeatRequested == Player.REPEAT_MODE_ONE -> QueueMode.RepeatOne
            shuffleRequested -> QueueMode.Shuffle
            repeatRequested == Player.REPEAT_MODE_ALL -> QueueMode.RepeatAll
            else -> QueueMode.Sequential
        }
    }

    override fun handleSetPlaybackParameters(playbackParameters: PlaybackParameters): ListenableFuture<*> {
        controller.setSpeed(playbackParameters.speed)
        return done()
    }

    override fun handleSetTrackSelectionParameters(
        trackSelectionParameters: androidx.media3.common.TrackSelectionParameters,
    ): ListenableFuture<*> {
        enginePlayer.trackSelectionParameters = trackSelectionParameters
        controller.updateVideoTrackDisabled(trackSelectionParameters.disabledTrackTypes.contains(C.TRACK_TYPE_VIDEO))
        return done()
    }

    override fun handleSetVolume(volume: Float): ListenableFuture<*> {
        controller.setVolume(volume)
        return done()
    }

    override fun handleSetMediaItems(
        mediaItems: List<MediaItem>,
        startIndex: Int,
        startPositionMs: Long,
    ): ListenableFuture<*> {
        val valid = mediaItems.filter { (it.localConfiguration?.uri ?: it.requestMetadata.mediaUri) != null }
        this.mediaItems.clear()
        this.mediaItems.addAll(valid)
        if (valid.isEmpty()) {
            controller.clearQueue()
            return done()
        }
        val tracks = valid.map(::toPlayerItem)
        val index = if (startIndex == C.INDEX_UNSET) 0 else startIndex.coerceIn(0, tracks.lastIndex)
        val position = if (startPositionMs == C.TIME_UNSET) 0L else startPositionMs.coerceAtLeast(0L)
        controller.playQueue(tracks, index, position, autoplay = controller.playWhenReady)
        return done()
    }

    override fun handleAddMediaItems(index: Int, mediaItems: List<MediaItem>): ListenableFuture<*> {
        val valid = mediaItems.filter { (it.localConfiguration?.uri ?: it.requestMetadata.mediaUri) != null }
        if (valid.isEmpty()) return done()
        val at = index.coerceIn(0, this.mediaItems.size)
        this.mediaItems.addAll(at, valid)
        controller.insertTracks(at, valid.map(::toPlayerItem))
        return done()
    }

    override fun handleMoveMediaItems(fromIndex: Int, toIndex: Int, newIndex: Int): ListenableFuture<*> {
        if (fromIndex !in mediaItems.indices || toIndex <= fromIndex || toIndex > mediaItems.size) return done()
        val count = toIndex - fromIndex
        val at = newIndex.coerceIn(0, mediaItems.size - count)
        if (at != fromIndex) {
            val moved = mediaItems.subList(fromIndex, toIndex).toList()
            mediaItems.subList(fromIndex, toIndex).clear()
            mediaItems.addAll(at, moved)
        }
        controller.moveTracks(fromIndex, toIndex, at)
        return done()
    }

    override fun handleReplaceMediaItems(
        fromIndex: Int,
        toIndex: Int,
        mediaItems: List<MediaItem>,
    ): ListenableFuture<*> {
        if (fromIndex !in 0..this.mediaItems.size || toIndex < fromIndex || toIndex > this.mediaItems.size) {
            return done()
        }
        val valid = mediaItems.filter { (it.localConfiguration?.uri ?: it.requestMetadata.mediaUri) != null }
        if (fromIndex == toIndex) {
            this.mediaItems.addAll(fromIndex, valid)
            controller.insertTracks(fromIndex, valid.map(::toPlayerItem))
        } else if (toIndex == fromIndex + 1 && valid.size == 1) {
            this.mediaItems[fromIndex] = valid[0]
            controller.replaceTrackAt(fromIndex, toPlayerItem(valid[0]))
        } else {
            this.mediaItems.subList(fromIndex, toIndex).clear()
            controller.removeTracks((fromIndex until toIndex).toSet())
            if (valid.isNotEmpty()) {
                this.mediaItems.addAll(fromIndex, valid)
                controller.insertTracks(fromIndex, valid.map(::toPlayerItem))
            }
        }
        return done()
    }

    override fun handleRemoveMediaItems(fromIndex: Int, toIndex: Int): ListenableFuture<*> {
        if (fromIndex !in 0..mediaItems.size || toIndex < fromIndex || toIndex > mediaItems.size) return done()
        if (toIndex > fromIndex) {
            mediaItems.subList(fromIndex, toIndex).clear()
            controller.removeTracks((fromIndex until toIndex).toSet())
        }
        return done()
    }

    override fun handleSeek(mediaItemIndex: Int, positionMs: Long, seekCommand: Int): ListenableFuture<*> {
        val index = if (mediaItemIndex == C.INDEX_UNSET) controller.currentIndex else mediaItemIndex
        if (index !in controller.queue.indices) return done()
        val position = if (positionMs == C.TIME_UNSET) 0L else positionMs.coerceAtLeast(0L)
        controller.seekToQueueIndex(index, position, controller.playWhenReady)
        return done()
    }

    override fun handleSetVideoOutput(videoOutput: Any): ListenableFuture<*> {
        when (videoOutput) {
            is SurfaceView -> enginePlayer.setVideoSurfaceView(videoOutput)
            is TextureView -> enginePlayer.setVideoTextureView(videoOutput)
            is SurfaceHolder -> enginePlayer.setVideoSurfaceHolder(videoOutput)
            is Surface -> enginePlayer.setVideoSurface(videoOutput)
        }
        return done()
    }

    override fun handleClearVideoOutput(videoOutput: Any?): ListenableFuture<*> {
        when (videoOutput) {
            is SurfaceView -> enginePlayer.clearVideoSurfaceView(videoOutput)
            is TextureView -> enginePlayer.clearVideoTextureView(videoOutput)
            is SurfaceHolder -> enginePlayer.clearVideoSurfaceHolder(videoOutput)
            is Surface -> enginePlayer.clearVideoSurface(videoOutput)
            null -> enginePlayer.clearVideoSurface()
        }
        return done()
    }

    private fun toPlayerItem(mediaItem: MediaItem): PlayerItem {
        val config = mediaItem.localConfiguration
        val uri = config?.uri ?: mediaItem.requestMetadata.mediaUri
        val url = uri?.toString().orEmpty()
        val metadata = mediaItem.mediaMetadata
        val title = metadata.title?.toString()?.takeIf { it.isNotBlank() }
            ?: url.substringAfterLast('/').substringBefore('?').ifBlank { url }
        val fileName = uri?.lastPathSegment?.takeIf { uri.scheme == "file" || uri.scheme == "content" }
        val extension = url.substringBefore('?').substringAfterLast('.', "")
        val isVideo = LocalMediaTypes.isVideo(fileName ?: extension) == true ||
            metadata.mediaType == MediaMetadata.MEDIA_TYPE_VIDEO
        val identity = SearchSongs.find(url)?.let { "${it.siteKey}\u0000${it.itemId}" } ?: url
        val tags = metadata.toSongTags()
        return PlayerItem(
            id = identity,
            url = url,
            title = title,
            artist = metadata.artist?.toString(),
            album = metadata.albumTitle?.toString(),
            albumArtist = tags.albumArtist,
            releaseDate = tags.releaseDate,
            lyricist = tags.lyricist,
            composer = tags.composer,
            genre = tags.genre,
            isVideo = isVideo,
            localFileName = fileName,
            localPath = uri?.path?.takeIf { uri.scheme == "file" },
            remote = uri?.scheme == "http" || uri?.scheme == "https",
            artworkUrl = metadata.artworkUri?.toString(),
            networkMusic = mediaItem.requestMetadata.extras?.getBoolean(NetworkMusicCache.EXTRA) == true,
            cacheKey = config?.customCacheKey,
            mimeType = config?.mimeType,
        )
    }

    private fun describes(cached: MediaItem, item: PlayerItem): Boolean {
        val uri = cached.localConfiguration?.uri ?: cached.requestMetadata.mediaUri
        val title = cached.mediaMetadata.title?.toString()?.takeIf { it.isNotBlank() }
        return uri?.toString() == item.url && (title == null || title == item.title)
    }

    /**
     * The controller can learn a cover or tags after [cached] was built (mpv build: nothing else reports them), so
     * what the cached item still lacks is taken over for the notification and lock screen.
     */
    private fun withLateMetadata(cached: MediaItem, item: PlayerItem): MediaItem {
        val old = cached.mediaMetadata
        val artwork = item.artworkUrl.takeIf { old.artworkUri == null }
        val artist = item.artist.takeIf { old.artist == null }
        val album = item.album.takeIf { old.albumTitle == null }
        if (artwork == null && artist == null && album == null) return cached
        // The list can be rearranged under us: never put one song's cover on another.
        val uri = cached.localConfiguration?.uri ?: cached.requestMetadata.mediaUri
        if (uri?.toString() != item.url) return cached
        val metadata = old.buildUpon()
        artwork?.let { metadata.setArtworkUri(Uri.parse(it)) }
        artist?.let { metadata.setArtist(it) }
        album?.let { metadata.setAlbumTitle(it) }
        return cached.buildUpon().setMediaMetadata(metadata.build()).build()
    }

    private fun fallbackMediaItem(item: PlayerItem): MediaItem {
        val metadata = MediaMetadata.Builder()
            .setTitle(item.title)
            .setArtist(item.artist)
            .setAlbumTitle(item.album)
        item.artworkUrl?.let { metadata.setArtworkUri(Uri.parse(it)) }
        val uri = runCatching { Uri.parse(item.url) }.getOrNull()
        return MediaItem.Builder()
            .setUri(uri)
            .setMediaMetadata(metadata.build())
            .apply {
                item.cacheKey?.takeIf { it.isNotEmpty() }?.let { setCustomCacheKey(it) }
                item.mimeType?.takeIf { it.isNotEmpty() }?.let { setMimeType(it) }
                if (item.networkMusic && uri != null) {
                    setRequestMetadata(
                        MediaItem.RequestMetadata.Builder()
                            .setMediaUri(uri)
                            .setExtras(Bundle().apply { putBoolean(NetworkMusicCache.EXTRA, true) })
                            .build(),
                    )
                }
            }
            .build()
    }

    private fun repeatOf(mode: QueueMode): Int = when (mode) {
        QueueMode.RepeatOne -> Player.REPEAT_MODE_ONE
        QueueMode.RepeatAll, QueueMode.Shuffle -> Player.REPEAT_MODE_ALL
        QueueMode.Sequential -> Player.REPEAT_MODE_OFF
    }

    private fun done(): ListenableFuture<*> = Futures.immediateFuture(Unit)
}
