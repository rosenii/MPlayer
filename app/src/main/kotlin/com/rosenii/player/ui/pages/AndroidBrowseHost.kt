package com.rosenii.player.ui.pages

import android.app.Activity
import android.content.Context
import android.widget.Toast
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat
import com.rosenii.player.AppLog
import com.rosenii.player.network.EmbyCache
import com.rosenii.player.network.EmbyDetail
import com.rosenii.player.network.EmbyFeaturedPick
import com.rosenii.player.network.EmbyHome
import com.rosenii.player.network.EmbyItem
import com.rosenii.player.ui.VideoPlaylist
import com.rosenii.player.ui.embyVideoPlaylist
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import top.yukonga.miuix.kmp.theme.MiuixTheme

/** [EmbyCache] (files under the app's storage) as the shared pages' cache. */
private class FileBrowseCache(context: Context) : BrowseCache {
    init {
        EmbyCache.init(context)
    }

    private suspend fun <T> io(block: () -> T): T = withContext(Dispatchers.IO) { block() }

    override suspend fun loadItem(source: String, id: String) = io { EmbyCache.loadItem(source, id) }
    override suspend fun saveItem(source: String, item: EmbyItem) = io { EmbyCache.saveItem(source, item) }
    override fun rememberItem(source: String, item: EmbyItem) = EmbyCache.rememberItem(source, item)
    override suspend fun loadHome(source: String) = io { EmbyCache.loadHome(source) }
    override suspend fun saveHome(source: String, home: EmbyHome) {
        io { EmbyCache.saveHome(source, home) }
    }

    override suspend fun loadChildren(source: String, parentId: String) = io { EmbyCache.loadChildren(source, parentId) }
    override suspend fun saveChildren(source: String, parentId: String, items: List<EmbyItem>) {
        io { EmbyCache.saveChildren(source, parentId, items) }
    }

    override suspend fun loadDetail(source: String, id: String) = io { EmbyCache.loadDetail(source, id) }
    override suspend fun saveDetail(source: String, detail: EmbyDetail) {
        io { EmbyCache.saveDetail(source, detail) }
    }

    override suspend fun clearPages(source: String) {
        io { EmbyCache.clearPages(source) }
        EmbyFeaturedPick.clear(source)
    }
}

private class AndroidBrowseHost(private val context: Context) : BrowseHost {
    override val cache: BrowseCache = FileBrowseCache(context)

    override fun toast(message: String) = Toast.makeText(context, message, Toast.LENGTH_SHORT).show()

    @Composable
    override fun StatusBarIcons(darkBackground: Boolean) {
        val view = LocalView.current
        val themeDark = MiuixTheme.colorScheme.background.luminance() < 0.5f
        val effectiveDark = darkBackground || themeDark
        if (!view.isInEditMode) {
            DisposableEffect(view, effectiveDark, themeDark) {
                val window = (view.context as? Activity)?.window
                val controller = window?.let { WindowCompat.getInsetsController(it, view) }
                controller?.isAppearanceLightStatusBars = !effectiveDark
                onDispose { controller?.isAppearanceLightStatusBars = !themeDark }
            }
        }
    }

    override fun logPlaybackError(title: String, error: Exception?) {
        if (error != null) AppLog.playbackError(title, error) else AppLog.playback(title, "")
    }
}

@Composable
fun rememberAndroidBrowseHost(): BrowseHost {
    val context = LocalContext.current
    return remember(context) { AndroidBrowseHost(context) }
}

/** The player's playlist for the videos a browse page offers next to the one being started. */
fun BrowseQueue.videoPlaylist(sourceId: Long): VideoPlaylist? =
    embyVideoPlaylist(provider, sourceId, title, items, current)
