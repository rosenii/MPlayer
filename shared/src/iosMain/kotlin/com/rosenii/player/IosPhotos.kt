@file:OptIn(ExperimentalForeignApi::class, BetaInteropApi::class)

package com.rosenii.player

import androidx.compose.ui.graphics.ImageBitmap
import com.rosenii.player.library.MediaEntry
import com.rosenii.player.ui.MediaImageLoader
import com.rosenii.player.ui.decodeArtwork
import kotlinx.cinterop.BetaInteropApi
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import platform.CoreGraphics.CGSizeMake
import platform.Foundation.NSData
import platform.Foundation.NSURL
import platform.Foundation.dataWithContentsOfFile
import platform.Foundation.timeIntervalSince1970
import platform.Photos.PHAsset
import platform.Photos.PHAssetChangeRequest
import platform.Photos.PHAssetResource
import platform.Photos.PHImageManager
import platform.Photos.PHAssetMediaTypeImage
import platform.Photos.PHAuthorizationStatusAuthorized
import platform.Photos.PHAuthorizationStatusLimited
import platform.Photos.PHImageContentModeAspectFill
import platform.Photos.PHImageContentModeAspectFit
import platform.Photos.PHImageRequestOptionsDeliveryModeHighQualityFormat
import platform.Photos.PHImageRequestOptionsResizeModeFast
import platform.Photos.PHImageRequestOptions
import platform.Photos.PHPhotoLibrary
import platform.UIKit.UIImageJPEGRepresentation
import platform.UIKit.UIImagePNGRepresentation
import platform.darwin.dispatch_async
import platform.darwin.dispatch_get_main_queue
import kotlin.coroutines.resume

/**
 * The Photos library behind the shared image page and the picture viewer:
 * permission, listing, viewing and deleting. Assets are addressed as `ph://<localIdentifier>` so the shared
 * [MediaEntry] / [com.rosenii.player.ui.ViewerImage] model stays platform-neutral.
 */
object IosPhotos {
    fun hasAccess(): Boolean {
        val status = PHPhotoLibrary.authorizationStatus()
        return status == PHAuthorizationStatusAuthorized || status == PHAuthorizationStatusLimited
    }

    /** Asks for read access to Photos; the answer is delivered on the main queue. */
    fun requestAccess(onResult: (Boolean) -> Unit) {
        PHPhotoLibrary.requestAuthorization { status ->
            val granted = status == PHAuthorizationStatusAuthorized || status == PHAuthorizationStatusLimited
            dispatch_async(dispatch_get_main_queue()) { onResult(granted) }
        }
    }

    /** Every picture of the Photos library, newest first, leaving out [excluded] (`ph://…`) addresses. */
    fun loadImages(excluded: Set<String> = emptySet()): List<MediaEntry> {
        val result = PHAsset.fetchAssetsWithMediaType(PHAssetMediaTypeImage, null)
        val count = result.count.toInt()
        val out = ArrayList<MediaEntry>(count)
        for (index in 0 until count) {
            val asset = result.objectAtIndex(index.toULong()) as? PHAsset ?: continue
            val id = asset.localIdentifier
            val uri = "ph://$id"
            if (uri in excluded) continue
            val taken = asset.creationDate?.timeIntervalSince1970?.let { (it * 1000.0).toLong() } ?: 0L
            val added = asset.modificationDate?.timeIntervalSince1970?.let { (it * 1000.0).toLong() } ?: taken
            val fileName = assetFileName(asset)
            out += MediaEntry(
                id = id.hashCode().toLong(),
                uri = uri,
                fileName = fileName,
                title = fileName.substringBeforeLast('.', fileName),
                artist = null,
                album = null,
                durationMs = 0L,
                dateAddedMs = added,
                sizeBytes = 0L,
                mimeType = null,
                folderPath = "",
                folderName = "",
                isVideo = false,
                dateTakenMs = taken,
            )
        }
        return out
    }

    private fun assetFileName(asset: PHAsset): String {
        val resources = PHAssetResource.assetResourcesForAsset(asset)
        return (resources.firstOrNull { it is PHAssetResource } as? PHAssetResource)
            ?.originalFilename
            ?.takeIf { it.isNotBlank() }
            ?: ("Photo-" + (asset.localIdentifier.substringBefore('/').take(8)) + ".jpg")
    }

    /** Deletes the Photos assets behind [uris]; the system asks the user to confirm. */
    suspend fun delete(uris: List<String>) {
        val ids = uris.filter { it.startsWith("ph://") }.map { it.removePrefix("ph://") }
        if (ids.isEmpty()) return
        suspendCancellableCoroutine { continuation ->
            PHPhotoLibrary.sharedPhotoLibrary().performChanges(
                {
                    PHAssetChangeRequest.deleteAssets(PHAsset.fetchAssetsWithLocalIdentifiers(ids, null))
                },
                { _, _ ->
                    if (continuation.isActive) continuation.resume(Unit)
                },
            )
        }
    }
}

/** iOS implementation of the shared [MediaImageLoader]: Photos assets, local files and plain HTTP(S). */
object IosMediaImageLoader : MediaImageLoader {
    private const val MAX_DOWNLOAD_BYTES = 64L * 1024L * 1024L
    private const val VIEWER_EDGE = 2560

    override suspend fun thumbnail(source: String, px: Int): ImageBitmap? =
        if (source.startsWith("ph://")) photo(source, px, fill = true) else fileOrHttp(source)

    override suspend fun full(source: String): ImageBitmap? =
        if (source.startsWith("ph://")) photo(source, VIEWER_EDGE, fill = false) else fileOrHttp(source)

    private suspend fun photo(source: String, px: Int, fill: Boolean): ImageBitmap? {
        val id = source.removePrefix("ph://")
        val asset = PHAsset.fetchAssetsWithLocalIdentifiers(listOf(id), null).firstObject as? PHAsset ?: return null
        return suspendCancellableCoroutine { continuation ->
            val options = PHImageRequestOptions().apply {
                deliveryMode = PHImageRequestOptionsDeliveryModeHighQualityFormat
                resizeMode = PHImageRequestOptionsResizeModeFast
                networkAccessAllowed = true
                synchronous = false
            }
            PHImageManager.defaultManager().requestImageForAsset(
                asset,
                CGSizeMake(px.toDouble(), px.toDouble()),
                if (fill) PHImageContentModeAspectFill else PHImageContentModeAspectFit,
                options,
            ) { image, _ ->
                if (!continuation.isActive) return@requestImageForAsset
                val bitmap = image?.let { uiImage ->
                    val data = UIImageJPEGRepresentation(uiImage, 0.85) ?: UIImagePNGRepresentation(uiImage)
                    data?.toByteArray()?.let { decodeArtwork(it) }
                }
                continuation.resume(bitmap)
            }
        }
    }

    private suspend fun fileOrHttp(source: String): ImageBitmap? {
        val bytes: ByteArray = try {
            when {
                source.startsWith("http://") || source.startsWith("https://") -> {
                    val response = iosHttp(source, timeoutSeconds = 30.0, decodeText = false)
                    val data = response.data
                    if (response.status !in 200..299 || data == null || data.length.toLong() > MAX_DOWNLOAD_BYTES) {
                        return null
                    }
                    data.toByteArray()
                }

                else -> {
                    val path = if (source.startsWith("file://")) NSURL.URLWithString(source)?.path else source
                    val data = path?.let { NSData.dataWithContentsOfFile(it) } ?: return null
                    if (data.length.toLong() > MAX_DOWNLOAD_BYTES) return null
                    data.toByteArray()
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            return null
        }
        return withContext(Dispatchers.Default) { runCatching { decodeArtwork(bytes) }.getOrNull() }
    }
}
