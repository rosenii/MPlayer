package com.rosenii.player

import com.rosenii.player.library.LocalMediaTypes
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.serialization.json.*

/** Swift owns the protocol clients; Compose sees only directory entries. */
interface LanListingResult {
    fun complete(json: String?)
}
interface LanDownloadResult {
    /** [bytes] written so far; false cancels the download. */
    fun progress(bytes: Long): Boolean
    fun complete(ok: Boolean)
}
interface LanProvider {
    fun download(request: String, destination: String, result: LanDownloadResult)
    fun directory(request: String, result: LanListingResult)
}
object LanBridge {
    var provider: LanProvider? = null
}

internal fun lanRequest(source: IosNetworkSource, path: String, size: Long = 0): String = buildJsonObject {
    put("address", source.address); put("username", source.username); put("password", source.password)
    put("path", path.ifBlank { source.rootPath }); put("size", size)
}.toString()

internal suspend fun listLan(source: IosNetworkSource, path: String): List<IosRemoteEntry> {
    val provider = checkNotNull(LanBridge.provider)
    val json = suspendCancellableCoroutine<String?> { continuation ->
        provider.directory(lanRequest(source, path), object : LanListingResult {
            override fun complete(json: String?) {
                if (continuation.isActive) continuation.resumeWith(Result.success(json))
            }
        })
    } ?: error("${source.type.label}: directory unavailable")
    return Json.parseToJsonElement(json).jsonArray.mapNotNull { item ->
        val obj = item.jsonObject
        val name = obj.getValue("name").jsonPrimitive.content
        if (name in setOf(".", "..", "") || '/' in name || '\\' in name) return@mapNotNull null
        val child = (path.ifBlank { source.rootPath }).trimEnd('/') + "/" + name
        val directory = obj.getValue("directory").jsonPrimitive.boolean
        val size = obj.getValue("size").jsonPrimitive.long
        IosRemoteEntry(name, child, directory, size,
            url = if (directory) "" else "mplayer-lan://${source.id}/${child.encodeToByteArray().toHexString()}",
            isVideo = LocalMediaTypes.isVideo(name) != false)
    }.sortedWith(compareBy<IosRemoteEntry> { !it.isDir }.thenBy { it.name.lowercase() })
}
