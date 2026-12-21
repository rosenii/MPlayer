package com.rosenii.player.ui

import android.content.Context
import android.widget.Toast
import androidx.compose.runtime.compositionLocalOf
import com.rosenii.player.R

/** The standard answer to touching a locked Pro feature. */
fun Context.toastProLocked() {
    Toast.makeText(this, getString(R.string.pro_locked_toast), Toast.LENGTH_SHORT).show()
}
