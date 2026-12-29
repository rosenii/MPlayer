package com.rosenii.player.desktop

import com.sun.jna.Native
import com.sun.jna.platform.win32.User32
import com.sun.jna.platform.win32.WinUser
import com.sun.jna.win32.StdCallLibrary
import kotlin.concurrent.thread

private val isWindows = System.getProperty("os.name").startsWith("Windows")

private const val ES_CONTINUOUS = 0x80000000.toInt()
private const val ES_SYSTEM_REQUIRED = 0x00000001
private const val ES_DISPLAY_REQUIRED = 0x00000002

@Suppress("FunctionName")
private interface PowerKernel32 : StdCallLibrary {
    fun SetThreadExecutionState(flags: Int): Int
}

private val power: PowerKernel32? by lazy {
    if (isWindows) runCatching { Native.load("kernel32", PowerKernel32::class.java) }.getOrNull() else null
}

internal enum class Awake { No, System, Display }

/**
 * Keeps Windows from sleeping while something plays; [Awake.Display] also keeps the screen on (video). Windows keeps
 * the request per thread, so always call from the same one (the UI thread).
 */
internal fun keepAwake(mode: Awake) {
    val flags = ES_CONTINUOUS or when (mode) {
        Awake.No -> 0
        Awake.System -> ES_SYSTEM_REQUIRED
        Awake.Display -> ES_SYSTEM_REQUIRED or ES_DISPLAY_REQUIRED
    }
    power?.SetThreadExecutionState(flags)
}

internal enum class MediaKey(val virtualKey: Int) {
    Next(0xB0),
    Previous(0xB1),
    Stop(0xB2),
    PlayPause(0xB3),
}

private const val MOD_NOREPEAT = 0x4000

/**
 * The keyboard's media keys, also while another window is in front. They are taken system-wide, so only hold them
 * while there is something to control. A key another program already holds is left to it.
 *
 * [onKey] is called on a background thread. Returns what gives the keys back.
 */
internal fun listenMediaKeys(onKey: (MediaKey) -> Unit): () -> Unit {
    if (!isWindows) return {}
    val lock = Any()
    var threadId = 0
    var stopped = false
    thread(name = "media-keys", isDaemon = true) {
        runCatching {
            val user32 = User32.INSTANCE
            val message = WinUser.MSG()
            // Creates this thread's message queue, so the quit message below cannot be lost.
            user32.PeekMessage(message, null, 0, 0, 0)
            synchronized(lock) {
                if (stopped) return@thread
                threadId = com.sun.jna.platform.win32.Kernel32.INSTANCE.GetCurrentThreadId()
            }
            val held = MediaKey.entries.filter { user32.RegisterHotKey(null, it.ordinal + 1, MOD_NOREPEAT, it.virtualKey) }
            try {
                while (user32.GetMessage(message, null, 0, 0) > 0) {
                    if (message.message == WinUser.WM_HOTKEY) {
                        MediaKey.entries.getOrNull(message.wParam.toInt() - 1)?.let(onKey)
                    }
                }
            } finally {
                held.forEach { user32.UnregisterHotKey(null, it.ordinal + 1) }
            }
        }
    }
    return {
        synchronized(lock) {
            stopped = true
            if (threadId != 0) User32.INSTANCE.PostThreadMessage(threadId, WinUser.WM_QUIT, null, null)
        }
    }
}
