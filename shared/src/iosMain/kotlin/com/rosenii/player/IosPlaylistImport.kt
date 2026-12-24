package com.rosenii.player

import com.rosenii.player.network.AudioSources
import com.rosenii.player.network.PlaylistHttp
import com.rosenii.player.network.PlaylistImporter
import com.rosenii.player.network.PlaylistPage
import com.rosenii.player.network.audioSongOf
import com.rosenii.player.network.playlistSourceLabel
import com.rosenii.player.ui.pages.PlaylistImportResult
import com.rosenii.player.ui.pages.PlaylistImportService
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** iOS bindings of the shared [PlaylistImporter]: iosHttp, MusicFreeClient and the enabled music sources. */
class IosPlaylistImport(
    private val state: IosAppState,
    private val defaultName: String,
) : PlaylistImportService {
    private val importer = PlaylistImporter(
        http = object : PlaylistHttp {
            override suspend fun get(url: String, headers: Map<String, String>, maxBytes: Long): PlaylistPage? = try {
                val response = iosHttp(url, headers = headers, timeoutSeconds = 30.0)
                if (response.status !in 200..299 ||
                    response.text.length.toLong() > maxBytes ||
                    (response.data?.length?.toLong() ?: 0L) > maxBytes
                ) {
                    null
                } else {
                    PlaylistPage(response.finalUrl.ifEmpty { url }, response.text)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                null
            }
        },
        defaultName = defaultName,
        sources = { AudioSources.list(state.network.subscriptions.entries) },
        importSheet = { source, address ->
            try {
                val client = state.network.musicClient
                val loaded = client.load(source)
                client.importSheet(loaded, address)?.mapNotNull { song -> audioSongOf(source, song.raw) }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                null
            }
        },
    )

    override fun sourceLabel(sourceUrl: String): String? = playlistSourceLabel(sourceUrl)

    override suspend fun import(input: String): PlaylistImportResult =
        withContext(Dispatchers.Default) { importer.import(input) }
}
