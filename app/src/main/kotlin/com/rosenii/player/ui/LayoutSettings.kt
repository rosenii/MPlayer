package com.rosenii.player.ui

import android.content.SharedPreferences
import androidx.compose.runtime.Immutable

/** How local media files are laid out in lists. */
enum class FileLayout {
    List,
    Grid,
}

/** Limits offered by Settings for the two Home sections; 0 hides the section. */
val HomeContentLimits = listOf(2, 4, 6)

/**
 * UI preferences that affect layout rather than playback. Persisted in the existing "settings"
 * SharedPreferences file so no database or DataStore is needed for a handful of choices.
 */
@Immutable
data class LayoutSettings(
    val fileLayout: FileLayout = FileLayout.List,
    val homeRecentLimit: Int = DEFAULT_LIMIT,
    val homeAddedLimit: Int = DEFAULT_LIMIT,
    val homeLibraryVisible: Boolean = true,
    val homeFavoritesLimit: Int = DEFAULT_LIMIT,
    /** Whether pulling Home down opens the private space (after authentication). */
    val homePullPrivate: Boolean = true,
    val homeView: PageView = PageView(),
    val videosView: PageView = PageView.ByName,
    val musicView: PageView = PageView.ByName,
    val foldersView: PageView = PageView(),
    val networkView: PageView = PageView(),
    /** The shared file browser of WebDAV / OpenList / SMB / FTP sources. Starts out sorted by name, A to Z. */
    val remoteView: PageView = PageView.ByName,
    val privateView: PageView = PageView(),
    val listenHistoryView: PageView = PageView(),
    /** The playlists page (歌单). */
    val playlistsView: PageView = PageView(),
    /** Music player: animated "flowing light" colour wash instead of a still gradient. */
    val musicFlowBackground: Boolean = false,
    /** Music player: progressive blur above and below the current lyric line. */
    val musicLyricsBlur: Boolean = true,
    /** Music player: one lyric line above the seek bar. */
    val musicMiniLyrics: Boolean = false,
    /** Bottom bar tabs (Settings is always shown, so it has no switch). */
    val navHomeVisible: Boolean = true,
    val navBrowseVisible: Boolean = true,
    val navNetworkVisible: Boolean = true,
) {
    fun navVisible(destination: Destination): Boolean = when (destination) {
        Destination.Home -> navHomeVisible
        Destination.Browse -> navBrowseVisible
        Destination.Network -> navNetworkVisible
        Destination.Settings -> true
    }

    fun withNavVisible(destination: Destination, visible: Boolean): LayoutSettings = when (destination) {
        Destination.Home -> copy(navHomeVisible = visible)
        Destination.Browse -> copy(navBrowseVisible = visible)
        Destination.Network -> copy(navNetworkVisible = visible)
        Destination.Settings -> this
    }

    val musicEffects: MusicEffects get() = MusicEffects(musicFlowBackground, musicLyricsBlur, musicMiniLyrics)

    fun view(page: ViewPage): PageView = when (page) {
        ViewPage.Home -> homeView
        ViewPage.Videos -> videosView
        ViewPage.Music -> musicView
        ViewPage.Folders -> foldersView
        ViewPage.Network -> networkView
        ViewPage.Remote -> remoteView
        ViewPage.Private -> privateView
        ViewPage.ListenHistory, ViewPage.VideoHistory -> listenHistoryView
        ViewPage.Playlists -> playlistsView
    }

    fun withView(page: ViewPage, view: PageView): LayoutSettings = when (page) {
        ViewPage.Home -> copy(homeView = view)
        ViewPage.Videos -> copy(videosView = view)
        ViewPage.Music -> copy(musicView = view)
        ViewPage.Folders -> copy(foldersView = view)
        ViewPage.Network -> copy(networkView = view)
        ViewPage.Remote -> copy(remoteView = view)
        ViewPage.Private -> copy(privateView = view)
        ViewPage.ListenHistory, ViewPage.VideoHistory -> copy(listenHistoryView = view)
        ViewPage.Playlists -> copy(playlistsView = view)
    }

    /** The list / grid style a page shows: its own choice from the top-bar menu, else the Settings one. */
    fun layoutFor(page: ViewPage): FileLayout = view(page).layout ?: fileLayout

    /** Choosing a style in Settings overrides every page's own list / grid choice (sorting is kept). */
    fun withFileLayout(layout: FileLayout): LayoutSettings = copy(
        fileLayout = layout,
        homeView = homeView.copy(layout = null),
        videosView = videosView.copy(layout = null),
        musicView = musicView.copy(layout = null),
        foldersView = foldersView.copy(layout = null),
        networkView = networkView.copy(layout = null),
        remoteView = remoteView.copy(layout = null),
        privateView = privateView.copy(layout = null),
        listenHistoryView = listenHistoryView.copy(layout = null),
        playlistsView = playlistsView.copy(layout = null),
    )

    companion object {
        const val DEFAULT_LIMIT = 4

        private const val KEY_FILE_LAYOUT = "file_layout"
        private const val KEY_HOME_RECENT = "home_recent_limit"
        private const val KEY_HOME_ADDED = "home_added_limit"
        private const val KEY_HOME_LIBRARY = "home_library_visible"
        private const val KEY_HOME_FAVORITES = "home_favorites_limit"
        private const val KEY_HOME_PULL_PRIVATE = "home_pull_private"
        private const val KEY_VIEW_HOME = "view_home"
        private const val KEY_VIEW_MEDIA = "view_media" // legacy: one shared choice, used as the default below
        private const val KEY_VIEW_VIDEOS = "view_videos"
        private const val KEY_VIEW_MUSIC = "view_music"
        private const val KEY_VIEW_FOLDERS = "view_folders"
        private const val KEY_VIEW_NETWORK = "view_network"
        private const val KEY_VIEW_REMOTE = "view_remote"
        private const val KEY_VIEW_PRIVATE = "view_private"
        private const val KEY_VIEW_LISTEN_HISTORY = "view_listen_history"
        private const val KEY_VIEW_PLAYLISTS = "view_playlists"
        private const val KEY_MUSIC_FLOW = "music_flow_background"
        private const val KEY_MUSIC_BLUR = "music_lyrics_blur"
        private const val KEY_MUSIC_MINI = "music_mini_lyrics"
        private const val KEY_NAV_HOME = "nav_home_visible"
        private const val KEY_NAV_BROWSE = "nav_browse_visible"
        private const val KEY_NAV_NETWORK = "nav_network_visible"

        private fun validLimit(value: Int): Int =
            if (value == 0 || value in HomeContentLimits) value else DEFAULT_LIMIT

        fun read(prefs: SharedPreferences): LayoutSettings = LayoutSettings(
            fileLayout = FileLayout.entries.getOrElse(prefs.getInt(KEY_FILE_LAYOUT, 0)) {
                FileLayout.List
            },
            homeRecentLimit = validLimit(prefs.getInt(KEY_HOME_RECENT, DEFAULT_LIMIT)),
            homeAddedLimit = validLimit(prefs.getInt(KEY_HOME_ADDED, DEFAULT_LIMIT)),
            homeLibraryVisible = prefs.getBoolean(KEY_HOME_LIBRARY, true),
            homeFavoritesLimit = validLimit(prefs.getInt(KEY_HOME_FAVORITES, DEFAULT_LIMIT)),
            homePullPrivate = prefs.getBoolean(KEY_HOME_PULL_PRIVATE, true),
            homeView = PageView.decode(prefs.getString(KEY_VIEW_HOME, null)),
            videosView = PageView.decode(prefs.getString(KEY_VIEW_VIDEOS, null) ?: prefs.getString(KEY_VIEW_MEDIA, null), PageView.ByName),
            musicView = PageView.decode(prefs.getString(KEY_VIEW_MUSIC, null) ?: prefs.getString(KEY_VIEW_MEDIA, null), PageView.ByName),
            foldersView = PageView.decode(prefs.getString(KEY_VIEW_FOLDERS, null) ?: prefs.getString(KEY_VIEW_MEDIA, null)),
            networkView = PageView.decode(prefs.getString(KEY_VIEW_NETWORK, null)),
            remoteView = PageView.decode(prefs.getString(KEY_VIEW_REMOTE, null), PageView.ByName),
            privateView = PageView.decode(prefs.getString(KEY_VIEW_PRIVATE, null)),
            listenHistoryView = PageView.decode(prefs.getString(KEY_VIEW_LISTEN_HISTORY, null)),
            playlistsView = PageView.decode(prefs.getString(KEY_VIEW_PLAYLISTS, null)),
            musicFlowBackground = prefs.getBoolean(KEY_MUSIC_FLOW, false),
            musicLyricsBlur = prefs.getBoolean(KEY_MUSIC_BLUR, true),
            musicMiniLyrics = prefs.getBoolean(KEY_MUSIC_MINI, false),
            navHomeVisible = prefs.getBoolean(KEY_NAV_HOME, true),
            navBrowseVisible = prefs.getBoolean(KEY_NAV_BROWSE, true),
            navNetworkVisible = prefs.getBoolean(KEY_NAV_NETWORK, true),
        )

        fun write(prefs: SharedPreferences, settings: LayoutSettings) {
            prefs.edit()
                .putInt(KEY_FILE_LAYOUT, settings.fileLayout.ordinal)
                .putInt(KEY_HOME_RECENT, settings.homeRecentLimit)
                .putInt(KEY_HOME_ADDED, settings.homeAddedLimit)
                .putBoolean(KEY_HOME_LIBRARY, settings.homeLibraryVisible)
                .putInt(KEY_HOME_FAVORITES, settings.homeFavoritesLimit)
                .putBoolean(KEY_HOME_PULL_PRIVATE, settings.homePullPrivate)
                .putString(KEY_VIEW_HOME, settings.homeView.encode())
                .putString(KEY_VIEW_VIDEOS, settings.videosView.encode())
                .putString(KEY_VIEW_MUSIC, settings.musicView.encode())
                .putString(KEY_VIEW_FOLDERS, settings.foldersView.encode())
                .putString(KEY_VIEW_NETWORK, settings.networkView.encode())
                .putString(KEY_VIEW_REMOTE, settings.remoteView.encode())
                .putString(KEY_VIEW_PRIVATE, settings.privateView.encode())
                .putString(KEY_VIEW_LISTEN_HISTORY, settings.listenHistoryView.encode())
                .putString(KEY_VIEW_PLAYLISTS, settings.playlistsView.encode())
                .putBoolean(KEY_MUSIC_FLOW, settings.musicFlowBackground)
                .putBoolean(KEY_MUSIC_BLUR, settings.musicLyricsBlur)
                .putBoolean(KEY_MUSIC_MINI, settings.musicMiniLyrics)
                .putBoolean(KEY_NAV_HOME, settings.navHomeVisible)
                .putBoolean(KEY_NAV_BROWSE, settings.navBrowseVisible)
                .putBoolean(KEY_NAV_NETWORK, settings.navNetworkVisible)
                .apply()
        }
    }
}

/** The music player's optional effects, from Settings. */
@Immutable
data class MusicEffects(
    val flowBackground: Boolean = false,
    val lyricsBlur: Boolean = true,
    val miniLyrics: Boolean = false,
)
