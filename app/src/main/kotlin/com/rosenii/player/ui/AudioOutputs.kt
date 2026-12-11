package com.rosenii.player.ui

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioDeviceCallback
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext

/** A Bluetooth headphone or speaker that is connected right now. [id] is the AudioDeviceInfo id. */
data class BluetoothOutput(val id: Int, val name: String)

/**
 * Where the music player sends its sound (the 音乐流转 menu): the Bluetooth output the user picked, or null for the
 * system's choice. The playback service keeps the same id for the ExoPlayer; this copy is only what the menu marks.
 */
object AudioRoute {
    var pickedId by mutableStateOf<Int?>(null)
}

private fun isBluetoothOutput(type: Int): Boolean = when {
    type == AudioDeviceInfo.TYPE_BLUETOOTH_A2DP -> true
    Build.VERSION.SDK_INT >= 28 && type == AudioDeviceInfo.TYPE_HEARING_AID -> true
    Build.VERSION.SDK_INT >= 31 && (type == AudioDeviceInfo.TYPE_BLE_HEADSET || type == AudioDeviceInfo.TYPE_BLE_SPEAKER) -> true
    Build.VERSION.SDK_INT >= 33 && type == AudioDeviceInfo.TYPE_BLE_BROADCAST -> true
    else -> false
}

/** The Bluetooth headphones / speakers connected now; the same device reached over two profiles is listed once. */
fun connectedBluetoothOutputs(context: Context, fallbackName: String): List<BluetoothOutput> {
    val manager = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
    return manager.getDevices(AudioManager.GET_DEVICES_OUTPUTS)
        .filter { isBluetoothOutput(it.type) }
        .map { BluetoothOutput(it.id, it.productName?.toString()?.takeIf { name -> name.isNotBlank() } ?: fallbackName) }
        .distinctBy { it.name }
}

/** The phone's own speaker (or the earpiece-less equivalent), or null on a device without one. */
fun builtInSpeakerId(context: Context): Int? {
    val manager = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
    return manager.getDevices(AudioManager.GET_DEVICES_OUTPUTS).firstOrNull { it.type == AudioDeviceInfo.TYPE_BUILTIN_SPEAKER }?.id
}

/**
 * The output the system plays music on when nothing was picked: Android 13+ says so; before that a connected
 * Bluetooth output is what the system uses, so the first one is assumed.
 */
fun systemMusicOutputId(context: Context, bluetooth: List<BluetoothOutput>): Int? {
    if (Build.VERSION.SDK_INT >= 33) {
        val manager = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        val attributes = AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).build()
        return runCatching { manager.getAudioDevicesForAttributes(attributes).firstOrNull()?.id }.getOrNull()
    }
    return bluetooth.firstOrNull()?.id
}

/** The connected Bluetooth outputs, kept up to date while [active] (headphones connecting / disconnecting). */
@Composable
fun rememberBluetoothOutputs(active: Boolean, fallbackName: String): List<BluetoothOutput> {
    val context = LocalContext.current
    var outputs by remember { mutableStateOf(emptyList<BluetoothOutput>()) }
    DisposableEffect(active) {
        if (!active) return@DisposableEffect onDispose { }
        val manager = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        fun refresh() {
            outputs = connectedBluetoothOutputs(context, fallbackName)
        }
        refresh()
        val callback = object : AudioDeviceCallback() {
            override fun onAudioDevicesAdded(addedDevices: Array<out AudioDeviceInfo>) = refresh()
            override fun onAudioDevicesRemoved(removedDevices: Array<out AudioDeviceInfo>) = refresh()
        }
        manager.registerAudioDeviceCallback(callback, Handler(Looper.getMainLooper()))
        onDispose { manager.unregisterAudioDeviceCallback(callback) }
    }
    return outputs
}
