package com.rosenii.player.ui

import com.rosenii.player.library.FavoriteItem

/** The star and the download button of the music player for the current song; a null action hides its button. */
class SongButtons(
    val isFavorite: Boolean,
    val onToggleFavorite: (() -> Unit)?,
    val downloadStatus: DownloadState?,
    val onDownload: (() -> Unit)?,
)

/**
 * [favorite] is what the star stands for (null = this song cannot be a favorite). [downloadKey] names the song in
 * [SongDownloads] (null = this song cannot be downloaded). Call in composition: both states are observed.
 */
fun songButtons(
    favorite: FavoriteItem?,
    isFavorite: (FavoriteItem) -> Boolean,
    setFavorite: ((FavoriteItem, Boolean) -> Unit)?,
    downloadKey: String?,
    onDownload: () -> Unit,
    onFavoriteAdded: () -> Unit = {},
): SongButtons {
    val starred = favorite != null && isFavorite(favorite)
    return SongButtons(
        isFavorite = starred,
        onToggleFavorite = if (favorite != null && setFavorite != null) {
            {
                setFavorite(favorite, !starred)
                if (!starred) onFavoriteAdded()
            }
        } else {
            null
        },
        downloadStatus = downloadKey?.let(SongDownloads::statusOf),
        onDownload = if (downloadKey != null) onDownload else null,
    )
}
