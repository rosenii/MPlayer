package com.rosenii.player.network

import android.util.Log
import android.widget.Toast
import com.rosenii.player.AppLog
import org.lsposed.hiddenapibypass.HiddenApiBypass
import java.lang.reflect.InvocationTargetException
import java.lang.reflect.Proxy

/**
 * The toasts of subscription jars, for Settings → Subscription source purifier:
 *
 * - "Block all": every toast made by a loaded spider jar is dropped.
 * - "Block ads": a toast of a jar is dropped when its text looks like an ad (the same words as the pop-ups).
 *
 * A toast is not a window of the app: it is queued in the system's notification service through the binder that
 * [Toast] keeps in its static `sService`. That binder is replaced by a proxy that forwards everything, except the
 * toast calls made while a frame of the calling stack belongs to a loaded spider jar (the call is synchronous, so
 * the stack names the caller). The app's own toasts are never touched.
 *
 * `Toast.sService` / `Toast.getService()` are `@UnsupportedAppUsage(maxTargetSdk = P)`: for an app that targets
 * anything above Android 9 the reflection lookup fails with NoSuchFieldException (and the old "reflection on
 * reflection" trick no longer works since Android 11), which is why the guard was never installed. The restriction
 * is therefore lifted for `android.widget.Toast` alone, only while the hook is put in place.
 */
object SpiderToastGuard {
    private const val TAG = "SpiderToastGuard"
    private const val MAX_ATTEMPTS = 3
    private const val EXEMPT_CLASS = "Landroid/widget/Toast;"
    private val SKIPPED = listOf("java.", "javax.", "android.", "androidx.", "dalvik.", "kotlin", "com.rosenii.", "okhttp3.", "okio.", "com.android.", "libcore.", "org.lsposed.")
    private val TOAST_CALLS = setOf("enqueueToast", "enqueueTextToast")

    @Volatile
    private var installed = false
    private var attempts = 0

    /** Puts the guard in place (once; a failed attempt is retried a few times, e.g. when a jar is loaded). */
    @Synchronized
    fun install() {
        if (installed || attempts >= MAX_ATTEMPTS) return
        attempts++
        try {
            hook()
            installed = true
            return
        } catch (first: Throwable) {
            Log.i(TAG, "Toast.sService is restricted (${first.javaClass.simpleName}), lifting the restriction for Toast")
        }
        val lifted = try {
            HiddenApiBypass.addHiddenApiExemptions(EXEMPT_CLASS)
        } catch (_: Throwable) {
            false
        }
        try {
            hook()
            installed = true
        } catch (e: Throwable) {
            Log.w(TAG, "Toasts of subscription sources cannot be intercepted on this device: ${e.javaClass.simpleName}: ${e.message}")
            runCatching { AppLog.other("Toast guard of the subscription purifier is not active", e) }
        } finally {
            // The exemption was only needed to look the members up; the rest of the app keeps the platform's policy.
            if (lifted) runCatching { HiddenApiBypass.clearHiddenApiExemptions() }
        }
    }

    private fun hook() {
        val toast = Toast::class.java
        val getService = toast.getDeclaredMethod("getService").apply { isAccessible = true }
        val field = toast.getDeclaredField("sService").apply { isAccessible = true }
        val current = field.get(null)
        if (current != null && Proxy.isProxyClass(current.javaClass)) return
        val real = current ?: getService.invoke(null) ?: error("no notification service")
        val service = Class.forName("android.app.INotificationManager")
        // The interface comes from the boot class path (its class loader is null): the proxy is defined in the app's.
        val loader = service.classLoader ?: SpiderToastGuard::class.java.classLoader
        val proxy = Proxy.newProxyInstance(loader, arrayOf(service)) { _, method, args ->
            if (method.name in TOAST_CALLS && shouldDrop(method.name, args)) {
                null
            } else {
                try {
                    method.invoke(real, *(args ?: emptyArray()))
                } catch (e: InvocationTargetException) {
                    throw e.targetException
                }
            }
        }
        field.set(null, proxy)
    }

    private fun shouldDrop(call: String, args: Array<Any?>?): Boolean {
        val mode = SpiderPopupGuard.mode
        if (mode == SpiderPopupGuard.MODE_ALLOW) return false
        if (!fromSpider()) return false
        // A text toast carries its text (after the package name); a custom-view toast does not, so only "block all" drops it.
        val text = if (call == "enqueueTextToast") args?.drop(1)?.firstOrNull { it is CharSequence } as? CharSequence else null
        val drop = mode == SpiderPopupGuard.MODE_BLOCK || (text != null && SpiderPopupGuard.isAdText(text))
        if (drop) runCatching { AppLog.other("Blocked a toast of a subscription source", text?.toString().orEmpty()) }
        return drop
    }

    private fun fromSpider(): Boolean {
        if (!SpiderRuntime.hasLoaded()) return false
        for (frame in Throwable().stackTrace) {
            val name = frame.className
            if (SKIPPED.any { name.startsWith(it) }) continue
            if (SpiderRuntime.isSpiderClass(name)) return true
        }
        return false
    }
}
