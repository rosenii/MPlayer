@file:OptIn(ExperimentalForeignApi::class, BetaInteropApi::class)

package com.rosenii.player

import com.rosenii.player.player.PlayerItem
import com.rosenii.player.player.PlayerSystem
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.launch
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.interop.UIKitView
import com.rosenii.player.library.MediaEntry
import com.rosenii.player.library.MediaStorage
import kotlinx.cinterop.BetaInteropApi
import kotlinx.cinterop.ExperimentalForeignApi
import com.rosenii.player.player.PlayerController
import com.rosenii.player.player.PlayerEngine
import com.rosenii.player.player.PlayerEngineListener
import com.rosenii.player.player.PlayerError
import com.rosenii.player.player.PlayerErrorKind
import com.rosenii.player.player.PlayerMedia
import com.rosenii.player.player.PlayerQueue
import com.rosenii.player.player.PlayerState
import com.rosenii.player.player.PlayerTrack
import platform.AVFAudio.*
import platform.AVFoundation.*
import platform.CoreGraphics.*
import platform.Foundation.*
import platform.MediaPlayer.*
import platform.UIKit.*
import platform.darwin.dispatch_async
import platform.darwin.dispatch_get_main_queue

fun MediaEntry.toIosTrack(): PlayerItem = PlayerItem(
    id = fileName,
    url = NSURL.fileURLWithPath(uri).absoluteString ?: uri,
    title = title,
    artist = artist,
    album = album,
    isVideo = isVideo,
    localFileName = fileName,
    localPath = uri,
    durationMs = durationMs,
    sizeBytes = sizeBytes,
    folder = folderPath,
)

fun remoteIosTrack(url: String, title: String, isVideo: Boolean, artist: String? = null): PlayerItem = PlayerItem(
    id = url,
    url = url,
    title = title,
    artist = artist,
    isVideo = isVideo,
    remote = true,
)

@Composable
fun rememberIosPlaybackManager(): PlayerController {
    val manager = remember { createIosPlayer() }
    DisposableEffect(manager) { onDispose { manager.release() } }
    return manager
}

/** Keeps the engine's video view the size of the Compose slot it is shown in. */
private class IosVideoContainer(private val video: UIView) : UIView(frame = CGRectMake(0.0, 0.0, 0.0, 0.0)) {
    init {
        backgroundColor = UIColor.blackColor
        addSubview(video)
    }

    override fun layoutSubviews() {
        super.layoutSubviews()
        // A newer container may have taken the view over.
        if (video.superview == this) video.setFrame(bounds)
    }
}

/** The video surface: 0 original aspect, 1 stretched fill, 2 cropped fill. */
@Composable
fun IosVideoSurface(aspect: Int, modifier: Modifier) {
    val video = PlayerEngineBridge.video ?: return
    LaunchedEffect(aspect) { video.setAspect(aspect) }
    UIKitView(
        factory = { IosVideoContainer(video.videoView()) },
        modifier = modifier,
    )
}

/** Embedded cover art. [data] is read from the media file once and passed in; null is handled by the caller. */
@Composable
fun IosArtworkView(data: NSData, modifier: Modifier) {
    val image = remember(data) { UIImage.imageWithData(data) }
    key(image) {
        UIKitView(
            factory = {
                UIImageView(frame = CGRectMake(0.0, 0.0, 0.0, 0.0)).apply {
                    contentMode = UIViewContentMode.UIViewContentModeScaleAspectFill
                    clipsToBounds = true
                    this.image = image
                }
            },
            modifier = modifier,
        )
    }
}

private class IosPlayerSystem : PlayerSystem {
    private var categorySet = false
    private var title = ""
    private var artist = ""
    private var album: String? = null
    private var durationMs = 0L
    private var positionMs = 0L
    private var rate = 0f
    private var artworkKey: String? = null
    private var artwork: MPMediaItemArtwork? = null

    private fun makeArtwork(data: NSData): MPMediaItemArtwork? {
        val image = UIImage.imageWithData(data) ?: return null
        return MPMediaItemArtwork(boundsSize = image.size) { _ -> image }
    }

    private fun publishInfo() {
        val info = mutableMapOf<Any?, Any?>(
            MPMediaItemPropertyTitle to title,
            MPMediaItemPropertyArtist to artist,
            MPMediaItemPropertyPlaybackDuration to (durationMs / 1000.0),
            MPNowPlayingInfoPropertyElapsedPlaybackTime to (positionMs / 1000.0),
            MPNowPlayingInfoPropertyPlaybackRate to rate.toDouble(),
        )
        album?.takeIf { it.isNotBlank() }?.let { info[MPMediaItemPropertyAlbumTitle] = it }
        artwork?.let { info[MPMediaItemPropertyArtwork] = it }
        MPNowPlayingInfoCenter.defaultCenter().nowPlayingInfo = info
    }

    /** Covers are cached by the track's local path / cover URL; a remote cover is loaded off the main thread. */
    private fun artworkFor(localPath: String?, artworkUrl: String?): MPMediaItemArtwork? {
        val key = localPath ?: artworkUrl
        if (key == artworkKey) return artwork
        artworkKey = key
        artwork = null
        if (key == null) return null
        val local = localPath?.let { MediaStorage.artwork(it) }
        if (local != null) {
            artwork = makeArtwork(local)
            return artwork
        }
        if (!artworkUrl.isNullOrBlank()) {
            val nsUrl = iosUrl(artworkUrl) ?: return null
            val session = PlayerEngineBridge.trust?.session ?: NSURLSession.sharedSession
            session.dataTaskWithURL(nsUrl) { data, _, _ ->
                val bytes = data ?: return@dataTaskWithURL
                dispatch_async(dispatch_get_main_queue()) {
                    if (artworkKey == key) {
                        artwork = makeArtwork(bytes)
                        publishInfo()
                    }
                }
            }.resume()
        }
        return null
    }

    /** Playback category: audible with the silent switch on and, with the audio background mode, in background. */
    override fun activateSession() {
        if (categorySet) return
        AVAudioSession.sharedInstance().setCategory(AVAudioSessionCategoryPlayback, error = null)
        categorySet = true
    }

    override fun reactivateSession() {
        AVAudioSession.sharedInstance().setActive(true, error = null)
    }

    override fun publishNowPlaying(
        title: String,
        artist: String,
        album: String?,
        artworkUrl: String?,
        localPath: String?,
        durationMs: Long,
        positionMs: Long,
        rate: Float,
    ) {
        this.title = title
        this.artist = artist
        this.album = album
        this.durationMs = durationMs
        this.positionMs = positionMs
        this.rate = rate
        artwork = artworkFor(localPath, artworkUrl)
        publishInfo()
    }

    override fun clearNowPlaying() {
        artworkKey = null
        artwork = null
        MPNowPlayingInfoCenter.defaultCenter().nowPlayingInfo = null
    }
}

private fun createIosPlayer(): PlayerController {
    val engine = checkNotNull(PlayerEngineBridge.engine) { "Player engine not installed" }
    val player = PlayerController(DigestAwareEngine(engine), IosPlayerSystem())
    // The Referer / User-Agent a VOD site or IPTV list asks for.
    player.urlHeaders = IosPlayHeaders::forUrl
    val center = MPRemoteCommandCenter.sharedCommandCenter()
    listOf(
        center.playCommand to player::play,
        center.pauseCommand to player::pause,
        center.togglePlayPauseCommand to player::toggle,
        center.nextTrackCommand to player::next,
        center.previousTrackCommand to player::previous,
    ).forEach { (command, action) ->
        command.addTargetWithHandler { _ ->
            if (!IosCastSession.airPlaying) action()
            MPRemoteCommandHandlerStatusSuccess
        }
    }
    center.changePlaybackPositionCommand.addTargetWithHandler { event ->
        (event as? MPChangePlaybackPositionCommandEvent)?.takeUnless { IosCastSession.airPlaying }?.let { player.seekToMs((it.positionTime * 1000.0).toLong()) }
        MPRemoteCommandHandlerStatusSuccess
    }
    return player
}
