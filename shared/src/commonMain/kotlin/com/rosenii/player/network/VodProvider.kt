package com.rosenii.player.network

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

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
 * Type 3 sites run their `csp_<Name>` spider from a jar ([SpiderRuntime]); type 3 sites that are js / py scripts
 * need runtimes this app does not have and are reported as unsupported. Types 3 and 4 hand out play ids rather
 * than URLs, so their episodes carry `vodplay:<flag>:<id>` and are resolved when played.
 *
 * Shared by Android and iOS; what differs (HTTP, spider jars, web sniffing) comes from [SourcePlatform].
 */
class VodProvider(
    private val platform: SourcePlatform,
    private val site: VodSite,
    /** The subscription's spider jar (absolute URL), used when the site names none of its own. */
    private val spiderJar: String?,
    private val labels: VodLabels,
) : EmbyBackend {
    override val cacheKey: String = "vod|${site.key}|${site.api}"

    private val siteJson: JsonObject = parseObjectOrNull(site.raw) ?: JsonObject(emptyMap())

    /** The site's `header` setting (Referer, User-Agent, …). It is sent to the site's own host, also by the player. */
    private val siteHeaders: Map<String, String> = readHeaders(siteJson["header"])

    /** The configuration's JSON parse services (`parses` of type 1); other types need a web view and are skipped. */
    private val parseApis: List<ParseApi> = parseServices(1)

    /** The configuration's web-sniffing parse services (`parses` of type 0): the page is loaded behind them in a WebView. */
    private val sniffApis: List<ParseApi> = parseServices(0)

    private fun parseServices(type: Int): List<ParseApi> = buildList {
        for (element in siteJson.array(VOD_PARSES_KEY).orEmpty()) {
            val p = element as? JsonObject ?: continue
            if (p.int("type") != type) continue
            val url = p.str("url")
            if (!url.startsWith("http")) continue
            val ext = p.obj("ext")
            val flags = ext?.array("flag")?.map { it.asText() }?.toSet().orEmpty()
            add(ParseApi(url, readHeaders(ext?.get("header")), flags))
        }
    }

    /** The site's `timeout` (ms) when it has one; longer than the default it widens the site's own requests. */
    private val siteTimeoutMs: Long? = site.timeoutMs()

    init {
        platform.registerHeaders(site.api, siteHeaders)
        // On Android the configuration's `rules`, `headers`, `ads` and `doh` are applied app-wide by ConfigNetwork.
    }

    /** A line is not a page of its own: the detail page switches line in place. */
    override val hasSeasonPages: Boolean = false

    override val playsShownSeason: Boolean = true

    override suspend fun inspectCertificate(): ServerCertificate? = null

    // ---- Home ----------------------------------------------------------------------------------

    override suspend fun home(): EmbyHome {
        ensureSupported()
        val (classesResult, recentResult) = coroutineScope {
            val classesJob = async { runCatching { fetchPage(Op.Classes) } }
            val recentJob = async { runCatching { fetchPage(Op.Videos(1, null)) } }
            classesJob.await() to recentJob.await()
        }
        // Sites of type 3 / 4 often list their recommended videos in the home response itself.
        val recent = recentResult.getOrNull()?.takeIf { it.entries.isNotEmpty() }
            ?: VodPage(recentResult.getOrNull()?.classes.orEmpty(), classesResult.getOrNull()?.entries.orEmpty())
        val classes = classesResult.getOrNull()?.classes.orEmpty().ifEmpty { recent.classes }
        // Nothing usable from either request: report why.
        if (classes.isEmpty() && recent.entries.isEmpty()) {
            throw (classesResult.exceptionOrNull() ?: recentResult.exceptionOrNull()
                ?: RemoteException(RemoteException.Reason.InvalidResponse))
        }
        val categories = topLevel(classes)
        val latestFolder = folder("c:0", labels.latest, null)
        // Every category gets its shelf (a few requests at a time, a slow category is skipped after a timeout).
        val gate = Semaphore(SHELF_PARALLELISM)
        val shelves = coroutineScope {
            categories.map { category ->
                async {
                    val page = gate.withPermit {
                        try {
                            withTimeoutOrNull(maxOf(SHELF_TIMEOUT_MS, minOf(siteTimeoutMs ?: 0L, 60_000L))) { fetchPage(Op.Videos(1, category.id)) }
                        } catch (e: CancellationException) {
                            throw e
                        } catch (_: Exception) {
                            null
                        }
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

    /**
     * A cheap health check for the site list: succeeds when the site lists any category or video, and
     * throws (unsupported, invalid address, network, bad response, …) when it does not.
     */
    suspend fun probe() {
        ensureSupported()
        val first = fetchPage(Op.Classes)
        if (first.classes.isNotEmpty() || first.entries.isNotEmpty()) return
        val recent = fetchPage(Op.Videos(1, null))
        if (recent.classes.isEmpty() && recent.entries.isEmpty()) {
            throw RemoteException(RemoteException.Reason.InvalidResponse)
        }
    }

    /** The site's own search: `?ac=detail&wd=<keyword>` for CMS sites, `searchContent` for spider sites. */
    override suspend fun search(query: String): List<EmbyItem> = searchPage(query, 1)

    override suspend fun searchPage(query: String, page: Int): List<EmbyItem> {
        val term = query.trim()
        if (term.isEmpty()) return emptyList()
        ensureSupported()
        return fetchPage(Op.Search(term, page)).entries.distinctBy { it.id }.map(::listItem)
    }

    /** A category is read page by page while the grid is scrolled (`c:0` is the latest updates of the site). */
    override val pagedChildren: Boolean = true

    override suspend fun children(parentId: String): List<EmbyItem> = childrenPage(parentId, 1)

    override suspend fun childrenPage(parentId: String, page: Int): List<EmbyItem> {
        ensureSupported()
        val typeId = parentId.removePrefix("c:").takeIf { it.isNotBlank() && it != "0" }
        return fetchPage(Op.Videos(page, typeId)).entries.distinctBy { it.id }.map(::listItem)
    }

    // ---- Detail --------------------------------------------------------------------------------

    override suspend fun detail(id: String): EmbyDetail? {
        ensureSupported()
        val ref = VodRef.parse(id) ?: return null
        val entry = fetchPage(Op.Detail(ref.vodId)).entries.firstOrNull() ?: return null
        val lines = entry.lines
        val base = listItem(entry)
        val firstLine = lines.firstOrNull()
        // One line with one episode is a movie: the item itself plays.
        if (lines.size == 1 && firstLine != null && firstLine.episodes.size == 1) {
            val only = firstLine.episodes.first()
            return EmbyDetail(
                item = base.copy(isFolder = false, mediaType = "Video", playUrl = streamFor(firstLine.name, only.second)),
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
        val episodes = lines.getOrNull(selected)?.let { line ->
            line.episodes.mapIndexed { index, (name, url) ->
                videoItem(
                    base, VodRef(ref.vodId, selected, index).toId(), name.ifBlank { (index + 1).toString() },
                    index + 1, streamFor(line.name, url),
                )
            }
        }.orEmpty()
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

    override suspend fun imageBytes(url: String): ByteArray? =
        platform.http.bytes(url, mapOf("User-Agent" to USER_AGENT))

    /** Direct URLs play at once; `vodplay:` ids need a request first (see [playbackUrl]). */
    /**
     * Music and audio-book spiders (csp_Music*, csp_Book*; the dance-lesson and opera ones are video) hand out
     * songs, often as extensionless links or `proxy://` addresses; any other source is judged by the file extension.
     */
    override fun isAudioUrl(url: String): Boolean {
        val api = site.api
        val audioSite = site.type == 3 &&
            ((api.startsWith("csp_Music") && !api.contains("TangDou") && !api.contains("LiYuan")) || api.startsWith("csp_Book"))
        return audioSite || AUDIO_MEDIA.containsMatchIn(url)
    }

    override fun immediatePlaybackUrl(item: EmbyItem): String? = item.playUrl?.takeUnless { it.startsWith(LAZY) }

    override suspend fun playbackUrl(item: EmbyItem): String {
        val url = item.playUrl ?: throw RemoteException(RemoteException.Reason.NotFound)
        if (!url.startsWith(LAZY)) return url
        val parts = url.removePrefix(LAZY).split(':', limit = 2)
        if (parts.size != 2) throw RemoteException(RemoteException.Reason.NotFound)
        return resolvePlay(formDecode(parts[0]), formDecode(parts[1]))
    }

    /**
     * What an episode's [EmbyItem.playUrl] holds: the stream itself, or a play id to resolve when played. Types 3 / 4
     * always resolve; CMS sites do when the link is a web page and the configuration has parse services for it.
     */
    private fun streamFor(flag: String, id: String): String {
        val lazy = when (site.type) {
            3, 4 -> true
            // A web page needs resolving (parse services, else web sniffing); a stream plays as it is.
            else -> id.startsWith("http") && !isDirectMedia(id)
        }
        return when {
            lazy -> LAZY + formEncode(flag) + ":" + formEncode(id)
            // `url|Referer=\u2026`: the headers are registered now, the player gets the bare URL.
            id.contains('|') -> withInlineHeaders(id, emptyMap())
            else -> id
        }
    }

    /** Type 4: `?play=<id>&flag=<flag>`; type 3: the spider's playerContent. The answer holds the real URL. */
    private suspend fun resolvePlay(flag: String, id: String): String {
        if (site.type != 3 && site.type != 4) {
            // A CMS site's link: a stream plays as is, a web page goes through the configuration's parse services.
            if (id.startsWith("http") && !isDirectMedia(id)) {
                resolvePage(flag, id, null, emptyMap())?.let { return it }
            }
            return playable(flag, id, emptyMap())
        }
        val text = if (site.type == 3) {
            callSpider(SpiderOp.Player(flag, id))
        } else {
            httpGet(buildUrl(listOf("play" to id, "flag" to flag)))
        }
        val o = try {
            parseObject(text)
        } catch (e: Exception) {
            throw RemoteException(RemoteException.Reason.InvalidResponse, e.message, e)
        }
        val headers = readHeaders(o["header"])
        val url = when (val value = o["url"]) {
            is JsonArray -> value.map { it.asText() }.firstOrNull { it.startsWith("http") || it.startsWith("proxy://") }
            else -> o.str("url").takeIf { it.isNotBlank() }
        } ?: id.takeIf { it.startsWith("http") }
        val prefix = o.str("playUrl")
        // parse = 1: the link is a web page. It goes through the parse services of the configuration, and through
        // the answer's own `playUrl` when that is a parse service address.
        if (o.int("parse") == 1 || o.int("jx") == 1) {
            val own = prefix.takeIf { it.startsWith("http") }?.let { ParseApi(it, emptyMap(), emptySet()) }
            val resolved = resolvePage(flag, url ?: id, own, headers)
                ?: throw RemoteException(RemoteException.Reason.Unsupported, "parse")
            platform.onPlayAnswer(resolved, text)
            return resolved
        }
        val direct = url ?: throw RemoteException(RemoteException.Reason.NotFound)
        // Without parse, a `playUrl` is a prefix for a link the answer gives without a scheme.
        val full = if (prefix.isNotEmpty() && !direct.startsWith("http") && !direct.startsWith("proxy://")) prefix + direct else direct
        return playable(flag, full, headers).also { platform.onPlayAnswer(it, text) }
    }

    /**
     * The stream behind a web page [page]: JSON parse services first (cheap), then the web-sniffing services of the
     * configuration, last the page itself in the sniffing WebView. Null when nothing yields a stream. The returned
     * URL is bare; the headers the stream needs are registered for it.
     */
    private suspend fun resolvePage(flag: String, page: String, extra: ParseApi?, headers: Map<String, String>): String? {
        // What every service answered, kept for the debug log: a page that gives no stream is otherwise a silent failure.
        val notes = ArrayList<String>()
        parseWithApis(flag, page, extra, notes)?.let { return withInlineHeaders(it, headers) }
        val sniffer = platform.sniffer
        if (sniffer != null) {
            val ordered = sniffApis.sortedBy { if (it.flags.isEmpty() || flag in it.flags) 0 else 1 }.take(MAX_SNIFF_TRIES)
            for (api in ordered) {
                val found = sniffer.sniff(api.url + page, api.headers)
                if (found != null && found.url != page) return withInlineHeaders(found.url, headers + found.headers)
                notes += "sniff ${hostOf(api.url)}: " + if (found == null) "no stream found" else "the stream is the page itself"
            }
            val own = sniffer.sniff(page, headers.ifEmpty { siteHeaders })
            if (own != null && own.url != page) return withInlineHeaders(own.url, headers + own.headers)
            notes += "sniff the page itself: " + if (own == null) "no stream found" else "the stream is the page itself"
        }
        platform.log(
            "VOD page gave no stream: ${site.name}",
            buildString {
                appendLine("flag: $flag")
                appendLine("page: ${platform.redact(page)}")
                appendLine("parse services: ${parseApis.size}, sniff services: ${sniffApis.size}")
                notes.forEach { appendLine(it) }
            },
        )
        return null
    }

    private fun hostOf(url: String): String = urlHost(url) ?: url.take(40)

    private fun isLocalProxy(url: String): Boolean {
        val host = urlHost(url) ?: return false
        return host == "127.0.0.1" || host == "localhost"
    }

    private enum class Kind { Page, Hls, Other }

    /** Looks at the first bytes of a link with no media extension: a web page, an HLS playlist or something else. */
    private suspend fun probe(url: String): Kind = try {
        withTimeoutOrNull(PROBE_TIMEOUT_MS) {
            // A browser User-Agent like the player's: a host that turns "okhttp" away would otherwise hide that the link is a stream.
            val answer = platform.http.peek(url, mapOf("User-Agent" to BROWSER_USER_AGENT), 1024)
            if (!answer.ok) {
                platform.log("VOD link answered HTTP ${answer.status}: ${site.name}", platform.redact(url))
                Kind.Other
            } else {
                val type = answer.contentType.lowercase()
                val text = answer.head.trimStart('\uFEFF', ' ', '\n', '\r', '\t')
                when {
                    text.startsWith("#EXTM3U") -> Kind.Hls
                    type.startsWith("text/html") || text.startsWith("<!") || text.startsWith("<html", ignoreCase = true) -> Kind.Page
                    else -> Kind.Other
                }
            }
        } ?: Kind.Other
    } catch (e: CancellationException) {
        throw e
    } catch (_: Exception) {
        Kind.Other
    }

    /**
     * A resolved link goes to the player: one without a media extension is looked at first, so that a web page
     * is resolved further and an HLS playlist is announced as such.
     */
    private suspend fun playable(flag: String, url: String, headers: Map<String, String>): String {
        // `proxy://do=...` is the short form of the local proxy's address.
        val address = if (url.startsWith("proxy://")) platform.expandProxyUrl(url) else url
        val clean = withInlineHeaders(address, headers)
        if (!clean.startsWith("http") || isDirectMedia(clean)) return clean
        if (isLocalProxy(clean)) {
            // The local proxy's own answer is the stream, never a page to resolve further. But an HLS playlist it
            // serves has no `.m3u8` in its address, and without the type the player reads the playlist text as a
            // media file and fails with "container unsupported": so the first bytes are looked at once.
            when (probe(clean)) {
                Kind.Hls -> platform.registerHls(clean)
                Kind.Page -> platform.log("The local proxy answered a web page, not a stream: ${site.name}", platform.redact(clean))
                Kind.Other -> Unit
            }
            return clean
        }
        when (probe(clean)) {
            Kind.Hls -> platform.registerHls(clean)
            Kind.Page -> resolvePage(flag, clean, null, headers)?.let { return playableStream(it) }
            Kind.Other -> Unit
        }
        return clean
    }

    /** A sniffed stream link: an extensionless HLS one is still announced as HLS. */
    private suspend fun playableStream(url: String): String {
        if (url.startsWith("http") && !isDirectMedia(url) && probe(url) == Kind.Hls) platform.registerHls(url)
        return url
    }

    private class ParseApi(val url: String, val headers: Map<String, String>, val flags: Set<String>)

    /**
     * Asks the parse services for the stream behind [page]: the services that list [flag] first, at most
     * [MAX_PARSE_TRIES] in all, each with a time limit. Null when none of them answers with a link.
     */
    private suspend fun parseWithApis(flag: String, page: String, extra: ParseApi?, notes: MutableList<String>): String? {
        val ordered = (listOfNotNull(extra) + parseApis).sortedBy { if (it.flags.isEmpty() || flag in it.flags) 0 else 1 }
        for (api in ordered.take(MAX_PARSE_TRIES)) {
            val answer: String? = try {
                withTimeoutOrNull(PARSE_TIMEOUT_MS) { httpGet(api.url + page, api.headers) }
                    .also { if (it == null) notes += "parse ${hostOf(api.url)}: no answer in ${PARSE_TIMEOUT_MS / 1000}s" }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                notes += "parse ${hostOf(api.url)}: ${e.javaClass.simpleName} ${e.message.orEmpty()}".trim()
                null
            }
            if (answer == null) continue
            val found = streamFromParse(answer)
            if (found != null && found != page) return found
            notes += "parse ${hostOf(api.url)}: no stream in the answer"
        }
        return null
    }

    /** A parse service answers `{"url": \u2026}` (some nest it as `data` / `data.url`); only an http(s) link counts. */
    private fun streamFromParse(text: String): String? {
        val o = parseObjectOrNull(text) ?: return null
        val candidates = listOf(o["url"], o["data"], o.obj("data")?.get("url"))
        return candidates.firstNotNullOfOrNull { value ->
            (value as? JsonPrimitive)?.takeIf { it.isString }?.content?.trim()
                ?.takeIf { it.startsWith("http://") || it.startsWith("https://") }
        }
    }

    /**
     * Splits the `url|User-Agent=\u2026&Referer=\u2026` form into the URL and its headers, registers them (together with
     * [headers] from the play answer) for the URL's host and returns the bare URL. Only the usual header names count
     * as a tail, so a `|` inside a real query string is left alone.
     */
    private fun withInlineHeaders(url: String, headers: Map<String, String>): String {
        var clean = url
        val all = LinkedHashMap(headers)
        val cut = url.indexOf('|')
        if (cut > 0 && INLINE_HEADER.containsMatchIn(url.substring(cut + 1))) {
            clean = url.substring(0, cut)
            for (pair in url.substring(cut + 1).split('&')) {
                val eq = pair.indexOf('=')
                if (eq <= 0) continue
                val value = runCatching { formDecode(pair.substring(eq + 1)) }.getOrDefault(pair.substring(eq + 1))
                all[pair.substring(0, eq)] = value
            }
        }
        platform.registerHeaders(clean, all)
        return clean
    }

    /** True for a link that is a media file or stream itself (by extension); anything else is taken for a web page. */
    private fun isDirectMedia(url: String): Boolean =
        !url.startsWith("http") || DIRECT_MEDIA.containsMatchIn(url)

    // ---- Requests ------------------------------------------------------------------------------

    private sealed interface Op {
        /** The site's categories (and, on most sites, some videos). */
        data object Classes : Op

        /** One page of a category's videos; no category is the latest updates. */
        data class Videos(val page: Int, val typeId: String?) : Op

        data class Detail(val id: String) : Op

        data class Search(val keyword: String, val page: Int) : Op
    }

    /** A type 3 site whose api is `csp_<Name>` runs that spider; other type 3 sites are scripts. */
    private val spiderClass: String? =
        if (site.type == 3 && site.api.startsWith("csp_")) site.api.removePrefix("csp_") else null

    private fun ensureSupported() {
        if (site.type == 3) {
            if (spiderClass == null) throw RemoteException(RemoteException.Reason.Unsupported, "type 3: ${site.api.take(80)}")
            if (platform.spiders == null || spiderJarUrl() == null) throw RemoteException(RemoteException.Reason.Unsupported, "jar")
        } else if (!isHttpUrl(site.api)) {
            throw RemoteException(RemoteException.Reason.InvalidAddress)
        }
    }

    private val detailAction: String get() = if (site.type == 0) "videolist" else "detail"

    private fun buildUrl(params: List<Pair<String, String>>): String =
        withQuery(site.api, params) ?: throw RemoteException(RemoteException.Reason.InvalidAddress)

    private fun httpParams(op: Op): List<Pair<String, String>> = when (op) {
        Op.Classes -> if (site.type == 4) listOf("filter" to "true") else listOf("ac" to "list")
        is Op.Videos -> buildList {
            add("ac" to detailAction)
            if (op.typeId != null) add("t" to op.typeId)
            add("pg" to op.page.toString())
        }

        is Op.Detail -> listOf("ac" to detailAction, "ids" to op.id)
        is Op.Search -> listOf("ac" to detailAction, "wd" to op.keyword, "pg" to op.page.toString())
    }

    private suspend fun fetchPage(op: Op): VodPage {
        val (text, base) = if (site.type == 3) {
            val call = when (op) {
                Op.Classes -> SpiderOp.Home
                is Op.Videos -> when {
                    op.typeId != null -> SpiderOp.Category(op.typeId, op.page)
                    op.page == 1 -> SpiderOp.HomeVideo
                    else -> null
                }

                is Op.Detail -> SpiderOp.Detail(op.id)
                is Op.Search -> SpiderOp.Search(op.keyword, op.page)
            }
            (call?.let { callSpider(it) }.orEmpty()) to ""
        } else {
            val url = buildUrl(httpParams(op))
            httpGet(url) to site.api
        }
        if (text.isBlank()) return VodPage(emptyList(), emptyList())
        return try {
            parsePage(text, base)
        } catch (e: CancellationException) {
            throw e
        } catch (e: RemoteException) {
            throw e
        } catch (e: Exception) {
            throw RemoteException(RemoteException.Reason.InvalidResponse, e.message, e)
        }
    }

    private suspend fun httpGet(url: String, headers: Map<String, String> = emptyMap()): String =
        platform.http.text(url, mapOf("User-Agent" to USER_AGENT) + headers, timeoutMs = siteTimeoutMs ?: 0L)

    /** The jar the site's spider lives in: the site's own `jar`, else the subscription's. */
    private fun spiderJarUrl(): String? {
        val own = siteJson.str("jar").substringBefore(';').trim()
        return own.takeIf { it.startsWith("http") } ?: spiderJar
    }

    private suspend fun callSpider(op: SpiderOp): String {
        val host = platform.spiders
        val className = spiderClass
        val jar = spiderJarUrl()
        if (host == null || className == null || jar == null) throw RemoteException(RemoteException.Reason.Unsupported, "type 3")
        return host.call(jar, className, siteJson["ext"].asText(), op)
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
        val o = parseObject(text)
        val classes = buildList {
            for (element in o.array("class").orEmpty()) {
                val c = element as? JsonObject ?: continue
                val id = c.str("type_id")
                val name = c.str("type_name")
                if (id.isNotBlank() && name.isNotBlank()) add(VodClass(id, name, c.str("type_pid").toIntOrNull() ?: 0))
            }
        }
        val entries = buildList {
            for (element in o.array("list").orEmpty()) {
                val v = element as? JsonObject ?: continue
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
        val doc = XmlElement.parse(text)
        val classes = buildList {
            for (e in doc.elements("ty")) {
                val id = e.attribute("id")
                val name = e.textContent.trim()
                if (id.isNotBlank() && name.isNotBlank()) add(VodClass(id, name, 0))
            }
        }
        val entries = buildList {
            for (v in doc.elements("video")) {
                val id = v.childText("id")
                val name = v.childText("name")
                if (id.isBlank() || name.isBlank()) continue
                val from = ArrayList<String>()
                val urls = ArrayList<String>()
                for (dd in v.elements("dd")) {
                    from += dd.attribute("flag")
                    urls += dd.textContent.trim()
                }
                add(
                    entry(
                        apiBase = apiBase, id = id, name = name, pic = v.childText("pic"), remarks = v.childText("note"),
                        year = v.childText("year"), area = v.childText("area"), actor = v.childText("actor"),
                        director = v.childText("director"), content = v.childText("des"), typeName = v.childText("type"),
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
        val lines = CmsCatalog.lines(playFrom, playUrl)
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
            else -> resolveUrl(apiBase, p)
        }
    }

    /** Descriptions come with HTML tags and entities. */
    private fun clean(text: String): String = htmlToText(text)

    /** `v:<vodId>[|<line>[|<episode>]]`, the vod id URL-encoded so it can hold any character. */
    private data class VodRef(val vodId: String, val line: Int = 0, val episode: Int = -1) {
        fun toId(): String = buildString {
            append("v:").append(formEncode(vodId))
            if (line > 0 || episode >= 0) append('|').append(line)
            if (episode >= 0) append('|').append(episode)
        }

        /** A line's id always names the line (even line 0), so it never equals the video's own id. */
        fun seasonId(): String = "v:" + formEncode(vodId) + "|" + line

        companion object {
            fun parse(id: String): VodRef? {
                if (!id.startsWith("v:")) return null
                val parts = id.removePrefix("v:").split('|')
                val vodId = runCatching { formDecode(parts[0]) }.getOrNull()?.takeIf { it.isNotBlank() }
                    ?: return null
                return VodRef(vodId, parts.getOrNull(1)?.toIntOrNull() ?: 0, parts.getOrNull(2)?.toIntOrNull() ?: -1)
            }
        }
    }

    private companion object {
        const val USER_AGENT = "okhttp/4.12.0"
        const val BROWSER_USER_AGENT =
            "Mozilla/5.0 (Linux; Android 14; Pixel 8) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/124.0.0.0 Mobile Safari/537.36"
        const val LAZY = "vodplay:"
        const val SHELF_PARALLELISM = 4
        const val SHELF_TIMEOUT_MS = 12_000L
        const val SHELF_SIZE = 12
        const val FEATURED_SIZE = 8
        val YEAR = Regex("(19|20)\\d{2}")
        const val MAX_PARSE_TRIES = 3
        const val MAX_SNIFF_TRIES = 2
        const val PROBE_TIMEOUT_MS = 6_000L
        const val PARSE_TIMEOUT_MS = 8_000L
        val DIRECT_MEDIA = Regex(
            "\\.(m3u8|mp4|flv|mkv|mpd|ts|avi|mov|webm|m4v|wmv|rmvb|mp3|m4a|aac|flac)([?#|]|$)",
            RegexOption.IGNORE_CASE,
        )
        val AUDIO_MEDIA = Regex("\\.(mp3|m4a|aac|flac|wav|ogg|opus|wma|ape)([?#|]|$)", RegexOption.IGNORE_CASE)
        val INLINE_HEADER = Regex("^(user-agent|referer|origin|cookie|authorization|accept[a-z-]*)=", RegexOption.IGNORE_CASE)
    }
}
