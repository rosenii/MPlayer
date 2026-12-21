package com.rosenii.player.ui

import androidx.compose.runtime.compositionLocalOf

/** Whether M Pro is unlocked. Provided once at the app root; Pro-only entry points read it and gate themselves. */
val LocalProUnlocked = compositionLocalOf { false }

/** True while the Music page, as the Home tab, shows the floating player bar: its 歌单 and search buttons are then in the bar, not the top bar. */
val LocalMusicHomeBar = compositionLocalOf { false }
