package com.rosenii.player.ui

import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.toComposeImageBitmap
import java.text.Collator
import org.jetbrains.skia.Image

actual fun decodeArtwork(bytes: ByteArray): ImageBitmap? =
    runCatching { Image.makeFromEncoded(bytes).toComposeImageBitmap() }.getOrNull()

actual fun decodeCardArtwork(bytes: ByteArray): ImageBitmap? = decodeArtwork(bytes)

internal actual fun <T> List<T>.sortByLocalizedName(ascending: Boolean, name: (T) -> String): List<T> {
    val collator = Collator.getInstance()
    val comparator = Comparator<T> { left, right -> collator.compare(name(left), name(right)) }
    return sortedWith(if (ascending) comparator else comparator.reversed())
}
