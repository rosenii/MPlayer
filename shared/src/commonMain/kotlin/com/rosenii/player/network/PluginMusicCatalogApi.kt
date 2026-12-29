package com.rosenii.player.network

import kotlinx.coroutines.CancellationException

/** The [MusicCatalogApi] of iOS and Windows: the shared MusicFreeClient over the platform's QuickJS runtime. */
class PluginMusicCatalogApi(private val client: MusicFreeClient) : MusicCatalogApi {
    private val artistCache = HashMap<String, PluginSheet>()

    private suspend fun <T> call(block: suspend () -> T): T? = try {
        block()
    } catch (e: CancellationException) {
        throw e
    } catch (_: Exception) {
        null
    }

    private suspend fun load(source: AudioSource) = client.load(source)

    override suspend fun search(source: AudioSource, query: String, page: Int): CatalogPage {
        val found = call { client.search(load(source), query, page) } ?: return CatalogPage(emptyList(), true)
        return CatalogPage(found.songs.mapNotNull { song -> audioSongOf(source, song.raw) }, found.end)
    }

    private fun sheet(source: AudioSource, item: PluginSheetItem, topList: Boolean = false) = PluginSheet(
        source = source,
        id = item.id,
        title = item.title,
        group = item.group,
        author = item.author,
        coverUrl = item.coverUrl,
        playCount = item.playCount,
        isTopList = topList,
        raw = item.raw,
        worksNum = item.worksNum,
    )

    override suspend fun topLists(source: AudioSource): List<PluginSheet>? =
        call { client.catalogTopLists(load(source)) }?.map { sheet(source, it, topList = true) }

    override suspend fun recommendSheets(source: AudioSource): List<PluginSheet>? =
        call { client.catalogRecommendSheets(load(source)) }?.map { sheet(source, it) }

    override suspend fun recommendTags(source: AudioSource): List<PluginTag>? =
        call { client.catalogRecommendTags(load(source)) }

    override suspend fun recommendSheetsByTag(source: AudioSource, tag: PluginTag): List<PluginSheet>? =
        call { client.catalogRecommendSheets(load(source), tag.raw) }?.map { sheet(source, it) }

    override suspend fun sheetSongs(sheet: PluginSheet, page: Int): CatalogPage {
        val source = sheet.source
        val result = when {
            sheet.isArtist && sheet.raw.isNotBlank() ->
                call { client.catalogArtistWorks(load(source), sheet.raw, page) }

            sheet.isArtist -> {
                val found = call { client.search(load(source), sheet.title, page) } ?: return CatalogPage(emptyList(), true)
                val songs = found.songs.mapNotNull { audioSongOf(source, it.raw) }
                return CatalogPage(songs, found.end)
            }

            sheet.isAlbum && sheet.raw.isNotBlank() ->
                call { client.catalogAlbumSongs(load(source), sheet.raw, page) }

            else -> call { client.catalogSheetSongs(load(source), sheet.raw, sheet.isTopList, page) }
        } ?: return CatalogPage(emptyList(), true)
        return CatalogPage(result.items.mapNotNull { audioSongOf(source, it) }, result.isEnd)
    }

    override suspend fun artistSheet(source: AudioSource, name: String): PluginSheet {
        val found = call { client.catalogFindArtist(load(source), name) } ?: return namedArtistSheet(source, name)
        return sheet(source, found).copy(isArtist = true)
    }

    override fun cachedArtist(source: AudioSource, name: String): PluginSheet? = artistCache["${source.key}|$name"]

    override suspend fun presetArtist(source: AudioSource, name: String): PluginSheet {
        val key = "${source.key}|$name"
        artistCache[key]?.let { return it }
        val found = call { client.catalogFindArtist(load(source), name) }
        val result = if (found == null) namedArtistSheet(source, name) else sheet(source, found).copy(isArtist = true)
        if (found != null) artistCache[key] = result
        return result
    }

    override suspend fun albumSheet(source: AudioSource, title: String, artist: String?): PluginSheet? {
        val found = call { client.catalogFindAlbum(load(source), title, artist) } ?: return null
        return sheet(source, found).copy(isAlbum = true)
    }
}
