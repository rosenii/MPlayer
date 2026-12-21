@file:OptIn(ExperimentalNativeApi::class, ExperimentalForeignApi::class, BetaInteropApi::class)

package com.rosenii.player

import androidx.compose.ui.window.ComposeUIViewController
import com.rosenii.player.ui.AppGlass
import kotlin.experimental.ExperimentalNativeApi
import kotlin.native.setUnhandledExceptionHook
import kotlinx.cinterop.BetaInteropApi
import kotlinx.cinterop.ExperimentalForeignApi
import platform.Foundation.NSDate
import platform.Foundation.NSDocumentDirectory
import platform.Foundation.NSSearchPathForDirectoriesInDomains
import platform.Foundation.NSString
import platform.Foundation.NSUTF8StringEncoding
import platform.Foundation.NSUserDomainMask
import platform.Foundation.create
import platform.Foundation.writeToFile
import platform.UIKit.UIViewController

/**
 * An uncaught Kotlin exception ends the app without any message on a sideloaded (TrollStore) install. Keep the reason in
 * Documents/MPlayer-crash.log, which the Files app shows under "On My iPhone > MPlayer" (UIFileSharingEnabled).
 */
private fun installCrashLog() {
    setUnhandledExceptionHook { error ->
        runCatching {
            val docs = NSSearchPathForDirectoriesInDomains(NSDocumentDirectory, NSUserDomainMask, true).firstOrNull() as? String
            if (docs != null) {
                val text = "${NSDate()}\n${error.stackTraceToString()}\n"
                NSString.create(string = text).writeToFile("$docs/MPlayer-crash.log", atomically = true, encoding = NSUTF8StringEncoding, error = null)
            }
        }
    }
}

/** Called from Swift (`MainViewControllerKt.MainViewController()`); see iosApp/Sources/ContentView.swift. */
fun MainViewController(): UIViewController {
    installCrashLog()
    // The glass choices are read before the first frame (Android does the same in Application.onCreate).
    AppGlass.load(UserDefaultsStore())
    return ComposeUIViewController { IosApp() }
}
