@file:OptIn(ExperimentalForeignApi::class)

package com.rosenii.player

import com.rosenii.player.network.EmbyBackend
import com.rosenii.player.network.EmbyDetail
import com.rosenii.player.network.EmbyHome
import com.rosenii.player.network.EmbyImageType
import com.rosenii.player.network.EmbyItem
import com.rosenii.player.network.EmbySection
import com.rosenii.player.network.RemoteException
import com.rosenii.player.network.ServerCertificate
import kotlinx.cinterop.ByteVar
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.readBytes
import kotlinx.cinterop.reinterpret
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import platform.Foundation.*

internal const val EMBY_PAGE_SIZE = 60
private const val FIELDS = "Fields=Overview,Genres,ProductionYear,UserData,OfficialRating,CommunityRating&EnableImageTypes=Primary,Backdrop,Logo&ImageTypeLimit=1"

/** [EmbyBackend] over the iOS HTTP helpers, so iOS shows the shared Emby pages. */
class IosEmbyBackend(private val source: IosNetworkSource) : EmbyBackend {
    private val base = source.address.trimEnd('/')
    private var session: EmbySession? = null

    override val cacheKey: String = "$base|${source.username}"

    override suspend fun inspectCertificate(): ServerCertificate? = null

    private suspend fun session(): EmbySession = session ?: embyLogin(source).also { session = it }

    private suspend fun json(path: (userId: String) -> String): Map<*, *> {
        val current = session()
        val response = iosHttp(base + path(current.userId), headers = mapOf("X-Emby-Token" to current.token))
        if (response.status !in 200..299) {
            if (response.status == 401) session = null
            val reason = when (response.status) {
                401 -> RemoteException.Reason.Unauthorized
                403 -> RemoteException.Reason.Forbidden
                404 -> RemoteException.Reason.NotFound
                else -> RemoteException.Reason.Server
            }
            throw RemoteException(reason, "Emby ${response.status}")
        }
        return parseJson(response.data) as? Map<*, *> ?: throw RemoteException(RemoteException.Reason.InvalidResponse)
    }

    private suspend fun items(folders: Boolean = false, path: (userId: String) -> String): List<EmbyItem> =
        (json(path)["Items"] as? List<*>).orEmpty().filterIsInstance<Map<*, *>>().mapNotNull { parse(it, folders) }

    private suspend fun itemsOrEmpty(path: (userId: String) -> String): List<EmbyItem> = try {
        items(path = path)
    } catch (e: CancellationException) {
        throw e
    } catch (_: Exception) {
        emptyList()
    }

    override suspend fun home(): EmbyHome {
        val libraries = items(folders = true) { "/Users/$it/Views" }
        val resume = itemsOrEmpty { "/Users/$it/Items/Resume?MediaTypes=Video&Limit=12&$FIELDS" }
        val sections = coroutineScope {
            libraries.map { library ->
                async {
                    val latest = itemsOrEmpty {
                        "/Users/$it/Items?ParentId=${percentEncode(library.id)}&Recursive=true" +
                            "&IncludeItemTypes=Movie,Series,MusicAlbum,Audio,Video,BoxSet" +
                            "&SortBy=DateCreated&SortOrder=Descending&Limit=12&$FIELDS"
                    }
                    if (latest.isEmpty()) null else EmbySection(library, latest)
                }
            }.awaitAll().filterNotNull()
        }
        val featured = (resume + sections.flatMap { it.items })
            .distinctBy { it.id }
            .filter { it.backdropTag != null || it.imageTag != null }
            .sortedByDescending { it.logoTag != null }
            .take(10)
        return EmbyHome(featured, libraries, sections)
    }

    suspend fun itemName(id: String): String? = json { "/Users/$it/Items/${percentEncode(id)}" }["Name"] as? String

    override suspend fun children(parentId: String): List<EmbyItem> =
        items { "/Users/$it/Items?ParentId=${percentEncode(parentId)}&SortBy=SortName&$FIELDS" }

    override val pagedChildren: Boolean get() = true

    override suspend fun childrenPage(parentId: String, page: Int): List<EmbyItem> = items {
        "/Users/$it/Items?ParentId=${percentEncode(parentId)}&SortBy=SortName&$FIELDS" +
            "&StartIndex=${(page - 1) * EMBY_PAGE_SIZE}&Limit=$EMBY_PAGE_SIZE"
    }

    override suspend fun search(query: String): List<EmbyItem> = items {
        "/Users/$it/Items?SearchTerm=${percentEncode(query.trim())}&Recursive=true" +
            "&IncludeItemTypes=Movie,Series,Episode,Video,Audio,MusicAlbum,MusicVideo&Limit=60&$FIELDS"
    }

    override suspend fun detail(id: String): EmbyDetail? {
        val item = parse(json { "/Users/$it/Items/${percentEncode(id)}" }, false) ?: return null
        val children = if (item.isFolder) children(id) else emptyList()
        val seasons = if (item.type == "Series") children.filter { it.type == "Season" } else emptyList()
        val selected = seasons.firstOrNull() ?: item.takeIf { it.type == "Season" }
        val episodes = if (item.type == "Series") selected?.let { children(it.id) }.orEmpty() else children
        return EmbyDetail(item, children, seasons, episodes, selected)
    }

    override suspend fun firstPlayable(item: EmbyItem): EmbyItem? {
        var current = item
        repeat(3) {
            if (current.isPlayable) return current
            val list = children(current.id)
            current = list.firstOrNull { it.isPlayable } ?: list.firstOrNull { it.isFolder } ?: return null
        }
        return current.takeIf { it.isPlayable }
    }

    override fun imageUrl(item: EmbyItem, type: EmbyImageType, maxWidth: Int): String? {
        val tag = when (type) {
            EmbyImageType.Primary -> item.imageTag
            EmbyImageType.Backdrop -> item.backdropTag
            EmbyImageType.Logo -> item.logoTag
        } ?: return null
        val owner = if (type == EmbyImageType.Logo) item.logoItemId ?: item.id else item.id
        return "$base/Items/${percentEncode(owner)}/Images/${type.apiValue}" +
            "?maxWidth=$maxWidth&tag=${percentEncode(tag)}&quality=90"
    }

    /** In Caches, so the system may purge it. The URL carries the image tag, so a changed image gets a new file. */
    private fun cacheFile(url: String): String {
        val root = NSSearchPathForDirectoriesInDomains(NSCachesDirectory, NSUserDomainMask, true).first() as String
        val dir = "$root/emby-images"
        NSFileManager.defaultManager.createDirectoryAtPath(dir, true, null, null)
        val key = "$cacheKey|$url"
        return "$dir/${key.hashCode()}_${key.reversed().hashCode()}"
    }

    private fun NSData.toBytes(): ByteArray? =
        takeIf { it.length.toInt() > 0 }?.bytes?.reinterpret<ByteVar>()?.readBytes(length.toInt())

    override suspend fun imageBytes(url: String): ByteArray? = try {
        val file = cacheFile(url)
        NSData.dataWithContentsOfFile(file)?.toBytes() ?: run {
            val response = iosHttp(url, headers = mapOf("X-Emby-Token" to session().token))
            response.data?.takeIf { response.status in 200..299 }?.let { data ->
                data.toBytes()?.also { data.writeToFile(file, true) }
            }
        }
    } catch (e: CancellationException) {
        throw e
    } catch (_: Exception) {
        null
    }

    private fun streamUrl(item: EmbyItem, token: String): String {
        val kind = if (item.type == "Audio" || item.mediaType == "Audio") "Audio" else "Videos"
        return "$base/$kind/${percentEncode(item.id)}/stream?static=true&api_key=${percentEncode(token)}"
    }

    override fun immediatePlaybackUrl(item: EmbyItem): String? = session?.let { streamUrl(item, it.token) }

    override suspend fun playbackUrl(item: EmbyItem): String = streamUrl(item, session().token)

    private fun parse(map: Map<*, *>, folder: Boolean): EmbyItem? {
        val id = map["Id"] as? String ?: return null
        fun text(key: String) = (map[key] as? String)?.takeIf { it.isNotBlank() }
        fun int(key: String) = (map[key] as? NSNumber)?.intValue ?: 0
        fun first(key: String) = (map[key] as? List<*>)?.firstOrNull() as? String
        val images = map["ImageTags"] as? Map<*, *>
        val user = map["UserData"] as? Map<*, *>
        val ownLogo = images?.get("Logo") as? String
        val parentLogo = text("ParentLogoImageTag")
        return EmbyItem(
            id = id,
            name = text("Name") ?: id,
            type = text("Type").orEmpty(),
            isFolder = folder || (map["IsFolder"] as? NSNumber)?.intValue == 1,
            mediaType = text("MediaType"),
            overview = text("Overview"),
            genres = (map["Genres"] as? List<*>).orEmpty().filterIsInstance<String>(),
            productionYear = int("ProductionYear"),
            runtimeMs = ((map["RunTimeTicks"] as? NSNumber)?.longLongValue ?: 0L) / 10_000L,
            officialRating = text("OfficialRating"),
            communityRating = (map["CommunityRating"] as? NSNumber)?.floatValue ?: 0f,
            imageTag = images?.get("Primary") as? String,
            backdropTag = first("BackdropImageTags"),
            parentId = text("ParentId"),
            seriesName = text("SeriesName"),
            seasonNumber = int("ParentIndexNumber"),
            episodeNumber = int("IndexNumber"),
            played = (user?.get("Played") as? NSNumber)?.intValue == 1,
            resumeMs = ((user?.get("PlaybackPositionTicks") as? NSNumber)?.longLongValue ?: 0L) / 10_000L,
            playedPercentage = (user?.get("PlayedPercentage") as? NSNumber)?.floatValue ?: 0f,
            logoTag = ownLogo ?: parentLogo,
            logoItemId = if (ownLogo == null && parentLogo != null) text("ParentLogoItemId") else null,
        )
    }
}
