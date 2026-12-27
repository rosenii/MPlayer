package com.rosenii.player

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.rosenii.player.network.CastDevice
import com.rosenii.player.network.CastRules
import com.rosenii.player.network.DlnaClient
import com.rosenii.player.network.DlnaHttp
import com.rosenii.player.player.CastSong
import com.rosenii.player.player.MusicCastSession
import com.rosenii.player.player.MusicRenderer
import com.rosenii.player.player.PlayStatus
import com.rosenii.player.player.PlayerController
import com.rosenii.player.player.PlayerItem
import com.rosenii.player.resources.*
import com.rosenii.player.ui.SharedCastSheet
import com.rosenii.player.ui.playerMenuIcon
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.stringResource
import platform.AVFAudio.*
import top.yukonga.miuix.kmp.basic.DropdownItem
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.ScreenCasting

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
 * iOS's side of the shared [MusicCastSession]. The video sheet's [IosCastSheet] stays the way to pick a device; the
 * session keeps the state after the pick.
 */
internal val IosMusicCast = MusicCastSession(
    object : MusicRenderer {
        override suspend fun send(target: CastDevice, song: CastSong): Boolean {
            val track = song.item ?: return false
            return cast(target, track, song.address, audio = true) == CastResult.Started
        }

        override suspend fun pause(target: CastDevice) = dlna.pause(target)
        override suspend fun resume(target: CastDevice) = dlna.resume(target)
        override suspend fun seek(target: CastDevice, positionMs: Long) = dlna.seek(target, positionMs)
        override suspend fun status(target: CastDevice) = dlna.status(target)
        override suspend fun stop(target: CastDevice) {
            dlna.stop(target)
            IosCastSession.end()
        }
    },
)

/** The name of the Bluetooth output the sound goes to right now; null on the speaker or a wired output. */
private fun bluetoothOutputName(): String? = AVAudioSession.sharedInstance().currentRoute.outputs
    .filterIsInstance<AVAudioSessionPortDescription>()
    .firstOrNull {
        it.portType == AVAudioSessionPortBluetoothA2DP ||
            it.portType == AVAudioSessionPortBluetoothLE ||
            it.portType == AVAudioSessionPortBluetoothHFP
    }
    ?.portName

/**
 * 音乐流转 in the music player's "more" menu, laid out as on Android: a second-level list with this phone, the
 * connected Bluetooth output and the DLNA devices, searched for while the menu is open. iOS does not let an app pick
 * among Bluetooth outputs, so only the one in use is listed.
 */
@Composable
internal fun iosMusicCastItem(
    state: IosAppState,
    track: PlayerItem?,
    menuOpen: Boolean,
    onPicked: () -> Unit,
): DropdownItem {
    val scope = rememberCoroutineScope()
    var devices by remember { mutableStateOf(emptyList<CastDevice>()) }
    var searching by remember { mutableStateOf(false) }
    var refresh by remember { mutableIntStateOf(0) }
    val proUnlocked = state.proUnlocked
    LaunchedEffect(menuOpen, refresh, proUnlocked) {
        if (!menuOpen || !proUnlocked) return@LaunchedEffect
        searching = true
        try {
            discoverDevices { found -> if (devices.none { it.id == found.id }) devices = devices + found }
        } finally {
            searching = false
        }
    }

    val title = stringResource(Res.string.music_cast)
    val icon = playerMenuIcon(MiuixIcons.Symbol.ScreenCasting)
    val proLocked = stringResource(Res.string.pro_locked_toast)
    if (!proUnlocked) {
        return DropdownItem(
            text = title,
            icon = icon,
            onClick = {
                onPicked()
                state.toast = IosToast(proLocked)
            },
        )
    }

    val thisDevice = stringResource(Res.string.music_cast_this_device)
    val bluetooth = stringResource(Res.string.music_cast_bluetooth)
    val searchingLabel = stringResource(Res.string.cast_searching_lan)
    val noneLabel = stringResource(Res.string.music_cast_none)
    val refreshLabel = stringResource(Res.string.cast_refresh)
    val unsupported = stringResource(Res.string.music_cast_unsupported)
    val failed = stringResource(Res.string.cast_failed)
    val started = stringResource(Res.string.cast_started, "\u0001")
    val device = IosMusicCast.device
    val headset = remember(menuOpen) { bluetoothOutputName() }.takeIf { device == null }

    fun handBack() {
        onPicked()
        if (device != null) scope.launch { IosMusicCast.handBack(state.playback) }
    }

    fun start(target: CastDevice) {
        onPicked()
        val song = track ?: return
        // Songs on SMB / FTP are read by the app itself, a renderer has no address for them.
        if (song.lanRequest != null) {
            state.toast = IosToast(unsupported)
            return
        }
        val address = state.playback.loadedAddress ?: song.url
        scope.launch {
            if (IosMusicCast.push(target, CastSong(address, song.title, song))) {
                state.playback.pause()
                state.toast = IosToast(started.replace("\u0001", target.name))
            } else {
                state.toast = IosToast(failed)
            }
        }
    }

    val children = buildList {
        add(DropdownItem(text = thisDevice, selected = device == null && headset == null, onClick = { handBack() }))
        if (headset != null) {
            add(DropdownItem(text = headset, summary = bluetooth, selected = true, onClick = { handBack() }))
        }
        // The device that is playing stays listed even when the latest search has not found it (yet).
        val shown = if (device != null && devices.none { it.id == device.id }) listOf(device) + devices else devices
        shown.forEach { found ->
            add(
                DropdownItem(
                    text = found.name,
                    summary = found.model.takeIf { it.isNotBlank() },
                    selected = device?.id == found.id,
                    onClick = { if (device?.id != found.id) start(found) },
                ),
            )
        }
        if (shown.isEmpty()) add(DropdownItem(text = if (searching) searchingLabel else noneLabel, onClick = {}))
        if (!searching) add(DropdownItem(text = refreshLabel, onClick = { refresh++ }))
    }
    return DropdownItem(text = title, summary = device?.name ?: headset, icon = icon, children = children)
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
