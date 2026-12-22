package com.rosenii.player.ui.pages

import com.rosenii.player.ui.pages.SharedDetailEpisode
import com.rosenii.player.ui.pages.SharedDetailSeason
import com.rosenii.player.ui.pages.SharedMediaDetailState

/** Boundary model for Android Emby/VOD/IPTV providers; no provider classes leak into common UI. */
fun sharedDetailState(
    title: String,
    subtitle: String,
    summary: String,
    seasons: List<SharedDetailSeason>,
    selectedSeason: Int = 0,
    favorite: Boolean = false,
): SharedMediaDetailState = SharedMediaDetailState(title, subtitle, summary, seasons, selectedSeason, favorite)

fun sharedEpisodes(idPrefix: String, episodes: List<Pair<String, String>>): SharedDetailSeason =
    SharedDetailSeason(idPrefix, idPrefix, episodes.mapIndexed { index, (title, url) -> SharedDetailEpisode("$idPrefix:$index:$url", title, playable = url.isNotBlank()) })
