package com.rosenii.player

import com.rosenii.player.player.PlayerEngine
import platform.UIKit.UIView

/** iOS video output, kept apart from playback control. */
interface PlayerVideoOutput {
    fun videoView(): UIView
    /** 0 original aspect, 1 stretched fill, 2 cropped fill. */
    fun setAspect(mode: Int)
    /** Turns the interface to landscape (true) or back to portrait. */
    fun setLandscape(landscape: Boolean)
    /** Zooms and moves the picture inside its view; offsets are in points. */
    fun setTransform(scale: Float, offsetX: Float, offsetY: Float)
    /** Sets mpv properties (audio and subtitle settings). */
    fun setProperties(properties: Map<String, String>)
    /** Runs [source] as the only user shader over the picture, or none when null. */
    fun setShader(source: String?)
    fun pictureInPictureSupported(): Boolean
    /** Moves the picture into the system's floating window; [listener] hears if that is not possible. */
    fun startPictureInPicture(listener: PictureInPictureListener)
}

interface PictureInPictureListener {
    fun onFailed()
}

interface CastSearchListener {
    /** The description address of a device that answered. */
    fun onLocation(location: String)
    fun onDone()
}

/** The parts of casting that need sockets or UIKit; the DLNA protocol itself is shared. */
interface CastBridge {
    fun search(listener: CastSearchListener)
    fun cancelSearch()
    /** Serves a file, or relays a link with [headers], on the local network; returns the address or null. */
    fun publishFile(path: String, mime: String): String?
    fun publishRemote(url: String, headers: List<String>, mime: String): String?
    fun stopServing()
    /** The system share sheet for [address] (a link or a file path). */
    fun share(address: String)
    /**
     * Plays [address] (a link or a file path) in the system player, whose AirPlay button sends it to a TV. mpv's
     * picture cannot be sent that way, so only what AVPlayer can open works (MP4, MOV, HLS).
     */
    fun airPlay(address: String, positionMs: Long, listener: AirPlayListener)
}

interface AirPlayListener {
    /** The system player was closed at [positionMs]. */
    fun onClosed(positionMs: Long)
    fun onUnsupported()
}

/** Implemented in Swift (NativeScrubThumbnails): frames for the shared drag preview. */
interface ScrubThumbnailBridge {
    /**
     * Reads a frame near [positionMs] of [url], scaled to fit [widthPx] x [heightPx]. Calls [onFrame] with the
     * JPEG/PNG data Base64-encoded, or null when no frame could be read.
     */
    fun frame(url: String, positionMs: Long, widthPx: Int, heightPx: Int, onFrame: (String?) -> Unit)
}

object PlayerEngineBridge {
    var engine: PlayerEngine? = null
    var video: PlayerVideoOutput? = null
    var cast: CastBridge? = null
    var trust: TlsBridge? = null
    var scrubThumbnails: ScrubThumbnailBridge? = null
}
