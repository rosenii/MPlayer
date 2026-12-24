package com.rosenii.player

import android.app.AlertDialog
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.OpenableColumns
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import com.rosenii.player.ui.AndroidMediaArtworkLoader
import com.rosenii.player.ui.AndroidMediaImageLoader
import com.rosenii.player.ui.AndroidScrubThumbnailSource
import com.rosenii.player.ui.AndroidMediaVideoTagLoader
import com.rosenii.player.ui.AudioQualityBadge
import com.rosenii.player.ui.AndroidFavoriteArtwork
import com.rosenii.player.ui.LocalMediaArtworkLoader
import com.rosenii.player.ui.LocalMediaImageLoader
import com.rosenii.player.ui.LocalMusicCache
import com.rosenii.player.ui.LocalVideoDownloads
import com.rosenii.player.ui.LocalScrubThumbnailSource
import com.rosenii.player.ui.AndroidRemoteImageLoader
import com.rosenii.player.ui.LocalRemoteImageLoader
import com.rosenii.player.ui.LocalMediaQualityBadge
import com.rosenii.player.ui.LocalMediaVideoTagLoader
import com.rosenii.player.ui.pages.LocalFavoriteArtwork
import com.rosenii.player.ui.pages.AndroidMusicCache
import com.rosenii.player.ui.pages.AndroidVideoDownloads
import com.rosenii.player.ui.MPlayerApp
import com.rosenii.player.ui.AppGlass
import com.rosenii.player.ui.load

class MainActivity : ComponentActivity() {
    /** Bumped every time the media notification asks to open the player; the UI reacts to each change. */
    private var openPlayerRequest by mutableIntStateOf(0)

    /** A file or address another app opened / shared with this one; each one is a new object, so each is acted on once. */
    private var externalOpen by mutableStateOf<ExternalOpen?>(null)

    override fun attachBaseContext(newBase: Context) {
        super.attachBaseContext(AppLocale.wrap(newBase))
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        val createdAt = sinceProcessStart()
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            // Let the glass navigation bar float over the gesture area.
            window.isNavigationBarContrastEnforced = false
        }
        // A cold start from the notification (the activity was gone, the service kept playing).
        // The same intent is redelivered after a recreation, so it is only honoured on a fresh start.
        if (savedInstanceState == null) handleIntent(intent)
        setContent {
            val artworkLoader = remember { AndroidMediaArtworkLoader(applicationContext) }
            val videoTagLoader = remember { AndroidMediaVideoTagLoader(applicationContext) }
            val scrubThumbnails = remember { AndroidScrubThumbnailSource(applicationContext) }
            val remoteImages = remember { AndroidRemoteImageLoader(applicationContext) }
            val mediaImages = remember { AndroidMediaImageLoader(applicationContext) }
            val videoDownloads = remember { AndroidVideoDownloads(applicationContext) }
            val musicCache = remember { AndroidMusicCache(applicationContext) }
            CompositionLocalProvider(
                LocalMediaArtworkLoader provides artworkLoader,
                LocalMediaVideoTagLoader provides videoTagLoader,
                LocalScrubThumbnailSource provides scrubThumbnails,
                LocalRemoteImageLoader provides remoteImages,
                LocalMediaImageLoader provides mediaImages,
                LocalVideoDownloads provides videoDownloads,
                LocalMusicCache provides musicCache,
                LocalFavoriteArtwork provides AndroidFavoriteArtwork,
                LocalMediaQualityBadge provides { entry, onClick, modifier ->
                    AudioQualityBadge(entry, onClick, modifier)
                },
            ) {
                MPlayerApp(openPlayerRequest = openPlayerRequest, externalOpen = externalOpen)
            }
        }
        // The deferred start-up work (see StartupTasks) begins once the first frame is on screen.
        val decor = window.decorView
        decor.viewTreeObserver.addOnPreDrawListener(object : android.view.ViewTreeObserver.OnPreDrawListener {
            override fun onPreDraw(): Boolean {
                decor.viewTreeObserver.removeOnPreDrawListener(this)
                decor.post {
                    // Loaded after the first frame: reading these prefs on the main thread before composition
                    // made the cold start wait for disk + XML parsing.
                    runCatching { AppGlass.load(applicationContext) }
                    runCatching { AppLog.loadEnabled() }
                    if (savedInstanceState == null) {
                        logColdStart(createdAt)
                        showLastCrash()
                    }
                }
                decor.post { StartupTasks.runAfterFirstFrame(applicationContext, delayMs = 1_500L) }
                return true
            }
        })
    }

    private fun sinceProcessStart(): Long =
        android.os.SystemClock.elapsedRealtime() - android.os.Process.getStartElapsedRealtime()

    /** Into Settings → Debug, once per process, so a slow start can be told apart: before or after onCreate. */
    private fun logColdStart(createdAt: Long) {
        // A process that was already running (the playback service) says nothing about a cold start.
        if (coldStartLogged || createdAt > 10_000L) return
        coldStartLogged = true
        AppLog.other("冷启动: 首帧 ${sinceProcessStart()}ms", "Activity onCreate 开始: ${createdAt}ms (从进程启动算起)")
    }

    /** The previous run ended in a crash: its stack trace is offered for copying (to be sent along with a bug report). */
    private fun showLastCrash() {
        val text = CrashLog.takeLastCrash(this) ?: return
        window.decorView.post {
            if (isFinishing || isDestroyed) return@post
            AlertDialog.Builder(this)
                .setTitle("上次运行异常退出")
                .setMessage(text.take(2_500))
                .setPositiveButton("复制日志") { _, _ ->
                    (getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager)
                        ?.setPrimaryClip(ClipData.newPlainText("crash", text))
                }
                .setNegativeButton("关闭", null)
                .show()
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleIntent(intent)
    }

    private fun handleIntent(intent: Intent?) {
        when (intent?.action) {
            ACTION_OPEN_PLAYER -> openPlayerRequest++
            Intent.ACTION_VIEW, Intent.ACTION_SEND, Intent.ACTION_SEND_MULTIPLE -> externalOpen = externalOf(intent)
        }
    }

    /** What "Open with" (VIEW) or the share menu (SEND, SEND_MULTIPLE) handed over; null when there is nothing playable. */
    private fun externalOf(intent: Intent): ExternalOpen? {
        val uris: List<Uri> = when (intent.action) {
            Intent.ACTION_VIEW -> listOfNotNull(intent.data)
            Intent.ACTION_SEND -> listOfNotNull(
                streamOf(intent)
                    ?: intent.getStringExtra(Intent.EXTRA_TEXT)?.trim()?.takeIf { it.startsWith("http", true) }?.let(Uri::parse),
            )
            else -> multipleOf(intent)
        }
        if (uris.isEmpty()) return null
        val items = uris.distinct().map { ExternalItem(it.toString(), titleOf(it), mimeOf(it)) }
        return ExternalOpen(items)
    }

    private fun mimeOf(uri: Uri): String? =
        runCatching { contentResolver.getType(uri) }.getOrNull()

    @Suppress("DEPRECATION")
    private fun streamOf(intent: Intent): Uri? =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            intent.getParcelableExtra(Intent.EXTRA_STREAM, Uri::class.java)
        } else {
            intent.getParcelableExtra(Intent.EXTRA_STREAM) as? Uri
        }

    @Suppress("DEPRECATION")
    private fun multipleOf(intent: Intent): List<Uri> =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            intent.getParcelableArrayListExtra(Intent.EXTRA_STREAM, Uri::class.java).orEmpty()
        } else {
            intent.getParcelableArrayListExtra<android.os.Parcelable>(Intent.EXTRA_STREAM).orEmpty().filterIsInstance<Uri>()
        }

    /** The file name the sender gave a content address, else the last path segment; null when neither is known. */
    private fun titleOf(uri: Uri): String? {
        if (uri.scheme == "content") {
            runCatching {
                contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
                    if (c.moveToFirst()) c.getString(0)?.takeIf { it.isNotBlank() }?.let { return it.substringBeforeLast('.') }
                }
            }
        }
        return uri.lastPathSegment?.substringAfterLast('/')?.substringBeforeLast('.')?.takeIf { it.isNotBlank() }
    }

    companion object {
        private var coldStartLogged = false

        /** Set on the media session's content intent: open the player page on whatever is playing. */
        const val ACTION_OPEN_PLAYER = "com.rosenii.player.action.OPEN_PLAYER"
    }
}
