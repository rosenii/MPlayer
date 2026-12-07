package com.rosenii.player

import android.app.AlertDialog
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import com.rosenii.player.ui.MPlayerApp

class MainActivity : ComponentActivity() {
    /** Bumped every time the media notification asks to open the player; the UI reacts to each change. */
    private var openPlayerRequest by mutableIntStateOf(0)

    override fun attachBaseContext(newBase: Context) {
        super.attachBaseContext(AppLocale.wrap(newBase))
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            // Let the glass navigation bar float over the gesture area.
            window.isNavigationBarContrastEnforced = false
        }
        // A cold start from the notification (the activity was gone, the service kept playing).
        // The same intent is redelivered after a recreation, so it is only honoured on a fresh start.
        if (savedInstanceState == null) handleIntent(intent)
        setContent { MPlayerApp(openPlayerRequest = openPlayerRequest) }
        if (savedInstanceState == null) showLastCrash()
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
        if (intent?.action == ACTION_OPEN_PLAYER) openPlayerRequest++
    }

    companion object {
        /** Set on the media session's content intent: open the player page on whatever is playing. */
        const val ACTION_OPEN_PLAYER = "com.rosenii.player.action.OPEN_PLAYER"
    }
}
