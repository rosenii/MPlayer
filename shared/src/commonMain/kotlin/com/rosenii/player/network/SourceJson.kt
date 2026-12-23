@file:OptIn(kotlinx.serialization.ExperimentalSerializationApi::class)

package com.rosenii.player.network

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/** Lenient reading of the JSON that sites and subscriptions hand out (numbers as strings, trailing commas, …). */
internal val SourceJson = Json {
    isLenient = true
    allowTrailingComma = true
}

internal fun parseObject(text: String): JsonObject =
    SourceJson.parseToJsonElement(text.trim().trimStart('\uFEFF')) as? JsonObject
        ?: throw IllegalArgumentException("Not a JSON object")

internal fun parseObjectOrNull(text: String): JsonObject? = runCatching { parseObject(text) }.getOrNull()

/** The value as text: "" for a missing or null one, the JSON itself for an object or array. */
internal fun JsonElement?.asText(): String = when (this) {
    null, JsonNull -> ""
    is JsonPrimitive -> content
    else -> toString()
}

internal fun JsonObject.str(key: String): String = get(key).asText().trim()

internal fun JsonObject.int(key: String): Int {
    val value = str(key)
    return value.toIntOrNull() ?: value.toDoubleOrNull()?.toInt() ?: 0
}

internal fun JsonObject.obj(key: String): JsonObject? = get(key) as? JsonObject
internal fun JsonObject.array(key: String): JsonArray? = get(key) as? JsonArray

/** A header object (or a string holding one), cleaned. */
internal fun readHeaders(value: JsonElement?): Map<String, String> {
    val o = when (value) {
        is JsonObject -> value
        is JsonPrimitive -> if (value.isString) parseObjectOrNull(value.content) else null
        else -> null
    } ?: return emptyMap()
    return cleanHeaders(o.mapValues { it.value.asText() })
}

/** The site's `timeout` (seconds in the configuration) in milliseconds, when it has one. */
fun VodSite.timeoutMs(): Long? {
    val seconds = parseObjectOrNull(raw)?.str("timeout")?.toDoubleOrNull() ?: return null
    return if (seconds > 0.0) (seconds.coerceIn(1.0, 300.0) * 1000).toLong() else null
}

/**
 * Headers an IPTV list asks for: `ua`, `referer`, `origin` and a `header` object (which wins). They are used to
 * download the list, to check it and to play its channels.
 */
fun VodLive.requestHeaders(): Map<String, String> {
    val o = parseObjectOrNull(raw) ?: return emptyMap()
    val out = LinkedHashMap<String, String>()
    fun put(name: String, key: String) {
        o.str(key).takeIf { it.isNotEmpty() }?.let { out[name] = it }
    }
    put("User-Agent", "ua")
    put("Referer", "referer")
    put("Origin", "origin")
    out.putAll(readHeaders(o["header"]))
    return cleanHeaders(out)
}
