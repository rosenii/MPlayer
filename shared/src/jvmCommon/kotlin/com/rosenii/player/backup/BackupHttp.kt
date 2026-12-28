package com.rosenii.player.backup

import com.rosenii.player.network.HttpClients
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody

/** [BackupPlatform.http] for Android and Windows. */
suspend fun okHttpBackupRequest(
    method: String,
    url: String,
    headers: Map<String, String>,
    body: String?,
): BackupHttpResponse = withContext(Dispatchers.IO) {
    val request = Request.Builder().url(url)
        .apply { headers.forEach { (name, value) -> header(name, value) } }
        // Bytes, so OkHttp keeps the Content-Type exactly as given.
        .method(method, body?.encodeToByteArray()?.toRequestBody())
        .build()
    HttpClients.forPin("").newCall(request).execute().use { BackupHttpResponse(it.code, it.body?.string()) }
}
