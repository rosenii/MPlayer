package com.rosenii.player.ui.pages

import com.rosenii.player.library.FavoriteItem
import com.rosenii.player.library.FavoriteKind
import com.rosenii.player.network.EmbyBackend
import com.rosenii.player.network.EmbyImageType
import com.rosenii.player.network.EmbyItem

/** The favorite a VOD title's detail page stands for. */
fun vodFavorite(item: EmbyItem, siteName: String, provider: EmbyBackend) = FavoriteItem(
    kind = FavoriteKind.VodTitle,
    name = item.displayTitle,
    target = item.id,
    siteKey = siteName,
    isVideo = true,
    thumbnailUri = provider.imageUrl(item, EmbyImageType.Primary),
)
