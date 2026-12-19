package com.rosenii.player.network

import android.app.Activity
import android.content.Context
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.view.inspector.WindowInspector
import android.widget.TextView

/**
 * Pop-ups of subscription sources. A TVBox spider jar runs in this process and is handed the activity (login QR
 * codes need it), so it can also put up its own ads: dialogs with mini-program QR codes, "activate" prompts,
 * full-screen banners with a countdown. Settings → Subscription source pop-ups picks what happens:
 *
 * - [MODE_ALLOW]: nothing is touched.
 * - [MODE_SMART]: while a jar is loaded, windows (and views added to the activity) that are not the app's own and
 *   whose text looks like an ad are removed; login prompts of the jars stay.
 * - [MODE_BLOCK]: as smart, and jars are not given the activity at all (see PlayerApplication), so they cannot
 *   show any dialog, login ones included.
 */
object SpiderPopupGuard {
    const val PREF_MODE = "spider_popup_mode"
    const val MODE_ALLOW = 0
    const val MODE_SMART = 1
    const val MODE_BLOCK = 2

    private const val TICK_MS = 300L

    /** Words that make a window an ad. Login prompts (scan to sign in, ...) deliberately do not match. */
    private val AD_WORDS = listOf(
        "小程序", "公众号", "微信搜索", "激活", "卡密", "广告", "赞助", "抢购", "优惠", "红包", "福利", "礼包",
        "电影票", "点击查看详情", "按任意键继续", "加群", "入群", "免费领", "点击领取", "立即领取",
        "软件小哥哥", "淘软件", "淘应用", "下载APP", "推广",
    )

    @Volatile
    var mode: Int = MODE_SMART
        private set

    private val handler = Handler(Looper.getMainLooper())
    private var running = false

    private fun prefs(context: Context) =
        context.applicationContext.getSharedPreferences("settings", Context.MODE_PRIVATE)

    fun init(context: Context) {
        mode = prefs(context).getInt(PREF_MODE, MODE_SMART).coerceIn(MODE_ALLOW, MODE_BLOCK)
    }

    /** Saves and applies [newMode] at once. */
    fun setMode(context: Context, newMode: Int) {
        val previous = mode
        mode = newMode.coerceIn(MODE_ALLOW, MODE_BLOCK)
        prefs(context).edit().putInt(PREF_MODE, mode).apply()
        if (previous == MODE_BLOCK && mode != MODE_BLOCK) {
            // The jars were kept away from the activity: bring them up to date with it again.
            (context.applicationContext as? com.rosenii.player.PlayerApplication)?.refreshSpiderActivity()
        }
        ensureRunning()
    }

    /** Starts the periodic sweep (it stops by itself when no jar is loaded or the mode is "allow"). */
    fun ensureRunning() {
        if (mode == MODE_ALLOW) return
        handler.post {
            if (!running) {
                running = true
                handler.post(tick)
            }
        }
    }

    private val tick = object : Runnable {
        override fun run() {
            if (mode == MODE_ALLOW || !SpiderRuntime.hasLoaded()) {
                running = false
                return
            }
            try {
                sweep()
            } catch (_: Throwable) {
                // Best effort: a failing sweep must never affect the app.
            }
            handler.postDelayed(this, TICK_MS)
        }
    }

    private fun sweep() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return
        for (root in WindowInspector.getGlobalWindowViews()) {
            if (root.context is Activity) {
                // The activity's own window: only views a jar added next to the app's Compose content.
                val content = root.findViewById<ViewGroup>(android.R.id.content) ?: continue
                for (i in content.childCount - 1 downTo 0) {
                    val child = content.getChildAt(i)
                    if (!isComposeHost(child) && isAd(child)) content.removeView(child)
                }
            } else if (isAd(root)) {
                remove(root)
            }
        }
    }

    /** True when [text] contains one of the ad words (used for the toasts of jars in "block ads" mode). */
    fun isAdText(text: CharSequence): Boolean {
        val value = text.toString()
        return value.isNotEmpty() && AD_WORDS.any { value.contains(it, ignoreCase = true) }
    }

    private fun isComposeHost(view: View) = view.javaClass.name.startsWith("androidx.compose.")

    /** A dialog / popup window of a jar: taken off the screen. Its owner may still dismiss it later (that is swallowed). */
    private fun remove(root: View) {
        val manager = root.context.getSystemService(Context.WINDOW_SERVICE) as? WindowManager
        try {
            manager?.removeViewImmediate(root)
        } catch (_: Throwable) {
            root.visibility = View.GONE
        }
    }

    private fun isAd(root: View): Boolean {
        var checked = 0
        fun visit(view: View): Boolean {
            if (++checked > MAX_VIEWS) return false
            if (mode == MODE_BLOCK && SpiderRuntime.isSpiderClass(view.javaClass.name)) return true
            if (view is TextView) {
                val text = view.text?.toString().orEmpty()
                if (text.isNotEmpty() && AD_WORDS.any { text.contains(it, ignoreCase = true) }) return true
            }
            val description = view.contentDescription?.toString().orEmpty()
            if (description.isNotEmpty() && AD_WORDS.any { description.contains(it, ignoreCase = true) }) return true
            if (view is ViewGroup) {
                for (i in 0 until view.childCount) if (visit(view.getChildAt(i))) return true
            }
            return false
        }
        return visit(root)
    }

    private const val MAX_VIEWS = 400
}
