package com.rosenii.player.update

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.content.FileProvider
import com.google.gson.JsonParser
import com.rosenii.player.BuildConfig
import com.rosenii.player.player.VideoBackend
import com.rosenii.player.network.fetch
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.IOException
import java.util.concurrent.TimeUnit
import kotlin.coroutines.coroutineContext

/** One published release and the APK that suits this device. */
data class UpdateRelease(
    val version: String,
    val notes: String,
    val apkName: String,
    val apkUrl: String,
    val size: Long,
)

sealed interface UpdateCheck {
    data object UpToDate : UpdateCheck
    data object NoApk : UpdateCheck
    data object Failed : UpdateCheck
    data class Available(val release: UpdateRelease) : UpdateCheck
}

/**
 * Looks up the newest GitHub release, picks the APK that matches the device's ABI (the release has one APK per ABI
 * plus a universal one, named `MPlayer-v<version>-<abi>.apk`), downloads it and hands it to the system installer.
 */
object AppUpdate {
    private const val LATEST_URL = "https://api.github.com/repos/rosenii/mplayer/releases/latest"
    private const val PREFS = "settings"
    private const val KEY_IGNORED = "update_ignored_version"
    private const val MAX_NOTES = 4000
    private const val APK_MIME = "application/vnd.android.package-archive"

    /** Set once per process so only a cold start runs the automatic check. */
    @Volatile
    var autoChecked = false

    private val client: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(30, TimeUnit.SECONDS)
            .build()
    }

    suspend fun check(): UpdateCheck = try {
        val request = Request.Builder()
            .url(LATEST_URL)
            .header("Accept", "application/vnd.github+json")
            .header("User-Agent", "MPlayer/${BuildConfig.VERSION_NAME}")
            .build()
        val body = client.newCall(request).fetch { response ->
            if (!response.isSuccessful) throw IOException("HTTP ${response.code}")
            response.body.string()
        }
        val json = JsonParser.parseString(body).asJsonObject
        val version = json.get("tag_name").asString.trim().trimStart('v', 'V')
        if (!isNewer(version, BuildConfig.VERSION_NAME)) {
            UpdateCheck.UpToDate
        } else {
            val assets = json.getAsJsonArray("assets").map { it.asJsonObject }
            fun named(suffix: String) = assets.firstOrNull { it.get("name").asString.endsWith("-$suffix.apk") }
            // The mpv build (arm64 only) updates to its own APK. Its name ends in "-mpv", so the suffixes the
            // Media3 build looks for, including in already released versions, never match it.
            val asset = if (VideoBackend.musicOnMpv) {
                named("arm64-v8a-mpv")
            } else {
                Build.SUPPORTED_ABIS.firstNotNullOfOrNull { named(it) } ?: named("universal")
            }
            if (asset == null) {
                UpdateCheck.NoApk
            } else {
                UpdateCheck.Available(
                    UpdateRelease(
                        version = version,
                        notes = cleanNotes(json.get("body")?.takeIf { !it.isJsonNull }?.asString.orEmpty()),
                        apkName = asset.get("name").asString,
                        apkUrl = asset.get("browser_download_url").asString,
                        size = asset.get("size")?.asLong ?: 0L,
                    ),
                )
            }
        }
    } catch (e: kotlin.coroutines.cancellation.CancellationException) {
        throw e
    } catch (e: Exception) {
        UpdateCheck.Failed
    }

    /** True when [candidate] ("1.2.4") is a higher version than [current] ("1.2.3"). */
    fun isNewer(candidate: String, current: String): Boolean {
        val a = Regex("\\d+").findAll(candidate).map { it.value.toLong() }.toList()
        val b = Regex("\\d+").findAll(current).map { it.value.toLong() }.toList()
        for (i in 0 until maxOf(a.size, b.size)) {
            val x = a.getOrElse(i) { 0L }
            val y = b.getOrElse(i) { 0L }
            if (x != y) return x > y
        }
        return false
    }

    /**
     * The release body is markdown (the matching CHANGELOG.md section) and is shown rendered, so it is kept as is. Only
     * noise is dropped: HTML comments, GitHub's "Full Changelog" footer and the trailing " in <pr url>" of the old
     * auto-generated notes. Long notes are cut at a line boundary.
     */
    private fun cleanNotes(raw: String): String {
        val text = raw.replace("\r\n", "\n")
            .replace(Regex("<!--.*?-->", RegexOption.DOT_MATCHES_ALL), "")
            .lineSequence()
            .filterNot { it.trim().startsWith("**Full Changelog**", ignoreCase = true) }
            .map { it.trimEnd().replace(Regex("\\s+in\\s+https?://\\S+$"), "") }
            .joinToString("\n")
            .trim()
        if (text.length <= MAX_NOTES) return text
        val cut = text.take(MAX_NOTES)
        return cut.substringBeforeLast('\n', cut).trimEnd() + "\n\u2026"
    }

    fun isIgnored(context: Context, version: String): Boolean =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY_IGNORED, null) == version

    fun ignore(context: Context, version: String) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString(KEY_IGNORED, version).apply()
    }

    /** Downloads the release's APK into the cache; [onProgress] gets (bytes done, bytes total) a few times a second. */
    suspend fun download(context: Context, release: UpdateRelease, onProgress: (Long, Long) -> Unit): File =
        withContext(Dispatchers.IO) {
            val dir = File(context.cacheDir, "update").apply { mkdirs() }
            dir.listFiles()?.forEach { it.delete() }
            val target = File(dir, release.apkName)
            val part = File(dir, release.apkName + ".part")
            val request = Request.Builder()
                .url(release.apkUrl)
                .header("User-Agent", "MPlayer/${BuildConfig.VERSION_NAME}")
                .build()
            val call = client.newCall(request)
            try {
                call.execute().use { response ->
                    if (!response.isSuccessful) throw IOException("HTTP ${response.code}")
                    val total = response.body.contentLength().takeIf { it > 0 } ?: release.size
                    var done = 0L
                    var lastReport = 0L
                    response.body.byteStream().use { input ->
                        part.outputStream().use { output ->
                            val buffer = ByteArray(64 * 1024)
                            while (true) {
                                coroutineContext.ensureActive()
                                val n = input.read(buffer)
                                if (n < 0) break
                                output.write(buffer, 0, n)
                                done += n
                                val now = System.nanoTime()
                                if (now - lastReport > 100_000_000L) {
                                    lastReport = now
                                    onProgress(done, total)
                                }
                            }
                        }
                    }
                    if (total > 0 && done != total) throw IOException("Incomplete download")
                    onProgress(done, total)
                }
                if (!part.renameTo(target)) throw IOException("Cannot save the APK")
                target
            } catch (e: Throwable) {
                call.cancel()
                part.delete()
                throw e
            }
        }

    /**
     * Opens the system installer for [apk]. Returns false when the app may not install packages yet: the settings page
     * that grants it is opened instead and the caller asks the person to try again afterwards.
     */
    fun install(context: Context, apk: File): Boolean {
        if (!context.packageManager.canRequestPackageInstalls()) {
            context.startActivity(
                Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${context.packageName}"))
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            )
            return false
        }
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.update", apk)
        context.startActivity(
            Intent(Intent.ACTION_VIEW)
                .setDataAndType(uri, APK_MIME)
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK),
        )
        return true
    }
}
