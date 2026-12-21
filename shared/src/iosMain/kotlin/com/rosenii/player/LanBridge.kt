package com.rosenii.player

import com.rosenii.player.library.LocalMediaTypes
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.serialization.json.*
import platform.AVFoundation.AVPlayerItem

/** Swift owns protocol clients and native AVAsset loaders; Compose sees only directory entries. */
interface LanListingResult {
    fun complete(json: String?)
}
interface LanProvider {
    fun directory(request: String, result: LanListingResult)
    fun playerItem(request: String): AVPlayerItem?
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
