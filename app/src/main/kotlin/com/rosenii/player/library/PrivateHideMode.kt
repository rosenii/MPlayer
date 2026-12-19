package com.rosenii.player.library

import android.content.Context

/**
 * Settings → Advanced → Private space hiding: how local videos / music (and library folders) are hidden when they
 * are added to the private space.
 *
 * - [RealMove]: copied into the app's own storage (index encrypted) and the originals deleted from the device.
 * - [InAppOnly]: the files stay exactly where they are; the app only hides them from its own lists, so other apps
 *   and the file manager still see them.
 *
 * Only affects what is added from now on; what is already in the private space stays as it is.
 */
object PrivateHideMode {
    enum class Mode { RealMove, InAppOnly }

    private const val PREFS = "settings"
    private const val PREF = "private_hide_mode"

    private fun prefs(context: Context) = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun mode(context: Context): Mode =
        Mode.entries.getOrNull(prefs(context).getInt(PREF, 0)) ?: Mode.RealMove

    fun set(context: Context, mode: Mode) {
        prefs(context).edit().putInt(PREF, mode.ordinal).apply()
    }
}
