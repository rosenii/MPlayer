package com.rosenii.player.ui.pages

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import android.widget.Toast
import com.rosenii.player.network.DiscoverVideoBinding
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.rosenii.player.resources.Res
import com.rosenii.player.resources.discover_videos
import com.rosenii.player.resources.discover_radio
import com.rosenii.player.network.AndroidSourcePlatform
import com.rosenii.player.library.FavoriteItem
import com.rosenii.player.network.AudioSong
import com.rosenii.player.network.AudioSources
import com.rosenii.player.network.IptvProvider
import com.rosenii.player.network.PluginSheet
import com.rosenii.player.network.SubscriptionStore
import com.rosenii.player.network.VodLiveEntry
import com.rosenii.player.network.VodSiteEntry
import com.rosenii.player.ui.DiscoverFloatingBar
import com.rosenii.player.ui.LocalProUnlocked
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Android entry point for the shared Discover page: supplies the VOD/radio rows, floating bar and music sources. */
@Composable
fun AndroidDiscoverScreen(
    onBack: () -> Unit,
    onOpenPlaylists: (() -> Unit)? = null,
    onOpenList: (PluginSheet) -> Unit,
    onOpenArtists: () -> Unit,
    onOpenVod: (site: VodSiteEntry, path: String) -> Unit = { _, _ -> },
    isFavorite: (key: String) -> Boolean = { false },
    onToggleFavorite: (FavoriteItem) -> Unit = {},
    onOpenIptv: (entry: VodLiveEntry, path: String) -> Unit = { _, _ -> },
    onPlayChannel: (entry: VodLiveEntry, provider: IptvProvider, itemId: String) -> Unit = { _, _, _ -> },
    onPlayAudio: (AudioSong, List<AudioSong>) -> Unit = { _, _ -> },
) {
    val context = LocalContext.current
    val unlocked = LocalProUnlocked.current
    val platform = remember(context) { AndroidSourcePlatform(context) }
    val message: (String) -> Unit = { text -> Toast.makeText(context, text, Toast.LENGTH_SHORT).show() }
    val subscriptions: suspend () -> List<com.rosenii.player.network.Subscription> = {
        withContext(Dispatchers.IO) { SubscriptionStore(context).load() }
    }
    val videoShelf = rememberVodShelf(
        VodShelfKind.Videos, unlocked,
        remember(context) { DiscoverVideoBinding(context, VodShelfKind.Videos.prefsName) },
        platform, subscriptions, message,
    )
    val radioShelf = rememberVodShelf(
        VodShelfKind.Radio, unlocked,
        remember(context) { DiscoverVideoBinding(context, VodShelfKind.Radio.prefsName) },
        platform, subscriptions, message,
    )
    val base = minOf(LocalConfiguration.current.screenWidthDp, 480).dp
    DiscoverScreen(
        onBack = onBack,
        onOpenPlaylists = onOpenPlaylists,
        onOpenList = onOpenList,
        onOpenArtists = onOpenArtists,
        onOpenVod = onOpenVod,
        isFavorite = isFavorite,
        onToggleFavorite = onToggleFavorite,
        onOpenIptv = onOpenIptv,
        onPlayChannel = onPlayChannel,
        onPlayAudio = onPlayAudio,
        loadSources = { withContext(Dispatchers.IO) { AudioSources.list(SubscriptionStore(context).load()) } },
        bottomBar = { backdrop, onSearch, playlists ->
            DiscoverFloatingBar(backdrop = backdrop, onSearch = onSearch, onPlaylists = playlists)
        },
        vodRows = {
            vodShelfItem(videoShelf, "videos", Res.string.discover_videos, unlocked, base * 0.86f, isFavorite, onToggleFavorite, onOpenVod)
            vodShelfItem(
                radioShelf, "radio", Res.string.discover_radio, unlocked, base * 0.86f,
                isFavorite, onToggleFavorite, onOpenVod, onOpenIptv, onPlayChannel, onPlayAudio, onOpenList,
            )
        },
        vodOverlays = { backdrop ->
            VodShelfPopups(videoShelf, unlocked, backdrop, subscriptions, message)
            VodShelfPopups(radioShelf, unlocked, backdrop, subscriptions, message)
        },
    )
}
