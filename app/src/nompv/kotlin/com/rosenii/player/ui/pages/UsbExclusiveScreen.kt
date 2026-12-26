package com.rosenii.player.ui.pages

import android.content.Context
import com.rosenii.player.ui.AppGlass
import android.content.Intent
import android.media.AudioDeviceCallback
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.provider.Settings
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.computedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.rosenii.player.R
import com.rosenii.player.player.AudioOutputSettings
import com.rosenii.player.player.UsbExclusive
import com.rosenii.player.player.UsbExclusiveSettings
import com.rosenii.player.player.UsbVolumeMode
import com.rosenii.player.ui.GlassSlider
import com.rosenii.player.ui.SliderResetButton
import com.rosenii.player.ui.LocalProUnlocked
import com.rosenii.player.ui.PageHorizontalPadding
import com.rosenii.player.ui.PageList
import com.rosenii.player.ui.ShellHost
import com.rosenii.player.ui.toastProLocked
import kotlinx.coroutines.delay
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.MiuixScrollBehavior
import top.yukonga.miuix.kmp.basic.Scaffold
import top.yukonga.miuix.kmp.basic.SmallTitle
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.blur.layerBackdrop
import top.yukonga.miuix.kmp.blur.rememberLayerBackdrop
import top.yukonga.miuix.kmp.glass.GlassDropdownPreference
import top.yukonga.miuix.kmp.glass.GlassIconButton
import top.yukonga.miuix.kmp.glass.GlassTopAppBar
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.Back
import top.yukonga.miuix.kmp.material.GlassDefaults
import top.yukonga.miuix.kmp.material.isRuntimeShaderSupported
import top.yukonga.miuix.kmp.preference.ArrowPreference
import top.yukonga.miuix.kmp.preference.SwitchPreference
import top.yukonga.miuix.kmp.symbol.toImageVector
import top.yukonga.miuix.kmp.theme.MiuixTheme
import kotlin.math.log10
import kotlin.math.roundToInt

private val CardDark = Color(0xFF232325)
private val OnCardDark = Color.White
private val OnCardDim = Color.White.copy(alpha = 0.55f)
private val DotGreen = Color(0xFF34C759)
private val DotOrange = Color(0xFFFF9F0A)
private val DotGrey = Color(0xFF8E8E93)

/** What the audio output page says about the exclusive output while it is on. */
@Composable
fun usbExclusiveStatus(): String = when (UsbExclusive.state) {
    UsbExclusive.State.Idle -> stringResource(R.string.audio_usb_idle)
    UsbExclusive.State.Active -> stringResource(R.string.audio_usb_active, UsbExclusive.format)
    UsbExclusive.State.Unsupported -> stringResource(R.string.audio_usb_unsupported)
    UsbExclusive.State.NoDevice -> stringResource(R.string.audio_usb_no_device)
    UsbExclusive.State.NoFormat -> stringResource(R.string.audio_usb_no_format)
}

/**
 * Settings → Advanced → Audio output → USB exclusive mode: device and transfer status, output format, volume,
 * digital processing, buffers, compatibility, signal monitoring and diagnostics. Built only from Miuix components.
 */
@Composable
fun UsbExclusiveScreen(
    settings: AudioOutputSettings,
    onChange: (AudioOutputSettings) -> Unit,
    onOpenPro: () -> Unit,
    onBack: () -> Unit,
) {
    val context = LocalContext.current
    val uriHandler = LocalUriHandler.current
    val isDark = MiuixTheme.colorScheme.background.luminance() < 0.5f
    val style = AppGlass.style(isDark)
    val blurEnabled = isRuntimeShaderSupported()
    val backdrop = rememberLayerBackdrop()
    val listState = rememberLazyListState()
    val scrollBehavior = MiuixScrollBehavior()
    val contentUnderTopBar = remember(listState, scrollBehavior) {
        computedStateOf { listState.canScrollBackward || scrollBehavior.state.overscrollOffset < -1f }
    }
    val card = Modifier.padding(horizontal = PageHorizontalPadding).padding(bottom = 12.dp)

    val proUnlocked = LocalProUnlocked.current
    val exclusive = proUnlocked && settings.usbExclusive
    val usb = settings.usb
    fun update(changed: UsbExclusiveSettings) = onChange(settings.copy(usb = changed))

    val device = rememberUsbDevice()
    // Counters change with every buffer: sample them twice a second instead of recomposing for each one.
    var stats by remember { mutableStateOf(UsbExclusive.stats()) }
    var unrestricted by remember { mutableStateOf(isUnrestricted(context)) }
    LaunchedEffect(Unit) {
        while (true) {
            stats = UsbExclusive.stats()
            unrestricted = isUnrestricted(context)
            delay(500)
        }
    }

    val auto = stringResource(R.string.usb_auto)
    val sourceRate = AudioOutputSettings.SAMPLE_RATES.map { if (it == 0) auto else "$it Hz" }
    val depthLabels = UsbExclusiveSettings.BIT_DEPTHS.map { if (it == 0) auto else "$it bit" }
    val volumeLabels = listOf(
        stringResource(R.string.usb_vol_auto),
        stringResource(R.string.usb_vol_software),
        stringResource(R.string.usb_vol_hardware),
    )
    val headroomLabels = UsbExclusiveSettings.HEADROOMS.map { "$it dB" }
    val waiting = stringResource(R.string.usb_path_waiting)

    ShellHost(modifier = Modifier.fillMaxSize()) {
        Scaffold(
            modifier = Modifier.fillMaxSize(),
            topBar = {
                GlassTopAppBar(
                    title = stringResource(R.string.audio_usb),
                    isContentScrolled = contentUnderTopBar.value,
                    backdrop = backdrop,
                    scrollBehavior = scrollBehavior,
                    progressiveBlur = blurEnabled,
                    style = style,
                    navigationIcon = {
                        GlassIconButton(onClick = onBack) {
                            Icon(
                                imageVector = MiuixIcons.Symbol.Back.toImageVector(),
                                contentDescription = stringResource(R.string.player_back),
                                tint = MiuixTheme.colorScheme.onSurface,
                                modifier = Modifier.size(28.dp),
                            )
                        }
                    },
            material = AppGlass.buttonMaterial(),
            stroke = AppGlass.buttonStroke(),
            buttonShadow = AppGlass.buttonShadow(),
            buttonShape = AppGlass.buttonShape(),
        )
            },
        ) { innerPadding ->
            Box(modifier = Modifier.fillMaxSize().layerBackdrop(backdrop)) {
                Box(modifier = Modifier.fillMaxSize().background(MiuixTheme.colorScheme.surface)) {
                    PageList(listState, scrollBehavior, innerPadding) {
                        // Device -----------------------------------------------------------------------------
                        item(key = "hero") {
                            DeviceCard(modifier = card, exclusive = exclusive, device = device)
                        }
                        item(key = "transfer") {
                            TransferCard(modifier = card, exclusive = exclusive, frontBufferMs = usb.frontBufferMs, writes = stats.writes)
                        }

                        item(key = "switch") {
                            Card(modifier = card) {
                                SwitchPreference(
                                    title = stringResource(R.string.audio_usb),
                                    summary = stringResource(R.string.audio_usb_summary),
                                    checked = exclusive,
                                    onCheckedChange = {
                                        if (proUnlocked) onChange(settings.copy(usbExclusive = it)) else context.toastProLocked()
                                    },
                                )
                                ArrowPreference(
                                    title = stringResource(R.string.usb_pro_title),
                                    summary = stringResource(R.string.usb_pro_summary),
                                    onClick = onOpenPro,
                                )
                            }
                        }
                        if (exclusive) item(key = "switch-note") { Footnote(stringResource(R.string.audio_usb_note)) }

                        // Output format ----------------------------------------------------------------------
                        item(key = "format-title") { SmallTitle(text = stringResource(R.string.usb_group_format)) }
                        item(key = "format") {
                            Card(modifier = card) {
                                GlassDropdownPreference(
                                    title = stringResource(R.string.usb_rate),
                                    summary = stringResource(R.string.usb_rate_summary),
                                    items = sourceRate,
                                    selectedIndex = AudioOutputSettings.SAMPLE_RATES.indexOf(usb.sampleRate).coerceAtLeast(0),
                                    onSelectedIndexChange = { update(usb.copy(sampleRate = AudioOutputSettings.SAMPLE_RATES[it])) },
                                    backdrop = backdrop,
                                )
                                GlassDropdownPreference(
                                    title = stringResource(R.string.usb_depth),
                                    summary = stringResource(R.string.usb_depth_summary),
                                    items = depthLabels,
                                    selectedIndex = UsbExclusiveSettings.BIT_DEPTHS.indexOf(usb.bitDepth).coerceAtLeast(0),
                                    onSelectedIndexChange = { update(usb.copy(bitDepth = UsbExclusiveSettings.BIT_DEPTHS[it])) },
                                    backdrop = backdrop,
                                )
                            }
                        }

                        // Signal path ------------------------------------------------------------------------
                        item(key = "path-title") { SmallTitle(text = stringResource(R.string.usb_group_path)) }
                        item(key = "path") {
                            val active = exclusive && UsbExclusive.state == UsbExclusive.State.Active
                            val source = UsbExclusive.sourceInfo.takeIf { exclusive && it.isNotEmpty() } ?: waiting
                            val stream = when {
                                !active -> waiting
                                usb.gain == 1f -> stringResource(R.string.usb_path_direct)
                                else -> streamSummary(usb)
                            }
                            val dac = if (active) UsbExclusive.format else waiting
                            Card(modifier = card) {
                                Readout(stringResource(R.string.usb_path_source), source)
                                Readout(stringResource(R.string.usb_path_stream), stream)
                                Readout(stringResource(R.string.usb_path_dac), dac)
                            }
                        }
                        item(key = "path-note") { Footnote(stringResource(R.string.usb_path_note)) }

                        // Volume -----------------------------------------------------------------------------
                        item(key = "volume-title") { SmallTitle(text = stringResource(R.string.usb_group_volume)) }
                        item(key = "volume") {
                            val hardware = usb.volumeMode == UsbVolumeMode.Hardware
                            Card(modifier = card) {
                                ValueSlider(
                                    title = stringResource(R.string.usb_volume),
                                    min = 0,
                                    max = 100,
                                    step = 1,
                                    value = (usb.volume * 100).roundToInt(),
                                    format = { percent -> "$percent%  ${decibels(percent / 100f)}" },
                                    enabled = !hardware,
                                    onCommit = { update(usb.copy(volume = it / 100f)) },
                                    defaultValue = (UsbExclusiveSettings().volume * 100).roundToInt(),
                                )
                                GlassDropdownPreference(
                                    title = stringResource(R.string.usb_volume_control),
                                    summary = stringResource(R.string.usb_volume_control_summary),
                                    items = volumeLabels,
                                    selectedIndex = usb.volumeMode.ordinal,
                                    onSelectedIndexChange = { update(usb.copy(volumeMode = UsbVolumeMode.entries[it])) },
                                    backdrop = backdrop,
                                )
                                Readout(
                                    stringResource(R.string.usb_dac_volume),
                                    stringResource(
                                        if (exclusive && UsbExclusive.state == UsbExclusive.State.Active) {
                                            R.string.usb_dac_volume_none
                                        } else {
                                            R.string.usb_dac_volume_idle
                                        },
                                    ),
                                )
                                SwitchPreference(
                                    title = stringResource(R.string.usb_volume_smooth),
                                    summary = stringResource(R.string.usb_volume_smooth_summary),
                                    checked = usb.volumeSmooth,
                                    onCheckedChange = { update(usb.copy(volumeSmooth = it)) },
                                )
                            }
                        }
                        item(key = "volume-note") { Footnote(stringResource(R.string.usb_volume_note)) }

                        // Digital processing -----------------------------------------------------------------
                        item(key = "dsp-title") { SmallTitle(text = stringResource(R.string.usb_group_dsp)) }
                        item(key = "dsp") {
                            Card(modifier = card) {
                                GlassDropdownPreference(
                                    title = stringResource(R.string.usb_headroom),
                                    items = headroomLabels,
                                    selectedIndex = UsbExclusiveSettings.HEADROOMS.indexOf(usb.headroomDb).coerceAtLeast(0),
                                    onSelectedIndexChange = { update(usb.copy(headroomDb = UsbExclusiveSettings.HEADROOMS[it])) },
                                    backdrop = backdrop,
                                )
                                SwitchPreference(
                                    title = stringResource(R.string.usb_tpdf),
                                    summary = stringResource(R.string.usb_tpdf_summary),
                                    checked = usb.tpdf,
                                    onCheckedChange = { update(usb.copy(tpdf = it)) },
                                )
                            }
                        }
                        item(key = "dsp-note") { Footnote(stringResource(R.string.usb_dsp_note)) }

                        // Transfer buffers -------------------------------------------------------------------
                        item(key = "buffer-title") { SmallTitle(text = stringResource(R.string.usb_group_buffer)) }
                        item(key = "buffer") {
                            Card(modifier = card) {
                                ValueSlider(
                                    title = stringResource(R.string.usb_buffer_front),
                                    min = UsbExclusiveSettings.FRONT_MIN,
                                    max = UsbExclusiveSettings.FRONT_MAX,
                                    step = 10,
                                    value = usb.frontBufferMs,
                                    format = { "$it ms" },
                                    onCommit = { update(usb.copy(frontBufferMs = it)) },
                                    defaultValue = UsbExclusiveSettings().frontBufferMs,
                                )
                                ValueSlider(
                                    title = stringResource(R.string.usb_buffer_back),
                                    min = UsbExclusiveSettings.BACK_MIN,
                                    max = UsbExclusiveSettings.BACK_MAX,
                                    step = 100,
                                    value = usb.backBufferMs,
                                    format = { "$it ms" },
                                    onCommit = { update(usb.copy(backBufferMs = it)) },
                                    defaultValue = UsbExclusiveSettings().backBufferMs,
                                )
                            }
                        }
                        item(key = "buffer-note") { Footnote(stringResource(R.string.usb_buffer_note)) }

                        // Compatibility ----------------------------------------------------------------------
                        item(key = "compat-title") { SmallTitle(text = stringResource(R.string.usb_group_compat)) }
                        item(key = "compat") {
                            Card(modifier = card) {
                                SwitchPreference(
                                    title = stringResource(R.string.usb_depth_compat),
                                    summary = stringResource(R.string.usb_depth_compat_summary),
                                    checked = usb.depthCompat,
                                    onCheckedChange = { update(usb.copy(depthCompat = it)) },
                                )
                                SwitchPreference(
                                    title = stringResource(R.string.usb_channel_compat),
                                    summary = stringResource(R.string.usb_channel_compat_summary),
                                    checked = usb.channelCompat,
                                    onCheckedChange = { update(usb.copy(channelCompat = it)) },
                                )
                                SwitchPreference(
                                    title = stringResource(R.string.usb_delayed_link),
                                    summary = stringResource(R.string.usb_delayed_link_summary),
                                    checked = usb.delayedLink,
                                    onCheckedChange = { update(usb.copy(delayedLink = it)) },
                                )
                                SwitchPreference(
                                    title = stringResource(R.string.usb_auth_entry),
                                    summary = stringResource(R.string.usb_auth_entry_summary),
                                    checked = usb.authEntry,
                                    onCheckedChange = { update(usb.copy(authEntry = it)) },
                                )
                            }
                        }

                        // Signal monitor ---------------------------------------------------------------------
                        item(key = "monitor-title") { SmallTitle(text = stringResource(R.string.usb_group_monitor)) }
                        item(key = "monitor") {
                            val measured = stats.writes > 0
                            Card(modifier = card) {
                                Readout(
                                    stringResource(R.string.usb_peak),
                                    if (measured) peakLabel(stats.peak) else waiting,
                                )
                                CounterRow(stringResource(R.string.usb_clipped), stats.clipped)
                                CounterRow(stringResource(R.string.usb_invalid), stats.invalid)
                                ActionRow(
                                    title = stringResource(R.string.usb_reset_stats),
                                    enabled = measured || stats.clipped > 0 || stats.invalid > 0,
                                    onClick = {
                                        UsbExclusive.resetStats()
                                        stats = UsbExclusive.stats()
                                    },
                                )
                            }
                        }
                        item(key = "monitor-note") { Footnote(stringResource(R.string.usb_monitor_note)) }

                        // Support ----------------------------------------------------------------------------
                        item(key = "support-title") { SmallTitle(text = stringResource(R.string.usb_group_support)) }
                        item(key = "support") {
                            Card(modifier = card) {
                                ArrowPreference(
                                    title = stringResource(R.string.usb_diag),
                                    summary = stringResource(if (unrestricted) R.string.usb_diag_ok else R.string.usb_diag_warn),
                                    onClick = {
                                        runCatching {
                                            context.startActivity(
                                                Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)
                                                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                                            )
                                        }
                                    },
                                )
                                ArrowPreference(
                                    title = stringResource(R.string.usb_feedback),
                                    onClick = { runCatching { uriHandler.openUri("$PROJECT_URL/issues") } },
                                )
                            }
                        }

                        // Only this page's options go back; the master switch stays where the user put it.
                        item(key = "reset") {
                            Card(modifier = card) {
                                ArrowPreference(
                                    title = stringResource(R.string.usb_reset),
                                    onClick = { update(UsbExclusiveSettings()) },
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

/** The USB DAC that is plugged in, kept current while the page is on screen. */
@Composable
private fun rememberUsbDevice(): UsbExclusive.Device? {
    val context = LocalContext.current
    val manager = remember { context.getSystemService(Context.AUDIO_SERVICE) as AudioManager }
    var device by remember { mutableStateOf(UsbExclusive.describeDevice(manager)) }
    DisposableEffect(manager) {
        val callback = object : AudioDeviceCallback() {
            override fun onAudioDevicesAdded(addedDevices: Array<out AudioDeviceInfo>) {
                device = UsbExclusive.describeDevice(manager)
            }

            override fun onAudioDevicesRemoved(removedDevices: Array<out AudioDeviceInfo>) {
                device = UsbExclusive.describeDevice(manager)
            }
        }
        manager.registerAudioDeviceCallback(callback, Handler(Looper.getMainLooper()))
        onDispose { manager.unregisterAudioDeviceCallback(callback) }
    }
    return device
}

private fun isUnrestricted(context: Context): Boolean = runCatching {
    (context.getSystemService(Context.POWER_SERVICE) as PowerManager).isIgnoringBatteryOptimizations(context.packageName)
}.getOrDefault(false)

private fun decibels(linear: Float): String = if (linear <= 0f) "-∞ dB" else "%.1f dB".format(20f * log10(linear))

private fun peakLabel(peak: Float): String = if (peak <= 0f) "-∞ dBFS" else "%.1f dBFS".format(20f * log10(peak))

private fun kiloHertz(rate: Int): String =
    if (rate % 1000 == 0) "${rate / 1000} kHz" else "%.1f kHz".format(rate / 1000f)

/** What is done to the samples on the way to the DAC, e.g. "80% · -3 dB · TPDF". */
private fun streamSummary(usb: UsbExclusiveSettings): String {
    val parts = ArrayList<String>(3)
    if (usb.volumeMode != UsbVolumeMode.Hardware) parts += "${(usb.volume * 100).roundToInt()}%"
    if (usb.headroomDb != 0) parts += "${usb.headroomDb} dB"
    if (usb.tpdf) parts += "TPDF"
    return parts.joinToString(" · ")
}

/** Dark header card: connection state, device name and what the DAC takes. */
@Composable
private fun DeviceCard(modifier: Modifier, exclusive: Boolean, device: UsbExclusive.Device?) {
    val state = UsbExclusive.state
    val active = exclusive && state == UsbExclusive.State.Active
    val (statusRes, dot) = when {
        !exclusive -> R.string.usb_state_off to DotGrey
        active -> R.string.usb_state_active to DotGreen
        device == null -> R.string.usb_state_waiting to DotOrange
        else -> R.string.usb_state_ready to DotGreen
    }
    val title = device?.name?.takeIf { it.isNotBlank() } ?: stringResource(
        if (device == null) R.string.usb_device_unknown else R.string.usb_device_generic,
    )
    val subtitle = when {
        device == null -> stringResource(R.string.usb_device_hint)
        exclusive && state == UsbExclusive.State.NoFormat -> stringResource(R.string.audio_usb_no_format)
        exclusive && state == UsbExclusive.State.Unsupported -> stringResource(R.string.audio_usb_unsupported)
        else -> stringResource(R.string.usb_device_connected)
    }
    val pending = stringResource(R.string.usb_pending)
    val format = when {
        active && UsbExclusive.activeRate > 0 -> kiloHertz(UsbExclusive.activeRate)
        device != null && device.maxRate > 0 -> "≤ " + kiloHertz(device.maxRate)
        else -> pending
    }
    val depth = when {
        active && UsbExclusive.activeBits > 0 -> "${UsbExclusive.activeBits} bit"
        device != null && device.maxBits > 0 -> "≤ ${device.maxBits} bit"
        else -> pending
    }
    val id = device?.address?.takeIf { it.isNotBlank() } ?: pending

    Column(
        modifier = modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(CardDark).padding(20.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(text = "USB EXCLUSIVE", color = OnCardDim, fontSize = 11.sp, modifier = Modifier.weight(1f))
            Box(modifier = Modifier.size(7.dp).clip(CircleShape).background(dot))
            Spacer(Modifier.width(6.dp))
            Text(text = stringResource(statusRes), color = dot, fontSize = 12.sp)
        }
        Spacer(Modifier.height(16.dp))
        Text(
            text = title,
            color = OnCardDark,
            fontSize = 22.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Spacer(Modifier.height(4.dp))
        Text(text = subtitle, color = OnCardDim, fontSize = 13.sp)
        Spacer(Modifier.height(20.dp))
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Stat("FORMAT", format, Modifier.weight(1f))
            Stat("DEPTH", depth, Modifier.weight(1f))
            Stat("USB ID", id, Modifier.weight(1f))
        }
    }
}

@Composable
private fun Stat(label: String, value: String, modifier: Modifier) {
    Column(modifier = modifier) {
        Text(text = label, color = OnCardDim, fontSize = 10.sp)
        Spacer(Modifier.height(4.dp))
        Text(text = value, color = OnCardDark, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

/** Dark transfer card: standby or streaming, the buffer target and how many buffers went to the DAC. */
@Composable
private fun TransferCard(modifier: Modifier, exclusive: Boolean, frontBufferMs: Int, writes: Long) {
    val active = exclusive && UsbExclusive.state == UsbExclusive.State.Active
    val level = if (active) frontBufferMs else 0
    Column(
        modifier = modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(CardDark).padding(20.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = stringResource(R.string.usb_transfer),
                color = OnCardDark,
                fontSize = 14.sp,
                fontWeight = FontWeight.Medium,
                modifier = Modifier.weight(1f),
            )
            Text(
                text = stringResource(if (active) R.string.usb_transfer_running else R.string.usb_transfer_idle),
                color = OnCardDim,
                fontSize = 13.sp,
            )
        }
        Spacer(Modifier.height(10.dp))
        Row(verticalAlignment = Alignment.Bottom) {
            Text(text = "$level ms", color = OnCardDark, fontSize = 30.sp, fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.width(8.dp))
            Text(
                text = stringResource(R.string.usb_level),
                color = OnCardDim,
                fontSize = 12.sp,
                modifier = Modifier.weight(1f).padding(bottom = 5.dp),
            )
            if (active) {
                Text(
                    text = stringResource(R.string.usb_writes, writes.toString()),
                    color = OnCardDim,
                    fontSize = 12.sp,
                    modifier = Modifier.padding(bottom = 5.dp),
                )
            }
        }
        Spacer(Modifier.height(12.dp))
        Box(modifier = Modifier.fillMaxWidth().height(4.dp).clip(RoundedCornerShape(2.dp)).background(Color.White.copy(alpha = 0.14f))) {
            Box(
                modifier = Modifier
                    .fillMaxWidth((level / 1000f).coerceIn(0f, 1f))
                    .height(4.dp)
                    .clip(RoundedCornerShape(2.dp))
                    .background(MiuixTheme.colorScheme.primary),
            )
        }
        Spacer(Modifier.height(10.dp))
        Text(
            text = stringResource(if (active) R.string.usb_level_target else R.string.usb_level_idle),
            color = OnCardDim,
            fontSize = 12.sp,
        )
    }
}

/** A small caption above a value, for read-only facts. */
@Composable
private fun Readout(label: String, value: String) {
    Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp)) {
        Text(text = label, color = MiuixTheme.colorScheme.onSurfaceVariantSummary, fontSize = 12.sp)
        Spacer(Modifier.height(2.dp))
        Text(text = value, color = MiuixTheme.colorScheme.onSurface, fontSize = 16.sp)
    }
}

@Composable
private fun CounterRow(label: String, count: Long) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(text = label, color = MiuixTheme.colorScheme.onSurface, fontSize = 16.sp, modifier = Modifier.weight(1f))
        Text(text = count.toString(), color = MiuixTheme.colorScheme.onSurfaceVariantSummary, fontSize = 16.sp)
    }
}

@Composable
private fun ActionRow(title: String, enabled: Boolean, onClick: () -> Unit) {
    Text(
        text = title,
        color = if (enabled) MiuixTheme.colorScheme.primary else MiuixTheme.colorScheme.onSurfaceVariantSummary.copy(alpha = 0.5f),
        fontSize = 16.sp,
        modifier = Modifier
            .fillMaxWidth()
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 14.dp),
    )
}

/** Gray caption under a card. */
@Composable
private fun Footnote(text: String) {
    Text(
        text = text,
        color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
        fontSize = 12.sp,
        modifier = Modifier.fillMaxWidth().padding(horizontal = PageHorizontalPadding + 12.dp).padding(bottom = 12.dp),
    )
}

/** A titled slider over whole numbers; the value is saved when the finger lifts. */
@Composable
private fun ValueSlider(
    title: String,
    min: Int,
    max: Int,
    step: Int,
    value: Int,
    format: (Int) -> String,
    onCommit: (Int) -> Unit,
    defaultValue: Int,
    enabled: Boolean = true,
) {
    var dragged by remember { mutableStateOf<Int?>(null) }
    val latest by rememberUpdatedState(onCommit)
    val shown = dragged ?: value
    val isDark = MiuixTheme.colorScheme.background.luminance() < 0.5f
    Column(modifier = Modifier.fillMaxWidth().padding(top = 8.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(text = title, color = MiuixTheme.colorScheme.onSurface, fontSize = 16.sp, modifier = Modifier.weight(1f))
            Text(
                text = format(shown),
                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                fontSize = 14.sp,
                textAlign = TextAlign.End,
            )
        }
        Row(
            modifier = Modifier.fillMaxWidth().padding(start = 16.dp, end = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            GlassSlider(
                fraction = (shown - min).toFloat() / (max - min),
                onFractionChange = { f ->
                    val raw = min + f * (max - min)
                    dragged = (min + ((raw - min) / step).roundToInt() * step).coerceIn(min, max)
                },
                onFractionChangeFinished = {
                    dragged?.let(latest)
                    dragged = null
                },
                backdrop = null,
                style = AppGlass.style(isDark),
                enabled = enabled,
                playedColor = MiuixTheme.colorScheme.primary,
                fallbackColor = MiuixTheme.colorScheme.onSurface.copy(alpha = 0.12f),
                modifier = Modifier.weight(1f),
            )
            SliderResetButton(
                onClick = { dragged = null; latest(defaultValue) },
                enabled = enabled && shown != defaultValue,
            )
        }
    }
}
