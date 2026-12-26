package com.rosenii.player

import com.rosenii.player.ui.read
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.media.audiofx.AudioEffect
import android.net.Uri
import android.os.Looper
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.Timeline
import androidx.media3.common.TrackGroup
import androidx.media3.common.Tracks
import androidx.media3.common.util.UnstableApi
import androidx.media3.common.Metadata
import androidx.media3.common.audio.SonicAudioProcessor
import androidx.media3.extractor.metadata.id3.InternalFrame
import androidx.media3.extractor.metadata.id3.TextInformationFrame
import androidx.media3.extractor.metadata.vorbis.VorbisComment
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.ResolvingDataSource
import androidx.media3.datasource.okhttp.OkHttpDataSource
import androidx.media3.effect.Brightness
import androidx.media3.effect.Contrast
import androidx.media3.effect.HslAdjustment
import androidx.media3.effect.RgbAdjustment
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.Renderer
import androidx.media3.exoplayer.SeekParameters
import androidx.media3.exoplayer.audio.AudioSink
import androidx.media3.exoplayer.audio.DefaultAudioSink
import androidx.media3.exoplayer.mediacodec.MediaCodecSelector
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.exoplayer.text.TextOutput
import androidx.media3.exoplayer.text.TextRenderer
import androidx.media3.exoplayer.upstream.DefaultLoadErrorHandlingPolicy
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import com.rosenii.player.network.HttpClients
import com.rosenii.player.network.AudioFeed
import com.rosenii.player.network.LazySong
import com.rosenii.player.network.NetworkAuthRegistry
import com.rosenii.player.network.NetSongMeta
import com.rosenii.player.network.NetworkDataSourceFactory
import com.rosenii.player.network.SearchSongs
import com.rosenii.player.network.SourceCallFactory
import com.rosenii.player.player.SongTags
import com.rosenii.player.player.AudioDsp
import com.rosenii.player.player.AudioEffectsProcessor
import com.rosenii.player.player.AudioOutputSettings
import com.rosenii.player.player.AudioSessionHolder
import com.rosenii.player.player.AudioTweakProcessor
import com.rosenii.player.player.ControllerPlayer
import com.rosenii.player.player.AndroidPlayerSystem
import com.rosenii.player.player.AndroidPlayback
import com.rosenii.player.player.LocalSongTags
import com.rosenii.player.player.AndroidPlayerCommands
import com.rosenii.player.player.FocusLoss
import com.rosenii.player.player.DecoderChoice
import com.rosenii.player.player.DecoderMode
import com.rosenii.player.player.Media3PlayerEngine
import com.rosenii.player.player.VideoBackend
import com.rosenii.player.player.Media3Settings
import com.rosenii.player.player.PlayerController
import com.rosenii.player.network.NetworkMusicCache
import com.rosenii.player.player.PlayerItem
import com.rosenii.player.player.PlayerMedia
import com.rosenii.player.player.androidPlaybackItem
import com.rosenii.player.player.hasActiveQueue
import com.rosenii.player.player.ProSettings
import com.rosenii.player.player.SkipSettings
import com.rosenii.player.player.PREF_SKIP_INTRO_OUTRO
import com.rosenii.player.player.PREF_CHANNEL_MODE
import com.rosenii.player.player.SubtitleStyle
import com.rosenii.player.player.UsbExclusive
import com.rosenii.player.player.SeekPrecision
import com.rosenii.player.player.SubtitleBus
import com.rosenii.player.player.SubtitleTrackSelector
import com.rosenii.player.player.TriState
import com.rosenii.player.player.VideoColor
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import okhttp3.Call
import okhttp3.Request
import java.util.concurrent.TimeUnit
import kotlin.math.abs

/**
 * Owns the ExoPlayer instance and exposes it through a [MediaSession], so playback survives the
 * activity and gets the system media notification, lock-screen and Bluetooth controls.
 *
 * The player is built from [Media3Settings] (Settings → Advanced → Media3). Changed settings are picked up
 * through the direct service commands right before a new item starts; the
 * player is then rebuilt and swapped into the session.
 */
class PlaybackService : MediaSessionService() {
    private var session: MediaSession? = null
    private var exoPlayer: ExoPlayer? = null
    private var controller: PlayerController? = null
    private var engine: Media3PlayerEngine? = null
    private var controllerPlayer: ControllerPlayer? = null
    private var lazyFailuresInRow = 0
    private var seenLazyResolved = 0

    /** The output device the user picked in the music player's 音乐流转 menu (an AudioDeviceInfo id); -1 = the system's choice. */
    private var preferredOutputId = -1

    /** Sends the audio of [player] to the picked output device; a device that is gone leaves the system's choice. */
    private fun applyPreferredOutput(player: ExoPlayer) {
        val device = if (preferredOutputId < 0) {
            null
        } else {
            (getSystemService(AUDIO_SERVICE) as android.media.AudioManager)
                .getDevices(android.media.AudioManager.GET_DEVICES_OUTPUTS)
                .firstOrNull { it.id == preferredOutputId }
        }
        player.setPreferredAudioDevice(device)
    }

    /** The same settings for the mpv build; a picked device that is gone leaves the system's choice. */
    private fun applyBackendOutput() {
        val present = preferredOutputId >= 0 &&
            (getSystemService(AUDIO_SERVICE) as android.media.AudioManager)
                .getDevices(android.media.AudioManager.GET_DEVICES_OUTPUTS)
                .any { it.id == preferredOutputId }
        VideoBackend.setAudioOutput(output.sampleRate, if (present) preferredOutputId else -1, output.audioFocus)
    }
    private var appliedKey: Media3Settings? = null

    /** The decoder the player menu asked for (null = never chosen: follow the Media3 settings). Read on every codec init. */
    @Volatile
    private var videoDecoder: DecoderMode? = null

    /** Channel mode and audio delay; one instance shared by every player this service builds. */
    private val audioTweak = AudioTweakProcessor()

    // Settings → Advanced → Audio output.
    private val audioEffects = AudioEffectsProcessor()
    private lateinit var output: AudioOutputSettings
    private var appliedOutputKey: Triple<Boolean, Int, Boolean>? = null
    private var songGain = 1f
    private var announcedSession = C.AUDIO_SESSION_ID_UNSET

    private val prefs by lazy { getSharedPreferences("settings", Context.MODE_PRIVATE) }

    // The subtitle track groups the UI asked for as primary / secondary (see applySubtitleSelection).
    private var subtitleSelector: SubtitleTrackSelector? = null
    private var wantPrimary: TrackGroup? = null
    private var wantSecondary: TrackGroup? = null
    /** Runs queue work that must continue while the activity is in the background. */
    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    override fun attachBaseContext(base: Context) {
        super.attachBaseContext(AppLocale.wrap(base))
    }

    override fun onCreate() {
        super.onCreate()
        // Started without an activity (media button, restored session): the deferred start-up work is due now.
        StartupTasks.runAfterFirstFrame(this)
        val settings = Media3Settings.read(prefs)
        output = readOutput()
        videoDecoder = decoderFromPref(prefs.getInt(DecoderChoice.PREF, -1))
        val player = buildPlayer(settings)
        exoPlayer = player
        applyVideoColor(player)
        applyPreferredOutput(player)
        appliedKey = settings.engineKey()
        appliedOutputKey = output.engineKey()
        val controller = createController(player)
        val adapter = ControllerPlayer(controller, player)
        controllerPlayer = adapter
        AndroidPlayback.player = adapter
        AndroidPlayback.commands = AndroidPlayerCommands(
            applyMedia3Settings = { applyIfChanged() },
            setScrubbingMode = { enabled -> exoPlayer?.setScrubbingModeEnabled(enabled) },
            setPreferredAudioOutput = { id ->
                preferredOutputId = id
                exoPlayer?.let { applyPreferredOutput(it) }
                applyBackendOutput()
            },
            applyVideoColor = {
                val color = VideoColor.read(prefs)
                if (controller != null) controller.setVideoColor(color) else exoPlayer?.let { applyVideoColor(it, color) }
            },
            applyVideoDecoder = { choice ->
                if (controller != null) controller.setDecoderMode(choice) else setVideoDecoder(choice)
            },
            applyAudioOutput = { applyAudioOutput() },
            applyAudioTweaks = { mode, delay ->
                controller?.setChannelMode(mode)
                controller?.setAudioDelay(delay)
                audioTweak.channelMode = mode
                audioTweak.delayMs = delay
            },
            selectSubtitles = { primary, secondary ->
                exoPlayer?.let { selectSubtitles(it, primary, secondary) }
            },
        )
        val builtSession = MediaSession.Builder(this, adapter)
            // Tapping the media notification / lock-screen card opens the app on the playing item.
            .setSessionActivity(openPlayerIntent())
            .build()
        session = builtSession
        // The UI no longer binds with a MediaController, so register the session ourselves: the service then shows
        // the media notification and handles media buttons for it without any external controller connection.
        addSession(builtSession)
        startMusicFeedPump()
    }

    /**
     * Keeps a music site's queue fed: when the songs left in the queue run low, the next batch of the same list is
     * resolved and appended. This used to run in the activity's composition, so it stopped as soon as the app was
     * in the background (or the activity was gone) even though the playback service was still playing.
     */
    private fun startMusicFeedPump() {
        serviceScope.launch {
            var lastId: String? = null
            while (true) {
                delay(250)
                val c = controller ?: continue
                val track = c.currentTrack
                if (track?.id == lastId) continue
                lastId = track?.id
                if (track != null) fillCurrentCover(track)
                if (!c.hasActiveQueue() || !AudioFeed.owns(track?.url)) continue
                if (c.queue.size - c.currentIndex > AudioFeed.REMAINING) continue
                AudioFeed.loadNext { entries -> appendFeedEntries(entries) }
            }
        }
    }

    private fun appendFeedEntries(entries: List<com.rosenii.player.library.MediaEntry>) {
        if (entries.isEmpty()) return
        serviceScope.launch {
            repeat(20) {
                val c = controller
                if (c != null && c.hasActiveQueue()) {
                    c.append(
                        entries.map {
                            androidPlaybackItem(
                                this@PlaybackService,
                                Uri.parse(it.uri),
                                it.title,
                                it.artist,
                                isVideo = it.isVideo,
                            )
                        },
                    )
                    return@launch
                }
                delay(500)
            }
        }
    }

    /** Features of the music player that only the Media3 pipeline has (mpv build). */
    private fun musicNeedsMedia3(media: PlayerMedia): Boolean = with(output) {
        !audioFocus || replayGain || equalizer || reverb || compressor || sampleRate != 0 || usbExclusive ||
            preferredOutputId >= 0 ||
            (!media.cacheKey.isNullOrEmpty() && NetworkMusicCache.limitMb(this@PlaybackService) > 0)
    }

    /** CoverFiller only sees what ExoPlayer plays; this covers the song mpv is playing. */
    private fun fillCurrentCover(track: PlayerItem) {
        if (!VideoBackend.musicOnMpv || track.isVideo) return
        val uri = Uri.parse(track.url)
        if (uri.scheme == "content" || uri.scheme == "file") {
            fillLocalTags(track, uri)
            return
        }
        if (track.artworkUrl != null) return
        val info = SearchSongs.find(track.url) ?: return
        coverScope.launch {
            val file = coverLimit.withPermit { NetSongMeta.coverFile(applicationContext, info) } ?: return@launch
            serviceScope.launch {
                if (controller?.currentTrack?.id == track.id) controller?.updateCurrentArtwork(Uri.fromFile(file).toString())
            }
        }
    }

    /** What ExoPlayer reads from a local file by itself: the embedded cover and the artist / album tags. */
    private fun fillLocalTags(track: PlayerItem, uri: Uri) {
        coverScope.launch {
            val tags = coverLimit.withPermit { LocalSongTags.read(applicationContext, uri) } ?: return@launch
            if (controller?.currentTrack?.id != track.id) return@launch
            controller?.updateCurrentTags(SongTags(artist = tags.artist, album = tags.album))
            if (track.artworkUrl == null) tags.cover?.let { controller?.updateCurrentArtwork(Uri.fromFile(it).toString()) }
        }
    }

    private fun createController(player: ExoPlayer): PlayerController {
        val engine = Media3PlayerEngine(
            player = player,
            registerHeaders = { _, _ -> },
            audioTweak = audioTweak,
            onVideoColor = { color -> exoPlayer?.let { applyVideoColor(it, color) } },
            onSelectSubtitles = { primary, secondary ->
                val engine = this.engine
                if (engine != null) {
                    exoPlayer?.let { selectSubtitles(it, engine.textGroupIndex(primary), engine.textGroupIndex(secondary)) }
                }
            },
            onDecoderMode = { choice -> setVideoDecoder(choice) },
        )
        this.engine = engine
        var current: PlayerController? = null
        val routed = VideoBackend.wrap(
            this,
            engine,
            isVideo = { current?.currentTrack?.isVideo == true },
            musicNeedsMedia3 = ::musicNeedsMedia3,
        )
        val controller = PlayerController(routed, AndroidPlayerSystem())
        current = controller
        controller.setFadeEnabled(output.fade)
        controller.setChannelMode(audioTweak.channelMode)
        controller.setAudioDelay(audioTweak.delayMs)
        val decoderPref = prefs.getInt(DecoderChoice.PREF, -1)
        if (decoderPref >= 0) controller.setDecoderMode(decoderPref.coerceIn(0, 1))
        controller.setSkipIntroOutro(prefs.getBoolean(PREF_SKIP_INTRO_OUTRO, false))
        controller.setSkipSettings(SkipSettings.read(SharedPreferencesStore(prefs)))
        controller.setSubtitleStyle(SubtitleStyle.read(SharedPreferencesStore(prefs)))
        controller.setVideoColor(com.rosenii.player.player.VideoColor.read(SharedPreferencesStore(prefs)))
        controller.setChannelMode(prefs.getInt(PREF_CHANNEL_MODE, 0).coerceIn(0, 2))
        controller.setVideoColor(VideoColor.read(prefs))
        controller.onPrefetchNext = { next -> LazySong.prefetch(applicationContext, next.url) }
        controller.onPlaybackFailed = { track, _ ->
            if (track != null && LazySong.isLazy(track.url)) {
                val resolved = LazySong.resolvedCount
                if (resolved != seenLazyResolved) {
                    seenLazyResolved = resolved
                    lazyFailuresInRow = 0
                }
                if (++lazyFailuresInRow <= MAX_SKIPS_IN_ROW && controller.queue.size > 1) {
                    android.widget.Toast.makeText(
                        applicationContext,
                        getString(R.string.queue_song_skipped, track.title),
                        android.widget.Toast.LENGTH_SHORT,
                    ).show()
                    controller.next()
                }
            }
        }
        this.controller = controller
        AndroidPlayback.controller = controller
        return controller
    }

    private fun openPlayerIntent(): PendingIntent {
        val intent = Intent(this, MainActivity::class.java)
            .setAction(MainActivity.ACTION_OPEN_PLAYER)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        return PendingIntent.getActivity(
            this,
            0,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }

    @OptIn(UnstableApi::class)
    private fun buildPlayer(settings: Media3Settings): ExoPlayer {
        val s = settings.effective()
        val custom = settings.enabled

        // OkHttp (not HttpURLConnection): its client trusts a source's pinned self-signed certificate and
        // answers Basic/Digest challenges for configured network sources (WebDAV, ...), exactly like the
        // file browser does. It follows redirects across http/https by default.
        val callFactory: Call.Factory = if (custom) TimeoutCallFactory(s.connectTimeoutMs, s.readTimeoutMs) else SourceCallFactory
        // Without a User-Agent of its own OkHttp sends "okhttp/x.y", which many VOD / CDN hosts answer with 403.
        // A browser one is the default; a User-Agent a site asked for (PlayHeaders) still replaces it per host.
        val http = OkHttpDataSource.Factory(callFactory).setUserAgent(BROWSER_USER_AGENT)
        // smb:// goes to the SMB data source, ftp(es|s):// to the FTP one; every other scheme to ExoPlayer's default one.
        // Network songs (marked by the music player) go through the disk cache of Settings → Network music cache.
        val cachingSources = com.rosenii.player.network.musicCacheSources(
            this,
            NetworkDataSourceFactory(DefaultDataSource.Factory(this, http)),
        )
        // Songs queued from playlists / search results / favorites are only placeholders (see LazySong): the real
        // stream is asked of the song's plugin / site here, when the player opens it, i.e. when it is about to play.
        val appContext = applicationContext
        val dataSources = ResolvingDataSource.Factory(cachingSources) { spec: DataSpec ->
            if (LazySong.isLazy(spec.uri)) {
                spec.withUri(Uri.parse(LazySong.resolveBlocking(appContext, spec.uri.toString())))
            } else {
                spec
            }
        }
        val mediaSourceFactory = DefaultMediaSourceFactory(dataSources)
        if (custom) mediaSourceFactory.setLoadErrorHandlingPolicy(DefaultLoadErrorHandlingPolicy(s.loadRetries))

        // Primary + secondary subtitles need their own track selector (see SubtitleTrackSelector).
        val trackSelector = SubtitleTrackSelector(this)
        if (custom && s.tunneling) {
            trackSelector.setParameters(trackSelector.buildUponParameters().setTunnelingEnabled(true))
        }
        subtitleSelector = trackSelector

        val builder = ExoPlayer.Builder(this)
            .setTrackSelector(trackSelector)
            .setMediaSourceFactory(mediaSourceFactory)
            // CPU and Wi-Fi stay awake while playing, also between a song and its network lookup.
            .setWakeMode(C.WAKE_MODE_NETWORK)
            .setAudioAttributes(audioAttributes(), /* handleAudioFocus = */ output.audioFocus)
            .setHandleAudioBecomingNoisy(s.pauseOnNoisy)
            .setRenderersFactory(TweakedRenderersFactory().setMediaCodecSelector(codecSelector(DecoderMode.Auto)))

        if (custom) {
            // Decoding.
            val renderers = TweakedRenderersFactory()
                .setEnableDecoderFallback(s.decoderFallback)
                .setEnableAudioFloatOutput(s.audioFloatOutput)
            renderers.setMediaCodecSelector(codecSelector(s.decoderMode))
            when (s.asyncQueue) {
                TriState.On -> renderers.forceEnableMediaCodecAsynchronousQueueing()
                TriState.Off -> renderers.forceDisableMediaCodecAsynchronousQueueing()
                TriState.Auto -> Unit
            }
            builder.setRenderersFactory(renderers)

            // Buffering. DefaultLoadControl requires max >= min >= both playback thresholds.
            val max = s.maxBufferMs
            val start = minOf(s.startBufferMs, max)
            val rebuffer = minOf(s.rebufferMs, max)
            val min = maxOf(minOf(DEFAULT_MIN_BUFFER_MS, max), start, rebuffer)
            val loadControl = DefaultLoadControl.Builder()
                .setBufferDurationsMs(min, max, start, rebuffer)
                .setBackBuffer(s.backBufferMs, /* retainBackBufferFromKeyframe = */ true)
                .setPrioritizeTimeOverSizeThresholds(s.prioritizeTime)
                .also { if (s.bufferMegabytes > 0) it.setTargetBufferBytes(s.bufferMegabytes * BYTES_PER_MEGABYTE) }
                .build()
            builder.setLoadControl(loadControl)

            // Experimental / stuck detection.
            if (s.stuckTimeoutMs > 0) {
                builder.setStuckBufferingDetectionTimeoutMs(s.stuckTimeoutMs)
                builder.setStuckPlayingDetectionTimeoutMs(s.stuckTimeoutMs)
            }
        }

        val player = builder.build()
        audioEffects.params = output.dsp(songGain)
        VideoBackend.setAudioEffects(output.dsp(1f), output.replayGain)
        applyBackendOutput()
        player.addListener(object : Player.Listener {
            override fun onTracksChanged(tracks: Tracks) {
                songGain = AudioDsp.replayGain(gainTags(tracks))
                audioEffects.params = output.dsp(songGain)
            }

            override fun onAudioSessionIdChanged(audioSessionId: Int) = announceSession(audioSessionId)
        })
        announceSession(player.audioSessionId)
        if (custom) {
            player.setSeekParameters(
                when (s.seekPrecision) {
                    SeekPrecision.Exact -> SeekParameters.EXACT
                    SeekPrecision.ClosestSync -> SeekParameters.CLOSEST_SYNC
                    SeekPrecision.PreviousSync -> SeekParameters.PREVIOUS_SYNC
                    SeekPrecision.NextSync -> SeekParameters.NEXT_SYNC
                },
            )
            if (s.stuckRecover) player.addListener(StuckRecovery(player))
        }
        player.addListener(CoverFiller(player))
        player.addListener(object : Player.Listener {
            override fun onTracksChanged(tracks: Tracks) = updateSubtitleSlots(player)

            // Settings → Advanced → Debug: every failure the player reports, whatever recovers from it afterwards.
            override fun onPlayerError(error: PlaybackException) =
                logPlaybackFailure(player.currentMediaItem, player.currentPosition, error)
        })
        return player
    }

    /** The text track groups that can be shown, in [Tracks] order. The UI builds the same list. */
    private fun textGroups(player: ExoPlayer): List<Tracks.Group> =
        player.currentTracks.groups.filter { it.type == C.TRACK_TYPE_TEXT && it.length > 0 && it.isTrackSupported(0) }

    /** Selects the primary and secondary subtitle track (indexes into [textGroups], -1 = none). */
    @OptIn(UnstableApi::class)
    private fun selectSubtitles(player: ExoPlayer, primary: Int, secondary: Int) {
        val groups = textGroups(player)
        val p = groups.getOrNull(primary)?.mediaTrackGroup
        val s = groups.getOrNull(secondary)?.mediaTrackGroup?.takeIf { it != p }
        wantPrimary = p
        wantSecondary = s
        // The selector pins the two groups to the two text renderers itself; Media3's per-type override can only
        // carry one of them, so no text override is set here.
        subtitleSelector?.let { it.primary = p; it.secondary = s }
        val params = player.trackSelectionParameters.buildUpon()
            .clearOverridesOfType(C.TRACK_TYPE_TEXT)
            .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, p == null && s == null)
        player.trackSelectionParameters = params.build()
        subtitleSelector?.reselect()
        updateSubtitleSlots(player)
    }

    /** Works out which of the two text renderers ended up with the primary and which with the secondary track. */
    @OptIn(UnstableApi::class)
    private fun updateSubtitleSlots(player: ExoPlayer) {
        val selections = player.currentTrackSelections
        var primarySlot = -1
        var secondarySlot = -1
        var slot = 0
        for (renderer in 0 until player.rendererCount) {
            if (player.getRendererType(renderer) != C.TRACK_TYPE_TEXT) continue
            val group = selections[renderer]?.trackGroup
            if (group != null) {
                if (group == wantPrimary) primarySlot = slot else if (group == wantSecondary) secondarySlot = slot
            }
            slot++
        }
        SubtitleBus.setSlots(primarySlot, secondarySlot)
        logSubtitleState(player, primarySlot, secondarySlot)
    }

    private var lastSubtitleLog = ""

    /** Diagnostics for \"embedded subtitles do not show\": what the file has, what Media3 can read and what is selected. */
    @OptIn(UnstableApi::class)
    private fun logSubtitleState(player: ExoPlayer, primarySlot: Int, secondarySlot: Int) {
        val tracks = player.currentTracks
        if (tracks.isEmpty) return
        val text = tracks.groups.filter { it.type == C.TRACK_TYPE_TEXT }
        val lines = text.mapIndexed { index, group ->
            val f = group.getTrackFormat(0)
            "#${index + 1} ${f.sampleMimeType} codecs=${f.codecs} lang=${f.language} " +
                "supported=${group.isTrackSupported(0)} selected=${group.isSelected}"
        }
        val detail = (lines.ifEmpty { listOf("播放器没有从文件中读到任何字幕轨") } +
            "disabled=${C.TRACK_TYPE_TEXT in player.trackSelectionParameters.disabledTrackTypes} " +
            "slot=$primarySlot/$secondarySlot").joinToString("\n")
        if (detail == lastSubtitleLog) return
        lastSubtitleLog = detail
        AppLog.playback("字幕轨道", detail)
    }

    /** Reorders MediaCodec's decoder list so hardware (or software) decoders are tried first. Nothing is removed. */
    @OptIn(UnstableApi::class)
    private fun codecSelector(base: DecoderMode): MediaCodecSelector = MediaCodecSelector { mimeType, secure, tunneling ->
        val all = MediaCodecSelector.DEFAULT.getDecoderInfos(mimeType, secure, tunneling)
        // The player menu's choice only concerns video; it is read here (not captured) so it can change while playing.
        val chosen = videoDecoder
        val mode = if (chosen != null && mimeType.startsWith("video/")) chosen else base
        when (mode) {
            DecoderMode.HardwareFirst -> all.sortedByDescending { it.hardwareAccelerated }
            DecoderMode.SoftwareFirst -> all.sortedBy { it.hardwareAccelerated }
            DecoderMode.Auto -> all
        }
    }

    private fun decoderFromPref(value: Int): DecoderMode? = when (value) {
        DecoderChoice.HARDWARE -> DecoderMode.HardwareFirst
        DecoderChoice.SOFTWARE -> DecoderMode.SoftwareFirst
        else -> null
    }

    /** Switches the preferred video decoder; the codec is only chosen when it is created, so a playing video re-creates it. */
    private fun setVideoDecoder(choice: Int) {
        val mode = decoderFromPref(choice) ?: return
        if (mode == videoDecoder) return
        videoDecoder = mode
        val player = exoPlayer ?: return
        if (player.playbackState == Player.STATE_IDLE || player.mediaItemCount == 0) return
        // stop() keeps the playlist and the position; prepare() brings the renderers (and their codecs) back up.
        val resume = player.playWhenReady
        player.stop()
        player.prepare()
        player.playWhenReady = resume
    }

    /** Default renderers, with the channel-mode / delay stage in the audio sink. */
    @OptIn(UnstableApi::class)
    private inner class TweakedRenderersFactory : DefaultRenderersFactory(this@PlaybackService) {
        init {
            // MediaCodec stays first; the FFmpeg renderer only takes tracks the device cannot decode itself
            // (AC3 / E-AC3 / DTS / TrueHD ... which most 4K files carry). Without it such a track is "unsupported"
            // and the video plays silently.
            setExtensionRendererMode(EXTENSION_RENDERER_MODE_ON)
        }

        override fun buildAudioSink(
            context: Context,
            enableFloatOutput: Boolean,
            enableAudioTrackPlaybackParams: Boolean,
        ): AudioSink {
            // Read once: inside apply { } on SonicAudioProcessor, `output` would resolve to its getOutput() ByteBuffer.
            val outputConfig = output
            val sonic = SonicAudioProcessor()
            if (outputConfig.sampleRate != 0) sonic.setOutputSampleRateHz(outputConfig.sampleRate)
            val builder = DefaultAudioSink.Builder(context)
                // Float output bypasses the processors below, so it is only used while none of them has work to do.
                .setEnableFloatOutput(!outputConfig.processing)
                .setEnableAudioTrackPlaybackParams(enableAudioTrackPlaybackParams)
            if (outputConfig.usbExclusive) builder.setAudioOutputProvider(UsbExclusive.provider(context))
            return builder
                .setAudioProcessors(arrayOf(audioTweak, audioEffects, sonic))
                .build()
        }

        /**
         * Two text renderers instead of the default one, so a primary and a secondary subtitle track can be decoded
         * together. Their cues go to [SubtitleBus]; the player screen draws them itself.
         */
        override fun buildTextRenderers(
            context: Context,
            output: TextOutput,
            outputLooper: Looper,
            extensionRendererMode: Int,
            out: ArrayList<Renderer>,
        ) {
            out.add(TextRenderer(TextOutput { group -> SubtitleBus.publish(0, group.cues) }, outputLooper))
            out.add(TextRenderer(TextOutput { group -> SubtitleBus.publish(1, group.cues) }, outputLooper))
        }
    }

    /** Turns the saved colour equalizer into video effects; an unchanged picture uses no effects at all. */
    @OptIn(UnstableApi::class)
    private fun applyVideoColor(player: ExoPlayer, c: VideoColor = VideoColor.read(prefs)) {
        val effects = buildList<androidx.media3.common.Effect> {
            if (c.brightness != 0f) add(Brightness(c.brightness * 0.5f))
            if (c.contrast != 0f) add(Contrast(c.contrast))
            if (c.saturation != 0f) add(HslAdjustment.Builder().adjustSaturation(c.saturation * 100f).build())
            if (c.red != 0f || c.green != 0f || c.blue != 0f) {
                add(
                    RgbAdjustment.Builder()
                        .setRedScale(1f + c.red * 0.5f)
                        .setGreenScale(1f + c.green * 0.5f)
                        .setBlueScale(1f + c.blue * 0.5f)
                        .build(),
                )
            }
        }
        // An empty list still routes every frame through the effect pipeline, which re-sizes the output surface
        // and changes the video frame. Only touch the player when effects are needed, or when they must be cleared.
        if (effects.isEmpty() && !videoEffectsActive) return
        player.setVideoEffects(effects)
        videoEffectsActive = effects.isNotEmpty()
    }

    /** True while the current player carries colour effects (a rebuilt player starts clean). */
    private var videoEffectsActive = false

    /** Rebuilds the player when the saved engine settings changed since it was built. Nothing is on screen at this point. */
    private fun applyIfChanged() {
        if (session == null) return
        val latest = Media3Settings.read(prefs)
        output = readOutput()
        if (latest.engineKey() == appliedKey && output.engineKey() == appliedOutputKey) return
        val old = exoPlayer ?: return
        val player = buildPlayer(latest)
        videoEffectsActive = false
        applyVideoColor(player, controller?.videoColor ?: VideoColor.read(prefs))
        exoPlayer = player
        applyPreferredOutput(player)
        engine?.replacePlayer(player)
        controllerPlayer?.updateEnginePlayer(player)
        controller?.setFadeEnabled(output.fade)
        appliedKey = latest.engineKey()
        appliedOutputKey = output.engineKey()
        wantPrimary = null
        wantSecondary = null
        SubtitleBus.clear()
        old.release()
    }

    private fun readOutput(): AudioOutputSettings =
        AudioOutputSettings.read(prefs).effective(
            ProSettings.read(SharedPreferencesStore(prefs)).unlocked && VideoBackend.usbExclusiveSupported,
        ).also {
            // The USB output reads its page settings on every write, so volume and dither change at once.
            UsbExclusive.options = it.usb
        }

    private fun audioAttributes(): AudioAttributes = AudioAttributes.Builder()
        .setUsage(C.USAGE_MEDIA)
        // Media3 pauses instead of lowering the volume for content declared as speech.
        .setContentType(if (output.focusLoss == FocusLoss.Pause) C.AUDIO_CONTENT_TYPE_SPEECH else C.AUDIO_CONTENT_TYPE_MOVIE)
        .build()

    /** Applies what the audio output page can change while a song plays. */
    private fun applyAudioOutput() {
        output = readOutput()
        exoPlayer?.setAudioAttributes(audioAttributes(), output.audioFocus)
        audioEffects.params = output.dsp(songGain)
        VideoBackend.setAudioEffects(output.dsp(1f), output.replayGain)
        applyBackendOutput()
        controller?.setFadeEnabled(output.fade)
    }

    /** The replay-gain tags of the audio track being played (ID3, MP4 or Vorbis comments). */
    @OptIn(UnstableApi::class)
    private fun gainTags(tracks: Tracks): Map<String, String> {
        val tags = HashMap<String, String>()
        for (group in tracks.groups) {
            if (group.type != C.TRACK_TYPE_AUDIO) continue
            for (i in 0 until group.length) {
                if (!group.isTrackSelected(i)) continue
                val metadata: Metadata = group.getTrackFormat(i).metadata ?: continue
                for (e in 0 until metadata.length()) {
                    when (val entry = metadata.get(e)) {
                        is TextInformationFrame -> entry.description?.let { tags[it] = entry.values.firstOrNull().orEmpty() }
                        is InternalFrame -> tags[entry.description] = entry.text
                        is VorbisComment -> tags[entry.key] = entry.value
                    }
                }
            }
        }
        return tags
    }

    /** Lets system and third-party equalizers attach to what is playing. */
    private fun announceSession(id: Int) {
        if (id == announcedSession) return
        closeSession()
        if (id == C.AUDIO_SESSION_ID_UNSET) return
        announcedSession = id
        AudioSessionHolder.id = id
        sendBroadcast(effectSessionIntent(AudioEffect.ACTION_OPEN_AUDIO_EFFECT_CONTROL_SESSION, id))
    }

    private fun closeSession() {
        if (announcedSession == C.AUDIO_SESSION_ID_UNSET) return
        sendBroadcast(effectSessionIntent(AudioEffect.ACTION_CLOSE_AUDIO_EFFECT_CONTROL_SESSION, announcedSession))
        announcedSession = C.AUDIO_SESSION_ID_UNSET
        AudioSessionHolder.id = C.AUDIO_SESSION_ID_UNSET
    }

    private fun effectSessionIntent(action: String, id: Int) = Intent(action)
        .putExtra(AudioEffect.EXTRA_AUDIO_SESSION, id)
        .putExtra(AudioEffect.EXTRA_PACKAGE_NAME, packageName)
        .putExtra(AudioEffect.EXTRA_CONTENT_TYPE, AudioEffect.CONTENT_TYPE_MUSIC)

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession? = session

    override fun onTaskRemoved(rootIntent: Intent?) {
        // Keep playing in the background; otherwise shut the service down with the task.
        val player = session?.player
        if (player == null || !player.playWhenReady || player.mediaItemCount == 0) stopSelf()
    }

    override fun onDestroy() {
        coverScope.cancel()
        serviceScope.cancel()
        closeSession()
        session?.let { active ->
            removeSession(active)
            active.player.release()
            active.release()
        }
        session = null
        engine?.release()
        exoPlayer?.release()
        engine = null
        controller = null
        AndroidPlayback.controller = null
        AndroidPlayback.player = null
        AndroidPlayback.commands = null
        controllerPlayer = null
        exoPlayer = null
        super.onDestroy()
    }

    private val coverScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val coverLimit = Semaphore(2)

    /**
     * A song of a music source is queued without a cover: its search result's cover (or the plugin's) is only found out
     * afterwards. This fetches it for the songs around the playing one and puts it into their media metadata as a small
     * local file ([NetSongMeta.coverFile]), which is what the media notification, the lock screen and the play queue
     * read. Only the metadata changes, so ExoPlayer updates the item in place without interrupting the stream.
     */
    private inner class CoverFiller(private val player: ExoPlayer) : Player.Listener {
        private val pending = HashSet<String>()

        override fun onTimelineChanged(timeline: Timeline, reason: Int) = fill()

        override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) = fill()

        private fun uriOf(item: MediaItem): String? = (item.localConfiguration?.uri ?: item.requestMetadata.mediaUri)?.toString()

        private fun fill() {
            if (exoPlayer !== player) return
            val count = player.mediaItemCount
            if (count == 0) return
            val current = player.currentMediaItemIndex
            for (i in (0 until count).sortedBy { abs(it - current) }.take(FILL_WINDOW)) {
                val item = player.getMediaItemAt(i)
                if (item.mediaMetadata.artworkUri != null || item.mediaMetadata.artworkData != null) continue
                val uri = uriOf(item) ?: continue
                val info = SearchSongs.find(uri) ?: continue
                if (!pending.add(uri)) continue
                coverScope.launch {
                    val file = try {
                        coverLimit.withPermit { NetSongMeta.coverFile(applicationContext, info) }
                    } finally {
                        pending.remove(uri)
                    }
                    if (file != null) apply(uri, Uri.fromFile(file))
                }
            }
        }

        private fun apply(uri: String, artwork: Uri) {
            if (exoPlayer !== player) return
            for (i in 0 until player.mediaItemCount) {
                val item = player.getMediaItemAt(i)
                if (uriOf(item) != uri || item.mediaMetadata.artworkUri != null) continue
                player.replaceMediaItem(
                    i,
                    item.buildUpon().setMediaMetadata(item.mediaMetadata.buildUpon().setArtworkUri(artwork).build()).build(),
                )
            }
        }
    }

    /**
     * A song of the queue that cannot be resolved when its turn comes (its music source is gone, the plugin has no stream,
     * the site is down) must not stop the music. ExoPlayer reports such a failure when it prepares the NEXT song, which
     * is up to a buffer's length before the current one ends, and stops playing: so the failed song is taken out of the
     * queue and the player resumes where it was, with the song after it as the next one.
     * A queued song that fails on its stream while it is playing (a signed address that expired) is opened once more
     * first, which resolves it again. Gives up after a run of failures with no song resolved in between, so a lost
     * connection does not take the whole queue away one song at a time.
     */
    private inner class LazySongSkipper(private val player: ExoPlayer) : Player.Listener {
        private var failuresInRow = 0
        private var seenResolved = 0
        private var retriedUri: String? = null

        private fun uriAt(index: Int): String? =
            player.getMediaItemAt(index).let { (it.localConfiguration?.uri ?: it.requestMetadata.mediaUri)?.toString() }

        override fun onPlayerError(error: PlaybackException) {
            if (exoPlayer !== player || player.mediaItemCount == 0) return
            var failedUri: String? = null
            var cause: Throwable? = error
            while (cause != null) {
                if (cause is LazySong.ResolveException) {
                    failedUri = cause.uri
                    break
                }
                cause = cause.cause
            }
            val current = player.currentMediaItemIndex
            val failed = if (failedUri != null) {
                (0 until player.mediaItemCount).firstOrNull { uriAt(it) == failedUri } ?: return
            } else {
                if (!LazySong.isLazy(uriAt(current))) return
                // The stream of a queued song broke while it was playing: resolving it again may give a good one.
                val uri = uriAt(current)
                if (retriedUri != uri && player.currentPosition > 0L) {
                    retriedUri = uri
                    player.prepare()
                    return
                }
                current
            }
            val resolved = LazySong.resolvedCount
            if (resolved != seenResolved) {
                seenResolved = resolved
                failuresInRow = 0
            }
            val title = player.getMediaItemAt(failed).mediaMetadata.title?.toString().orEmpty()
            AppLog.playback("队列歌曲无法播放，已跳过：$title", error.message.orEmpty())
            if (player.mediaItemCount < 2 || ++failuresInRow > MAX_SKIPS_IN_ROW) return
            android.widget.Toast.makeText(
                applicationContext,
                getString(R.string.queue_song_skipped, title),
                android.widget.Toast.LENGTH_SHORT,
            ).show()
            player.removeMediaItem(failed)
            player.prepare()
            player.play()
        }
    }

    /**
     * Music never stops at the end of the queue: in order wraps round to the first song, shuffle keeps going.
     * Done here so it also holds with the player screen closed. Videos keep their own play mode.
     */
    private class MusicQueueLoop(private val player: ExoPlayer) : Player.Listener {
        override fun onEvents(source: Player, events: Player.Events) {
            if (player.repeatMode != Player.REPEAT_MODE_OFF || player.playbackState != Player.STATE_READY) return
            val tracks = player.currentTracks
            if (!tracks.containsType(C.TRACK_TYPE_AUDIO) || tracks.containsType(C.TRACK_TYPE_VIDEO)) return
            // A lone live radio stream stays unlooped, so a dropped connection still reaches ENDED and reconnects.
            val loneStream = player.mediaItemCount == 1 &&
                (player.isCurrentMediaItemLive || player.duration == C.TIME_UNSET)
            if (!loneStream) player.repeatMode = Player.REPEAT_MODE_ALL
        }
    }

    /**
     * Media3's stuck-player detection reports a stalled player as [PlaybackException.ERROR_CODE_FAILED_RUNTIME_CHECK].
     * Re-preparing resumes from the same position; gives up after [MAX_RECOVERY_ATTEMPTS] tries close to one spot.
     */
    private class StuckRecovery(private val player: ExoPlayer) : Player.Listener {
        private var attempts = 0
        private var lastErrorPositionMs = C.TIME_UNSET

        override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
            attempts = 0
            lastErrorPositionMs = C.TIME_UNSET
        }

        override fun onPlayerError(error: PlaybackException) {
            if (error.errorCode != PlaybackException.ERROR_CODE_FAILED_RUNTIME_CHECK) return
            val position = player.currentPosition
            if (lastErrorPositionMs == C.TIME_UNSET || abs(position - lastErrorPositionMs) > RECOVERY_RESET_DISTANCE_MS) {
                attempts = 0
            }
            lastErrorPositionMs = position
            if (attempts >= MAX_RECOVERY_ATTEMPTS) return
            attempts++
            player.prepare()
        }
    }

    /** Same client choice as [SourceCallFactory] (pinned certificates, auth) with the user's timeouts on top. */
    private class TimeoutCallFactory(private val connectMs: Int, private val readMs: Int) : Call.Factory {
        override fun newCall(request: Request): Call =
            HttpClients.forPin(NetworkAuthRegistry.trustedCertFor(request.url))
                .newBuilder()
                .connectTimeout(connectMs.toLong(), TimeUnit.MILLISECONDS)
                .readTimeout(readMs.toLong(), TimeUnit.MILLISECONDS)
                .build()
                .newCall(request)
    }

    private companion object {
        const val DEFAULT_MIN_BUFFER_MS = 50_000
        const val BYTES_PER_MEGABYTE = 1024 * 1024
        const val MAX_RECOVERY_ATTEMPTS = 2
        const val FILL_WINDOW = 40
        const val MAX_SKIPS_IN_ROW = 8
        const val RECOVERY_RESET_DISTANCE_MS = 10_000L
        const val BROWSER_USER_AGENT =
            "Mozilla/5.0 (Linux; Android 14; Pixel 8) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/124.0.0.0 Mobile Safari/537.36"
    }
}
