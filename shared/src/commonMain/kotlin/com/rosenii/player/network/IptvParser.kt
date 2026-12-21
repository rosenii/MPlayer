package com.rosenii.player.network

import kotlinx.serialization.json.*

/** One channel of an IPTV list. [urls] holds every source of the channel; the first one is played first. */
data class LiveChannel(
    val name: String,
    val group: String,
    val urls: List<String>,
    val logo: String? = null,
)

/**
 * What the player needs while a live channel plays: the whole channel list, the playing channel and the
 * source (of that channel) in use. Switching channel or source makes a new session.
 */
data class LiveSession(
    val title: String,
    val channels: List<LiveChannel>,
    val index: Int,
    val sourceIndex: Int = 0,
) {
    val channel: LiveChannel? get() = channels.getOrNull(index)
    val url: String? get() = channel?.urls?.getOrNull(sourceIndex)
}

/** Reads the text of an IPTV channel list: M3U / M3U8, or TXT (`分组,#genre#` then `名称,地址` lines). */
object IptvParser {
    private val ATTR = Regex("""([A-Za-z0-9_-]+)="([^"]*)"""")
    private const val UNGROUPED = "—"

    fun parse(text: String, ungrouped: String = UNGROUPED): List<LiveChannel> {
        val t = text.trimStart('﻿', ' ', '\n', '\r', '\t')
        val list = if (t.startsWith("#EXTM3U") || t.contains("#EXTINF")) parseM3u(t, ungrouped) else parseTxt(t, ungrouped)
        return list.filter { it.urls.isNotEmpty() }
    }

    private fun parseM3u(text: String, ungrouped: String): List<LiveChannel> {
        val result = ArrayList<LiveChannel>()
        var name: String? = null
        var group: String? = null
        var logo: String? = null
        var groupLine: String? = null
        for (raw in text.lineSequence()) {
            val line = raw.trim()
            if (line.isEmpty()) continue
            when {
                line.startsWith("#EXTINF", ignoreCase = true) -> {
                    val attrs = ATTR.findAll(line).associate { it.groupValues[1].lowercase() to it.groupValues[2] }
                    name = line.substringAfterLast(',', "").trim().ifEmpty { attrs["tvg-name"] }
                    group = attrs["group-title"]?.trim()?.ifEmpty { null }
                    logo = attrs["tvg-logo"]?.trim()?.ifEmpty { null }
                }

                line.startsWith("#EXTGRP:", ignoreCase = true) -> groupLine = line.substringAfter(':').trim()
                line.startsWith("#") -> Unit
                else -> {
                    val channelName = name ?: line.substringAfterLast('/').substringBefore('?')
                    val channelGroup = group ?: groupLine ?: ungrouped
                    // Same name and group again: another source of the channel that was just read.
                    val last = result.lastOrNull()
                    if (last != null && last.name == channelName && last.group == channelGroup) {
                        result[result.lastIndex] = last.copy(urls = last.urls + splitUrls(line))
                    } else {
                        result += LiveChannel(channelName, channelGroup, splitUrls(line), logo)
                    }
                    name = null
                    group = null
                    logo = null
                }
            }
        }
        return result
    }

    private fun parseTxt(text: String, ungrouped: String): List<LiveChannel> {
        val result = ArrayList<LiveChannel>()
        var group = ungrouped
        for (raw in text.lineSequence()) {
            val line = raw.trim()
            if (line.isEmpty() || line.startsWith("//") || line.startsWith("#")) continue
            val comma = line.indexOf(',')
            if (comma <= 0) continue
            val left = line.substring(0, comma).trim()
            val right = line.substring(comma + 1).trim()
            if (right.equals("#genre#", ignoreCase = true)) {
                group = left.ifEmpty { ungrouped }
            } else if (right.contains("://")) {
                val last = result.lastOrNull()
                if (last != null && last.name == left && last.group == group) {
                    result[result.lastIndex] = last.copy(urls = last.urls + splitUrls(right))
                } else {
                    result += LiveChannel(left, group, splitUrls(right))
                }
            }
        }
        return result
    }

    /** `a#b` is one channel with two sources (TVBox convention). */
    private fun splitUrls(text: String): List<String> =
        text.split('#').map { it.trim().substringBefore('$') }.filter { it.contains("://") }

    fun parseInline(text: String, ungrouped: String = UNGROUPED): List<LiveChannel> {
        val root = Json.parseToJsonElement(text).jsonObject
        fun JsonObject.text(key: String) = (get(key) as? JsonPrimitive)?.contentOrNull.orEmpty()
        fun channel(o: JsonObject, group: String): LiveChannel? {
            val name = o.text("name").ifBlank { return null }
            val urls = (o["urls"] as? JsonArray)?.mapNotNull { (it as? JsonPrimitive)?.contentOrNull }
                ?: listOf(o.text("url"))
            val sources = urls.flatMap(::splitUrls)
            return if (sources.isEmpty()) null else LiveChannel(name, group, sources, o.text("logo").ifBlank { null })
        }
        return buildList {
            for (g in (root["channels"] as? JsonArray).orEmpty().filterIsInstance<JsonObject>()) {
                val inner = (g["channel"] ?: g["channels"]) as? JsonArray
                if (inner == null) channel(g, root.text("group").ifBlank { ungrouped })?.let(::add)
                else for (item in inner.filterIsInstance<JsonObject>()) {
                    channel(item, g.text("group").ifBlank { ungrouped })?.let(::add)
                }
            }
        }
    }
}
