package com.rosenii.player.network

import com.rosenii.player.library.FavoriteItem
import com.rosenii.player.library.FavoriteKind
import com.rosenii.player.ui.pages.PlaylistImportFailure
import com.rosenii.player.ui.pages.PlaylistImportResult
import com.rosenii.player.ui.pages.PlaylistImportService
import kotlinx.coroutines.CancellationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.put

/** One HTTP response used by [PlaylistImporter]: the address after redirects and the first [maxBytes] of the body. */
class PlaylistPage(val finalUrl: String, val body: String)

/** HTTP of the playlist importer, supplied by the platform. */
interface PlaylistHttp {
    suspend fun get(url: String, headers: Map<String, String>, maxBytes: Long): PlaylistPage?
}

private val playlistLinkPattern = Regex("""https?://[^\s<>"'，。！？、）)」』】》]+""")

fun playlistImportHasLink(text: String): Boolean = playlistLinkPattern.containsMatchIn(text)

/** The platform a playlist came from, named for the card; null for a hand-made playlist. */
fun playlistSourceLabel(sourceUrl: String): String? {
    if (sourceUrl.isBlank()) return null
    val url = sourceUrl.lowercase()
    val host = urlHost(sourceUrl).orEmpty()
    return when {
        "qq.com" in host || "qqmusic" in url -> "QQ音乐"
        "163.com" in host || "163cn" in host || "126.net" in host -> "网易云音乐"
        "kugou" in host -> "酷狗音乐"
        "kuwo" in host -> "酷我音乐"
        "migu" in host -> "咪咕音乐"
        "bilibili" in host || "b23.tv" in host -> "哔哩哔哩"
        "qishui" in host || "douyin" in host -> "汽水音乐"
        else -> host.removePrefix("www.").takeIf { it.isNotEmpty() }
    }
}

/**
 * 从URL导入: turns the share link (or the whole share text, link included) of a playlist of one of the big music
 * platforms into a playlist of this app. The platform supplies HTTP and the music-source calls; the link / HTML /
 * platform API parsing and the song matching live here.
 */
class PlaylistImporter(
    private val http: PlaylistHttp,
    private val defaultName: String,
    private val sources: suspend () -> List<AudioSource>,
    private val importSheet: suspend (AudioSource, String) -> List<AudioSong>?,
) : PlaylistImportService {
    private val linkPattern = playlistLinkPattern
    private val namePatterns = listOf(Regex("「([^」]{1,80})」"), Regex("《([^》]{1,80})》"))

    private val platforms = listOf(
        listOf("163.com", "163cn", "music.126.net") to listOf("网易", "163", "netease", "wy"),
        listOf("qq.com", "qqmusic") to listOf("qq", "腾讯"),
        listOf("kugou") to listOf("酷狗", "kugou", "kg"),
        listOf("kuwo") to listOf("酷我", "kuwo", "kw"),
        listOf("migu") to listOf("咪咕", "migu"),
        listOf("bilibili", "b23.tv") to listOf("bilibili", "哔哩", "b站"),
        listOf("qishui", "douyin") to listOf("汽水", "抖音", "qishui"),
    )

    private data class Meta(val name: String?, val cover: String?)

    private class Track(
        val id: String,
        val title: String,
        val artist: String?,
        val album: String?,
        val durationSec: Double,
        val cover: String?,
        /** QQ Music's own song id (its plugin plays by it); null elsewhere. */
        val mid: String? = null,
    )

    override fun sourceLabel(sourceUrl: String): String? = playlistSourceLabel(sourceUrl)

    override suspend fun import(input: String): PlaylistImportResult {
        val link = linkPattern.find(input)?.value ?: return PlaylistImportResult.Failed(PlaylistImportFailure.NoLink)
        val nameHint = (
            namePatterns.firstNotNullOfOrNull { it.find(input)?.groupValues?.get(1)?.trim() }
                ?: shareTextName(input, link)
            )?.takeIf { it.isNotEmpty() }

        val sourceList = sources()
        if (sourceList.isEmpty()) return PlaylistImportResult.Failed(PlaylistImportFailure.NoSource)

        val page = loadPage(link)
        val finalUrl = page?.finalUrl ?: link
        val addresses = listOf(finalUrl, link).distinct()
        val meta = metaOf(finalUrl, link, page?.body)

        // The platform's own list gives every song's name, artist and album at once, quickly and without the plugin
        // having to walk the playlist; the plugin of that platform only comes in when a song is played. Platforms
        // without such a reader (and any failure of it) fall back to the plugins' own playlist import.
        val songs = platformSongs(sourceList, addresses).ifEmpty { songsOf(sourceList, addresses) }
        if (songs.isEmpty()) return PlaylistImportResult.Failed(PlaylistImportFailure.NoSongs)

        return PlaylistImportResult.Success(
            name = meta.name ?: nameHint ?: defaultName,
            coverUrl = meta.cover,
            songs = songs,
            sourceUrl = finalUrl,
        )
    }

    /** "分享歌单: soul% alocalman https://…": what NetEase's share text puts between the label and the link. */
    private fun shareTextName(input: String, link: String): String? {
        val before = input.substringBefore(link).trim()
        val name = before.substringAfter("分享歌单", before).trimStart(':', '：', ' ').trim()
        return name.takeIf { it.isNotEmpty() && it.length <= 80 && before.contains("歌单") }
    }

    /**
     * The songs of the playlist as the platform lists them (name, artist, album; no stream and no plugin call), as
     * items of the music source that matches the platform by name. Empty when the platform has no reader here, no source
     * of the platform is installed, or the platform did not answer.
     */
    private suspend fun platformSongs(sources: List<AudioSource>, addresses: List<String>): List<FavoriteItem> {
        val haystack = addresses.joinToString(" ").lowercase()
        val words = platforms.firstOrNull { (hosts, _) -> hosts.any { it in haystack } }?.second ?: return emptyList()
        val source = sources.firstOrNull { source -> words.any { it in source.name.lowercase() } } ?: return emptyList()
        val tracks = when {
            "163.com" in haystack || "163cn" in haystack -> neteaseTracks(addresses)
            "qq.com" in haystack -> qqTracks(addresses)
            else -> null
        }.orEmpty().distinctBy { it.id }.take(MAX_SONGS)
        val siteKey = audioSiteKeyOf(source)
        return tracks.map { track ->
            // The plugin's own item shape, as much of it as playing needs (NetEase plays by `id`, QQ Music by `songmid`).
            val raw = buildJsonObject {
                put("id", track.mid ?: track.id)
                put("title", track.title)
                put("duration", track.durationSec)
                track.artist?.let { put("artist", it) }
                track.album?.let { put("album", it) }
                track.cover?.let { put("artwork", it) }
                track.mid?.let { put("songmid", it) }
            }.toString()
            FavoriteItem(
                kind = FavoriteKind.NetworkSong,
                name = track.title,
                target = track.mid ?: track.id,
                // Only an address that came with the list itself; the picture is downloaded when the row is shown.
                thumbnailUri = track.cover,
                siteKey = siteKey,
                artist = track.artist,
                extra = raw,
            )
        }
    }

    private suspend fun neteaseTracks(addresses: List<String>): List<Track>? {
        val id = idOf(*addresses.toTypedArray()) ?: return null
        val referer = "https://music.163.com/"
        val playlist = getText("https://music.163.com/api/v6/playlist/detail?id=$id&n=0&s=0", referer)
            ?.let { jsonOf(it)?.jObj("playlist") }
            ?: getText("https://music.163.com/api/playlist/detail?id=$id", referer)?.let { jsonOf(it)?.jObj("result") }
            ?: return null
        val ids = ArrayList<String>()
        playlist.jArr("trackIds")?.forEach { element ->
            (element as? JsonObject)?.jStr("id")?.takeIf { it.isNotEmpty() }?.let(ids::add)
        }
        val inline = playlist.jArr("tracks")
        if (ids.isEmpty() && inline != null) {
            inline.forEach { element ->
                (element as? JsonObject)?.jStr("id")?.takeIf { it.isNotEmpty() }?.let(ids::add)
            }
        }
        if (ids.isEmpty()) return null
        val byId = HashMap<String, Track>()
        for (chunk in ids.take(MAX_SONGS).chunked(NETEASE_CHUNK)) {
            val query = formEncode(chunk.joinToString(",", "[", "]"))
            val songs = getText("https://music.163.com/api/song/detail?ids=$query", referer)
                ?.let { jsonOf(it)?.jArr("songs") } ?: continue
            for (element in songs) {
                val o = element as? JsonObject ?: continue
                val songId = o.jStr("id").takeIf { it.isNotEmpty() } ?: continue
                val title = o.jStr("name").trim().takeIf { it.isNotEmpty() } ?: continue
                val artists = o.jArr("artists") ?: o.jArr("ar")
                val album = o.jObj("album") ?: o.jObj("al")
                byId[songId] = Track(
                    id = songId,
                    title = title,
                    artist = namesOf(artists),
                    album = album?.jStr("name")?.trim()?.takeIf { it.isNotEmpty() },
                    durationSec = o.jLong("duration", o.jLong("dt", 0L)) / 1000.0,
                    cover = secure(album?.jStr("picUrl")),
                )
            }
        }
        return ids.mapNotNull { byId[it] }.takeIf { it.isNotEmpty() }
    }

    private fun qqUrl(id: String, begin: Int, num: Int): String =
        "https://c.y.qq.com/qzone/fcg-bin/fcg_ucc_getcdinfo_byids_cp.fcg?type=1&json=1&utf8=1&onlysong=0" +
            "&nosign=1&disstid=$id&format=json&loginUin=0&hostUin=0&platform=yqq.json&needNewCode=0" +
            "&song_begin=$begin&song_num=$num"

    private suspend fun qqTracks(addresses: List<String>): List<Track>? {
        val id = idOf(*addresses.toTypedArray()) ?: return null
        val out = ArrayList<Track>()
        val seen = HashSet<String>()
        var total = Int.MAX_VALUE
        var begin = 0
        // A long playlist is read page by page: one answer for all of it may be cut short by the platform.
        while (begin < total && out.size < MAX_SONGS) {
            val cd = getText(qqUrl(id, begin, QQ_PAGE), "https://y.qq.com/")?.let { jsonOf(it) }
                ?.jArr("cdlist")?.firstOrNull() as? JsonObject ?: break
            total = cd.jInt("songnum", 0).takeIf { it > 0 } ?: cd.jArr("songlist")?.size ?: 0
            val list = cd.jArr("songlist") ?: break
            if (list.isEmpty()) break
            var added = 0
            for (element in list) {
                val o = element as? JsonObject ?: continue
                val mid = o.jStr("songmid").trim().takeIf { it.isNotEmpty() } ?: continue
                val title = o.jStr("songname").trim().takeIf { it.isNotEmpty() } ?: continue
                val albumMid = o.jStr("albummid").trim()
                val trackId = o.jStr("songid").takeIf { it.isNotEmpty() } ?: mid
                if (!seen.add(trackId)) continue
                added++
                out.add(
                    Track(
                        id = trackId,
                        title = title,
                        artist = namesOf(o.jArr("singer")),
                        album = o.jStr("albumname").trim().takeIf { it.isNotEmpty() },
                        durationSec = o.jDouble("interval", 0.0),
                        cover = albumMid.takeIf { it.isNotEmpty() && it != "0000" }
                            ?.let { "https://y.gtimg.cn/music/photo_new/T002R300x300M000$it.jpg" },
                        mid = mid,
                    ),
                )
            }
            // The platform ignoring the paging (same songs again) must not loop.
            if (added == 0) break
            begin += list.size
        }
        return out.takeIf { it.isNotEmpty() }
    }

    private fun namesOf(array: JsonArray?): String? {
        if (array == null) return null
        val names = array.mapNotNull { element ->
            (element as? JsonObject)?.jStr("name")?.trim()?.takeIf { it.isNotEmpty() }
        }
        return names.joinToString("/").takeIf { it.isNotEmpty() }
    }

    /** The sources whose names fit the link's platform first, then a few of the others. */
    private fun orderedSources(sources: List<AudioSource>, addresses: List<String>): List<AudioSource> {
        val haystack = addresses.joinToString(" ").lowercase()
        val words = platforms.firstOrNull { (hosts, _) -> hosts.any { it in haystack } }?.second.orEmpty()
        val (matching, others) = sources.partition { source ->
            val name = source.name.lowercase()
            words.any { it in name }
        }
        return matching + others.take(MAX_OTHER_SOURCES)
    }

    private suspend fun songsOf(sources: List<AudioSource>, addresses: List<String>): List<FavoriteItem> {
        for (source in orderedSources(sources, addresses)) {
            for (address in addresses) {
                val songs = try {
                    importSheet(source, address)
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Exception) {
                    null
                }
                if (!songs.isNullOrEmpty()) {
                    return songs.take(MAX_SONGS).map { song ->
                        FavoriteItem(
                            kind = FavoriteKind.NetworkSong,
                            name = song.title,
                            target = song.id,
                            thumbnailUri = song.coverUrl,
                            siteKey = audioSiteKeyOf(song.source),
                            artist = song.artist,
                            extra = song.raw,
                        )
                    }
                }
            }
        }
        return emptyList()
    }

    /** The page behind [link] (short links are followed), or null when it cannot be loaded. */
    private suspend fun loadPage(link: String): PlaylistPage? = try {
        http.get(link, mapOf("User-Agent" to USER_AGENT), MAX_PAGE_BYTES)
    } catch (e: CancellationException) {
        throw e
    } catch (_: Exception) {
        null
    }

    private suspend fun getText(url: String, referer: String): String? = try {
        http.get(url, mapOf("User-Agent" to USER_AGENT, "Referer" to referer), MAX_API_BYTES)?.body
    } catch (e: CancellationException) {
        throw e
    } catch (_: Exception) {
        null
    }

    /** Name and cover of the playlist: the platform's API where known, the page's Open Graph tags otherwise. */
    private suspend fun metaOf(finalUrl: String, link: String, body: String?): Meta {
        val haystack = "$finalUrl $link".lowercase()
        val platform = when {
            "163.com" in haystack || "163cn" in haystack -> neteaseMeta(finalUrl, link)
            "qq.com" in haystack -> qqMeta(finalUrl, link)
            else -> null
        }
        if (platform != null && (platform.name != null || platform.cover != null)) {
            // A platform that answered only half is completed from the page.
            if (platform.name != null && platform.cover != null || body == null) return platform
            val page = pageMeta(body)
            return Meta(platform.name ?: page.name, platform.cover ?: page.cover)
        }
        return if (body != null) pageMeta(body) else Meta(null, null)
    }

    private fun idOf(vararg urls: String): String? {
        val patterns = listOf(
            Regex("""[?&](?:id|disstid|dissid)=(\d+)"""),
            Regex("""/playlist/(\d+)"""),
            Regex("""/taoge/(\d+)"""),
        )
        for (url in urls) for (pattern in patterns) pattern.find(url)?.groupValues?.get(1)?.let { return it }
        return null
    }

    private suspend fun neteaseMeta(finalUrl: String, link: String): Meta? {
        val id = idOf(finalUrl, link) ?: return null
        val referer = "https://music.163.com/"
        val v6 = getText("https://music.163.com/api/v6/playlist/detail?id=$id&n=0", referer)
            ?.let { jsonOf(it)?.jObj("playlist") }
        val playlist = v6 ?: getText("https://music.163.com/api/playlist/detail?id=$id", referer)
            ?.let { jsonOf(it)?.jObj("result") }
            ?: return null
        return Meta(
            name = playlist.jStr("name").trim().takeIf { it.isNotEmpty() },
            cover = secure(playlist.jStr("coverImgUrl")),
        )
    }

    private suspend fun qqMeta(finalUrl: String, link: String): Meta? {
        val id = idOf(finalUrl, link) ?: return null
        val cd = getText(qqUrl(id, 0, 1), "https://y.qq.com/")?.let { jsonOf(it) }
            ?.jArr("cdlist")?.firstOrNull() as? JsonObject ?: return null
        return Meta(
            name = cd.jStr("dissname").trim().takeIf { it.isNotEmpty() },
            cover = secure(cd.jStr("logo")),
        )
    }

    /** The JSON object in [text], which some endpoints wrap in a JSONP callback. */
    private fun jsonOf(text: String): JsonObject? = runCatching {
        val start = text.indexOf('{')
        val end = text.lastIndexOf('}')
        if (start < 0 || end <= start) null else Json.parseToJsonElement(text.substring(start, end + 1)) as? JsonObject
    }.getOrNull()

    private fun pageMeta(html: String): Meta {
        val title = metaTag(html, "og:title")
            ?: Regex("<title[^>]*>([^<]*)</title>", RegexOption.IGNORE_CASE).find(html)?.groupValues?.get(1)?.let { decode(it) }?.trim()
        val name = title?.let { cleanTitle(it) }?.takeIf { it.isNotEmpty() }
        val cover = secure(metaTag(html, "og:image") ?: metaTag(html, "twitter:image"))
        return Meta(name, cover)
    }

    private fun metaTag(html: String, property: String): String? {
        val key = Regex.escape(property)
        val nameFirst = Regex("""<meta[^>]+(?:property|name)=["']$key["'][^>]*content=["']([^"']*)["']""", RegexOption.IGNORE_CASE)
        val contentFirst = Regex("""<meta[^>]+content=["']([^"']*)["'][^>]*(?:property|name)=["']$key["']""", RegexOption.IGNORE_CASE)
        val value = nameFirst.find(html)?.groupValues?.get(1) ?: contentFirst.find(html)?.groupValues?.get(1)
        return value?.let { decode(it) }?.trim()?.takeIf { it.isNotEmpty() }
    }

    private fun decode(text: String): String = text
        .replace("&amp;", "&")
        .replace("&quot;", "\"")
        .replace("&#39;", "'")
        .replace("&#x27;", "'")
        .replace("&lt;", "<")
        .replace("&gt;", ">")

    /** Drops the platform's name a page title ends with ("歌单名 - 网易云音乐"). */
    private fun cleanTitle(title: String): String =
        title.replace(Regex("""\s*[-_|–—]\s*[^-_|–—]*(音乐|music|bilibili|哔哩哔哩)[^-_|–—]*$""", RegexOption.IGNORE_CASE), "").trim()

    private fun secure(url: String?): String? {
        val text = url?.trim()?.takeIf { it.isNotEmpty() && it != "null" } ?: return null
        return when {
            text.startsWith("//") -> "https:$text"
            text.startsWith("http://") -> "https://" + text.removePrefix("http://")
            text.startsWith("https://") -> text
            else -> null
        }
    }

    private companion object {
        const val MAX_SONGS = 5000
        /** Web pages are only read for their meta tags, so the start of them is enough. */
        const val MAX_PAGE_BYTES = 512L * 1024
        /** The platforms' playlist answers hold a song each; a big playlist is several MB, and cut JSON cannot be read. */
        const val MAX_API_BYTES = 32L * 1024 * 1024
        const val NETEASE_CHUNK = 100
        const val QQ_PAGE = 500
        /** Plugins that do not match the link's platform are only tried this many times before giving up. */
        const val MAX_OTHER_SOURCES = 4
        const val USER_AGENT = "Mozilla/5.0 (Linux; Android 14; Pixel 8) AppleWebKit/537.36 " +
            "(KHTML, like Gecko) Chrome/126.0.0.0 Mobile Safari/537.36"
    }
}

private fun JsonObject.jObj(key: String): JsonObject? = get(key) as? JsonObject

private fun JsonObject.jArr(key: String): JsonArray? = get(key) as? JsonArray

private fun JsonObject.jStr(key: String): String = when (val value = get(key)) {
    null -> ""
    is JsonPrimitive -> value.contentOrNull.orEmpty()
    else -> value.toString()
}

private fun JsonObject.jLong(key: String, default: Long): Long =
    str(key).let { it.toLongOrNull() ?: it.toDoubleOrNull()?.toLong() } ?: default

private fun JsonObject.jInt(key: String, default: Int): Int = jLong(key, default.toLong()).toInt()

private fun JsonObject.jDouble(key: String, default: Double): Double = jStr(key).toDoubleOrNull() ?: default
