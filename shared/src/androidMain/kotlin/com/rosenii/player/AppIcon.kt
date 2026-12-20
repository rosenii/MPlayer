package com.rosenii.player

import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.painter.BitmapPainter
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.platform.LocalContext

/** The launcher icon is adaptive: draw it into a bitmap instead of asking for a plain resource. */
@Composable
actual fun rememberAppIcon(): Painter? {
    val context = LocalContext.current
    return remember(context) {
        runCatching {
            val size = 512
            val drawable = context.packageManager.getApplicationIcon(context.packageName)
            val bitmap = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
            drawable.setBounds(0, 0, size, size)
            drawable.draw(Canvas(bitmap))
            BitmapPainter(bitmap.asImageBitmap())
        }.getOrNull()
    }
}
