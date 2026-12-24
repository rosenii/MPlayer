package com.rosenii.player.ui

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.Manifest
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import com.rosenii.player.R
import com.rosenii.player.network.CastDispatch
import com.rosenii.player.network.DlnaCast
import com.rosenii.player.player.PlayerController
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import top.yukonga.miuix.kmp.blur.Backdrop

/** Android's side of [SharedCastSheet]: the local network permission, sending the video and the system fallbacks. */
@Composable
fun CastSheet(
    show: Boolean,
    onDismiss: () -> Unit,
    backdrop: Backdrop?,
    controller: PlayerController,
    uri: Uri?,
    title: String,
) {
    val context = LocalContext.current

    // Android 17+: reaching devices on the local network needs the (nearby-devices group) runtime permission.
    val needsLocalNet = Build.VERSION.SDK_INT >= 37
    fun localNetGranted() = !needsLocalNet ||
        ContextCompat.checkSelfPermission(context, LOCAL_NETWORK_PERMISSION) == PackageManager.PERMISSION_GRANTED
    var localNet by remember { mutableStateOf(localNetGranted()) }
    var denied by remember { mutableStateOf(false) }
    val permissionLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        localNet = granted
        denied = !granted
    }
    LaunchedEffect(show) {
        if (show && !localNet) permissionLauncher.launch(LOCAL_NETWORK_PERMISSION)
    }

    SharedCastSheet(
        show = show,
        onDismiss = onDismiss,
        backdrop = backdrop,
        canSearch = localNet,
        denied = denied,
        onRequestAccess = { permissionLauncher.launch(LOCAL_NETWORK_PERMISSION) },
        discover = { onFound ->
            DlnaCast.discover(context) { found -> withContext(Dispatchers.Main) { onFound(found) } }
        },
        onPick = { device ->
            if (uri == null || !DlnaCast.canCast(uri.toString())) {
                Toast.makeText(context, R.string.cast_local_unsupported, Toast.LENGTH_LONG).show()
            } else if (CastDispatch.send(context, device, uri, title)) {
                // A phone file is served over HTTP by this app; a network video goes as it is, or through this app
                // when the device could not open it by itself (headers, https, HLS …).
                controller.pause()
                Toast.makeText(context, context.getString(R.string.cast_started, device.name), Toast.LENGTH_SHORT).show()
                onDismiss()
            } else {
                Toast.makeText(context, R.string.cast_failed, Toast.LENGTH_LONG).show()
            }
        },
        onMirror = { openSystemCast(context) },
        onExternal = { openExternally(context, uri) },
    )
}

internal const val LOCAL_NETWORK_PERMISSION = "android.permission.ACCESS_LOCAL_NETWORK"

/** The system "Cast" panel (screen mirroring); falls back to the main settings page on devices without one. */
private fun openSystemCast(context: Context) {
    val candidates = listOf(
        Intent(Settings.ACTION_CAST_SETTINGS),
        Intent("android.settings.WIFI_DISPLAY_SETTINGS"),
        Intent(Settings.ACTION_SETTINGS),
    )
    for (intent in candidates) {
        try {
            context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            return
        } catch (_: ActivityNotFoundException) {
        } catch (_: SecurityException) {
        }
    }
    Toast.makeText(context, R.string.cast_no_app, Toast.LENGTH_SHORT).show()
}

/** Hands the video to another player or cast app through the system chooser. */
private fun openExternally(context: Context, uri: Uri?) {
    if (uri == null) {
        Toast.makeText(context, R.string.cast_no_app, Toast.LENGTH_SHORT).show()
        return
    }
    val view = Intent(Intent.ACTION_VIEW)
        .setDataAndType(uri, "video/*")
        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    try {
        context.startActivity(Intent.createChooser(view, null).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    } catch (_: ActivityNotFoundException) {
        Toast.makeText(context, R.string.cast_no_app, Toast.LENGTH_SHORT).show()
    } catch (_: SecurityException) {
        Toast.makeText(context, R.string.cast_no_app, Toast.LENGTH_SHORT).show()
    }
}
