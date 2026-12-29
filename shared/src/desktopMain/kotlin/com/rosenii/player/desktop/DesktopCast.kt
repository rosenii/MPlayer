package com.rosenii.player.desktop

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import com.rosenii.player.AppLog
import com.rosenii.player.network.CastDevice
import com.rosenii.player.network.CastRules
import com.rosenii.player.network.DlnaClient
import com.rosenii.player.network.DlnaHttp
import com.rosenii.player.network.MpvStreamProxy
import com.rosenii.player.network.NetworkAuthRegistry
import com.rosenii.player.network.PlayHeaders
import com.rosenii.player.network.SourceCallFactory
import com.rosenii.player.player.CastSong
import com.rosenii.player.player.MusicCastSession
import com.rosenii.player.player.MusicRenderer
import com.rosenii.player.player.PlayStatus
import com.rosenii.player.player.PlayerController
import com.rosenii.player.player.PlayerItem
import com.rosenii.player.resources.*
import com.rosenii.player.ui.SharedCastSheet
import com.rosenii.player.ui.playerMenuIcon
import java.awt.Desktop
import java.io.File
import java.net.DatagramSocket
import java.net.HttpURLConnection
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.Proxy
import java.net.URI
import java.net.URL
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.Request
import org.jetbrains.compose.resources.stringResource
import top.yukonga.miuix.kmp.basic.DropdownItem
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.ScreenCasting

private const val DEVICE_TIMEOUT_MS = 4_000

/** Renderers are on the local network: a system proxy must not get these requests. */
private fun lanConnection(url: String): HttpURLConnection =
    (URL(url).openConnection(Proxy.NO_PROXY) as HttpURLConnection).apply {
        connectTimeout = DEVICE_TIMEOUT_MS
        readTimeout = DEVICE_TIMEOUT_MS
    }

private val dlna = DlnaClient(
    object : DlnaHttp {
        override suspend fun get(url: String): String = withContext(Dispatchers.IO) {
            val connection = lanConnection(url)
            try {
                connection.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
            } finally {
                connection.disconnect()
            }
        }

        override suspend fun post(url: String, headers: Map<String, String>, body: String): Pair<Int, String> =
            withContext(Dispatchers.IO) {
                val connection = lanConnection(url)
                try {
                    connection.requestMethod = "POST"
                    connection.doOutput = true
                    headers.forEach { (name, value) -> connection.setRequestProperty(name, value) }
                    connection.outputStream.use { it.write(body.toByteArray(Charsets.UTF_8)) }
                    val code = connection.responseCode
                    val stream = if (code in 200..299) connection.inputStream else connection.errorStream
                    code to stream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }.orEmpty()
                } finally {
                    connection.disconnect()
                }
            }
    },
)

private val castServer = DesktopCastServer()

/** Whether this PC is serving a cast, and so must not go to sleep. */
internal fun castServing(): Boolean = castServer.busy(10 * 60_000L)

/** Searches the local networks; [onFound] is called for every renderer that can be told to play an address. */
internal suspend fun discoverDevices(onFound: suspend (CastDevice) -> Unit) = coroutineScope {
    val locations = Channel<String>(Channel.UNLIMITED)
    launch {
        try {
            searchRenderers { locations.trySend(it) }
        } finally {
            locations.close()
        }
    }
    for (location in locations) {
        // One slow or broken device must not hold up the others.
        launch {
            val device = try {
                dlna.describe(location)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                null
            }
            device?.let { onFound(it) }
        }
    }
}

/** The address of this PC on the network the renderer is on. Nothing is sent: connecting a UDP socket only routes. */
private fun addressFacing(device: CastDevice): InetAddress? = runCatching {
    val target = URL(device.controlUrl)
    DatagramSocket().use {
        it.connect(InetSocketAddress(target.host, if (target.port > 0) target.port else 80))
        it.localAddress.takeUnless { local -> local.isAnyLocalAddress }
    }
}.getOrNull()

internal enum class CastResult { Started, Unsupported, Failed }

/**
 * The same choice as Android and iOS: a plain web link is handed to the renderer as it is and checked; a file of this
 * PC, or a link that needs headers or a login (also SMB and FTP), is served by this PC. HLS is not relayed (its
 * playlist would need rewriting).
 */
private suspend fun cast(device: CastDevice, track: PlayerItem, address: String, audio: Boolean): CastResult {
    val file = if (address.startsWith("file:") || !address.contains("://")) localFile(address) else null
    if (file != null) {
        val bind = addressFacing(device) ?: return CastResult.Failed
        val mime = CastRules.mimeByExtension(file.extension) ?: CastRules.mimeForUrl(file.name, audio)
        val link = castServer.publishFile(bind, file, mime)
        return if (dlna.play(device, link, track.title, mime, audio)) CastResult.Started else failed(device)
    }
    val scheme = address.substringBefore("://", "").lowercase()
    if (scheme !in setOf("http", "https", "smb", "ftp", "ftps")) return CastResult.Unsupported

    // What the player sends along with this address, including the login the app keeps for its source.
    var link = address
    val headers = LinkedHashMap<String, String>()
    address.toHttpUrlOrNull()?.let { http ->
        NetworkAuthRegistry.embyTokenFor(http)?.let { token ->
            link = http.newBuilder().setQueryParameter("api_key", token).build().toString()
        }
        headers.putAll(PlayHeaders.headersFor(http.host))
    }
    track.headers.forEach { line ->
        val at = line.indexOf(':')
        if (at > 0) headers[line.substring(0, at).trim()] = line.substring(at + 1).trim()
    }
    val proxied = MpvStreamProxy.urlFor(link)
    val mime = CastRules.mimeForUrl(address, audio)
    val web = scheme == "http" || scheme == "https"
    val needsRelay = !web || CastRules.needsRelay(
        CastRules.hostOf(address).orEmpty(),
        needsHeaders = headers.isNotEmpty(),
        authenticated = proxied != null,
    )
    if (!needsRelay && dlna.play(device, link, track.title, mime, audio) && dlna.awaitStarted(device)) {
        castServer.stop()
        return CastResult.Started
    }
    if (mime == CastRules.HLS_MIME) return failed(device)
    val bind = addressFacing(device) ?: return CastResult.Failed
    val source = proxied ?: link
    val extension = address.substringBefore('?').substringAfterLast('/').substringAfterLast('.', "")
    val relayed = castServer.publishRelay(bind, mime, extension) { range, head ->
        val request = Request.Builder().url(source).header("Accept-Encoding", "identity")
        if (proxied == null) headers.forEach { (name, value) -> request.header(name, value) }
        range?.let { request.header("Range", it) }
        if (head) request.head()
        val response = SourceCallFactory.newCall(request.build()).execute()
        val body = response.body!!
        CastUpstream(
            code = response.code,
            contentType = response.header("Content-Type"),
            contentLength = response.header("Content-Length")?.toLongOrNull(),
            contentRange = response.header("Content-Range"),
            body = body.byteStream(),
            closer = { response.close() },
        )
    }
    return if (dlna.play(device, relayed, track.title, mime, audio)) CastResult.Started else failed(device)
}

private fun failed(device: CastDevice): CastResult {
    // The address is left out: it may carry a token.
    AppLog.playback("Cast failed: ${device.name}", "fault: ${dlna.lastFault}")
    return CastResult.Failed
}

private suspend fun castSafely(device: CastDevice, track: PlayerItem, address: String, audio: Boolean): CastResult = try {
    cast(device, track, address, audio)
} catch (e: CancellationException) {
    throw e
} catch (e: Exception) {
    AppLog.other("cast", e)
    CastResult.Failed
}

/** 音乐流转: one session for the whole app, so it goes on after the music page is closed. */
internal val desktopMusicCast = MusicCastSession(
    object : MusicRenderer {
        override suspend fun send(target: CastDevice, song: CastSong): Boolean {
            val track = song.item ?: return false
            return castSafely(target, track, song.address, audio = true) == CastResult.Started
        }

        override suspend fun pause(target: CastDevice) = dlna.pause(target)
        override suspend fun resume(target: CastDevice) = dlna.resume(target)
        override suspend fun seek(target: CastDevice, positionMs: Long) = dlna.seek(target, positionMs)
        override suspend fun status(target: CastDevice) = dlna.status(target)
        override suspend fun stop(target: CastDevice) {
            dlna.stop(target)
            castServer.stop()
        }
    },
)

/**
 * The stream address of the current song. A song that is only resolved when played keeps a placeholder as its own
 * address, so the one the engine was given is remembered together with the song it belongs to.
 */
private object ResolvedSong {
    var owner by mutableStateOf<String?>(null)
    var address by mutableStateOf<String?>(null)
}

internal fun desktopCastSong(playback: PlayerController): CastSong? {
    val track = playback.currentTrack ?: return null
    val address = if (track.resolve == null) {
        track.url
    } else {
        ResolvedSong.address.takeIf { ResolvedSong.owner == track.id } ?: return null
    }
    return CastSong(address, track.title, track)
}

/** Keeps a casting session going whichever page is open. */
@Composable
internal fun DesktopCastEffects(playback: PlayerController, onMessage: (String) -> Unit) {
    val unsupported = stringResource(Res.string.music_cast_unsupported)
    LaunchedEffect(playback) {
        snapshotFlow { playback.loadedAddress }.collect {
            ResolvedSong.owner = playback.currentTrack?.id
            ResolvedSong.address = it
        }
    }
    val device = desktopMusicCast.device
    val track = playback.currentTrack
    val song = desktopCastSong(playback)
    // A different song while casting goes to the renderer; this PC stays silent.
    LaunchedEffect(device, track?.id, song?.address) {
        if (device == null) return@LaunchedEffect
        if (track == null || track.isVideo || playback.status == PlayStatus.Idle) {
            desktopMusicCast.stop()
        } else if (song == null) {
            // Still being resolved: keep it from starting here meanwhile.
            playback.pause()
        } else if (!desktopMusicCast.songChanged(playback, song)) {
            onMessage(unsupported)
        }
    }
    LaunchedEffect(device) { desktopMusicCast.follow(playback) { desktopCastSong(playback) } }
    LaunchedEffect(playback.status == PlayStatus.Idle) {
        if (playback.status == PlayStatus.Idle) desktopMusicCast.stop()
    }
}

/** The video page's 投屏到 sheet. */
@Composable
internal fun DesktopCastSheet(
    playback: PlayerController,
    track: PlayerItem,
    show: Boolean,
    onDismiss: () -> Unit,
    onMessage: (String) -> Unit,
) {
    val unsupported = stringResource(Res.string.cast_local_unsupported)
    val failed = stringResource(Res.string.cast_failed)
    // The name is only known after the device is tapped.
    val started = stringResource(Res.string.cast_started, "\u0001")
    // Playing on this PC again takes the stream back.
    var relaying by remember(track.id) { mutableStateOf(false) }
    LaunchedEffect(playback.status) {
        if (relaying && playback.status == PlayStatus.Playing && desktopMusicCast.device == null) {
            relaying = false
            castServer.stop()
        }
    }
    SharedCastSheet(
        show = show,
        onDismiss = onDismiss,
        backdrop = null,
        discover = { onFound -> discoverDevices(onFound) },
        onPick = { device ->
            val address = if (track.resolve == null) track.url else playback.loadedAddress ?: track.url
            // Paused first, so the status seen after the cast is not the one from before it.
            val wasPlaying = playback.status == PlayStatus.Playing
            playback.pause()
            when (castSafely(device, track, address, audio = false)) {
                CastResult.Started -> {
                    relaying = true
                    onMessage(started.replace("\u0001", device.name))
                    onDismiss()
                }
                CastResult.Unsupported -> {
                    if (wasPlaying) playback.play()
                    onMessage(unsupported)
                }
                CastResult.Failed -> {
                    if (wasPlaying) playback.play()
                    onMessage(failed)
                }
            }
        },
        // Miracast has its own panel in Windows.
        onMirror = {
            runCatching { ProcessBuilder("explorer.exe", "ms-settings-connectabledevices:devicediscovery").start() }
        },
        onExternal = { openElsewhere(track, playback.loadedAddress ?: track.url) },
    )
}

private fun openElsewhere(track: PlayerItem, address: String) {
    runCatching {
        val file: File? = localFile(track.url)
        if (file != null) {
            // Plain "open" would come straight back here when MPlayer is the default player: ask instead.
            ProcessBuilder("rundll32.exe", "shell32.dll,OpenAs_RunDLL", file.absolutePath).start()
        } else {
            Desktop.getDesktop().browse(URI(address))
        }
    }.onFailure { AppLog.other("open externally", it) }
}

/** 音乐流转 in the music player's "more" menu: this PC and the DLNA devices, searched for while the menu is open. */
@Composable
internal fun desktopMusicCastItem(
    playback: PlayerController,
    menuOpen: Boolean,
    proUnlocked: Boolean,
    onPicked: () -> Unit,
    onMessage: (String) -> Unit,
): DropdownItem {
    val scope = rememberCoroutineScope()
    var devices by remember { mutableStateOf(emptyList<CastDevice>()) }
    var searching by remember { mutableStateOf(false) }
    var refresh by remember { mutableIntStateOf(0) }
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
        return DropdownItem(text = title, icon = icon, onClick = { onPicked(); onMessage(proLocked) })
    }

    val thisDevice = stringResource(Res.string.music_cast_this_pc)
    val searchingLabel = stringResource(Res.string.cast_searching_lan)
    val noneLabel = stringResource(Res.string.music_cast_none)
    val refreshLabel = stringResource(Res.string.cast_refresh)
    val failed = stringResource(Res.string.cast_failed)
    val started = stringResource(Res.string.cast_started, "\u0001")
    val device = desktopMusicCast.device

    fun start(target: CastDevice) {
        onPicked()
        val song = desktopCastSong(playback) ?: return
        scope.launch {
            if (desktopMusicCast.push(target, song)) {
                playback.pause()
                onMessage(started.replace("\u0001", target.name))
            } else {
                onMessage(failed)
            }
        }
    }

    val children = buildList {
        add(
            DropdownItem(
                text = thisDevice,
                selected = device == null,
                onClick = {
                    onPicked()
                    if (device != null) scope.launch { desktopMusicCast.handBack(playback) }
                },
            ),
        )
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
    return DropdownItem(text = title, summary = device?.name, icon = icon, children = children)
}
