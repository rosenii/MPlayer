package com.rosenii.player.network

import android.content.Context
import com.rosenii.player.R
import com.rosenii.player.library.FavoriteItem
import com.rosenii.player.library.FavoriteKind
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.Request
import org.json.JSONObject

/**
 * 从URL导入歌单: turns the share link (or the whole share text, link included) of a playlist of one of the big music
 * platforms into a playlist of this app.
 *
 * - The link is cut out of the text and opened once, which follows short links (163cn.tv, c6.y.qq.com, ...) to the
 *   real playlist address.
 * - Name and cover come from the platform's own playlist API where it is known (NetEase, QQ Music) and from the
 *   page's Open Graph tags otherwise; a playlist without a cover gets the collage of its first four songs on the page
 *   that shows it.
 * - The songs come from the user's music sources: every MusicFree plugin can read the playlists of its own platform
 *   (`importMusicSheet`), and the songs it hands back are the ones that same plugin can play. Plugins whose name
 *   matches the link's platform are asked first.
 */
object PlaylistImporter {
    /** What went wrong, for the dialog to explain. */
    enum class Failure { NoLink, NoSource, NoSongs }

    sealed interface Result {
        data class Success(
            val name: String,
            val coverUrl: String?,
            val songs: List<FavoriteItem>,
            val sourceUrl: String,
        ) : Result

        data class Failed(val reason: Failure) : Result
    }

    private const val MAX_SONGS = 2000
    private const val MAX_PAGE_BYTES = 512L * 1024
    /** Plugins that do not match the link's platform are only tried this many times before giving up. */
    private const val MAX_OTHER_SOURCES = 4
    private const val USER_AGENT = "Mozilla/5.0 (Linux; Android 14; Pixel 8) AppleWebKit/537.36 " +
        "(KHTML, like Gecko) Chrome/126.0.0.0 Mobile Safari/537.36"

    private val linkPattern = Regex("""https?://[^\s<>"'，。！？、）)」』】》]+""")
    private val namePatterns = listOf(Regex("「([^」]{1,80})」"), Regex("《([^》]{1,80})》"))

    /** Platform words of a link's address and the words of the music sources' names that go with them. */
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

    private class Page(val finalUrl: String, val body: String)

    /** True when [text] holds an address that can be imported from. */
    fun hasLink(text: String): Boolean = linkPattern.containsMatchIn(text)

    suspend fun import(context: Context, input: String): Result = withContext(Dispatchers.IO) {
        val link = linkPattern.find(input)?.value ?: return@withContext Result.Failed(Failure.NoLink)
        val nameHint = namePatterns.firstNotNullOfOrNull { it.find(input)?.groupValues?.get(1)?.trim() }
            ?.takeIf { it.isNotEmpty() }

        val sources = AudioSources.list(SubscriptionStore(context).load())
        if (sources.isEmpty()) return@withContext Result.Failed(Failure.NoSource)

        val page = loadPage(link)
        val finalUrl = page?.finalUrl ?: link
        val addresses = listOf(finalUrl, link).distinct()
        val meta = metaOf(finalUrl, link, page?.body)

        val songs = songsOf(sources, addresses)
        if (songs.isEmpty()) return@withContext Result.Failed(Failure.NoSongs)

        Result.Success(
            name = meta.name ?: nameHint ?: context.getString(R.string.playlist_import_default_name),
            coverUrl = meta.cover,
            songs = songs,
            sourceUrl = finalUrl,
        )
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
                    MusicPluginEngine.importSheet(source, address)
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
                            siteKey = MusicPluginEngine.siteKeyOf(song.source),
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
    private suspend fun loadPage(link: String): Page? = try {
        val request = Request.Builder().url(link).header("User-Agent", USER_AGENT).build()
        HttpClients.forPin("").newCall(request).fetch { response ->
            if (response.isSuccessful) {
                Page(response.request.url.toString(), response.peekBody(MAX_PAGE_BYTES).string())
            } else {
                null
            }
        }
    } catch (e: CancellationException) {
        throw e
    } catch (_: Exception) {
        null
    }

    private suspend fun getText(url: String, referer: String): String? = try {
        val request = Request.Builder().url(url).header("User-Agent", USER_AGENT).header("Referer", referer).build()
        HttpClients.forPin("").newCall(request).fetch { response ->
            if (response.isSuccessful) response.peekBody(MAX_PAGE_BYTES).string() else null
        }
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
            ?.let { jsonOf(it)?.optJSONObject("playlist") }
        val playlist = v6 ?: getText("https://music.163.com/api/playlist/detail?id=$id", referer)
            ?.let { jsonOf(it)?.optJSONObject("result") }
            ?: return null
        return Meta(
            name = playlist.optString("name").trim().takeIf { it.isNotEmpty() },
            cover = secure(playlist.optString("coverImgUrl")),
        )
    }

    private suspend fun qqMeta(finalUrl: String, link: String): Meta? {
        val id = idOf(finalUrl, link) ?: return null
        val url = "https://c.y.qq.com/qzone/fcg-bin/fcg_ucc_getcdinfo_byids_cp.fcg?type=1&json=1&utf8=1&onlysong=0" +
            "&nosign=1&disstid=$id&format=json&loginUin=0&hostUin=0&platform=yqq.json&needNewCode=0"
        val cd = getText(url, "https://y.qq.com/")?.let { jsonOf(it) }?.optJSONArray("cdlist")?.optJSONObject(0)
            ?: return null
        return Meta(
            name = cd.optString("dissname").trim().takeIf { it.isNotEmpty() },
            cover = secure(cd.optString("logo")),
        )
    }

    /** The JSON object in [text], which some endpoints wrap in a JSONP callback. */
    private fun jsonOf(text: String): JSONObject? = runCatching {
        val start = text.indexOf('{')
        val end = text.lastIndexOf('}')
        if (start < 0 || end <= start) null else JSONObject(text.substring(start, end + 1))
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
}
