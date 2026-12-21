package com.rosenii.player.ui

import platform.Foundation.NSString
import platform.Foundation.localizedCompare

@Suppress("CAST_NEVER_SUCCEEDS")
internal actual fun <T> List<T>.sortByLocalizedName(ascending: Boolean, name: (T) -> String): List<T> {
    val comparator = Comparator<T> { left, right ->
        (name(left) as NSString).localizedCompare(name(right)).toInt()
    }
    return sortedWith(if (ascending) comparator else comparator.reversed())
}
