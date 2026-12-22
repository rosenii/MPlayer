package com.rosenii.player

import com.rosenii.player.player.PlayerEngine
import platform.UIKit.UIView

/** iOS video output, kept apart from playback control. */
interface PlayerVideoOutput {
    fun videoView(): UIView
    /** 0 original aspect, 1 stretched fill, 2 cropped fill. */
    fun setAspect(mode: Int)
}

object PlayerEngineBridge {
    var engine: PlayerEngine? = null
    var video: PlayerVideoOutput? = null
}
