package com.rosenii.player

import android.app.Activity
import android.app.Application
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import com.rosenii.player.network.SpiderCrashGuard
import java.lang.ref.WeakReference
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/**
 * TVBox spider jars find the activity for their dialogs (login QR codes, settings) by listening to the
 * activity lifecycle, starting from their `Init.init(context)`. A jar is loaded long after the activity was
 * created, so it would never see it and its dialog code would fail. A callback registered by a jar is
 * therefore brought up to date with the activities that already exist.
 */
class PlayerApplication : Application() {
    private class Tracked(val activity: WeakReference<Activity>, var started: Boolean = false, var resumed: Boolean = false)

    private val tracked = ArrayList<Tracked>()
    private val mainHandler = Handler(Looper.getMainLooper())

    override fun onCreate() {
        super.onCreate()
        // `super`: the app's own tracker must not be replayed to itself.
        super.registerActivityLifecycleCallbacks(tracker)
        SpiderCrashGuard.install()
    }

    override fun registerActivityLifecycleCallbacks(callback: ActivityLifecycleCallbacks) {
        super.registerActivityLifecycleCallbacks(callback)
        // Only callbacks defined by a loaded jar (another class loader than the app's) are caught up.
        if (callback.javaClass.classLoader !== PlayerApplication::class.java.classLoader) replay(callback)
    }

    private fun replay(callback: ActivityLifecycleCallbacks) {
        val work = Runnable {
            val snapshot = synchronized(tracked) {
                tracked.mapNotNull { t -> t.activity.get()?.let { Triple(it, t.started, t.resumed) } }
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
}
