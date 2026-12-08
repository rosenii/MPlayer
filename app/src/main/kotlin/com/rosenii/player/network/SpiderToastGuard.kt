package com.rosenii.player.network

import android.util.Log
import android.widget.Toast
import java.lang.reflect.InvocationTargetException
import java.lang.reflect.Method
import java.lang.reflect.Proxy

/**
 * "Block all" of Settings → Subscription source purifier also stops the toasts of subscription jars.
 *
 * A toast is not a window of the app: it is queued in the system's notification service through the binder that
 * [Toast] keeps in its static `sService`. That binder is replaced by a proxy that forwards everything, except the
 * toast calls made while a frame of the calling stack belongs to a loaded spider jar (the call is synchronous, so
 * the stack names the caller). The app's own toasts are never touched. If the platform does not let the field be
 * replaced, nothing changes and the guard simply is not active.
 */
object SpiderToastGuard {
    private const val TAG = "SpiderToastGuard"
    private val SKIPPED = listOf("java.", "javax.", "android.", "androidx.", "dalvik.", "kotlin", "com.rosenii.", "okhttp3.", "okio.", "com.android.", "libcore.")
    private val TOAST_CALLS = setOf("enqueueToast", "enqueueTextToast")

    @Volatile
    private var installed = false

    @Synchronized
    fun install() {
        if (installed) return
        try {
            hook()
        } catch (first: Throwable) {
            try {
                exemptHiddenApis()
                hook()
            } catch (e: Throwable) {
                Log.w(TAG, "Toasts of subscription sources cannot be intercepted on this device: ${e.javaClass.simpleName}")
                return
            }
        }
        installed = true
    }

    private fun hook() {
        val toast = Toast::class.java
        val getService = toast.getDeclaredMethod("getService").apply { isAccessible = true }
        val real = getService.invoke(null) ?: error("no notification service")
        val field = toast.getDeclaredField("sService").apply { isAccessible = true }
        val current = field.get(null)
        if (current != null && Proxy.isProxyClass(current.javaClass)) return
        val service = Class.forName("android.app.INotificationManager")
        val proxy = Proxy.newProxyInstance(service.classLoader, arrayOf(service)) { _, method, args ->
            if (method.name in TOAST_CALLS && SpiderPopupGuard.mode == SpiderPopupGuard.MODE_BLOCK && fromSpider()) {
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

    private fun fromSpider(): Boolean {
        if (!SpiderRuntime.hasLoaded()) return false
        for (frame in Throwable().stackTrace) {
            val name = frame.className
            if (SKIPPED.any { name.startsWith(it) }) continue
            if (SpiderRuntime.isSpiderClass(name)) return true
        }
        return false
    }

    /** Lifts the hidden-API restriction through reflection on reflection (works where the platform has not closed it). */
    private fun exemptHiddenApis() {
        val classClass = Class::class.java
        val forName = classClass.getDeclaredMethod("forName", String::class.java)
        val getDeclaredMethod = classClass.getDeclaredMethod("getDeclaredMethod", String::class.java, arrayOfNulls<Class<*>>(0).javaClass)
        val vmRuntime = forName.invoke(null, "dalvik.system.VMRuntime") as Class<*>
        val getRuntime = getDeclaredMethod.invoke(vmRuntime, "getRuntime", arrayOfNulls<Class<*>>(0)) as Method
        val setExemptions = getDeclaredMethod.invoke(
            vmRuntime, "setHiddenApiExemptions", arrayOf<Class<*>>(Array<String>::class.java),
        ) as Method
        setExemptions.invoke(getRuntime.invoke(null), arrayOf("L") as Any)
    }
}
