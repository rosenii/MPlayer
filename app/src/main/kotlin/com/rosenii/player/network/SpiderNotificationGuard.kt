package com.rosenii.player.network

import android.app.Notification
import android.app.NotificationManager
import android.content.Context
import android.os.Build
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.util.concurrent.atomic.AtomicBoolean

/**
 * TVBox spider jars run inside this process with the app's own identity, so they can post notifications
 * through the app's notification permission (a "正在读取远程配置" progress heads-up, update notices, …) and
 * break the app's look. While spiders are being loaded or called, notifications that are not the app's own
 * are cancelled as soon as they appear.
 *
 * The app's own notification is the playback notification: a foreground-service notification on Media3's
 * default channel. Anything else belongs to a jar.
 */
object SpiderNotificationGuard {
    private const val TICK_MS = 100L
    private const val OWN_CHANNEL = "default_channel_id"

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val running = AtomicBoolean(false)

    @Volatile
    private var until = 0L

    /** Keeps cancelling foreign notifications for the next [forMs] milliseconds (extends a running watch). */
    fun watch(context: Context, forMs: Long) {
        until = maxOf(until, System.currentTimeMillis() + forMs)
        if (!running.compareAndSet(false, true)) return
        val app = context.applicationContext
        scope.launch {
            try {
                while (System.currentTimeMillis() < until) {
                    sweep(app)
                    delay(TICK_MS)
                }
                sweep(app)
            } finally {
                running.set(false)
            }
        }
    }

    private fun sweep(context: Context) {
        try {
            val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
            for (sbn in manager.activeNotifications) {
                val n = sbn.notification
                if (n.flags and Notification.FLAG_FOREGROUND_SERVICE != 0) continue
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && n.channelId == OWN_CHANNEL) continue
                manager.cancel(sbn.tag, sbn.id)
            }
        } catch (_: Exception) {
            // Best effort: a failing sweep must never affect the site being loaded.
        }
    }
}
