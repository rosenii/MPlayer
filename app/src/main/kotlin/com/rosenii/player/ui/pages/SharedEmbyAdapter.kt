package com.rosenii.player.ui.pages

import com.rosenii.player.network.EmbyDetail
import com.rosenii.player.network.EmbyItem

/** Android adapter: provider models never cross into commonMain. */
internal fun EmbyDetail.toSharedMediaDetail(favorite: Boolean = false): SharedMediaDetailState {
    val groups = if (seasons.isNotEmpty()) seasons.map { season ->
        SharedDetailSeason(season.id, season.name,
            if (selectedSeason?.id == season.id) episodes.map(::sharedEpisode) else emptyList())
    } else listOf(SharedDetailSeason(item.id, item.name, episodes.ifEmpty { children }.map(::sharedEpisode)))
    return SharedMediaDetailState(
        title = item.name,
        subtitle = listOf(item.seriesName, item.productionYear.takeIf { it > 0 }?.toString(), item.officialRating)
            .filterNotNull().filter { it.isNotBlank() }.joinToString(" · "),
        summary = item.overview.orEmpty(), seasons = groups, favorite = favorite,
    )
}

private fun sharedEpisode(item: EmbyItem) = SharedDetailEpisode(
    id = item.id, title = item.displayTitle, subtitle = item.overview.orEmpty(), playable = item.isPlayable,
)
