package com.rosenii.player.network

/** One page of songs of a music source (search or a chart/playlist/artist/album). */
data class CatalogPage(val songs: List<AudioSong>, val isEnd: Boolean)

/**
 * The music-source catalog calls the shared Discover/music pages need. Platforms provide the implementation;
 * Android delegates to MusicPluginEngine, iOS to the shared MusicFreeClient.
 */
interface MusicCatalogApi {
    suspend fun search(source: AudioSource, query: String, page: Int): CatalogPage
    suspend fun topLists(source: AudioSource): List<PluginSheet>?
    suspend fun recommendSheets(source: AudioSource): List<PluginSheet>?
    suspend fun recommendTags(source: AudioSource): List<PluginTag>?
    suspend fun recommendSheetsByTag(source: AudioSource, tag: PluginTag): List<PluginSheet>?
    suspend fun sheetSongs(sheet: PluginSheet, page: Int): CatalogPage
    suspend fun artistSheet(source: AudioSource, name: String): PluginSheet
    suspend fun presetArtist(source: AudioSource, name: String): PluginSheet = artistSheet(source, name)
    suspend fun presetArtists(source: AudioSource, names: List<String>): List<PluginSheet> =
        names.map { presetArtist(source, it) }
    fun cachedArtist(source: AudioSource, name: String): PluginSheet? = null
    suspend fun albumSheet(source: AudioSource, title: String, artist: String?): PluginSheet? = null
    fun namedArtistSheet(source: AudioSource, name: String): PluginSheet = PluginSheet(
        source = source, id = name, title = name, group = "", author = null, coverUrl = null,
        playCount = 0L, isTopList = false, raw = "", isArtist = true,
    )
}

object MusicCatalog {
    var api: MusicCatalogApi? = null

    suspend fun search(source: AudioSource, query: String, page: Int): CatalogPage =
        api?.search(source, query, page) ?: CatalogPage(emptyList(), true)

    suspend fun topLists(source: AudioSource): List<PluginSheet>? = api?.topLists(source)
    suspend fun recommendSheets(source: AudioSource): List<PluginSheet>? = api?.recommendSheets(source)
    suspend fun recommendTags(source: AudioSource): List<PluginTag>? = api?.recommendTags(source)
    suspend fun recommendSheetsByTag(source: AudioSource, tag: PluginTag): List<PluginSheet>? =
        api?.recommendSheetsByTag(source, tag)
    suspend fun sheetSongs(sheet: PluginSheet, page: Int): CatalogPage =
        api?.sheetSongs(sheet, page) ?: CatalogPage(emptyList(), true)
    suspend fun presetArtist(source: AudioSource, name: String): PluginSheet =
        api?.presetArtist(source, name) ?: artistSheet(source, name)

    suspend fun presetArtists(source: AudioSource, names: List<String>): List<PluginSheet> =
        api?.presetArtists(source, names) ?: names.map { presetArtist(source, it) }
    fun cachedArtist(source: AudioSource, name: String): PluginSheet? = api?.cachedArtist(source, name)
    suspend fun albumSheet(source: AudioSource, title: String, artist: String?): PluginSheet? =
        api?.albumSheet(source, title, artist)

    suspend fun artistSheet(source: AudioSource, name: String): PluginSheet =
        api?.artistSheet(source, name) ?: PluginSheet(
            source = source, id = name, title = name, group = "", author = null, coverUrl = null,
            playCount = 0L, isTopList = false, raw = "", isArtist = true,
        )

    fun namedArtistSheet(source: AudioSource, name: String): PluginSheet =
        api?.namedArtistSheet(source, name) ?: PluginSheet(
            source = source, id = name, title = name, group = "", author = null, coverUrl = null,
            playCount = 0L, isTopList = false, raw = "", isArtist = true,
        )
}
