package com.rosenii.player

import android.content.Context
import android.os.Handler
import android.os.Looper
import com.rosenii.player.network.ConfigNetwork
import com.rosenii.player.network.CustomDns
import com.rosenii.player.network.MusicPluginEngine
import com.rosenii.player.network.SpiderPopupGuard
import com.rosenii.player.network.SpiderToastGuard
import com.rosenii.player.network.SubscriptionStore
import java.io.File

/**
 * Everything the app can do without before its first screen is on display: the settings of the network layer, the
 * guards against the pop-ups and toasts of subscription jars (a jar is only loaded once the user opens a site), the
 * plugin cache folder. None of it runs in [PlayerApplication.onCreate] any more, where it delayed the cold start;
 * it runs once, on a background thread, right after the first frame ([runAfterFirstFrame], called by MainActivity),
 * or when the playback service is created without an activity, or at the latest [FALLBACK_DELAY_MS] after the
 * process started.
 */
object StartupTasks {
    private const val FALLBACK_DELAY_MS = 4_000L

    @Volatile
    private var started = false

    /** Called by [PlayerApplication]: makes sure the tasks run even when no activity ever draws a frame. */
    fun scheduleFallback(context: Context) {
        val app = context.applicationContext
        Handler(Looper.getMainLooper()).postDelayed({ runAfterFirstFrame(app) }, FALLBACK_DELAY_MS)
    }

    /** Starts the deferred work (once, whoever asks first). Cheap to call from the main thread. */
    fun runAfterFirstFrame(context: Context, delayMs: Long = 0L) {
        if (started) return
        synchronized(this) {
            if (started) return
            started = true
        }
        val app = context.applicationContext
        Thread({
            // Started by the activity: the first screen is still settling, so the network layer's set-up waits a
            // moment (nothing requests anything yet; the site checks wait longer). A playback service started alone
            // passes no delay: its first stream may need the DNS choice.
            if (delayMs > 0) runCatching { Thread.sleep(delayMs) }
            // Order matters little; the DNS choice and the subscriptions' rules come first as they affect requests.
            runCatching { CustomDns.init(app) }
            runCatching { MusicPluginEngine.cacheDir = File(app.cacheDir, "music-plugins").apply { mkdirs() } }
            runCatching { ConfigNetwork.apply(SubscriptionStore(app).load()) }
            runCatching { SpiderPopupGuard.init(app) }
            runCatching { SpiderToastGuard.install() }
        }, "startup-deferred").apply { priority = Thread.MIN_PRIORITY }.start()
    }
}
