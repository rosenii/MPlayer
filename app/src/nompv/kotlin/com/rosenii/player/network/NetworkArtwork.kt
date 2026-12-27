package com.rosenii.player.network

import android.content.Context
import java.io.File

internal const val NETWORK_ART_DIR = "net_art"

/** Only the mpv build reads covers and video frames out of network files (see its NetworkArtwork.kt). */
@Suppress("UNUSED_PARAMETER", "RedundantSuspendModifier")
internal suspend fun networkArtworkFile(context: Context, url: String, isVideo: Boolean): File? = null
