@file:JvmName("AndroidLibraryScreenKt")

package com.rosenii.player.ui.pages

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import android.widget.Toast
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.rosenii.player.library.FavoriteItem
import com.rosenii.player.library.LibraryKind
import com.rosenii.player.library.MediaEntry
import com.rosenii.player.library.MediaLibrary
import com.rosenii.player.ui.DiscoverFloatingBar
import com.rosenii.player.ui.FileLayout
import com.rosenii.player.ui.FloatingBarClearance
import com.rosenii.player.ui.LocalMusicNetworkSearch
import com.rosenii.player.ui.MusicBindSheet
import com.rosenii.player.ui.PageView
import com.rosenii.player.ui.SearchResultsWithFloatingBar
import com.rosenii.player.ui.indexLetter
import com.rosenii.player.ui.toastProLocked

/**
 * Android entry point for the shared [LibraryScreenCore]. Keeps the original public signature used by MPlayerApp and
 * injects the Android-only pieces: Pro lock toast, music site binding, network search results and the floating bar.
 */
@Composable
fun LibraryScreen(
    kind: LibraryKind,
    initialFolderPath: String?,
    library: MediaLibrary,
    fileLayout: FileLayout,
    view: PageView,
    onViewChange: (PageView) -> Unit,
    onPlayAll: (List<MediaEntry>) -> Unit,
    onPlayAllNext: (List<MediaEntry>) -> Unit,
    loading: Boolean,
    hasMediaPermission: Boolean,
    onRequestPermission: () -> Unit,
    onRefreshLibrary: () -> Unit,
    onBack: () -> Unit,
    /** Opens a sibling folder as a new miuix-nav page, so it expands from the pressed folder card. */
    onOpenFolder: (String) -> Unit,
    onPlay: (MediaEntry) -> Unit,
    onRenameMedia: (MediaEntry, String) -> Unit,
    onDeleteMedia: (MediaEntry) -> Unit,
    /** Deletes several files with one system consent request (the select bar's 全部删除). */
    onDeleteMediaMany: (List<MediaEntry>) -> Unit = { list -> list.forEach(onDeleteMedia) },
    favorites: List<FavoriteItem>,
    onSetFavorite: (FavoriteItem, Boolean) -> Unit,
    privateKeys: Set<String>,
    onSetPrivate: (FavoriteItem, Boolean) -> Unit,
    /** The more menu's 加入到隐私空间 for the selected files: all of them in one go (a move handles one batch at a time). */
    onSetPrivateMany: (List<FavoriteItem>) -> Unit = { list -> list.forEach { onSetPrivate(it, true) } },
    /** Music page only: how many songs are favorited, shown on the first row; null [onOpenFavoriteMusic] hides the row. */
    favoriteMusicCount: Int = 0,
    onOpenFavoriteMusic: (() -> Unit)? = null,
    /** Music page only: how many songs the listening history holds, shown on the history card next to the favorites. */
    listenHistoryCount: Int = 0,
    onOpenListenHistory: (() -> Unit)? = null,
    /** Music page only: the first card of the entry row; null hides it. */
    onOpenDiscover: (() -> Unit)? = null,
    /** Opens the playlists page (歌单); the floating player bar's left button, which replaces its home button on the Music page. */
    onOpenPlaylists: (() -> Unit)? = null,
    /** Shown as the app's Home tab (under the bottom bar, no back button) instead of as a pushed page. */
    embedded: Boolean = false,
    /** Extra space under the list for the floating bottom bar when [embedded]. */
    bottomPadding: Dp = 0.dp,
    /** This page is one of the pages set as app home; null [onToggleHomePage] hides the menu item (inside a folder). */
    isHomePage: Boolean = false,
    onToggleHomePage: (() -> Unit)? = null,
    /**
     * Whether the top bar shows its search button. A pushed page always does; [embedded] as the Home tab the bottom
     * bar's search button is used instead, and this button only appears while audio plays (the bottom one is the
     * cover button then).
     */
    showSearchButton: Boolean = !embedded,
    /** [embedded]: opens the shell's search overlay for this page's scope; a pushed page searches in its own overlay. */
    onOpenSearch: (() -> Unit)? = null,
) {
    val musicSearch = LocalMusicNetworkSearch.current
    var showBindSheet by remember { mutableStateOf(false) }
    var subscriptionsWanted by remember { mutableStateOf(false) }
    var addSubscriptionPending by remember { mutableStateOf(false) }
    val musicSubscriptions =
        if (kind == LibraryKind.Music && musicSearch != null && subscriptionsWanted) rememberNetworkPageState(appScope = true) else null
    LaunchedEffect(musicSubscriptions, addSubscriptionPending) {
        if (addSubscriptionPending && musicSubscriptions != null) {
            addSubscriptionPending = false
            musicSubscriptions.openSubscriptionAdd()
        }
    }
    val context = LocalContext.current
    val musicHost = object : LibraryMusicHost {
        override val boundKeyCount: Int get() = musicSearch?.boundKeys?.size ?: 0
        override fun openBindSheet() {
            showBindSheet = true
        }
        override fun openSubscriptionAdd() {
            if (musicSubscriptions != null) {
                musicSubscriptions.openSubscriptionAdd()
            } else {
                subscriptionsWanted = true
                addSubscriptionPending = true
            }
        }
    }

    LibraryScreenCore(
        kind = kind,
        initialFolderPath = initialFolderPath,
        library = library,
        fileLayout = fileLayout,
        view = view,
        onViewChange = onViewChange,
        onPlayAll = onPlayAll,
        onPlayAllNext = onPlayAllNext,
        loading = loading,
        hasMediaPermission = hasMediaPermission,
        onRequestPermission = onRequestPermission,
        onRefreshLibrary = onRefreshLibrary,
        onBack = onBack,
        onOpenFolder = onOpenFolder,
        onPlay = onPlay,
        onRenameMedia = onRenameMedia,
        onDeleteMedia = onDeleteMedia,
        onDeleteMediaMany = onDeleteMediaMany,
        favorites = favorites,
        onSetFavorite = onSetFavorite,
        privateKeys = privateKeys,
        onSetPrivate = onSetPrivate,
        onSetPrivateMany = onSetPrivateMany,
        favoriteMusicCount = favoriteMusicCount,
        onOpenFavoriteMusic = onOpenFavoriteMusic,
        listenHistoryCount = listenHistoryCount,
        onOpenListenHistory = onOpenListenHistory,
        onOpenDiscover = onOpenDiscover,
        onOpenPlaylists = onOpenPlaylists,
        embedded = embedded,
        bottomPadding = bottomPadding,
        isHomePage = isHomePage,
        onToggleHomePage = onToggleHomePage,
        showSearchButton = showSearchButton,
        onOpenSearch = onOpenSearch,
        musicHost = if (kind == LibraryKind.Music && musicSearch != null) musicHost else null,
        onProLocked = { context.toastProLocked() },
        floatingBar = { backdrop, openSearch ->
            DiscoverFloatingBar(backdrop = backdrop, onSearch = openSearch, onPlaylists = onOpenPlaylists)
        },
        searchContent = { query, listState, dismissInput, closeSearch ->
            val results: @Composable () -> Unit = {
                SearchResults(
                    query = query,
                    state = listState,
                    layout = fileLayout,
                    library = library.scopedTo(kind),
                    hasMediaPermission = hasMediaPermission,
                    network = if (kind == LibraryKind.Music) musicSearch else null,
                    bottomPadding = if (kind == LibraryKind.Music) FloatingBarClearance else 24.dp,
                ) { entry ->
                    dismissInput()
                    onPlay(entry)
                }
            }
            if (kind == LibraryKind.Music) {
                SearchResultsWithFloatingBar(
                    onClose = closeSearch,
                    onPlaylists = onOpenPlaylists,
                    content = results,
                )
            } else {
                results()
            }
        },
        overlays = { backdrop ->
            if (kind == LibraryKind.Music && musicSearch != null) {
                musicSubscriptions?.let { SubscriptionDialog(state = it, backdrop = backdrop, audio = true) }
                MusicBindSheet(
                    show = showBindSheet,
                    onDismiss = { showBindSheet = false },
                    backdrop = backdrop,
                    boundKeys = musicSearch.boundKeys,
                    onConfirm = { keys ->
                        musicSearch.setBound(keys)
                        showBindSheet = false
                    },
                    subscriptions = {
                        withContext(Dispatchers.IO) {
                            com.rosenii.player.network.SubscriptionStore(context).load()
                        }
                    },
                    onMessage = { text ->
                        Toast.makeText(context, text, Toast.LENGTH_SHORT).show()
                    },
                )
            }
        },
        letterOf = ::indexLetter,
    )
}
