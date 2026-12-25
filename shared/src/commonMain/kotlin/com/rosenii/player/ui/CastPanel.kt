package com.rosenii.player.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.rosenii.player.network.CastDevice
import com.rosenii.player.resources.Res
import com.rosenii.player.resources.cast_external
import com.rosenii.player.resources.ios_airplay_summary
import com.rosenii.player.resources.cast_external_summary
import com.rosenii.player.resources.cast_found
import com.rosenii.player.resources.cast_mirror
import com.rosenii.player.resources.cast_mirror_summary
import com.rosenii.player.resources.cast_none
import com.rosenii.player.resources.cast_permission_denied
import com.rosenii.player.resources.cast_refresh
import com.rosenii.player.resources.cast_searching
import com.rosenii.player.resources.cast_searching_lan
import com.rosenii.player.resources.cast_title
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.stringResource
import top.yukonga.miuix.kmp.basic.BasicComponent
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.blur.Backdrop
import top.yukonga.miuix.kmp.glass.GlassBottomSheet
import top.yukonga.miuix.kmp.theme.MiuixTheme

/**
 * 投屏到: the glass sheet of both platforms. The top part lists the DLNA renderers found by [discover]; the two cards
 * below are the fallbacks (screen mirroring, another app). [onPick] sends the video and reports the outcome itself.
 */
@Composable
fun SharedCastSheet(
    show: Boolean,
    onDismiss: () -> Unit,
    backdrop: Backdrop?,
    discover: suspend (onFound: suspend (CastDevice) -> Unit) -> Unit,
    onPick: suspend (CastDevice) -> Unit,
    onMirror: () -> Unit,
    onExternal: () -> Unit,
    canSearch: Boolean = true,
    denied: Boolean = false,
    onRequestAccess: () -> Unit = {},
    /** iOS only: null hides the AirPlay row. */
    onAirPlay: (() -> Unit)? = null,
) {
    // The sheet is only kept in the tree while it is shown: its glass overlay needs a Scaffold above it, and a
    // transparent one left behind would be composed on top of the player all the time.
    if (!show) return
    val scope = rememberCoroutineScope()
    var devices by remember { mutableStateOf(emptyList<CastDevice>()) }
    var searching by remember { mutableStateOf(false) }
    var refreshKey by remember { mutableIntStateOf(0) }
    var sending by remember { mutableStateOf(false) }

    LaunchedEffect(show, refreshKey, canSearch) {
        if (!show || !canSearch) return@LaunchedEffect
        devices = emptyList()
        searching = true
        try {
            discover { found -> if (devices.none { it.id == found.id }) devices = devices + found }
        } finally {
            searching = false
        }
    }

    val accent = MiuixTheme.colorScheme.primary
    val secondary = MiuixTheme.colorScheme.onSurfaceVariantSummary

    // GlassBottomSheet renders into the nearest Scaffold; the video player page has none of its own (unlike the
    // main shell), so the sheet supplies a transparent one. Without it the sheet was composed but never drawn.
    ShellHost(modifier = Modifier.fillMaxSize(), containerColor = Color.Transparent) {
        GlassBottomSheet(
            material = AppGlass.sheetMaterial(), stroke = AppGlass.sheetStroke(),
            show = true,
            onDismissRequest = onDismiss,
            backdrop = backdrop,
            title = stringResource(Res.string.cast_title),
        ) {
            Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 24.dp).padding(bottom = 24.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = if (searching) {
                            stringResource(Res.string.cast_searching)
                        } else {
                            stringResource(Res.string.cast_found, devices.size)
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
                                if (canSearch) refreshKey++ else onRequestAccess()
                            },
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = CastRefreshIcon,
                            contentDescription = stringResource(Res.string.cast_refresh),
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
                                denied -> stringResource(Res.string.cast_permission_denied)
                                searching -> stringResource(Res.string.cast_searching_lan)
                                else -> stringResource(Res.string.cast_none)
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
                                    sending = true
                                    scope.launch {
                                        try {
                                            onPick(device)
                                        } finally {
                                            sending = false
                                        }
                                    }
                                },
                            )
                        }
                    }
                }
                if (onAirPlay != null) {
                    BasicComponent(
                        title = "AirPlay",
                        summary = stringResource(Res.string.ios_airplay_summary),
                        enabled = !sending,
                        onClick = onAirPlay,
                    )
                }
                Spacer(Modifier.size(16.dp))
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    CastOption(
                        icon = CastMirrorIcon,
                        title = stringResource(Res.string.cast_mirror),
                        summary = stringResource(Res.string.cast_mirror_summary),
                        tint = accent,
                        modifier = Modifier.weight(1f),
                        onClick = {
                            onMirror()
                            onDismiss()
                        },
                    )
                    CastOption(
                        icon = CastExternalIcon,
                        title = stringResource(Res.string.cast_external),
                        summary = stringResource(Res.string.cast_external_summary),
                        tint = accent,
                        modifier = Modifier.weight(1f),
                        onClick = {
                            onExternal()
                            onDismiss()
                        },
                    )
                }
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
