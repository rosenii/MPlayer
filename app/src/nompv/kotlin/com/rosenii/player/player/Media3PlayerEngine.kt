package com.rosenii.player.player

import android.os.Handler
import android.os.Looper
import android.net.Uri
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.MimeTypes
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.TrackSelectionOverride
import androidx.media3.common.VideoSize
import androidx.media3.common.Tracks

/**
 * [PlayerEngine] over a Media3 [Player] that the caller creates and releases. Use it on the main thread.
 * Audio focus and "becoming noisy" are left to the Player, so the interruption callbacks are never sent.
 * [registerHeaders] hands per-item HTTP headers to the app's network stack.
 *
 * The engine does not own the player's renderers: [audioTweak] must be the processor installed in the player's
 * audio sink, and the callbacks are the PlaybackService operations that rebuild effects, select subtitles or
 * re-create the video codec. A missing hook leaves the matching [capabilities] flag false.
 */
class Media3PlayerEngine(
    player: Player,
    private val registerHeaders: (url: String, headers: Map<String, String>) -> Unit,
    private val audioTweak: AudioTweakProcessor? = null,
    private val onVideoColor: ((VideoColor) -> Unit)? = null,
    private val onSelectSubtitles: ((primary: Int, secondary: Int) -> Unit)? = null,
    private val onDecoderMode: ((Int) -> Unit)? = null,
) : PlayerEngine {
    override var listener: PlayerEngineListener? = null
    private var player: Player = player

    override val capabilities = PlayerCapabilities(
        audioDelay = audioTweak != null,
        audioChannels = audioTweak != null,
        videoColor = onVideoColor != null,
        // The style is applied by Android's Compose subtitle overlay; Media3 itself cannot delay subtitles.
        subtitleStyle = true,
        subtitleDelay = false,
        secondarySubtitles = onSelectSubtitles != null,
        secondaryStylable = true,
        externalSubtitles = true,
        decoderChoice = onDecoderMode != null,
    )

    private val handler = Handler(Looper.getMainLooper())
    private var groups: List<Tracks.Group> = emptyList()
    private var loaded = false
    private var currentItem: MediaItem? = null
    private var currentTitle = ""
    private val externalSubtitles = mutableListOf<MediaItem.SubtitleConfiguration>()

    private val tick = object : Runnable {
        override fun run() {
            if (loaded) {
                listener?.onPosition(player.currentPosition)
                listener?.onBuffered(player.bufferedPosition)
            }
            handler.postDelayed(this, 250L)
        }
    }

    private val events = object : Player.Listener {
        override fun onPlaybackStateChanged(playbackState: Int) {
            if (playbackState == Player.STATE_READY) {
                if (player.duration != C.TIME_UNSET) listener?.onDuration(player.duration)
                if (!loaded) {
                    loaded = true
                    listener?.onLoaded()
                }
            }
            sendState()
            if (playbackState == Player.STATE_ENDED) listener?.onEnded()
        }

        override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) = sendState()

        override fun onTracksChanged(tracks: Tracks) {
            sendTracks(tracks)
            sendVideoInfo()
        }

        override fun onMediaMetadataChanged(mediaMetadata: MediaMetadata) {
            listener?.onSongTags(mediaMetadata.toSongTags())
        }

        override fun onVideoSizeChanged(videoSize: VideoSize) = sendVideoInfo()

        override fun onPlayerError(error: PlaybackException) {
            val kind = if (error.errorCode in 2000..2999) PlayerErrorKind.Network else PlayerErrorKind.Source
            listener?.onError(PlayerError(kind, error.message ?: error.errorCodeName))
        }
    }

    init {
        player.addListener(events)
        handler.post(tick)
    }

    private fun sendState() {
        listener?.onState(!player.playWhenReady, player.playbackState == Player.STATE_BUFFERING)
    }

    private fun sendTracks(tracks: Tracks) {
        groups = tracks.groups.filter { it.type == C.TRACK_TYPE_AUDIO || it.type == C.TRACK_TYPE_TEXT }
        listener?.onTracks(
            groups.mapIndexed { index, group ->
                val format = group.getTrackFormat(0)
                // Quality facts describe the track that is playing, which need not be the group's first.
                val playing = group.getTrackFormat((0 until group.length).firstOrNull { group.isTrackSelected(it) } ?: 0)
                PlayerTrack(
                    trackId = index + 1,
                    label = listOfNotNull("#${index + 1}", format.label, format.language).joinToString(" · "),
                    kind = if (group.type == C.TRACK_TYPE_TEXT) TrackKind.Subtitle else TrackKind.Audio,
                    selected = group.isSelected,
                    language = format.language,
                    codec = format.codecs ?: format.sampleMimeType,
                    sampleRate = playing.sampleRate.coerceAtLeast(0),
                    channels = playing.channelCount.coerceAtLeast(0),
                    bitrate = maxOf(playing.averageBitrate, playing.bitrate, 0),
                    bitDepth = when (playing.pcmEncoding) {
                        C.ENCODING_PCM_8BIT -> 8
                        C.ENCODING_PCM_16BIT -> 16
                        C.ENCODING_PCM_24BIT -> 24
                        C.ENCODING_PCM_32BIT, C.ENCODING_PCM_FLOAT -> 32
                        else -> 0
                    },
                    sampleMime = playing.sampleMimeType,
                )
            },
        )
    }

    /** The picture / codec badges of the shared video page (Media3 has video tracks; they are not in [groups]). */
    private fun sendVideoInfo() {
        var width = player.videoSize.width
        var height = player.videoSize.height
        var codec: String? = null
        var dolbyVision = false
        var atmos = false
        var hasVideo = false
        for (group in player.currentTracks.groups) {
            for (i in 0 until group.length) {
                if (!group.isTrackSelected(i)) continue
                val format = group.getTrackFormat(i)
                when (group.type) {
                    C.TRACK_TYPE_VIDEO -> {
                        hasVideo = true
                        if (width <= 0 || height <= 0) {
                            // The format is in coded orientation, unlike player.videoSize.
                            val sideways = format.rotationDegrees % 180 != 0
                            width = (if (sideways) format.height else format.width).takeIf { it > 0 } ?: width
                            height = (if (sideways) format.width else format.height).takeIf { it > 0 } ?: height
                        }
                        if (isDolbyVisionVideo(format.sampleMimeType, format.codecs)) dolbyVision = true
                        if (codec == null) codec = videoCodecName(format.sampleMimeType, format.codecs)
                    }
                    C.TRACK_TYPE_AUDIO -> {
                        if (format.sampleMimeType == "audio/eac3-joc" || format.codecs?.contains("ec+3") == true) atmos = true
                    }
                }
            }
        }
        if (!hasVideo) return
        if (!dolbyVision && namesDolbyVision(currentTitle)) dolbyVision = true
        if (!atmos && namesAtmos(currentTitle)) atmos = true
        listener?.onVideoInfo(width, height, codec, dolbyVision, atmos)
    }

    private fun videoCodecName(mime: String?, codecs: String?): String? {
        val c = codecs?.lowercase().orEmpty()
        return when (mime?.lowercase()) {
            // The shared video page formats these through mpvCodecLabel, which expects mpv's short names.
            "video/hevc" -> "hevc"
            "video/avc" -> "h264"
            "video/av01" -> "av1"
            "video/x-vnd.on2.vp9" -> "vp9"
            "video/x-vnd.on2.vp8" -> "vp8"
            "video/mp4v-es" -> "mpeg4"
            "video/3gpp" -> "h263"
            "video/mpeg2" -> "mpeg2video"
            "video/mpeg" -> "mpeg1video"
            "video/wvc1" -> "vc1"
            "video/x-ms-wmv" -> "wmv3"
            "video/dolby-vision" -> when {
                c.startsWith("dvh1") || c.startsWith("dvhe") -> "hevc"
                c.startsWith("dav1") -> "av1"
                c.startsWith("dvav") || c.startsWith("dva1") -> "h264"
                else -> null
            }
            else -> null
        }
    }

    private fun isDolbyVisionVideo(mime: String?, codecs: String?): Boolean =
        mime == "video/dolby-vision" ||
            codecs?.startsWith("dvh1") == true ||
            codecs?.startsWith("dvhe") == true ||
            codecs?.startsWith("dav1") == true

    override fun load(media: PlayerMedia) {
        loaded = false
        currentTitle = media.title
        externalSubtitles.clear()
        val headers = media.headers.associate { it.substringBefore(':').trim() to it.substringAfter(':').trim() }
        if (headers.isNotEmpty()) registerHeaders(media.url, headers)
        // Overrides and disabled types belong to the previous file.
        player.trackSelectionParameters = player.trackSelectionParameters.buildUpon()
            .clearOverrides()
            .setTrackTypeDisabled(C.TRACK_TYPE_AUDIO, false)
            .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, false)
            // A new item starts with its video on ("listen only" is per item, as the app screen always reset it).
            .setTrackTypeDisabled(C.TRACK_TYPE_VIDEO, false)
            .build()
        val metadata = MediaMetadata.Builder()
            .setTitle(media.title.takeIf { it.isNotBlank() })
            .setArtist(media.artist)
            .setAlbumTitle(media.album)
            .setArtworkUri(media.artworkUrl?.let(Uri::parse))
            .build()
        val item = MediaItem.Builder()
            .setUri(media.url)
            .setMediaMetadata(metadata)
            .apply {
                media.cacheKey?.takeIf { it.isNotEmpty() }?.let { setCustomCacheKey(it) }
                media.mimeType?.takeIf { it.isNotEmpty() }?.let { setMimeType(it) }
            }
            .build()
        currentItem = item
        player.setMediaItem(item, media.startMs)
        player.playWhenReady = !media.paused
        player.prepare()
    }

    override fun stop() {
        loaded = false
        currentItem = null
        currentTitle = ""
        externalSubtitles.clear()
        player.stop()
        player.clearMediaItems()
    }

    override fun setPaused(paused: Boolean) { player.playWhenReady = !paused }

    override fun seek(ms: Long) = player.seekTo(ms)

    override fun setSpeed(speed: Float) = player.setPlaybackSpeed(speed)

    override fun setVolume(volume: Float) { player.volume = volume }

    override fun selectTrack(trackId: Int, subtitle: Boolean) {
        val type = if (subtitle) C.TRACK_TYPE_TEXT else C.TRACK_TYPE_AUDIO
        val group = groups.getOrNull(trackId - 1)?.takeIf { it.type == type }
        val builder = player.trackSelectionParameters.buildUpon()
            .clearOverridesOfType(type)
            .setTrackTypeDisabled(type, trackId <= 0)
        if (group != null) builder.setOverrideForType(TrackSelectionOverride(group.mediaTrackGroup, 0))
        player.trackSelectionParameters = builder.build()
    }

    /** Media3 has no subtitle delay; this does nothing. */
    override fun setSubtitleDelay(ms: Long) = Unit

    override fun setAudioDelay(ms: Long) {
        audioTweak?.delayMs = ms
    }

    override fun setChannelMode(mode: Int) {
        audioTweak?.channelMode = mode
    }

    override fun setVideoColor(color: VideoColor) {
        onVideoColor?.invoke(color)
    }

    /** The Android UI draws and styles subtitles itself (see SubtitleOverlay). */
    override fun setSubtitleStyle(style: SubtitleStyle) = Unit

    override fun selectSubtitles(primaryTrackId: Int, secondaryTrackId: Int) {
        onSelectSubtitles?.invoke(primaryTrackId, secondaryTrackId)
    }

    /** Maps a [PlayerTrack.trackId] of a subtitle group to the service's index among supported text groups, or -1. */
    fun textGroupIndex(trackId: Int): Int {
        if (trackId <= 0) return -1
        val mediaGroup = groups.getOrNull(trackId - 1)?.takeIf { it.type == C.TRACK_TYPE_TEXT }?.mediaTrackGroup
            ?: return -1
        return player.currentTracks.groups
            .filter { it.type == C.TRACK_TYPE_TEXT && it.length > 0 && it.isTrackSupported(0) }
            .indexOfFirst { it.mediaTrackGroup == mediaGroup }
    }

    override fun setDecoderMode(mode: Int) {
        onDecoderMode?.invoke(mode)
    }

    override fun addExternalSubtitle(url: String, language: String?) {
        val config = MediaItem.SubtitleConfiguration.Builder(Uri.parse(url))
            .apply {
                val mime = when (url.substringBefore('?').substringAfterLast('.', "").lowercase()) {
                    "srt" -> MimeTypes.APPLICATION_SUBRIP
                    "vtt" -> MimeTypes.TEXT_VTT
                    "ass", "ssa" -> MimeTypes.TEXT_SSA
                    else -> null
                }
                if (mime != null) setMimeType(mime)
                if (language != null) setLanguage(language)
            }
            .build()
        externalSubtitles += config
        val item = currentItem ?: return
        val next = item.buildUpon().setSubtitleConfigurations(externalSubtitles).build()
        currentItem = next
        val position = player.currentPosition
        val playWhenReady = player.playWhenReady
        player.setMediaItem(next, position)
        player.playWhenReady = playWhenReady
        player.prepare()
    }

    /** Detaches from the Player without releasing it. */
    fun release() {
        handler.removeCallbacks(tick)
        player.removeListener(events)
        listener = null
    }

    /**
     * Swaps the underlying player when the service rebuilds it (Settings → Media3 or Audio output).
     * The current item starts again at the same position and play state; the listener stays attached.
     */
    fun replacePlayer(newPlayer: Player) {
        val old = player
        val item = currentItem
        val position = if (item != null) old.currentPosition else 0L
        val playWhenReady = old.playWhenReady
        old.removeListener(events)
        player = newPlayer
        groups = emptyList()
        loaded = false
        newPlayer.addListener(events)
        if (item != null) {
            newPlayer.setMediaItem(item, position)
            newPlayer.playWhenReady = playWhenReady
            newPlayer.prepare()
        }
    }
}

/** The tags Media3 knows: the item's own metadata joined with what it parsed from the stream. */
fun MediaMetadata.toSongTags(): SongTags {
    fun clean(value: CharSequence?) = value?.toString()?.trim()?.takeIf { it.isNotEmpty() }
    fun ymd(y: Int?, m: Int?, d: Int?): String? = y?.takeIf { it > 0 }?.let { year ->
        buildString {
            append(year)
            if (m != null && m in 1..12) {
                append('-').append(m.toString().padStart(2, '0'))
                if (d != null && d in 1..31) append('-').append(d.toString().padStart(2, '0'))
            }
        }
    }
    return SongTags(
        artist = clean(artist),
        album = clean(albumTitle),
        albumArtist = clean(albumArtist),
        releaseDate = ymd(releaseYear, releaseMonth, releaseDay) ?: ymd(recordingYear, recordingMonth, recordingDay),
        lyricist = clean(writer),
        composer = clean(composer),
        genre = clean(genre),
    )
}
