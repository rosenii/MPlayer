package com.rosenii.player

import android.app.Notification
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.AudioManager
import android.media.audiofx.AudioEffect
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.SystemClock
import com.rosenii.player.network.SourceCallFactory
import com.rosenii.player.player.AndroidPlayback
import com.rosenii.player.player.AndroidPlayerCommands
import com.rosenii.player.player.AudioOutputSettings
import com.rosenii.player.player.AudioSessionHolder
import com.rosenii.player.player.DecoderChoice
import com.rosenii.player.player.MediaTransport
import com.rosenii.player.player.MpvCore
import com.rosenii.player.player.NowPlaying
import com.rosenii.player.player.PREF_CHANNEL_MODE
import com.rosenii.player.player.PlayStatus
import com.rosenii.player.player.PlayerController
import com.rosenii.player.player.PlayerSystem
import com.rosenii.player.player.ProSettings
import com.rosenii.player.player.SystemMediaControls
import com.rosenii.player.player.VideoBackend
import com.rosenii.player.player.VideoColor
import com.rosenii.player.ui.read
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.withContext
import okhttp3.Request
import java.io.InputStream
import kotlin.math.abs

/**
 * mpv build: keeps playback alive without the activity and gives it the system media session, notification,
 * lock-screen and headset controls. Audio focus and "becoming noisy" are handled by the mpv backend.
 */
class PlaybackService : Service() {
    private var controller: PlayerController? = null
    private var controls: SystemMediaControls? = null
    private lateinit var output: AudioOutputSettings
    /** The output device picked in the music player (an AudioDeviceInfo id); -1 = the system's choice. */
    private var preferredOutputId = -1

    private val prefs by lazy { getSharedPreferences("settings", Context.MODE_PRIVATE) }
    private val notifications by lazy { getSystemService(NOTIFICATION_SERVICE) as NotificationManager }
    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val coverScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val coverLimit = Semaphore(2)

    private val main = Handler(Looper.getMainLooper())
    private var foreground = false
    private var demotePending = false
    private var shown: NowPlaying? = null
    private var shownArtwork: Bitmap? = null
    private var shownAt = 0L

    private var artworkUrl: String? = null
    private var artwork: Bitmap? = null
    private var artworkJob: Job? = null

    private val refresh = Runnable { publish() }
    private val tick = object : Runnable {
        override fun run() {
            publish()
            main.postDelayed(this, TICK_MS)
        }
    }
    /** As Media3 does: a pause this long gives up the foreground state; the notification stays. */
    private val demote = Runnable {
        demotePending = false
        if (foreground) {
            stopForeground(STOP_FOREGROUND_DETACH)
            foreground = false
        }
    }

    override fun attachBaseContext(base: Context) {
        super.attachBaseContext(AppLocale.wrap(base))
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        // Started without an activity (restored by the system): the deferred start-up work is due now.
        StartupTasks.runAfterFirstFrame(this)
        output = readOutput()
        applyOutput()

        var current: PlayerController? = null
        val engine = VideoBackend.createEngine(this) { current?.currentTrack?.isVideo == true }
        val controller = PlayerController(engine, system)
        current = controller
        this.controller = controller
        openEffectSession()

        val core = PlaybackCore(this, controller, serviceScope, coverScope, coverLimit)
        core.configure(output.fade, prefs.getInt(PREF_CHANNEL_MODE, 0).coerceIn(0, 2), 0L)

        controls = SystemMediaControls(this, transport, openPlayerIntent(), R.drawable.ic_stat_playback, getString(R.string.app_name))
        controller.onChange = { scheduleRefresh() }

        AndroidPlayback.controller = controller
        AndroidPlayback.commands = AndroidPlayerCommands(
            applyMedia3Settings = { applyAudioOutput() },
            setScrubbingMode = {},
            setPreferredAudioOutput = { id ->
                preferredOutputId = id
                applyOutput()
            },
            applyVideoColor = { controller.setVideoColor(VideoColor.read(prefs)) },
            applyVideoDecoder = { choice ->
                if (choice == DecoderChoice.HARDWARE || choice == DecoderChoice.SOFTWARE) controller.setDecoderMode(choice)
            },
            applyAudioOutput = { applyAudioOutput() },
            applyAudioTweaks = { mode, delay ->
                controller.setChannelMode(mode)
                controller.setAudioDelay(delay)
            },
            // Indexes into Media3's text groups; mpv's tracks are selected through the controller.
            selectSubtitles = { _, _ -> },
        )
        core.startMusicFeedPump()
        main.post(tick)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        // A button of a notification that outlived an earlier process finds nothing to play.
        if (controls?.handle(intent) == true && controller?.queue.isNullOrEmpty()) {
            hide()
            stopSelf(startId)
        }
        return START_NOT_STICKY
    }

    override fun onTaskRemoved(rootIntent: Intent?) {
        // Keep playing in the background; otherwise shut the service down with the task.
        val active = controller
        if (active == null || !active.playWhenReady || active.queue.isEmpty()) stopSelf()
    }

    override fun onDestroy() {
        main.removeCallbacksAndMessages(null)
        coverScope.cancel()
        serviceScope.cancel()
        controller?.let {
            it.onChange = null
            it.release()
        }
        VideoBackend.setUsbExclusive(null)
        closeEffectSession()
        hide()
        controls?.release()
        controls = null
        controller = null
        AndroidPlayback.controller = null
        AndroidPlayback.commands = null
        super.onDestroy()
    }

    /** Lets system and third-party equalizers attach to what is playing. */
    private fun openEffectSession() {
        val id = MpvCore.audioSession(this)
        if (id <= 0) return
        AudioSessionHolder.id = id
        sendBroadcast(effectSessionIntent(AudioEffect.ACTION_OPEN_AUDIO_EFFECT_CONTROL_SESSION, id))
    }

    private fun closeEffectSession() {
        val id = AudioSessionHolder.id
        if (id <= 0) return
        AudioSessionHolder.id = 0
        sendBroadcast(effectSessionIntent(AudioEffect.ACTION_CLOSE_AUDIO_EFFECT_CONTROL_SESSION, id))
    }

    private fun effectSessionIntent(action: String, id: Int) = Intent(action)
        .putExtra(AudioEffect.EXTRA_AUDIO_SESSION, id)
        .putExtra(AudioEffect.EXTRA_PACKAGE_NAME, packageName)
        .putExtra(AudioEffect.EXTRA_CONTENT_TYPE, AudioEffect.CONTENT_TYPE_MUSIC)

    private val transport = object : MediaTransport {
        override fun play() {
            controller?.play()
        }

        override fun pause() {
            controller?.pause()
        }

        override fun next() {
            controller?.next()
        }

        override fun previous() {
            controller?.previous()
        }

        override fun seekTo(positionMs: Long) {
            controller?.seekToMs(positionMs)
        }

        override fun stop() {
            controller?.stop()
        }
    }

    /** The controller reports a stop only here; everything else also reaches onChange. */
    private val system = object : PlayerSystem {
        override fun activateSession() = Unit
        override fun reactivateSession() = Unit
        override fun publishNowPlaying(
            title: String,
            artist: String,
            album: String?,
            artworkUrl: String?,
            localPath: String?,
            durationMs: Long,
            positionMs: Long,
            rate: Float,
        ) = Unit

        override fun clearNowPlaying() = scheduleRefresh()
    }

    /** Posted, so a change is read only after the controller has finished making it. */
    private fun scheduleRefresh() {
        main.removeCallbacks(refresh)
        main.post(refresh)
    }

    private fun snapshot(): NowPlaying? {
        val c = controller ?: return null
        val track = c.currentTrack ?: return null
        if (c.status == PlayStatus.Idle) return null
        return NowPlaying(
            title = track.title,
            artist = track.artist,
            album = track.album,
            durationMs = if (c.durationMs > 0L) c.durationMs else track.durationMs.coerceAtLeast(0L),
            positionMs = c.positionMs,
            speed = c.speed,
            playing = c.playWhenReady,
            buffering = c.status == PlayStatus.Loading || c.buffering,
            hasNext = c.hasNext,
        )
    }

    /** Updates the session and the notification when something other than the normal passing of time changed. */
    private fun publish() {
        val media = controls ?: return
        val now = snapshot()
        if (now == null) {
            if (shown != null) hide()
            return
        }
        loadArtwork(controller?.currentTrack?.artworkUrl)
        val last = shown
        val elapsed = SystemClock.elapsedRealtime() - shownAt
        if (last != null && artwork === shownArtwork && last.copy(positionMs = 0L) == now.copy(positionMs = 0L)) {
            val advancing = last.playing && !last.buffering
            val expected = last.positionMs + if (advancing) (elapsed * last.speed).toLong() else 0L
            if (abs(now.positionMs - expected) < POSITION_DRIFT_MS) return
        }
        shown = now
        shownArtwork = artwork
        shownAt = SystemClock.elapsedRealtime()
        show(media.update(now, artwork), now.playing)
    }

    private fun show(notification: Notification, playing: Boolean) {
        if (playing) {
            main.removeCallbacks(demote)
            demotePending = false
            // Android 12+ can refuse this from the background; the notification is then posted without it.
            val started = runCatching {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    startForeground(
                        SystemMediaControls.NOTIFICATION_ID,
                        notification,
                        ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK,
                    )
                } else {
                    startForeground(SystemMediaControls.NOTIFICATION_ID, notification)
                }
            }.onFailure { AppLog.playback("前台服务启动失败", it.message.orEmpty()) }.isSuccess
            if (started) {
                foreground = true
                return
            }
        } else if (foreground && !demotePending) {
            demotePending = true
            main.postDelayed(demote, PAUSED_FOREGROUND_MS)
        }
        notifications.notify(SystemMediaControls.NOTIFICATION_ID, notification)
    }

    private fun hide() {
        main.removeCallbacks(demote)
        demotePending = false
        if (foreground) {
            stopForeground(STOP_FOREGROUND_REMOVE)
            foreground = false
        }
        notifications.cancel(SystemMediaControls.NOTIFICATION_ID)
        shown = null
        shownArtwork = null
    }

    private fun loadArtwork(url: String?) {
        if (url == artworkUrl) return
        artworkUrl = url
        artwork = null
        artworkJob?.cancel()
        if (url == null) return
        artworkJob = coverScope.launch {
            val bitmap = withContext(Dispatchers.IO) { runCatching { decodeArtwork(url) }.getOrNull() }
            if (url != artworkUrl) return@launch
            artwork = bitmap
            scheduleRefresh()
        }
    }

    private fun decodeArtwork(url: String): Bitmap? {
        val uri = Uri.parse(url)
        val bytes = when (uri.scheme) {
            "http", "https" -> SourceCallFactory.newCall(Request.Builder().url(url).build()).execute().use { response ->
                if (response.isSuccessful) response.body?.byteStream()?.use(::readLimited) else null
            }
            "content", "file" -> contentResolver.openInputStream(uri)?.use(::readLimited)
            else -> null
        } ?: return null
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        var sample = 1
        while (maxOf(bounds.outWidth, bounds.outHeight) / sample > ARTWORK_PIXELS) sample *= 2
        return BitmapFactory.decodeByteArray(bytes, 0, bytes.size, BitmapFactory.Options().apply { inSampleSize = sample })
    }

    /** Null for a picture too large to be a cover. */
    private fun readLimited(input: InputStream): ByteArray? {
        val out = java.io.ByteArrayOutputStream()
        val buffer = ByteArray(16 * 1024)
        while (true) {
            val n = input.read(buffer)
            if (n < 0) return out.toByteArray()
            out.write(buffer, 0, n)
            if (out.size() > ARTWORK_BYTES) return null
        }
    }

    private fun readOutput(): AudioOutputSettings =
        AudioOutputSettings.read(prefs).effective(
            ProSettings.read(SharedPreferencesStore(prefs)).unlocked && VideoBackend.usbExclusiveSupported,
        )

    /** Sample rate, output device, audio focus and effects; a picked device that is gone leaves the system's choice. */
    private fun applyOutput() {
        val present = preferredOutputId >= 0 &&
            (getSystemService(AUDIO_SERVICE) as AudioManager)
                .getDevices(AudioManager.GET_DEVICES_OUTPUTS)
                .any { it.id == preferredOutputId }
        VideoBackend.setAudioEffects(output.dsp(1f), output.replayGain)
        VideoBackend.setAudioOutput(output.sampleRate, if (present) preferredOutputId else -1, output.audioFocus)
        VideoBackend.setUsbExclusive(if (output.usbExclusive) output.usb else null)
    }

    private fun applyAudioOutput() {
        output = readOutput()
        applyOutput()
        controller?.setFadeEnabled(output.fade)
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

    private companion object {
        const val TICK_MS = 500L
        const val POSITION_DRIFT_MS = 1_500L
        const val PAUSED_FOREGROUND_MS = 10 * 60_000L
        const val ARTWORK_PIXELS = 512
        const val ARTWORK_BYTES = 8 * 1024 * 1024
    }
}
