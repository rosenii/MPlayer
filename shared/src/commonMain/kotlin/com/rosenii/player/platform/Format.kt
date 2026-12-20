package com.rosenii.player

import kotlin.math.abs
import kotlin.math.pow
import kotlin.math.roundToLong

/** `"%.{decimals}f".format(value)` for common code (String.format is JVM-only). Rounds half away from zero. */
fun formatFixed(value: Float, decimals: Int): String = formatFixed(value.toDouble(), decimals)

fun formatFixed(value: Double, decimals: Int): String {
    if (value.isNaN()) return "NaN"
    if (value.isInfinite()) return if (value > 0) "Infinity" else "-Infinity"
    if (decimals <= 0) return value.roundToLong().toString()
    val scale = 10.0.pow(decimals)
    val scaled = (abs(value) * scale).roundToLong()
    val negative = value < 0 && scaled != 0L
    val whole = scaled / scale.toLong()
    val fraction = (scaled % scale.toLong()).toString().padStart(decimals, '0')
    return (if (negative) "-" else "") + whole + "." + fraction
}
