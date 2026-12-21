package com.rosenii.player.ui

import java.text.CollationKey
import java.text.Collator
import java.util.Locale

internal actual fun <T> List<T>.sortByLocalizedName(ascending: Boolean, name: (T) -> String): List<T> {
    // A collation key is built once per item and the keys are compared; collating the two strings afresh
    // on every comparison (n log n times) made a few thousand songs take hundreds of milliseconds.
    val collator = Collator.getInstance(Locale.getDefault())
    val keyed = map { it to collator.getCollationKey(name(it)) }
    val byKey = Comparator<Pair<T, CollationKey>> { a, b -> a.second.compareTo(b.second) }
    return keyed.sortedWith(if (ascending) byKey else byKey.reversed()).map { it.first }
}
