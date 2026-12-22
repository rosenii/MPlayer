package com.rosenii.player.library

import kotlin.time.Clock
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/** Lenient readers with the defaults of Android's org.json `opt*`, so data written by older versions reads the same. */
internal fun parseJsonObjects(raw: String): List<JsonObject> =
    (Json.parseToJsonElement(raw) as? JsonArray)?.filterIsInstance<JsonObject>().orEmpty()

internal fun JsonObject.str(key: String, default: String = ""): String =
    (this[key] as? JsonPrimitive)?.takeIf { it !is JsonNull }?.content ?: default

internal fun JsonObject.long(key: String): Long =
    str(key).let { it.toLongOrNull() ?: it.toDoubleOrNull()?.toLong() } ?: 0L

internal fun JsonObject.bool(key: String): Boolean = str(key).equals("true", ignoreCase = true)

internal fun epochMillis(): Long = Clock.System.now().toEpochMilliseconds()
