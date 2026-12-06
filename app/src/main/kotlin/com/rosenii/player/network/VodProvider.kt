package com.rosenii.player.network

import android.text.Html
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.Request
import org.json.JSONObject
import org.w3c.dom.Element
import org.xml.sax.InputSource
import java.io.IOException
import java.io.StringReader
import java.net.URLDecoder
import java.net.URLEncoder
import javax.xml.parsers.DocumentBuilderFactory

/** Texts the VOD pages show that come from string resources. */
data class VodLabels(
    val latest: String,
    val director: String,
    val actor: String,
    val area: String,
)

/**
 * A VOD site (a CMS API as used by TVBox: type 0 XML, type 1 JSON, type 4 JSON with filters) shown through
 * the Emby pages. Mapping:
 *  - a site category            → a library (`c:<typeId>`, `c:0` for the latest updates);
 *  - a video                    → a movie item (`v:<vodId>`), a folder when it has several episodes;
 *  - a play line (线路)          → a season (`v:<vodId>|<line>`);
 *  - an episode of a play line  → a playable video (`v:<vodId>|<line>|<episode>`) carrying its stream URL.
 * Spider sites (type 3, jar / js / py) need a runtime this app does not have and are reported as unsupported.
 */
class VodProvider(
    private val site: VodSite,
    private val labels: VodLabels,
) : EmbyBackend {
    private val client get() = HttpClients.forPin("")

    override val cacheKey: String = "vod|${site.key}|${site.api}"

    /** A line is not a page of its own: the detail page switches line in place. */
    override val hasSeasonPages: Boolean = false

    override suspend fun inspectCertificate(): ServerCertificate? = null

    // ---- Home ----------------------------------------------------------------------------------

    override suspend fun home(): EmbyHome {
        ensureSupported()
        val (classesResult, recentResult) = coroutineScope {
            val classesJob = async { runCatching { fetchPage(listParams()) } }
            val recentJob = async { runCatching { fetchPage(videoParams(page = 1)) } }
            classesJob.await() to recentJob.await()
        }
        val recent = recentResult.getOrNull() ?: VodPage(emptyList(), emptyList())
        val classes = classesResult.getOrNull()?.classes.orEmpty().ifEmpty { recent.classes }
        // Nothing usable from either request: report why.
        if (classes.isEmpty() && recent.entries.isEmpty()) {
            throw (recentResult.exceptionOrNull() ?: classesResult.exceptionOrNull()
                ?: RemoteException(RemoteException.Reason.InvalidResponse))
        }
        val categories = topLevel(classes)
        val latestFolder = folder("c:0", labels.latest, null)
        val shelves = coroutineScope {
            categories.take(MAX_SHELVES).map { category ->
                async {
                    val page = try {
                        fetchPage(videoParams(page = 1, typeId = category.id))
                    } catch (e: CancellationException) {
                        throw e
                    } catch (_: Exception) {
                        null
                    }
                    category to page?.entries.orEmpty().map(::listItem).take(SHELF_SIZE)
                }
            }.awaitAll()
        }
        val libraries = categories.map { category ->
            val cover = shelves.firstOrNull { it.first.id == category.id }?.second?.firstOrNull()?.imageTag
            folder("c:${category.id}", category.name, cover)
        }
        val latestItems = recent.entries.map(::listItem)
        val sections = buildList {
            if (latestItems.isNotEmpty()) add(EmbySection(latestFolder, latestItems.take(SHELF_SIZE)))
            shelves.forEach { (category, items) ->
                if (items.isNotEmpty()) add(EmbySection(libraries.first { it.id == "c:${category.id}" }, items))
            }
        }
        val featured = latestItems.filter { it.backdropTag != null }.take(FEATURED_SIZE)
            .ifEmpty { sections.flatMap { it.items }.filter { it.backdropTag != null }.take(FEATURED_SIZE) }
        return EmbyHome(
            featured = featured,
            libraries = if (latestItems.isNotEmpty()) listOf(latestFolder) + libraries else libraries,
            sections = sections,
        )
    }

    /** The first pages of a category (`c:0` is the latest updates of the whole site). */
    override suspend fun children(parentId: String): List<EmbyItem> {
        ensureSupported()
        val typeId = parentId.removePrefix("c:").takeIf { it.isNotBlank() && it != "0" }
        val pages = coroutineScope {
            (1..CATEGORY_PAGES).map { page ->
                async {
                    try {
                        fetchPage(videoParams(page = page, typeId = typeId))
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        // The first page decides success; later pages are a bonus.
                        if (page == 1) throw e else null
                    }
                }
            }.awaitAll()
        }
        return pages.filterNotNull().flatMap { it.entries }.distinctBy { it.id }.map(::listItem)
    }

    // ---- Detail --------------------------------------------------------------------------------

    override suspend fun detail(id: String): EmbyDetail? {
        ensureSupported()
        val ref = VodRef.parse(id) ?: return null
        val entry = fetchPage(detailParams(ref.vodId)).entries.firstOrNull() ?: return null
        val lines = entry.lines
        val base = listItem(entry)
        val firstLine = lines.firstOrNull()
        // One line with one episode is a movie: the item itself plays.
        if (lines.size == 1 && firstLine != null && firstLine.episodes.size == 1) {
            val only = firstLine.episodes.first()
            return EmbyDetail(
                item = base.copy(isFolder = false, mediaType = "Video", playUrl = only.second),
                children = emptyList(),
                seasons = emptyList(),
                episodes = emptyList(),
                selectedSeason = null,
            )
        }
        val selected = ref.line.coerceIn(0, (lines.size - 1).coerceAtLeast(0))
        val seasons = if (lines.size > 1) {
            lines.mapIndexed { index, line ->
                base.copy(
                    id = VodRef(ref.vodId, index).seasonId(),
                    name = line.name,
                    type = "Season",
                    isFolder = true,
                    seasonNumber = index + 1,
                    parentId = base.id,
                )
            }
        } else {
            emptyList()
        }
        val episodes = lines.getOrNull(selected)?.episodes.orEmpty().mapIndexed { index, (name, url) ->
            videoItem(base, VodRef(ref.vodId, selected, index).toId(), name.ifBlank { (index + 1).toString() }, index + 1, url)
        }
        return EmbyDetail(
            item = base,
            children = emptyList(),
            seasons = seasons,
            episodes = episodes,
            selectedSeason = seasons.getOrNull(selected),
        )
    }

    override suspend fun firstPlayable(item: EmbyItem): EmbyItem? {
        if (item.isPlayable) return item
        val detail = detail(item.id) ?: return null
        return detail.episodes.firstOrNull() ?: detail.item.takeIf { it.isPlayable }
    }

    // ---- Artwork and playback ------------------------------------------------------------------

    override fun imageUrl(item: EmbyItem, type: EmbyImageType, maxWidth: Int): String? = when (type) {
        EmbyImageType.Primary -> item.imageTag
        EmbyImageType.Backdrop -> item.backdropTag
        EmbyImageType.Logo -> null
    }

    override suspend fun imageBytes(url: String): ByteArray? = withContext(Dispatchers.IO) {
        try {
            val request = Request.Builder().url(url).header("User-Agent", USER_AGENT).build()
            client.newCall(request).execute().use { response ->
                if (response.isSuccessful) response.body?.bytes() else null
            }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            null
        }
    }

    override fun immediatePlaybackUrl(item: EmbyItem): String? = item.playUrl

    override suspend fun playbackUrl(item: EmbyItem): String =
        item.playUrl ?: throw RemoteException(RemoteException.Reason.NotFound)

    // ---- Requests ------------------------------------------------------------------------------

    private fun ensureSupported() {
        if (site.api.toHttpUrlOrNull() == null) throw RemoteException(RemoteException.Reason.InvalidAddress)
    }

    private val detailAction: String get() = if (site.type == 0) "videolist" else "detail"

    /** The site's categories (and, on most sites, the first page of its latest updates). */
    private fun listParams(): List<Pair<String, String>> =
        if (site.type == 4) listOf("filter" to "true") else listOf("ac" to "list")

    private fun videoParams(page: Int, typeId: String? = null): List<Pair<String, String>> = buildList {
        add("ac" to detailAction)
        if (typeId != null) add("t" to typeId)
        add("pg" to page.toString())
    }

    private fun detailParams(vodId: String): List<Pair<String, String>> =
        listOf("ac" to detailAction, "ids" to vodId)

    private suspend fun fetchPage(params: List<Pair<String, String>>): VodPage {
        val base = site.api.toHttpUrlOrNull() ?: throw RemoteException(RemoteException.Reason.InvalidAddress)
        val url = base.newBuilder().apply { params.forEach { (k, v) -> setQueryParameter(k, v) } }.build().toString()
        val text = withContext(Dispatchers.IO) {
            try {
                val request = Request.Builder().url(url).header("User-Agent", USER_AGENT).build()
                client.newCall(request).execute().use { response ->
                    if (!response.isSuccessful) {
                        throw RemoteException(
                            when (response.code) {
                                401 -> RemoteException.Reason.Unauthorized
                                403 -> RemoteException.Reason.Forbidden
                                404 -> RemoteException.Reason.NotFound
                                else -> RemoteException.Reason.Server
                            },
                            "HTTP ${response.code}",
                        )
                    }
                    response.body?.string() ?: throw RemoteException(RemoteException.Reason.InvalidResponse)
                }
            } catch (e: RemoteException) {
                throw e
            } catch (e: CancellationException) {
                throw e
            } catch (e: IOException) {
                throw RemoteException(RemoteException.Reason.Network, e.message, e)
            }
        }
        return try {
            parsePage(text, base.toString())
        } catch (e: CancellationException) {
            throw e
        } catch (e: RemoteException) {
            throw e
        } catch (e: Exception) {
            throw RemoteException(RemoteException.Reason.InvalidResponse, e.message, e)
        }
    }

    // ---- Mapping to Emby models ----------------------------------------------------------------

    private fun folder(id: String, name: String, cover: String?): EmbyItem = blankItem(
        id = id, name = name, type = "CollectionFolder", isFolder = true,
    ).copy(imageTag = cover, backdropTag = cover)

    /** A video as listed (poster grid, shelves): a movie that opens its own page. */
    private fun listItem(e: VodEntry): EmbyItem {
        val pic = e.pic
        val genres = (listOf(e.typeName) + e.classes).filter { it.isNotBlank() }.distinct()
        val people = buildList {
            if (e.director.isNotBlank()) add("${labels.director}: ${e.director}")
            if (e.actor.isNotBlank()) add("${labels.actor}: ${e.actor}")
            if (e.area.isNotBlank()) add("${labels.area}: ${e.area}")
        }
        val overview = listOf(e.content, people.joinToString("\n")).filter { it.isNotBlank() }
            .joinToString("\n\n").ifBlank { null }
        return blankItem(id = VodRef(e.id).toId(), name = e.name, type = "Movie", isFolder = true).copy(
            overview = overview,
            genres = genres,
            productionYear = e.year,
            runtimeMs = e.durationMs,
            officialRating = e.remarks.ifBlank { null },
            communityRating = e.score,
            imageTag = pic,
            backdropTag = pic,
        )
    }

    private fun videoItem(base: EmbyItem, id: String, name: String, number: Int, url: String): EmbyItem =
        blankItem(id = id, name = name, type = "Video", isFolder = false).copy(
            mediaType = "Video",
            episodeNumber = number,
            parentId = base.id,
            seriesName = base.name,
            playUrl = url,
        )

    private fun blankItem(id: String, name: String, type: String, isFolder: Boolean) = EmbyItem(
        id = id, name = name, type = type, isFolder = isFolder, mediaType = null, overview = null,
        genres = emptyList(), productionYear = 0, runtimeMs = 0L, officialRating = null, communityRating = 0f,
        imageTag = null, backdropTag = null, parentId = null, seriesName = null, seasonNumber = 0,
        episodeNumber = 0, played = false, resumeMs = 0L, playedPercentage = 0f,
    )

    /** Top-level categories; sites that only have sub-categories show those. */
    private fun topLevel(classes: List<VodClass>): List<VodClass> =
        classes.filter { it.parent == 0 }.ifEmpty { classes }

    // ---- Parsing -------------------------------------------------------------------------------

    private data class VodClass(val id: String, val name: String, val parent: Int)

    private data class VodLine(val name: String, val episodes: List<Pair<String, String>>)

    private data class VodEntry(
        val id: String,
        val name: String,
        val pic: String?,
        val remarks: String,
        val year: Int,
        val area: String,
        val actor: String,
        val director: String,
        val content: String,
        val typeName: String,
        val score: Float,
        val classes: List<String>,
        val durationMs: Long,
        val lines: List<VodLine>,
    )

    private data class VodPage(val classes: List<VodClass>, val entries: List<VodEntry>)

    private fun parsePage(raw: String, apiBase: String): VodPage {
        val text = raw.trimStart('\uFEFF', ' ', '\n', '\r', '\t')
        return if (text.startsWith("<")) parseXml(text, apiBase) else parseJson(text, apiBase)
    }

    private fun parseJson(text: String, apiBase: String): VodPage {
        val o = JSONObject(text)
        val classes = buildList {
            val array = o.optJSONArray("class")
            if (array != null) for (i in 0 until array.length()) {
                val c = array.optJSONObject(i) ?: continue
                val id = c.str("type_id")
                val name = c.str("type_name")
                if (id.isNotBlank() && name.isNotBlank()) add(VodClass(id, name, c.str("type_pid").toIntOrNull() ?: 0))
            }
        }
        val entries = buildList {
            val array = o.optJSONArray("list")
            if (array != null) for (i in 0 until array.length()) {
                val v = array.optJSONObject(i) ?: continue
                val id = v.str("vod_id")
                val name = v.str("vod_name")
                if (id.isBlank() || name.isBlank()) continue
                add(
                    entry(
                        apiBase = apiBase, id = id, name = name, pic = v.str("vod_pic"), remarks = v.str("vod_remarks"),
                        year = v.str("vod_year"), area = v.str("vod_area"), actor = v.str("vod_actor"),
                        director = v.str("vod_director"), content = v.str("vod_content").ifBlank { v.str("vod_blurb") },
                        typeName = v.str("type_name"), score = v.str("vod_score").ifBlank { v.str("vod_douban_score") },
                        classText = v.str("vod_class"), duration = v.str("vod_duration"),
                        playFrom = v.str("vod_play_from"), playUrl = v.str("vod_play_url"),
                    ),
                )
            }
        }
        return VodPage(classes, entries)
    }

    private fun parseXml(text: String, apiBase: String): VodPage {
        val factory = DocumentBuilderFactory.newInstance()
        runCatching { factory.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true) }
        val doc = factory.newDocumentBuilder().parse(InputSource(StringReader(text)))
        val classes = buildList {
            val nodes = doc.getElementsByTagName("ty")
            for (i in 0 until nodes.length) {
                val e = nodes.item(i) as? Element ?: continue
                val id = e.getAttribute("id")
                val name = e.textContent.trim()
                if (id.isNotBlank() && name.isNotBlank()) add(VodClass(id, name, 0))
            }
        }
        val entries = buildList {
            val videos = doc.getElementsByTagName("video")
            for (i in 0 until videos.length) {
                val v = videos.item(i) as? Element ?: continue
                val id = v.child("id")
                val name = v.child("name")
                if (id.isBlank() || name.isBlank()) continue
                val dds = v.getElementsByTagName("dd")
                val from = ArrayList<String>()
                val urls = ArrayList<String>()
                for (k in 0 until dds.length) {
                    val dd = dds.item(k) as? Element ?: continue
                    from += dd.getAttribute("flag")
                    urls += dd.textContent.trim()
                }
                add(
                    entry(
                        apiBase = apiBase, id = id, name = name, pic = v.child("pic"), remarks = v.child("note"),
                        year = v.child("year"), area = v.child("area"), actor = v.child("actor"),
                        director = v.child("director"), content = v.child("des"), typeName = v.child("type"),
                        score = "", classText = "", duration = "",
                        playFrom = from.joinToString("$$$"), playUrl = urls.joinToString("$$$"),
                    ),
                )
            }
        }
        return VodPage(classes, entries)
    }

    private fun entry(
        apiBase: String, id: String, name: String, pic: String, remarks: String, year: String, area: String,
        actor: String, director: String, content: String, typeName: String, score: String, classText: String,
        duration: String, playFrom: String, playUrl: String,
    ): VodEntry {
        val names = playFrom.split("$$$")
        val lines = playUrl.split("$$$").mapIndexedNotNull { index, group ->
            val episodes = group.split('#').mapNotNull { segment ->
                val cut = segment.indexOf('$')
                val title = if (cut < 0) "" else segment.substring(0, cut).trim()
                val url = (if (cut < 0) segment else segment.substring(cut + 1)).trim()
                if (url.isEmpty()) null else title to url
            }
            if (episodes.isEmpty()) null else VodLine(names.getOrNull(index)?.trim().orEmpty().ifBlank { "${index + 1}" }, episodes)
        }
        val minutes = duration.toLongOrNull()?.takeIf { it in 1..600 }
        return VodEntry(
            id = id,
            name = name,
            pic = absoluteImage(apiBase, pic),
            remarks = remarks,
            year = year.toIntOrNull() ?: YEAR.find(year)?.value?.toInt() ?: 0,
            area = area,
            actor = clean(actor),
            director = clean(director),
            content = clean(content),
            typeName = typeName,
            score = score.toFloatOrNull()?.coerceIn(0f, 10f) ?: 0f,
            classes = classText.split(',', '，', ' ').map { it.trim() }.filter { it.isNotEmpty() },
            durationMs = (minutes ?: 0L) * 60_000L,
            lines = lines,
        )
    }

    private fun absoluteImage(apiBase: String, pic: String): String? {
        val p = pic.trim()
        return when {
            p.isEmpty() || p.startsWith("mac:") -> null
            p.startsWith("//") -> "https:$p"
            p.startsWith("http://") || p.startsWith("https://") -> p
            else -> apiBase.toHttpUrlOrNull()?.resolve(p)?.toString()
        }
    }

    /** Descriptions come with HTML tags and entities. */
    private fun clean(text: String): String =
        if (text.isBlank()) "" else Html.fromHtml(text, Html.FROM_HTML_MODE_LEGACY).toString().trim()

    private fun JSONObject.str(key: String): String = if (isNull(key)) "" else optString(key).trim()

    private fun Element.child(tag: String): String {
        val nodes = getElementsByTagName(tag)
        return if (nodes.length == 0) "" else nodes.item(0).textContent.trim()
    }

    /** `v:<vodId>[|<line>[|<episode>]]`, the vod id URL-encoded so it can hold any character. */
    private data class VodRef(val vodId: String, val line: Int = 0, val episode: Int = -1) {
        fun toId(): String = buildString {
            append("v:").append(URLEncoder.encode(vodId, "UTF-8"))
            if (line > 0 || episode >= 0) append('|').append(line)
            if (episode >= 0) append('|').append(episode)
        }

        /** A line's id always names the line (even line 0), so it never equals the video's own id. */
        fun seasonId(): String = "v:" + URLEncoder.encode(vodId, "UTF-8") + "|" + line

        companion object {
            fun parse(id: String): VodRef? {
                if (!id.startsWith("v:")) return null
                val parts = id.removePrefix("v:").split('|')
                val vodId = runCatching { URLDecoder.decode(parts[0], "UTF-8") }.getOrNull()?.takeIf { it.isNotBlank() }
                    ?: return null
                return VodRef(vodId, parts.getOrNull(1)?.toIntOrNull() ?: 0, parts.getOrNull(2)?.toIntOrNull() ?: -1)
            }
        }
    }

    private companion object {
        const val USER_AGENT = "okhttp/4.12.0"
        const val MAX_SHELVES = 5
        const val SHELF_SIZE = 12
        const val FEATURED_SIZE = 8
        const val CATEGORY_PAGES = 3
        val YEAR = Regex("(19|20)\\d{2}")
    }
}
