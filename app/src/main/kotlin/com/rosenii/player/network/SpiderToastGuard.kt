package com.rosenii.player.network

import android.util.Log
import android.widget.Toast
import com.rosenii.player.AppLog
import org.lsposed.hiddenapibypass.HiddenApiBypass
import java.lang.reflect.InvocationTargetException
import java.lang.reflect.Method
import java.lang.reflect.Proxy

/**
 * The toasts of subscription jars, for Settings -> Subscription source purifier:
 *
 * - "Block all": every toast made by a loaded spider jar is dropped.
 * - "Block ads": a toast of a jar is dropped when its text looks like an ad (the same words as the pop-ups).
 *
 * A toast is not a window of the app: it is queued in the system's notification service through the binder that
 * [Toast] keeps in its static `sService`. That binder is replaced by a proxy that forwards everything, except the
 * toast calls made while a frame of the calling stack belongs to code of a spider jar (the call is synchronous, so
 * the stack names the caller). The app's own toasts are never touched.
 *
 * Two things made this fail before:
 * - `Toast.sService` / `Toast.getService()` are `@UnsupportedAppUsage(maxTargetSdk = P)`: for an app that targets
 *   anything above Android 9 the reflection lookup fails, so the restriction is lifted for `android.widget.Toast`
 *   alone, only while the hook is put in place.
 * - From Android 15 `enqueueToast` / `enqueueTextToast` return a boolean: a dropped call has to answer `false`
 *   (answering null makes the proxy throw a NullPointerException into the jar instead).
 *
 * Should the hook still not be possible on some device, [muteOpPackageName] (used by SpiderAwareApplication) is a
 * second line for "block all": a toast made with this Application as its context is queued without a package name,
 * which the system drops.
 */
object SpiderToastGuard {
    private const val TAG = "SpiderToastGuard"
    private const val MAX_ATTEMPTS = 3
    private const val EXEMPT_CLASS = "Landroid/widget/Toast;"

    /** Frames that are the platform's or the app's, never a jar's (a jar's own class loader is tested separately). */
    private val SKIPPED = listOf(
        "java.", "javax.", "jdk.", "sun.", "android.", "androidx.", "dalvik.", "kotlin", "com.rosenii.", "okhttp3.", "okio.",
        "com.android.", "com.google.", "org.chromium.", "libcore.", "org.lsposed.", "\$Proxy",
    )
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
            note("Toast guard of the subscription purifier is active")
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
            note("Toast guard of the subscription purifier is active (restriction lifted: $lifted)")
        } catch (e: Throwable) {
            Log.w(TAG, "Toasts of subscription sources cannot be intercepted on this device: ${e.javaClass.simpleName}: ${e.message}")
            runCatching { AppLog.other("Toast guard of the subscription purifier is not active (restriction lifted: $lifted)", e) }
        } finally {
            // The exemption was only needed to look the members up; the rest of the app keeps the platform's policy.
            if (lifted) runCatching { HiddenApiBypass.clearHiddenApiExemptions() }
        }
    }

    private fun note(text: String) {
        Log.i(TAG, text)
        runCatching { AppLog.other(text) }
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
                answerFor(method)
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

    /** What a dropped toast call answers: `false` for the boolean of Android 15+ ("not enqueued"), nothing for the older void. */
    private fun answerFor(method: Method): Any? = when (method.returnType) {
        Boolean::class.javaPrimitiveType -> false
        Int::class.javaPrimitiveType -> 0
        Long::class.javaPrimitiveType -> 0L
        else -> null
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

    /**
     * True when this call runs below code of a spider jar: a class of one of the loaded jars, or a class that the
     * app's own loader cannot see at all (code a jar loaded by itself, e.g. a second dex).
     */
    private fun fromSpider(): Boolean {
        if (!SpiderRuntime.hasLoaded()) return false
        val appLoader = SpiderToastGuard::class.java.classLoader
        for (frame in Throwable().stackTrace) {
            val name = frame.className
            if (SKIPPED.any { name.startsWith(it) }) continue
            if (SpiderRuntime.isSpiderClass(name)) return true
            if (!visibleFromApp(name, appLoader)) return true
        }
        return false
    }

    private fun visibleFromApp(name: String, loader: ClassLoader?): Boolean = try {
        Class.forName(name, false, loader)
        true
    } catch (_: ClassNotFoundException) {
        // Runtime-generated names (hidden lambda classes) are not found by name either.
        name.contains("/") || name.contains("\$\$Lambda")
    } catch (_: Throwable) {
        true
    }

    /**
     * For SpiderAwareApplication.getOpPackageName(): true only while a toast made by a jar asks its context for the
     * package name in "block all" mode, so that the toast is queued without one and the system drops it.
     */
    @JvmStatic
    fun muteOpPackageName(): Boolean {
        if (SpiderPopupGuard.mode != SpiderPopupGuard.MODE_BLOCK || !SpiderRuntime.hasLoaded()) return false
        val stack = Throwable().stackTrace
        val inToast = (0 until minOf(stack.size, 5)).any { stack[it].className == "android.widget.Toast" }
        return inToast && fromSpider()
    }
}
