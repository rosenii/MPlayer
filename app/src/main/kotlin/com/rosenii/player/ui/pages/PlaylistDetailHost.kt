package com.rosenii.player.ui.pages

import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalContext
import com.rosenii.player.R
import com.rosenii.player.library.FavoriteItem
import com.rosenii.player.library.MediaLibrary
import com.rosenii.player.library.Playlist
import com.rosenii.player.network.AudioSources
import com.rosenii.player.network.MusicPluginEngine
import com.rosenii.player.network.SubscriptionStore
import com.rosenii.player.ui.DiscoverBarSearch
import com.rosenii.player.ui.DiscoverFloatingBar
import com.rosenii.player.ui.PlaylistAddSheet

/** Feeds the shared playlist page with the Android floating bar and 导入 sheet. */
@Composable
fun AndroidPlaylistDetail(
    playlist: Playlist?,
    library: MediaLibrary,
    onBack: () -> Unit,
    onPlay: (List<FavoriteItem>, FavoriteItem) -> Unit,
    onNewQueue: (List<FavoriteItem>) -> Unit,
    onPlayNext: (FavoriteItem) -> Unit,
    onRemoveSong: (String) -> Unit,
    /** The favorite items the 导入 sheet's 收藏 tab offers. */
    favorites: List<FavoriteItem>,
    /** The songs picked in the 导入 sheet; the caller adds the ones the playlist does not hold yet. */
    onAddSongs: (List<FavoriteItem>) -> Unit,
    onRename: (String) -> Unit,
    onDelete: () -> Unit,
) {
    val context = LocalContext.current
    PlaylistDetailScreen(
        playlist = playlist,
        library = library,
        onBack = onBack,
        onPlay = onPlay,
        onNewQueue = onNewQueue,
        onPlayNext = onPlayNext,
        canPlayNext = { MusicPluginEngine.isAudioSiteKey(it.siteKey) },
        onRemoveSong = onRemoveSong,
        importSheet = { show, backdrop, onDismiss ->
            val songs = playlist?.songs.orEmpty()
            PlaylistAddSheet(
                show = show,
                onDismiss = onDismiss,
                backdrop = backdrop,
                library = library,
                favorites = favorites,
                sources = AudioSources.list(SubscriptionStore(context).load()),
                existingKeys = songs.mapTo(HashSet()) { it.key },
                onAdd = { picked ->
                    onDismiss()
                    val fresh = picked.count { pick -> songs.none { it.key == pick.key } }
                    onAddSongs(picked)
                    Toast.makeText(context, context.getString(R.string.playlists_add_done, fresh), Toast.LENGTH_SHORT).show()
                },
            )
        },
        bottomBar = { backdrop, search ->
            BackHandler(enabled = search.active, onBack = search.onClose)
            DiscoverFloatingBar(
                backdrop = backdrop,
                onSearch = search.onOpen,
                inlineSearch = DiscoverBarSearch(
                    active = search.active,
                    query = search.query,
                    hint = search.hint,
                    onQueryChange = search.onQueryChange,
                    onClose = search.onClose,
                ),
            )
        },
        onRename = onRename,
        onDelete = onDelete,
    )
}
