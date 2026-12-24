package com.rosenii.player

import androidx.compose.ui.window.ComposeUIViewController
import com.rosenii.player.ui.AppGlass
import platform.UIKit.UIViewController

/** Called from Swift (`MainViewControllerKt.MainViewController()`); see iosApp/Sources/ContentView.swift. */
fun MainViewController(): UIViewController {
    // The glass choices are read before the first frame (Android does the same in Application.onCreate).
    val store = UserDefaultsStore()
    AppGlass.load(store)
    AppLog.install(IosLogStorage(store))
    return ComposeUIViewController { IosApp() }
}
