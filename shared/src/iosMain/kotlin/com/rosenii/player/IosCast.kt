package com.rosenii.player

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.rosenii.player.network.CastDevice
import com.rosenii.player.network.CastRules
import com.rosenii.player.network.DlnaClient
import com.rosenii.player.network.DlnaHttp
import com.rosenii.player.player.PlayStatus
import com.rosenii.player.player.PlayerController
import com.rosenii.player.player.PlayerItem
import com.rosenii.player.resources.*
import com.rosenii.player.ui.SharedCastSheet
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.channels.Channel
import org.jetbrains.compose.resources.stringResource

private val dlna = DlnaClient(
    object : DlnaHttp {
        override suspend fun get(url: String): String = iosHttp(url, timeoutSeconds = 4.0).text

        override suspend fun post(url: String, headers: Map<String, String>, body: String): Pair<Int, String> {
            val response = iosHttp(url, method = "POST", headers = headers, body = body, timeoutSeconds = 4.0)
            return response.status to response.text
        }
    },
)

/** Whether a renderer is fetching from this phone, which must then stay awake. */
internal object IosCastSession {
    var relaying by mutableStateOf(false)
        private set

    /** The system player has the video: lock screen commands must not start mpv underneath it. */
    var airPlaying = false

    fun markRelaying() {
        relaying = true
    }

    fun end() {
        if (!relaying) return
        relaying = false
        PlayerEngineBridge.cast?.stopServing()
    }
}

private suspend fun discoverDevices(onFound: suspend (CastDevice) -> Unit) {
    val bridge = PlayerEngineBridge.cast ?: return
    val locations = Channel<String>(Channel.UNLIMITED)
    bridge.search(
        object : CastSearchListener {
            override fun onLocation(location: String) {
                locations.trySend(location)
            }

            override fun onDone() {
                locations.close()
            }
        },
    )
    try {
        for (location in locations) {
            val device = try {
                dlna.describe(location)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                null
            }
            device?.let { onFound(it) }
        }
    } finally {
        bridge.cancelSearch()
    }
}

private fun castMime(address: String, audio: Boolean = false): String = CastRules.mimeForUrl(address, audio = audio)

private enum class CastResult { Started, Unsupported, Failed }

/** The same choice as Android's CastDispatch. HLS is not relayed here (its playlist would need rewriting). */
private suspend fun cast(device: CastDevice, track: PlayerItem, address: String, audio: Boolean = false): CastResult {
    val bridge = PlayerEngineBridge.cast ?: return CastResult.Unsupported
    // SMB / FTP items are only readable through the player.
    if (track.lanRequest != null) return CastResult.Unsupported
    val local = track.localPath
    if (local != null) {
        val mime = castMime(local, audio)
        val link = bridge.publishFile(local, mime) ?: return CastResult.Failed
        if (!dlna.play(device, link, track.title, mime, audio)) return CastResult.Failed
        IosCastSession.markRelaying()
        return CastResult.Started
    }
    if (!address.startsWith("http://") && !address.startsWith("https://")) return CastResult.Unsupported
    val mime = castMime(address, audio)
    val headers = track.headers + IosPlayHeaders.forUrl(address)
    val needsRelay = CastRules.needsRelay(CastRules.hostOf(address).orEmpty(), needsHeaders = headers.isNotEmpty())
    if (!needsRelay && dlna.play(device, address, track.title, mime, audio) && dlna.awaitStarted(device)) {
        IosCastSession.end()
        return CastResult.Started
    }
    if (mime.contains("mpegurl")) return CastResult.Failed
    val link = bridge.publishRemote(address, headers, mime) ?: return CastResult.Failed
    if (!dlna.play(device, link, track.title, mime, audio)) return CastResult.Failed
    IosCastSession.markRelaying()
    return CastResult.Started
}

/**
 * 音乐流转: the song playing on the phone is handed to a DLNA renderer. While [device] is set the phone stays paused
 * and the music screen shows / controls the renderer (play, pause, seek, next). The video sheet's [IosCastSheet] stays
 * the way to pick a device; this object keeps the state after the pick.
 */
internal object IosMusicCast {
    var device by mutableStateOf<CastDevice?>(null)
        private set

    /** Whether the renderer reports PLAYING. */
    var playing by mutableStateOf(false)
        private set

    var lastAddress: String? = null
        private set

    var positionMs by mutableStateOf(0L)
        private set

    var durationMs by mutableStateOf(0L)
        private set

    private var lastPushAt = 0L

    /** True shortly after a push: renderers briefly report STOPPED while switching songs. */
    val justPushed: Boolean get() = nowMs() - lastPushAt < 5_000L

    suspend fun push(target: CastDevice, track: PlayerItem, address: String): Boolean {
        lastPushAt = nowMs()
        val result = cast(target, track, address, audio = true)
        lastPushAt = nowMs()
        if (result != CastResult.Started) return false
        device = target
        playing = true
        lastAddress = address
        positionMs = 0L
        durationMs = 0L
        return true
    }

    suspend fun toggle(track: PlayerItem, address: String?) {
        val target = device ?: return
        if (playing) {
            if (dlna.pause(target)) playing = false
        } else if (dlna.resume(target)) {
            playing = true
        } else if (address != null) {
            push(target, track, address)
        }
    }

    suspend fun seek(position: Long) {
        val target = device ?: return
        if (dlna.seek(target, position)) positionMs = position
    }

    suspend fun stop() {
        val target = device ?: return
        device = null
        playing = false
        lastAddress = null
        dlna.stop(target)
        IosCastSession.end()
    }

    /** Reads the renderer's transport state and position; null when it does not answer. */
    suspend fun poll(): String? {
        val target = device ?: return null
        val status = dlna.status(target) ?: return null
        positionMs = status.positionMs
        if (status.durationMs > 0L) durationMs = status.durationMs
        playing = status.state == "PLAYING"
        return status.state
    }
}

@Composable
internal fun IosMusicCastSheet(
    state: IosAppState,
    track: PlayerItem,
    show: Boolean,
    onDismiss: () -> Unit,
) {
    val unsupported = stringResource(Res.string.cast_local_unsupported)
    val failed = stringResource(Res.string.cast_failed)
    val started = stringResource(Res.string.cast_started, "\u0001")
    val mirrorHint = stringResource(Res.string.cast_mirror_hint)
    SharedCastSheet(
        show = show,
        onDismiss = onDismiss,
        backdrop = null,
        onAirPlay = null,
        discover = ::discoverDevices,
        onPick = { device ->
            val address = state.playback.loadedAddress ?: track.url
            if (IosMusicCast.push(device, track, address)) {
                state.playback.pause()
                state.toast = IosToast(started.replace("\u0001", device.name))
                onDismiss()
            } else {
                state.toast = IosToast(failed)
            }
        },
        onMirror = { state.toast = IosToast(mirrorHint) },
        onExternal = { PlayerEngineBridge.cast?.share(track.localPath ?: state.playback.loadedAddress ?: track.url) },
    )
}

/**
 * Hands the video to AirPlay and brings the position back afterwards. A link that needs headers is relayed through
 * the phone, like a DLNA cast; HLS with headers, SMB and FTP cannot be opened by AVPlayer at all.
 */
private fun airPlay(state: IosAppState, track: PlayerItem, playback: PlayerController, unsupported: String) {
    val bridge = PlayerEngineBridge.cast ?: return
    fun refuse() {
        state.toast = IosToast(unsupported)
    }
    if (track.lanRequest != null) return refuse()
    val local = track.localPath
    val address = local ?: playback.loadedAddress ?: track.url
    val headers = if (local == null) track.headers + IosPlayHeaders.forUrl(address) else emptyList()
    if (headers.isNotEmpty() && castMime(address).contains("mpegurl")) return refuse()

    val wasPlaying = playback.status == PlayStatus.Playing
    val position = if (track.live == null) playback.positionMs else 0L
    playback.pause()
    IosCastSession.end()
    val link = if (headers.isEmpty()) {
        address
    } else {
        bridge.publishRemote(address, headers, castMime(address))?.also { IosCastSession.markRelaying() } ?: return refuse()
    }
    IosCastSession.airPlaying = true
    bridge.airPlay(
        link,
        position,
        object : AirPlayListener {
            private fun finish() {
                IosCastSession.airPlaying = false
                IosCastSession.end()
            }

            override fun onClosed(positionMs: Long) {
                finish()
                if (playback.currentTrack?.id != track.id) return
                if (track.live == null && positionMs > 0L) playback.seekToMs(positionMs)
                if (wasPlaying) playback.play()
            }

            override fun onUnsupported() {
                finish()
                refuse()
                if (wasPlaying) playback.play()
            }
        },
    )
}

@Composable
internal fun IosCastSheet(
    state: IosAppState,
    track: PlayerItem,
    playback: PlayerController,
    show: Boolean,
    onDismiss: () -> Unit,
) {
    val unsupported = stringResource(Res.string.cast_local_unsupported)
    val failed = stringResource(Res.string.cast_failed)
    // The name is only known after the device is tapped.
    val started = stringResource(Res.string.cast_started, "\u0001")
    val mirrorHint = stringResource(Res.string.cast_mirror_hint)
    val airPlayUnsupported = stringResource(Res.string.ios_airplay_unsupported)
    // Playing on the phone again takes the stream back.
    LaunchedEffect(playback.status, track.id) {
        if (!show && playback.status == PlayStatus.Playing) IosCastSession.end()
    }
    SharedCastSheet(
        show = show,
        onDismiss = onDismiss,
        backdrop = null,
        onAirPlay = {
            onDismiss()
            airPlay(state, track, playback, airPlayUnsupported)
        },
        discover = ::discoverDevices,
        onPick = { device ->
            when (cast(device, track, playback.loadedAddress ?: track.url)) {
                CastResult.Started -> {
                    playback.pause()
                    state.toast = IosToast(started.replace("\u0001", device.name))
                    onDismiss()
                }
                CastResult.Unsupported -> state.toast = IosToast(unsupported)
                CastResult.Failed -> state.toast = IosToast(failed)
            }
        },
        // iOS has no way to open screen mirroring from an app: it is in Control Center.
        onMirror = { state.toast = IosToast(mirrorHint) },
        onExternal = { PlayerEngineBridge.cast?.share(track.localPath ?: playback.loadedAddress ?: track.url) },
    )
}
