package com.rosenii.player.player

fun List<PlayerTrack>.subtitleTracks(): List<PlayerTrack> = filter { it.kind == TrackKind.Subtitle }
