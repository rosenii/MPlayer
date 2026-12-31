package com.rosenii.player.desktop

import com.rosenii.player.DesktopStore
import com.rosenii.player.SettingsKeys
import com.rosenii.player.network.CachedMusicSong
import com.rosenii.player.network.MusicCache
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private const val TITLE_KEY = "net_music_title:"
private const val ARTIST_KEY = "net_music_artist:"

/** The cache files only know their key, so the names are kept here when a song is opened. */
internal fun rememberCachedSong(key: String, title: String, artist: String?) {
    if (title.isBlank()) return
    // A name edited on the cache page wins over the one the source reports.
    if (DesktopStore.contains(TITLE_KEY + key)) return
    DesktopStore.edit().putString(TITLE_KEY + key, title).putString(ARTIST_KEY + key, artist.orEmpty()).apply()
}

internal fun forgetCachedSong(key: String) {
    DesktopStore.edit().remove(TITLE_KEY + key).remove(ARTIST_KEY + key).apply()
}

/** The network music cache as the shared Cache & downloads page shows it. */
internal object DesktopMusicCacheList : MusicCache {
    override fun limitMb(): Int = netMusicCacheMb()

    override suspend fun setLimitMb(mb: Int) = withContext(Dispatchers.IO) {
        DesktopStore.edit().putInt(SettingsKeys.NET_MUSIC_CACHE_MB, mb).apply()
        desktopMusicCache.trim()
    }

    override suspend fun songCount(): Int = withContext(Dispatchers.IO) { desktopMusicCache.entries().size }

    override suspend fun list(): List<CachedMusicSong> = withContext(Dispatchers.IO) {
        desktopMusicCache.entries().sortedByDescending { it.lastUsedMs }.map { entry ->
            val key = entry.key
            CachedMusicSong(
                key = key,
                title = DesktopStore.getString(TITLE_KEY + key, null) ?: key.substringBeforeLast('|'),
                artist = DesktopStore.getString(ARTIST_KEY + key, null).orEmpty(),
                bytes = entry.bytes,
                fullyCached = entry.full,
                // The cached file itself: playable without the source or a network.
                streamUrl = desktopMusicCache.open(key)?.toURI()?.toString(),
                siteKey = "",
                itemId = "",
                quality = key.substringAfterLast('|', ""),
                extra = "",
                coverUrl = null,
            )
        }
    }

    override suspend fun remove(key: String) = withContext(Dispatchers.IO) { desktopMusicCache.remove(key) }

    override suspend fun updateInfo(key: String, title: String, artist: String) {
        DesktopStore.edit().putString(TITLE_KEY + key, title).putString(ARTIST_KEY + key, artist).apply()
    }

    override suspend fun clearAll() = withContext(Dispatchers.IO) { desktopMusicCache.clear() }
}
