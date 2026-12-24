package com.rosenii.player.network

import android.content.Context
import com.rosenii.player.R
import com.rosenii.player.ui.pages.PlaylistImportService
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.Request

/**
 * Android bindings of the shared [PlaylistImporter]: OkHttp, the app's music sources (MusicPluginEngine) and the
 * localised default playlist name.
 */
class AndroidPlaylistImport(private val context: Context) : PlaylistImportService {
    private val app = context.applicationContext
    private val importer by lazy {
        PlaylistImporter(
            http = object : PlaylistHttp {
                override suspend fun get(url: String, headers: Map<String, String>, maxBytes: Long): PlaylistPage? =
                    withContext(Dispatchers.IO) {
                        try {
                            val request = Request.Builder().url(url).apply {
                                headers.forEach { (name, value) -> header(name, value) }
                            }.build()
                            HttpClients.forPin("").newCall(request).fetch { response ->
                                if (response.isSuccessful) {
                                    PlaylistPage(response.request.url.toString(), response.peekBody(maxBytes).string())
                                } else {
                                    null
                                }
                            }
                        } catch (e: kotlinx.coroutines.CancellationException) {
                            throw e
                        } catch (_: Exception) {
                            null
                        }
                    }
            },
            defaultName = app.getString(R.string.playlist_import_default_name),
            sources = { AudioSources.list(SubscriptionStore(app).load()) },
            importSheet = { source, address -> MusicPluginEngine.importSheet(source, address) },
        )
    }

    override fun sourceLabel(sourceUrl: String): String? = playlistSourceLabel(sourceUrl)

    override suspend fun import(input: String) = withContext(Dispatchers.IO) { importer.import(input) }
}
