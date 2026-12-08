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
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathBuilder
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.media3.common.Player
import com.rosenii.player.R
import com.rosenii.player.network.CastDevice
import com.rosenii.player.network.CastMediaServer
import com.rosenii.player.network.DlnaCast
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import top.yukonga.miuix.kmp.basic.BasicComponent
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.blur.Backdrop
import top.yukonga.miuix.kmp.glass.GlassBottomSheet
import top.yukonga.miuix.kmp.theme.MiuixTheme

/**
 * 投屏到: a glass bottom sheet. The top row searches the local network for DLNA renderers (tap one to hand it the
 * current network video); the two cards below are the fallbacks: system screen mirroring, and opening the video in
 * another player / cast app.
 */
@Composable
fun CastSheet(
    show: Boolean,
    onDismiss: () -> Unit,
    backdrop: Backdrop?,
    player: Player,
    uri: Uri?,
    title: String,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var devices by remember { mutableStateOf(emptyList<CastDevice>()) }
    var searching by remember { mutableStateOf(false) }
    var refreshKey by remember { mutableIntStateOf(0) }
    var sending by remember { mutableStateOf(false) }

    // Android 17+: reaching devices on the local network needs the (nearby-devices group) runtime permission.
    val needsLocalNet = Build.VERSION.SDK_INT >= 37
    fun localNetGranted() = !needsLocalNet ||
        ContextCompat.checkSelfPermission(context, LOCAL_NETWORK_PERMISSION) == PackageManager.PERMISSION_GRANTED
    var localNet by remember { mutableStateOf(localNetGranted()) }
    var denied by remember { mutableStateOf(false) }
    val permissionLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        localNet = granted
        denied = !granted
        if (granted) refreshKey++
    }
    LaunchedEffect(show) {
        if (show && !localNet) permissionLauncher.launch(LOCAL_NETWORK_PERMISSION)
    }

    LaunchedEffect(show, refreshKey, localNet) {
        if (!show || !localNet) return@LaunchedEffect
        devices = emptyList()
        searching = true
        try {
            DlnaCast.discover(context) { found ->
                withContext(Dispatchers.Main) {
                    if (devices.none { it.id == found.id }) devices = devices + found
                }
            }
        } finally {
            searching = false
        }
    }

    val castable = DlnaCast.canCast(uri?.toString())
    val accent = MiuixTheme.colorScheme.primary
    val secondary = MiuixTheme.colorScheme.onSurfaceVariantSummary

    GlassBottomSheet(
        show = show,
        onDismissRequest = onDismiss,
        backdrop = backdrop,
        title = stringResource(R.string.cast_title),
    ) {
        Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 24.dp).padding(bottom = 24.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = if (searching) {
                        stringResource(R.string.cast_searching)
                    } else {
                        stringResource(R.string.cast_found, devices.size)
                    },
                    color = secondary,
                    fontSize = 15.sp,
                    modifier = Modifier.weight(1f),
                )
                Box(
                    modifier = Modifier
                        .size(36.dp)
                        .clip(RoundedCornerShape(18.dp))
                        .clickable(enabled = !searching) {
                            if (localNet) refreshKey++ else permissionLauncher.launch(LOCAL_NETWORK_PERMISSION)
                        },
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = CastRefreshIcon,
                        contentDescription = stringResource(R.string.cast_refresh),
                        tint = if (searching) secondary.copy(alpha = 0.4f) else secondary,
                        modifier = Modifier.size(22.dp),
                    )
                }
            }
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 72.dp, max = 220.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.Center,
            ) {
                if (devices.isEmpty()) {
                    Text(
                        text = when {
                            denied -> stringResource(R.string.cast_permission_denied)
                            searching -> stringResource(R.string.cast_searching_lan)
                            else -> stringResource(R.string.cast_none)
                        },
                        color = secondary,
                        fontSize = 15.sp,
                        modifier = Modifier.padding(vertical = 16.dp),
                    )
                } else {
                    devices.forEach { device ->
                        BasicComponent(
                            title = device.name,
                            summary = device.model.takeIf { it.isNotBlank() },
                            enabled = !sending,
                            onClick = {
                                val url = uri?.toString()
                                if (!castable || url == null) {
                                    Toast.makeText(context, R.string.cast_local_unsupported, Toast.LENGTH_LONG).show()
                                } else {
                                    sending = true
                                    scope.launch {
                                        // A phone file is served over HTTP by this app; a network video goes as it is.
                                        val local = uri.scheme == "content" || uri.scheme == "file"
                                        val target = if (local) withContext(Dispatchers.IO) { CastMediaServer.publish(context, uri) } else url
                                        val ok = target != null && DlnaCast.play(device, target, title, if (local) CastMediaServer.mime else "video/*")
                                        sending = false
                                        if (ok) {
                                            player.pause()
                                            Toast.makeText(context, context.getString(R.string.cast_started, device.name), Toast.LENGTH_SHORT).show()
                                            onDismiss()
                                        } else {
                                            Toast.makeText(context, R.string.cast_failed, Toast.LENGTH_LONG).show()
                                        }
                                    }
                                }
                            },
                        )
                    }
                }
            }
            Spacer(Modifier.size(16.dp))
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                CastOption(
                    icon = CastMirrorIcon,
                    title = stringResource(R.string.cast_mirror),
                    summary = stringResource(R.string.cast_mirror_summary),
                    tint = accent,
                    modifier = Modifier.weight(1f),
                    onClick = {
                        openSystemCast(context)
                        onDismiss()
                    },
                )
                CastOption(
                    icon = CastExternalIcon,
                    title = stringResource(R.string.cast_external),
                    summary = stringResource(R.string.cast_external_summary),
                    tint = accent,
                    modifier = Modifier.weight(1f),
                    onClick = {
                        openExternally(context, uri)
                        onDismiss()
                    },
                )
            }
        }
    }
}

@Composable
private fun CastOption(
    icon: ImageVector,
    title: String,
    summary: String,
    tint: Color,
    modifier: Modifier,
    onClick: () -> Unit,
) {
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(24.dp))
            .background(MiuixTheme.colorScheme.secondaryContainer)
            .clickable(onClick = onClick)
            .padding(horizontal = 8.dp, vertical = 20.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Icon(imageVector = icon, contentDescription = null, tint = tint, modifier = Modifier.size(32.dp))
        Spacer(Modifier.size(10.dp))
        Text(text = title, fontSize = 17.sp, fontWeight = FontWeight.Medium, textAlign = TextAlign.Center)
        Spacer(Modifier.size(2.dp))
        Text(
            text = summary,
            fontSize = 12.sp,
            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
            textAlign = TextAlign.Center,
        )
    }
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

// ---- Icons (Miuix has no cast / open-in-app / refresh symbols) ---------------------------------------

private fun ImageVector.Builder.stroke(width: Float = 2f, block: PathBuilder.() -> Unit) {
    path(
        fill = null,
        stroke = SolidColor(Color.Black),
        strokeLineWidth = width,
        strokeLineCap = StrokeCap.Round,
        strokeLineJoin = StrokeJoin.Round,
        pathBuilder = block,
    )
}

private val CastMirrorIcon: ImageVector by lazy {
    ImageVector.Builder("CastMirror", 24.dp, 24.dp, 24f, 24f).apply {
        stroke {
            moveTo(5f, 4f); lineTo(19f, 4f)
            arcTo(2f, 2f, 0f, false, true, 21f, 6f); lineTo(21f, 14f)
            arcTo(2f, 2f, 0f, false, true, 19f, 16f); lineTo(5f, 16f)
            arcTo(2f, 2f, 0f, false, true, 3f, 14f); lineTo(3f, 6f)
            arcTo(2f, 2f, 0f, false, true, 5f, 4f)
        }
        stroke { moveTo(12f, 16f); lineTo(12f, 20f); moveTo(8f, 20f); lineTo(16f, 20f) }
        stroke {
            moveTo(6.5f, 12.5f); lineTo(6.6f, 12.5f)
            moveTo(6.5f, 9.5f); arcTo(3f, 3f, 0f, false, true, 9.5f, 12.5f)
            moveTo(6.5f, 6.5f); arcTo(6f, 6f, 0f, false, true, 12.5f, 12.5f)
        }
    }.build()
}

private val CastExternalIcon: ImageVector by lazy {
    ImageVector.Builder("CastExternal", 24.dp, 24.dp, 24f, 24f).apply {
        stroke {
            moveTo(18f, 13f); lineTo(18f, 19f)
            arcTo(2f, 2f, 0f, false, true, 16f, 21f); lineTo(5f, 21f)
            arcTo(2f, 2f, 0f, false, true, 3f, 19f); lineTo(3f, 8f)
            arcTo(2f, 2f, 0f, false, true, 5f, 6f); lineTo(11f, 6f)
        }
        stroke { moveTo(15f, 3f); lineTo(21f, 3f); lineTo(21f, 9f); moveTo(10f, 14f); lineTo(21f, 3f) }
    }.build()
}

private val CastRefreshIcon: ImageVector by lazy {
    ImageVector.Builder("CastRefresh", 24.dp, 24.dp, 24f, 24f).apply {
        stroke {
            moveTo(19f, 12f); arcTo(7f, 7f, 0f, true, true, 16.9f, 7.05f)
        }
        stroke { moveTo(17f, 3f); lineTo(17f, 7.5f); lineTo(12.5f, 7.5f) }
    }.build()
}
