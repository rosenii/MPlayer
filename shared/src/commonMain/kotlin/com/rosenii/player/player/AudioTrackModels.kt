package com.rosenii.player.player

fun List<PlayerTrack>.audioTracks(): List<PlayerTrack> = filter { it.kind == TrackKind.Audio }
