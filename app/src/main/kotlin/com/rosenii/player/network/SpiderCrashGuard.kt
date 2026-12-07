package com.rosenii.player.network

import android.os.Handler
import android.os.Looper
import android.util.Log

/**
 * Spider jars run in the app's process, so an exception thrown by jar code on a thread or a posted
 * runnable of its own (a dialog it fails to show, a class its host did not provide) would close the whole app.
 * Exceptions whose stack contains jar code are logged and dropped; every other crash is left alone.
 */
object SpiderCrashGuard {
    private const val TAG = "SpiderCrashGuard"
    private val SKIPPED = listOf("java.", "javax.", "android.", "androidx.", "dalvik.", "kotlin", "com.rosenii.", "okhttp3.", "okio.")

    fun install() {
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, error ->
            if (thread !== Looper.getMainLooper().thread && fromSpider(error)) {
                Log.w(TAG, "A spider thread failed: ${error.javaClass.simpleName}", error)
                com.rosenii.player.CrashLog.event("A spider thread failed (swallowed)", error)
            } else {
                previous?.uncaughtException(thread, error)
            }
        }
        // Main thread: keep dispatching after a jar's runnable threw, rethrow anything that is not from a jar.
        Handler(Looper.getMainLooper()).post {
            while (true) {
                try {
                    Looper.loop()
                    break
                } catch (e: Throwable) {
                    if (!fromSpider(e)) throw e
                    Log.w(TAG, "A spider callback on the main thread failed: ${e.javaClass.simpleName}", e)
                    com.rosenii.player.CrashLog.event("A spider callback on the main thread failed (swallowed)", e)
                }
            }
        }
    }

    private fun fromSpider(error: Throwable): Boolean {
        var current: Throwable? = error
        var depth = 0
        while (current != null && depth < 8) {
            for (frame in current.stackTrace) {
                val name = frame.className
                if (SKIPPED.any { name.startsWith(it) }) continue
                if (SpiderRuntime.isSpiderClass(name)) return true
            }
            current = current.cause
            depth++
        }
        return false
    }
}
