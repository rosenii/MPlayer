package com.rosenii.player.network

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import kotlin.coroutines.cancellation.CancellationException

/** One channel of an IPTV list. [urls] holds every source of the channel; the first one is played first. */
data class LiveChannel(
    val name: String,
    val group: String,
    val urls: List<String>,
    val logo: String? = null,
)

/**
 * What the player needs while a live channel plays: the whole channel list, the playing channel and the
 * source (of that channel) in use. Switching channel or source makes a new session.
 */
data class LiveSession(
    val title: String,
    val channels: List<LiveChannel>,
    val index: Int,
    val sourceIndex: Int = 0,
) {
    val channel: LiveChannel? get() = channels.getOrNull(index)
    val url: String? get() = channel?.urls?.getOrNull(sourceIndex)
}

/** Reads the text of an IPTV channel list: M3U / M3U8, or TXT (`分组,#genre#` then `名称,地址` lines). */
object IptvParser {
    private val ATTR = Regex("""([A-Za-z0-9_-]+)="([^"]*)"""")
    private const val UNGROUPED = "—"

    fun parse(text: String, ungrouped: String = UNGROUPED): List<LiveChannel> {
        val t = text.trimStart('﻿', ' ', '\n', '\r', '\t')
        val list = if (t.startsWith("#EXTM3U") || t.contains("#EXTINF")) parseM3u(t, ungrouped) else parseTxt(t, ungrouped)
        return list.filter { it.urls.isNotEmpty() }
    }

    private fun parseM3u(text: String, ungrouped: String): List<LiveChannel> {
        val result = ArrayList<LiveChannel>()
        var name: String? = null
        var group: String? = null
        var logo: String? = null
        var groupLine: String? = null
        for (raw in text.lineSequence()) {
            val line = raw.trim()
            if (line.isEmpty()) continue
            when {
                line.startsWith("#EXTINF", ignoreCase = true) -> {
                    val attrs = ATTR.findAll(line).associate { it.groupValues[1].lowercase() to it.groupValues[2] }
                    name = line.substringAfterLast(',', "").trim().ifEmpty { attrs["tvg-name"] }
                    group = attrs["group-title"]?.trim()?.ifEmpty { null }
                    logo = attrs["tvg-logo"]?.trim()?.ifEmpty { null }
                }

                line.startsWith("#EXTGRP:", ignoreCase = true) -> groupLine = line.substringAfter(':').trim()
                line.startsWith("#") -> Unit
                else -> {
                    val channelName = name ?: line.substringAfterLast('/').substringBefore('?')
                    val channelGroup = group ?: groupLine ?: ungrouped
                    // Same name and group again: another source of the channel that was just read.
                    val last = result.lastOrNull()
                    if (last != null && last.name == channelName && last.group == channelGroup) {
                        result[result.lastIndex] = last.copy(urls = last.urls + splitUrls(line))
                    } else {
                        result += LiveChannel(channelName, channelGroup, splitUrls(line), logo)
                    }
                    name = null
                    group = null
                    logo = null
                }
            }
        }
        return result
    }

    private fun parseTxt(text: String, ungrouped: String): List<LiveChannel> {
        val result = ArrayList<LiveChannel>()
        var group = ungrouped
        for (raw in text.lineSequence()) {
            val line = raw.trim()
            if (line.isEmpty() || line.startsWith("//") || line.startsWith("#")) continue
            val comma = line.indexOf(',')
            if (comma <= 0) continue
            val left = line.substring(0, comma).trim()
            val right = line.substring(comma + 1).trim()
            if (right.equals("#genre#", ignoreCase = true)) {
                group = left.ifEmpty { ungrouped }
            } else if (right.contains("://")) {
                val last = result.lastOrNull()
                if (last != null && last.name == left && last.group == group) {
                    result[result.lastIndex] = last.copy(urls = last.urls + splitUrls(right))
                } else {
                    result += LiveChannel(left, group, splitUrls(right))
                }
            }
        }
        return result
    }

    /** `a#b` is one channel with two sources (TVBox convention). */
    private fun splitUrls(text: String): List<String> =
        text.split('#').map { it.trim().substringBefore('$') }.filter { it.contains("://") }

    /** A TVBox `lives` entry that carries its channels inline: `{"group": …, "channels": [{"name": …, "urls": […]}]}`. */
    fun parseInline(raw: JSONObject, ungrouped: String = UNGROUPED): List<LiveChannel> {
        val groups = raw.optJSONArray("channels") ?: return emptyList()
        val result = ArrayList<LiveChannel>()
        for (i in 0 until groups.length()) {
            val g = groups.optJSONObject(i) ?: continue
            val inner = g.optJSONArray("channel") ?: g.optJSONArray("channels")
            val groupName = g.optString("group").ifBlank { ungrouped }
            if (inner != null) {
                for (j in 0 until inner.length()) {
                    channelFrom(inner.optJSONObject(j), groupName)?.let(result::add)
                }
            } else {
                channelFrom(g, raw.optString("group").ifBlank { ungrouped })?.let(result::add)
            }
        }
        return result
    }

    private fun channelFrom(o: JSONObject?, group: String): LiveChannel? {
        o ?: return null
        val name = o.optString("name").ifBlank { return null }
        val urls = when (val value = o.opt("urls")) {
            is JSONArray -> (0 until value.length()).map { value.optString(it) }
            else -> listOf(o.optString("url"))
        }.flatMap(::splitUrls)
        return LiveChannel(name, group, urls, o.optString("logo").ifBlank { null })
    }
}

/**
 * An IPTV list shown through the Emby pages. Mapping:
 *  - a group (分组)   → a library (`g:<index>`);
 *  - a channel        → a playable video (`ch:<index>`) carrying its first stream URL (and its logo as poster).
 * Channels play directly from the list ([playsOnOpen]); the player gets the whole list as a [LiveSession].
 */
class IptvProvider(
    private val live: VodLive,
    private val ungroupedLabel: String,
) : EmbyBackend {
    private val client get() = HttpClients.forPin("")
    private val mutex = Mutex()

    /** The list's `ua` / `referer` / `header`; sent when the list is downloaded and when its channels play. */
    private val headers: Map<String, String> = live.requestHeaders()

    init {
        PlayHeaders.register(live.url, headers)
    }

    @Volatile
    private var loaded: List<LiveChannel>? = null

    override val cacheKey: String = "iptv|${live.name}|${live.url}"
    override val playsOnOpen: Boolean = true

    override suspend fun inspectCertificate(): ServerCertificate? = null

    /** Every channel of the list in list order; downloads / parses once, [reload] forces a new read. */
    suspend fun channels(reload: Boolean = false): List<LiveChannel> = mutex.withLock {
        val cached = loaded
        if (cached != null && !reload) return cached
        val fresh = withContext(Dispatchers.IO) { read() }
        loaded = fresh
        fresh
    }

    private suspend fun read(): List<LiveChannel> {
        val raw = runCatching { JSONObject(live.raw) }.getOrNull()
        val inline = raw?.let { IptvParser.parseInline(it, ungroupedLabel) }.orEmpty()
        if (inline.isNotEmpty()) return inline.also(::registerStreams)
        val pasted = raw?.optString("content")?.takeIf { it.isNotBlank() }
        val text = pasted ?: download(live.url.trim())
        val list = IptvParser.parse(text, ungroupedLabel)
        if (list.isEmpty()) throw RemoteException(RemoteException.Reason.InvalidResponse)
        registerStreams(list)
        return list
    }

    /** The player reaches the streams through the shared HTTP client, which adds the list's headers per host. */
    private fun registerStreams(list: List<LiveChannel>) {
        if (headers.isNotEmpty()) PlayHeaders.registerLive(list.flatMap { it.urls }, headers)
    }

    private suspend fun download(url: String): String {
        if (!url.startsWith("http://") && !url.startsWith("https://")) {
            throw RemoteException(RemoteException.Reason.InvalidAddress)
        }
        try {
            val request = Request.Builder().url(url).header("User-Agent", USER_AGENT)
                .apply { headers.forEach { (name, value) -> header(name, value) } }
                .build()
            return client.newCall(request).fetch { response ->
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
                val source = response.body?.source() ?: throw RemoteException(RemoteException.Reason.InvalidResponse)
                source.request(MAX_BYTES + 1)
                if (source.buffer.size > MAX_BYTES) throw RemoteException(RemoteException.Reason.InvalidResponse)
                source.readUtf8()
            }
        } catch (e: RemoteException) {
            throw e
        } catch (e: CancellationException) {
            throw e
        } catch (e: IOException) {
            throw RemoteException(RemoteException.Reason.Network, e.message, e)
        }
    }

    /** Group names in first-seen order, each with the indexes of its channels. */
    private fun groups(channels: List<LiveChannel>): List<Pair<String, List<Int>>> {
        val map = LinkedHashMap<String, MutableList<Int>>()
        channels.forEachIndexed { index, channel -> map.getOrPut(channel.group) { ArrayList() }.add(index) }
        return map.map { it.key to it.value }
    }

    // ---- Emby pages ----------------------------------------------------------------------------

    override suspend fun home(): EmbyHome {
        val channels = channels(reload = true)
        val groups = groups(channels)
        val libraries = groups.mapIndexed { index, (name, members) ->
            folder("g:$index", name).copy(imageTag = channels[members.first()].logo)
        }
        val sections = groups.mapIndexed { index, (_, members) ->
            EmbySection(libraries[index], members.take(SHELF_SIZE).map { channelItem(channels, it) })
        }
        // The big cover carousel: ten random channels that have a logo, a different set each time the list is opened.
        val featured = channels.indices.filter { channels[it].logo != null }
            .shuffled().take(FEATURED_SIZE).map { channelItem(channels, it) }
        return EmbyHome(featured = featured, libraries = libraries, sections = sections)
    }

    override suspend fun children(parentId: String): List<EmbyItem> {
        val channels = channels()
        if (parentId == "g:all") return channels.indices.map { channelItem(channels, it) }
        val index = parentId.removePrefix("g:").toIntOrNull() ?: return emptyList()
        val members = groups(channels).getOrNull(index)?.second ?: return emptyList()
        return members.map { channelItem(channels, it) }
    }

    override suspend fun search(query: String): List<EmbyItem> {
        val term = query.trim()
        if (term.isEmpty()) return emptyList()
        val channels = channels()
        return channels.indices
            .filter { channels[it].name.contains(term, ignoreCase = true) || channels[it].group.contains(term, ignoreCase = true) }
            .take(MAX_SEARCH)
            .map { channelItem(channels, it) }
    }

    override suspend fun detail(id: String): EmbyDetail? {
        val channels = channels()
        if (id.startsWith("ch:")) {
            val index = id.removePrefix("ch:").toIntOrNull() ?: return null
            if (index !in channels.indices) return null
            return EmbyDetail(
                item = channelItem(channels, index),
                children = emptyList(), seasons = emptyList(), episodes = emptyList(), selectedSeason = null,
            )
        }
        return null
    }

    override suspend fun firstPlayable(item: EmbyItem): EmbyItem? {
        if (item.isPlayable) return item
        return children(item.id).firstOrNull()
    }

    override fun imageUrl(item: EmbyItem, type: EmbyImageType, maxWidth: Int): String? =
        if (type == EmbyImageType.Logo) null else item.imageTag

    override suspend fun imageBytes(url: String): ByteArray? = withContext(Dispatchers.IO) {
        try {
            val request = Request.Builder().url(url).header("User-Agent", USER_AGENT).build()
            client.newCall(request).fetch { response ->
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

    // ---- Mapping -------------------------------------------------------------------------------

    private fun folder(id: String, name: String): EmbyItem =
        blank(id, name, "CollectionFolder", isFolder = true)

    private fun channelItem(channels: List<LiveChannel>, index: Int): EmbyItem {
        val channel = channels[index]
        return blank("ch:$index", channel.name, "Video", isFolder = false).copy(
            mediaType = "Video",
            genres = listOf(channel.group),
            imageTag = channel.logo,
            backdropTag = channel.logo,
            playUrl = channel.urls.firstOrNull(),
            seriesName = channel.group,
        )
    }

    private fun blank(id: String, name: String, type: String, isFolder: Boolean) = EmbyItem(
        id = id, name = name, type = type, isFolder = isFolder, mediaType = null, overview = null,
        genres = emptyList(), productionYear = 0, runtimeMs = 0L, officialRating = null, communityRating = 0f,
        imageTag = null, backdropTag = null, parentId = null, seriesName = null, seasonNumber = 0,
        episodeNumber = 0, played = false, resumeMs = 0L, playedPercentage = 0f,
    )

    private companion object {
        const val USER_AGENT = "okhttp/4.12.0"
        const val SHELF_SIZE = 20
        const val FEATURED_SIZE = 10
        const val MAX_SEARCH = 300
        const val MAX_BYTES = 16L * 1024 * 1024
    }
}
