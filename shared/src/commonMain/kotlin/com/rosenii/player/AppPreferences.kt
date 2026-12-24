package com.rosenii.player

import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.rosenii.player.library.LibraryKind
import com.rosenii.player.ui.HomePages
import com.rosenii.player.ui.LayoutSettings
import com.rosenii.player.ui.ThemeMode

/**
 * Global app preferences shared by Android and iOS: theme, layout, the pages chosen as the app's Home and the Emby
 * source shown as Home. Writes go to the platform's [KeyValueStore] under the keys both apps have always used.
 */
@Stable
class AppPreferences(val store: KeyValueStore) {
    var themeMode by mutableIntStateOf(store.getInt(KEY_THEME_MODE, ThemeMode.System))
        private set

    var layout by mutableStateOf(LayoutSettings.read(store))
        private set

    var homePages by mutableStateOf(HomePages.read(store))
        private set

    /** The Emby source shown as Home while [HomePages.active] is Emby; -1 when none was chosen. */
    var homeEmbySource by mutableLongStateOf(store.getLong(KEY_HOME_EMBY_SOURCE, -1L))
        private set

    fun updateThemeMode(mode: Int) {
        if (mode == themeMode) return
        themeMode = mode
        store.edit().putInt(KEY_THEME_MODE, mode).apply()
    }

    fun updateLayout(next: LayoutSettings) {
        if (next == layout) return
        layout = next
        LayoutSettings.write(store, next)
    }

    fun updateHomePages(next: HomePages) {
        if (next == homePages) return
        homePages = next
        next.write(store)
    }

    fun updateHomeEmbySource(id: Long) {
        if (id == homeEmbySource) return
        homeEmbySource = id
        store.edit().putLong(KEY_HOME_EMBY_SOURCE, id).apply()
    }

    /** 设置 → 布局 → 自定义首页: switch the Home tab to [kind] (null = the regular Home). */
    fun selectHomePage(kind: LibraryKind?) = updateHomePages(homePages.select(kind))

    /** Makes [kind] the Home tab and keeps it in the long-press list. */
    fun setHomePage(kind: LibraryKind) = updateHomePages(homePages.set(kind))

    /** Adds or removes [kind] from the Home choices; a page that is on the list and active is taken off. */
    fun toggleHomePage(kind: LibraryKind) =
        updateHomePages(if (kind == homePages.active) homePages.unset(kind) else homePages.set(kind))

    companion object {
        const val KEY_THEME_MODE = "theme_mode"
        const val KEY_HOME_EMBY_SOURCE = "home_emby_source"
    }
}
