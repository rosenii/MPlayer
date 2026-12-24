package com.rosenii.player.ui

import android.content.ContentResolver
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.media.ExifInterface
import android.net.Uri
import android.os.Build
import android.util.LruCache
import android.util.Size
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.okhttp.OkHttpDataSource
import com.rosenii.player.network.NetworkDataSourceFactory
import com.rosenii.player.network.SourceCallFactory
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.IOException

private const val MAX_DECODE_EDGE = 2560
private const val MAX_DOWNLOAD_BYTES = 64 * 1024 * 1024

/**
 * Android implementation of the shared [MediaImageLoader]: MediaStore content/file URIs, and network pictures fetched
 * with the same data sources as playback (http(s) with source credentials and pinned certificate, smb://, ftp://).
 */
class AndroidMediaImageLoader(private val context: Context) : MediaImageLoader {
    private val viewerCache = object : LruCache<String, ImageBitmap>(32 * 1024 * 1024) {
        override fun sizeOf(key: String, value: ImageBitmap): Int = value.width * value.height * 4
    }

    private val thumbCache = object : LruCache<String, ImageBitmap>(24 * 1024 * 1024) {
        override fun sizeOf(key: String, value: ImageBitmap): Int = value.width * value.height * 4
    }

    override suspend fun thumbnail(source: String, px: Int): ImageBitmap? = withContext(Dispatchers.IO) {
        val key = "$source@$px"
        thumbCache.get(key) ?: runCatching { loadImageThumb(context, source, px)?.asImageBitmap() }
            .getOrNull()
            ?.also { thumbCache.put(key, it) }
    }

    override suspend fun full(source: String): ImageBitmap? = withContext(Dispatchers.IO) {
        viewerCache.get(source) ?: runCatching { loadViewerBitmap(context, source)?.asImageBitmap() }
            .getOrNull()
            ?.also { viewerCache.put(source, it) }
    }

    private fun isLocalSource(source: String): Boolean {
        val scheme = Uri.parse(source).scheme
        return scheme == ContentResolver.SCHEME_CONTENT || scheme == ContentResolver.SCHEME_FILE
    }

    private fun loadImageThumb(context: Context, source: String, px: Int = 320): Bitmap? {
        val uri = Uri.parse(source)
        if (!isLocalSource(source)) return loadNetworkThumb(context, uri, px)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            runCatching { context.contentResolver.loadThumbnail(uri, Size(px, px), null) }.getOrNull()?.let { return it }
        }
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
        if (bounds.outWidth <= 0) return null
        var sample = 1
        while (minOf(bounds.outWidth, bounds.outHeight) / (sample * 2) >= px) sample *= 2
        return context.contentResolver.openInputStream(uri)?.use {
            BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = sample })
        }
    }

    /** Downloads the picture and decodes it down to roughly [px] on the short side, with the EXIF rotation applied. */
    private fun loadNetworkThumb(context: Context, uri: Uri, px: Int): Bitmap? {
        val bytes = readNetworkBytes(context, uri)
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        if (bounds.outWidth <= 0) return null
        var sample = 1
        while (minOf(bounds.outWidth, bounds.outHeight) / (sample * 2) >= px) sample *= 2
        val decoded = BitmapFactory.decodeByteArray(bytes, 0, bytes.size, BitmapFactory.Options().apply { inSampleSize = sample })
            ?: return null
        val degrees = runCatching {
            when (ExifInterface(ByteArrayInputStream(bytes)).getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)) {
                ExifInterface.ORIENTATION_ROTATE_90 -> 90f
                ExifInterface.ORIENTATION_ROTATE_180 -> 180f
                ExifInterface.ORIENTATION_ROTATE_270 -> 270f
                else -> 0f
            }
        }.getOrDefault(0f)
        if (degrees == 0f) return decoded
        val matrix = Matrix().apply { postRotate(degrees) }
        return Bitmap.createBitmap(decoded, 0, 0, decoded.width, decoded.height, matrix, true)
    }

    private fun loadViewerBitmap(context: Context, source: String): Bitmap? {
        val uri = Uri.parse(source)
        val bytes = if (isLocalSource(source)) {
            context.contentResolver.openInputStream(uri)?.use { it.readBytes() } ?: throw IOException("Cannot open $source")
        } else {
            readNetworkBytes(context, uri)
        }
        return decodeForViewer(bytes)
    }

    @OptIn(UnstableApi::class)
    private fun readNetworkBytes(context: Context, uri: Uri): ByteArray {
        // The same data sources as playback: http(s) with the source's credentials and pinned certificate, smb://, ftp://.
        val dataSource = NetworkDataSourceFactory(
            DefaultDataSource.Factory(context, OkHttpDataSource.Factory(SourceCallFactory)),
        ).createDataSource()
        try {
            dataSource.open(DataSpec(uri))
            val out = ByteArrayOutputStream()
            val buffer = ByteArray(32 * 1024)
            while (true) {
                val n = dataSource.read(buffer, 0, buffer.size)
                if (n < 0) break
                out.write(buffer, 0, n)
                if (out.size() > MAX_DOWNLOAD_BYTES) throw IOException("Picture too large")
            }
            return out.toByteArray()
        } finally {
            runCatching { dataSource.close() }
        }
    }

    /** Decodes [bytes] down to at most [MAX_DECODE_EDGE] on the long side and applies the EXIF rotation. */
    private fun decodeForViewer(bytes: ByteArray): Bitmap? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
        var sample = 1
        while (maxOf(bounds.outWidth, bounds.outHeight) / sample > MAX_DECODE_EDGE) sample *= 2
        val decoded = BitmapFactory.decodeByteArray(bytes, 0, bytes.size, BitmapFactory.Options().apply { inSampleSize = sample })
            ?: return null
        val orientation = runCatching {
            ExifInterface(ByteArrayInputStream(bytes)).getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)
        }.getOrDefault(ExifInterface.ORIENTATION_NORMAL)
        val matrix = Matrix()
        when (orientation) {
            ExifInterface.ORIENTATION_ROTATE_90 -> matrix.postRotate(90f)
            ExifInterface.ORIENTATION_ROTATE_180 -> matrix.postRotate(180f)
            ExifInterface.ORIENTATION_ROTATE_270 -> matrix.postRotate(270f)
            ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> matrix.postScale(-1f, 1f)
            ExifInterface.ORIENTATION_FLIP_VERTICAL -> matrix.postScale(1f, -1f)
            ExifInterface.ORIENTATION_TRANSPOSE -> {
                matrix.postRotate(90f)
                matrix.postScale(-1f, 1f)
            }

            ExifInterface.ORIENTATION_TRANSVERSE -> {
                matrix.postRotate(270f)
                matrix.postScale(-1f, 1f)
            }

            else -> return decoded
        }
        return runCatching { Bitmap.createBitmap(decoded, 0, 0, decoded.width, decoded.height, matrix, true) }.getOrDefault(decoded)
    }
}
