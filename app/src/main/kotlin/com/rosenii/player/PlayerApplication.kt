package com.rosenii.player

import android.app.Activity
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.util.Log
import com.rosenii.player.network.SpiderCrashGuard
import com.rosenii.player.network.SpiderPopupGuard
import com.rosenii.player.ui.AppGlass
import com.rosenii.player.ui.load
import java.lang.ref.WeakReference
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/**
 * TVBox spider jars find the activity for their dialogs (login QR codes, settings) by listening to the
 * activity lifecycle, starting from their `Init.init(context)`. A jar is loaded long after the activity was
 * created, so it would never see it and its dialog code would fail. A callback registered by a jar is
 * therefore brought up to date with the activities that already exist.
 */
class PlayerApplication : SpiderAwareApplication() {
    private class Tracked(val activity: WeakReference<Activity>, var started: Boolean = false, var resumed: Boolean = false)

    private val tracked = ArrayList<Tracked>()
    private val mainHandler = Handler(Looper.getMainLooper())

    override fun onCreate() {
        super.onCreate()
        // A staged restore is written before anything reads (and could write back) the old data.
        com.rosenii.player.backup.BackupManager.applyPending(com.rosenii.player.backup.AndroidBackupStorage(this))
        // Start loading all preference files first; the other startup work below only creates threads/objects and
        // must not read settings synchronously (AppGlass and the log switch are loaded after the first frame).
        preloadPreferences()
        com.rosenii.player.ui.ArtworkStores.disk = object : com.rosenii.player.ui.ArtworkStore {
            private val cache = com.rosenii.player.network.EmbyCache

            override suspend fun read(url: String): ByteArray? = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                cache.init(this@PlayerApplication)
                cache.readImage(url)
            }

            override suspend fun write(url: String, bytes: ByteArray) = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                cache.init(this@PlayerApplication)
                cache.writeImage(url, bytes)
            }
        }
        // `super`: the app's own tracker must not be replayed to itself.
        super.registerActivityLifecycleCallbacks(tracker)
        CrashLog.install(this)
        SpiderCrashGuard.install()
        com.rosenii.player.network.SearchSongs.attach(this)
        com.rosenii.player.network.MusicCatalog.api = com.rosenii.player.network.AndroidMusicCatalogApi
        // The private space hides its items from every list, so its index is needed by the first screen.
        com.rosenii.player.library.PrivateSpaceWarmup.prewarm(this)
        // The first screen reads these from the main thread: the favorites are parsed, and the preferences files
        // that it opens are loaded from disk, in the background meanwhile.
        com.rosenii.player.library.FavoritesWarmup.prewarm(this)
        com.rosenii.player.library.PlaybackHistoryWarmup.prewarm(this)
        // Everything else (DNS choice, subscription rules, spider guards, plugin cache folder) waits for the first frame.
        StartupTasks.scheduleFallback(this)
    }

    /**
     * `getSharedPreferences` loads a file on its own thread but the first `getString` waits for it, so a main-thread
     * read right after launch pays the disk and XML cost. Asking for the files now overlaps that with the rest of
     * the start-up; the framework hands the same loaded instance to whoever asks later.
     */
    private fun preloadPreferences() {
        Thread({
            for (name in PRELOADED_PREFS) runCatching { getSharedPreferences(name, MODE_PRIVATE) }
        }, "prefs-preload").apply { isDaemon = true }.start()
    }

    // A jar's callback is registered through this wrapper, so one that throws (a dialog it cannot show, a class
    // its host did not provide) fails alone: left to propagate, the exception would abort the framework's own
    // lifecycle dispatch of the activity half way (and SpiderCrashGuard would then swallow it, leaving the
    // activity in an inconsistent state that crashes the app a moment later).
    private val wrapped = java.util.IdentityHashMap<ActivityLifecycleCallbacks, ActivityLifecycleCallbacks>()

    override fun registerActivityLifecycleCallbacks(callback: ActivityLifecycleCallbacks) {
        // Only callbacks defined by a loaded jar (another class loader than the app's) are guarded and caught up.
        if (callback.javaClass.classLoader === PlayerApplication::class.java.classLoader) {
            super.registerActivityLifecycleCallbacks(callback)
            return
        }
        val safe = synchronized(wrapped) { wrapped.getOrPut(callback) { SafeCallbacks(callback) } }
        super.registerActivityLifecycleCallbacks(safe)
        replay(safe)
    }

    /**
     * Brings the jars' lifecycle callbacks up to date with the activity that is on screen. A spider that is about to
     * show a dialog asks its own record for the activity; one that lost it (the activity was recreated, a callback
     * failed) would answer that its host cannot show dialogs.
     */
    fun refreshSpiderActivity() {
        val callbacks = synchronized(wrapped) { wrapped.values.toList() }
        for (callback in callbacks) replay(callback, onlyResumed = true)
    }

    override fun unregisterActivityLifecycleCallbacks(callback: ActivityLifecycleCallbacks) {
        val safe = synchronized(wrapped) { wrapped.remove(callback) }
        super.unregisterActivityLifecycleCallbacks(safe ?: callback)
    }

    private class SafeCallbacks(private val inner: ActivityLifecycleCallbacks) : ActivityLifecycleCallbacks {
        // "Block all" (Settings → Subscription source pop-ups): the jars never learn about an activity, so they cannot
        // show a dialog on it.
        private inline fun withActivity(block: () -> Unit) {
            if (SpiderPopupGuard.mode != SpiderPopupGuard.MODE_BLOCK) guarded(block)
        }

        private inline fun guarded(block: () -> Unit) {
            try {
                block()
            } catch (e: Throwable) {
                Log.w("SpiderCallbacks", "A spider lifecycle callback failed: ${e.javaClass.simpleName}", e)
                CrashLog.event("A spider lifecycle callback failed", e)
            }
        }

        override fun onActivityCreated(activity: Activity, savedInstanceState: Bundle?) =
            withActivity { inner.onActivityCreated(activity, savedInstanceState) }

        override fun onActivityStarted(activity: Activity) = withActivity { inner.onActivityStarted(activity) }
        override fun onActivityResumed(activity: Activity) = withActivity { inner.onActivityResumed(activity) }
        override fun onActivityPaused(activity: Activity) = guarded { inner.onActivityPaused(activity) }
        override fun onActivityStopped(activity: Activity) = guarded { inner.onActivityStopped(activity) }
        override fun onActivitySaveInstanceState(activity: Activity, outState: Bundle) =
            guarded { inner.onActivitySaveInstanceState(activity, outState) }

        override fun onActivityDestroyed(activity: Activity) = guarded { inner.onActivityDestroyed(activity) }
    }

    private fun replay(callback: ActivityLifecycleCallbacks, onlyResumed: Boolean = false) {
        if (SpiderPopupGuard.mode == SpiderPopupGuard.MODE_BLOCK) return
        val work = Runnable {
            val snapshot = synchronized(tracked) {
                tracked.filter { !onlyResumed || it.resumed }.mapNotNull { t -> t.activity.get()?.let { Triple(it, t.started, t.resumed) } }
            }
            for ((activity, started, resumed) in snapshot) {
                try {
                    callback.onActivityCreated(activity, null)
                    if (started) callback.onActivityStarted(activity)
                    if (resumed) callback.onActivityResumed(activity)
                } catch (_: Throwable) {
                    // A jar's own callback failing must not break loading it.
                }
            }
        }
        if (Looper.myLooper() === Looper.getMainLooper()) {
            work.run()
        } else {
            val done = CountDownLatch(1)
            mainHandler.post {
                try {
                    work.run()
                } finally {
                    done.countDown()
                }
            }
            done.await(2, TimeUnit.SECONDS)
        }
    }

    private fun update(activity: Activity, change: (Tracked) -> Unit) {
        synchronized(tracked) { tracked.firstOrNull { it.activity.get() === activity }?.let(change) }
    }

    private val tracker = object : ActivityLifecycleCallbacks {
        override fun onActivityCreated(activity: Activity, savedInstanceState: Bundle?) {
            synchronized(tracked) { tracked.add(Tracked(WeakReference(activity))) }
        }

        override fun onActivityStarted(activity: Activity) = update(activity) { it.started = true }
        override fun onActivityResumed(activity: Activity) = update(activity) { it.resumed = true }
        override fun onActivityPaused(activity: Activity) = update(activity) { it.resumed = false }
        override fun onActivityStopped(activity: Activity) = update(activity) { it.started = false }
        override fun onActivitySaveInstanceState(activity: Activity, outState: Bundle) {}

        override fun onActivityDestroyed(activity: Activity) {
            synchronized(tracked) { tracked.removeAll { it.activity.get().let { a -> a == null || a === activity } } }
        }
    }

    private companion object {
        /** Files the first screen reads: settings, favorites, history, music site binding, network sources / subscriptions. */
        val PRELOADED_PREFS = listOf(
            "settings",
            "favorites",
            "playback_history",
            "listen_stats",
            "music_binding",
            "network_sources",
            "network_subscriptions",
            "network_subscription_view",
        )
    }
}
