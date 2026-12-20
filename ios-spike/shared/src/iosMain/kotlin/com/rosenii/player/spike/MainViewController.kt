package com.rosenii.player.spike

import androidx.compose.ui.window.ComposeUIViewController
import platform.UIKit.UIViewController

/** Called from Swift (`MainViewControllerKt.MainViewController()`); see iosApp/Sources/ContentView.swift. */
fun MainViewController(): UIViewController = ComposeUIViewController { App() }
