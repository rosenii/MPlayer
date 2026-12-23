package com.rosenii.player.ui

import android.content.Context
import android.content.SharedPreferences
import com.rosenii.player.SharedPreferencesStore
import com.rosenii.player.player.SubtitleStyle
import com.rosenii.player.player.VideoColor

// :shared reads and writes its settings through KeyValueStore (SharedPreferences on Android, UserDefaults on iOS). The Android
// code that predates :shared still holds a SharedPreferences or a Context; these overloads let it call the moved code unchanged.

fun LayoutSettings.Companion.read(prefs: SharedPreferences): LayoutSettings = read(SharedPreferencesStore(prefs))

fun LayoutSettings.Companion.write(prefs: SharedPreferences, settings: LayoutSettings) = write(SharedPreferencesStore(prefs), settings)

/** Loads the glass choices from the "settings" file; called once from [com.rosenii.player.PlayerApplication]. */
fun AppGlass.load(context: Context) = load(SharedPreferencesStore(context))

/** [Destination.label] is a Compose Multiplatform resource now; Android's own `stringResource` wants the R.string id. */
val Destination.labelRes: Int
    get() = when (this) {
        Destination.Home -> com.rosenii.player.R.string.nav_home
        Destination.Browse -> com.rosenii.player.R.string.nav_media
        Destination.Network -> com.rosenii.player.R.string.nav_network
        Destination.Settings -> com.rosenii.player.R.string.nav_settings
    }

fun GestureSettings.Companion.read(prefs: SharedPreferences): GestureSettings = read(SharedPreferencesStore(prefs))

fun GestureSettings.Companion.write(prefs: SharedPreferences, settings: GestureSettings) = write(SharedPreferencesStore(prefs), settings)

fun VideoColor.Companion.read(prefs: SharedPreferences): VideoColor = read(SharedPreferencesStore(prefs))

fun VideoColor.save(prefs: SharedPreferences) = save(SharedPreferencesStore(prefs))

fun SubtitleStyle.Companion.read(prefs: SharedPreferences): SubtitleStyle = read(SharedPreferencesStore(prefs))

fun SubtitleStyle.save(prefs: SharedPreferences) = save(SharedPreferencesStore(prefs))
