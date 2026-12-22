package com.rosenii.player.network

import kotlinx.serialization.json.*

data class VodLine(val name: String, val episodes: List<Pair<String, String>>)

data class CmsVideo(val id: String, val title: String, val remarks: String, val sources: List<VodLine>, val poster: String = "",
    val genre: String = "", val actor: String = "")
data class CmsPage(val videos: List<CmsVideo>, val categories: List<Pair<String, String>>, val more: Boolean)

object CmsCatalog {
    fun lines(playFrom: String, playUrl: String): List<VodLine> {
        val names = playFrom.split("$$$")
        return playUrl.split("$$$").mapIndexedNotNull { index, group ->
            val episodes = group.split('#').mapNotNull { segment ->
                val cut = segment.indexOf('$')
                val title = if (cut < 0) "" else segment.substring(0, cut).trim()
                val url = (if (cut < 0) segment else segment.substring(cut + 1)).trim()
                if (url.isEmpty()) null else title to url
            }
            if (episodes.isEmpty()) null else VodLine(names.getOrNull(index)?.trim().orEmpty().ifBlank { "${index + 1}" }, episodes)
        }
    }

    private fun encode(value: String) = buildString {
        val hex = "0123456789ABCDEF"
        for (byte in value.encodeToByteArray()) {
            val n = byte.toInt() and 255
            val ch = n.toChar()
            if (ch in '0'..'9' || ch in 'a'..'z' || ch in 'A'..'Z' || ch in "-._~") append(ch)
            else append('%').append(hex[n shr 4]).append(hex[n and 15])
        }
    }

    fun url(api: String, page: Int, query: String = "", category: String = "", id: String = ""): String {
        require(SubscriptionContent.remote(api) && page > 0)
        val base = api.substringBefore('#')
        val args = base.substringAfter('?', "").split('&').filter { it.isNotBlank() && it.substringBefore('=') !in setOf("ac", "pg", "ids", "t", "wd") }.toMutableList()
        args += "ac=detail"
        if (id.isNotBlank()) args += "ids=" + encode(id) else {
            args += "pg=$page"
            if (query.isNotBlank()) args += "wd=" + encode(query.trim())
            else if (category.isNotBlank()) args += "t=" + encode(category)
        }
        return base.substringBefore('?') + "?" + args.joinToString("&")
    }

    fun parse(text: String, page: Int): CmsPage {
        val root = Json.parseToJsonElement(text.removePrefix("\uFEFF").trim()).jsonObject
        fun JsonObject.str(key: String) = (get(key) as? JsonPrimitive)?.contentOrNull.orEmpty().trim()
        val categories = (root["class"] as? JsonArray).orEmpty().filterIsInstance<JsonObject>().map {
            it.str("type_id") to it.str("type_name")
        }.filter { it.first.isNotBlank() && it.second.isNotBlank() }.distinctBy { it.first }
        val videos = (root["list"] as? JsonArray).orEmpty().filterIsInstance<JsonObject>().mapNotNull {
            val id = it.str("vod_id").ifBlank { return@mapNotNull null }
            CmsVideo(id, it.str("vod_name").ifBlank { id }, it.str("vod_remarks"),
                lines(it.str("vod_play_from"), it.str("vod_play_url")), it.str("vod_pic"),
                it.str("type_name").ifBlank { it.str("vod_class").substringBefore(',') }, it.str("vod_actor"))
        }.distinctBy { it.id }
        require(root["list"] is JsonArray || categories.isNotEmpty())
        return CmsPage(videos, categories, videos.isNotEmpty() && (root.str("pagecount").toIntOrNull()?.let { it > page } ?: true))
    }
}
