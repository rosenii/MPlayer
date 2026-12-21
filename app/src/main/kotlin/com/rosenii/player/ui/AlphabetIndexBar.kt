@file:JvmName("AndroidAlphabetIndexBarKt")

package com.rosenii.player.ui

import android.icu.text.Transliterator
import java.util.concurrent.ConcurrentHashMap

private val hanToLatin: Transliterator? by lazy {
    try {
        Transliterator.getInstance("Han-Latin; Latin-ASCII")
    } catch (_: Exception) {
        null
    }
}

/** Index letter by first character: a library repeats the same few hundred characters, ICU is slow per call. */
private val letterOfChar = ConcurrentHashMap<Char, String>()

/** "A".."Z" for the first letter of [text] (Chinese by pinyin), "#" for digits, symbols and the rest. */
internal fun indexLetter(text: String): String {
    val first = text.trim().firstOrNull() ?: return "#"
    return letterOfChar.getOrPut(first) {
        val latin = if (first.code < 128) first.toString() else {
            try {
                hanToLatin?.transliterate(first.toString()).orEmpty()
            } catch (_: Exception) {
                ""
            }
        }
        val c = latin.firstOrNull { it.isLetter() }?.uppercaseChar()
        if (c != null && c in 'A'..'Z') c.toString() else "#"
    }
}
