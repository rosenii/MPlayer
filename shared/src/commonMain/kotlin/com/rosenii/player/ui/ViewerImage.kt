package com.rosenii.player.ui

/** One picture of the viewer. [source] is a `content://` / `file://` URI of the device, or the URL of a network source's file. */
data class ViewerImage(val title: String, val source: String)
