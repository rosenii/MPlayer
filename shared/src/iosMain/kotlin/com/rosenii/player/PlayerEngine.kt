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
}

object PlayerEngineBridge {
    var engine: PlayerEngine? = null
    var video: PlayerVideoOutput? = null
}
