package com.rosenii.player.ui

import androidx.compose.runtime.staticCompositionLocalOf
import com.rosenii.player.network.MusicCache
import com.rosenii.player.network.VideoDownloads

/** Platform video downloads used by the shared share menu and Cache & downloads page. */
val LocalVideoDownloads = staticCompositionLocalOf<VideoDownloads?> { null }

/** Platform network music cache used by the shared Cache & downloads page and settings. */
val LocalMusicCache = staticCompositionLocalOf<MusicCache?> { null }
