package com.rosenii.player.desktop

/** True when the release tag [latest] ("v1.4.10") is a higher version than [current] ("1.4.9"). */
internal fun isNewerVersion(latest: String, current: String): Boolean {
    fun parts(text: String): List<Int>? = text.trim().removePrefix("v").removePrefix("V")
        .substringBefore('-').substringBefore('+')
        .split('.')
        .map { it.toIntOrNull() ?: return null }
    val new = parts(latest) ?: return false
    val old = parts(current) ?: return false
    for (index in 0 until maxOf(new.size, old.size)) {
        val difference = new.getOrElse(index) { 0 } - old.getOrElse(index) { 0 }
        if (difference != 0) return difference > 0
    }
    return false
}
