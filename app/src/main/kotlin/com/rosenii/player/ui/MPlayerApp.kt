package com.rosenii.player.ui

import android.Manifest
import android.content.Context
import android.net.Uri
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.media3.common.C
import com.rosenii.player.player.playUri
import com.rosenii.player.player.rememberMediaController
import androidx.core.view.WindowCompat
import top.yukonga.miuix.kmp.theme.ColorSchemeMode
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.theme.ThemeController

/** App root: owns the theme mode and hosts the main shell. */
@Composable
fun MPlayerApp() {
    var themeMode by rememberSaveable { mutableIntStateOf(ThemeMode.System) }
    val controller = remember(themeMode) {
        ThemeController(
            when (themeMode) {
                ThemeMode.Light -> ColorSchemeMode.Light
                ThemeMode.Dark -> ColorSchemeMode.Dark
                else -> ColorSchemeMode.System
            },
        )
    }
    val context = LocalContext.current
    val prefs = remember(context) { context.getSharedPreferences("settings", Context.MODE_PRIVATE) }
    var renderMode by remember { mutableIntStateOf(prefs.getInt("render_mode", RenderMode.Surface)) }
    val player by rememberMediaController()
    var playerVisible by remember { mutableStateOf(false) }
    var pendingUri by remember { mutableStateOf<Uri?>(null) }

    val notificationPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { }
    val filePicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            pendingUri = uri
            // Needed on Android 13+ for the media notification; playback works without it.
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
        }
    }

    // Starts playback once both the picked file and the service connection are available.
    LaunchedEffect(pendingUri, player) {
        val uri = pendingUri
        val p = player
        if (uri != null && p != null) {
            p.playUri(context, uri)
            pendingUri = null
            playerVisible = true
        }
    }

    val closePlayer: () -> Unit = {
        // Video stops with its screen; audio keeps playing in the background service.
        player?.let { if (it.currentTracks.isTypeSelected(C.TRACK_TYPE_VIDEO)) it.pause() }
        playerVisible = false
    }

    MiuixTheme(controller = controller) {
        val isDark = MiuixTheme.colorScheme.background.luminance() < 0.5f
        SystemBarsAppearance(isDark || playerVisible)
        Box(modifier = Modifier.fillMaxSize()) {
            MainShell(
                themeMode = themeMode,
                onThemeModeChange = { themeMode = it },
                renderMode = renderMode,
                onRenderModeChange = {
                    renderMode = it
                    prefs.edit().putInt("render_mode", it).apply()
                },
                onOpenFile = { filePicker.launch(arrayOf("video/*", "audio/*")) },
            )
            val p = player
            if (playerVisible && p != null) {
                BackHandler(onBack = closePlayer)
                PlayerScreen(player = p, renderMode = renderMode, onClose = closePlayer)
            }
        }
    }
}

/** Keeps status/navigation bar icon colors in sync with the in-app theme. */
@Composable
private fun SystemBarsAppearance(isDark: Boolean) {
    val view = LocalView.current
    if (view.isInEditMode) return
    DisposableEffect(view, isDark) {
        val window = (view.context as? android.app.Activity)?.window
        if (window != null) {
            WindowCompat.getInsetsController(window, view).apply {
                isAppearanceLightStatusBars = !isDark
                isAppearanceLightNavigationBars = !isDark
            }
        }
        onDispose { }
    }
}

object ThemeMode {
    const val System = 0
    const val Light = 1
    const val Dark = 2
}

/** Video surface used by the player. Values match the order of the settings dropdown. */
object RenderMode {
    const val Surface = 0
    const val Texture = 1
}
