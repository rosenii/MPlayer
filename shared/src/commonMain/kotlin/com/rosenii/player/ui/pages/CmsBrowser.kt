package com.rosenii.player.ui.pages

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.rosenii.player.network.*
import com.rosenii.player.resources.*
import com.rosenii.player.ui.PageHorizontalPadding
import kotlinx.coroutines.*
import org.jetbrains.compose.resources.stringResource
import top.yukonga.miuix.kmp.basic.*

class CmsBrowser(private val fetch: suspend (String) -> String) {
    var site by mutableStateOf<VodSite?>(null)
        private set
    var input by mutableStateOf("")
    var loading by mutableStateOf(false)
        private set
    var failed by mutableStateOf(false)
        private set
    var categories by mutableStateOf<List<Pair<String, String>>>(emptyList())
        private set
    var videos by mutableStateOf<List<CmsVideo>>(emptyList())
        private set
    var detail by mutableStateOf<CmsVideo?>(null)
        private set
    var more by mutableStateOf(false)
        private set
    private var query = ""
    private var category = ""
    private var page = 0
    private var task: Job? = null
    private var wanted: CmsVideo? = null

    fun open(scope: CoroutineScope, source: VodSite) {
        site = source
        categories = emptyList()
        input = ""
        browse(scope)
    }
    fun back() {
        task?.cancel()
        loading = false
        failed = false
        if (wanted != null) {
            wanted = null
            detail = null
        } else site = null
    }
    fun browse(scope: CoroutineScope, term: String = "", type: String = "") {
        query = term.trim()
        category = type
        input = query
        page = 0
        more = false
        videos = emptyList()
        wanted = null
        detail = null
        load(scope)
    }
    fun choose(scope: CoroutineScope, video: CmsVideo) {
        wanted = video
        load(scope)
    }
    fun load(scope: CoroutineScope) {
        val api = site?.api ?: return
        task?.cancel()
        val target = wanted
        val next = page + 1
        loading = true
        failed = false
        task = scope.launch {
            try {
                if (target != null && target.sources.isNotEmpty()) {
                    detail = target
                    return@launch
                }
                val url = CmsCatalog.url(api, next, query, category, target?.id.orEmpty())
                val raw = fetch(url)
                val result = withContext(Dispatchers.Default) { CmsCatalog.parse(raw, next) }
                ensureActive()
                if (target != null) {
                    detail = result.videos.first { it.id == target.id }
                } else {
                    if (result.categories.isNotEmpty()) categories = result.categories
                    val unique = (videos + result.videos).distinctBy { it.id }
                    more = result.more && unique.size > videos.size
                    videos = unique
                    page = next
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                failed = true
            } finally {
                if (isActive) loading = false
            }
        }
    }
}

internal fun LazyListScope.cmsList(browser: CmsBrowser, scope: CoroutineScope,
                                   play: (List<Pair<String, String>>, Int) -> Unit) {
    val site = browser.site ?: return
    val detail = browser.detail
    item("cms:header") {
        Column(Modifier.padding(horizontal = PageHorizontalPadding)) {
            Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                TextButton(text = stringResource(Res.string.player_back), onClick = browser::back)
                Text(text = detail?.title ?: site.name, modifier = Modifier.padding(start = 12.dp))
            }
            if (detail == null) {
                Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                    Box(Modifier.weight(1f)) {
                        NetworkTextField(stringResource(Res.string.search_label_videos), browser.input, { browser.input = it })
                    }
                    TextButton(text = stringResource(Res.string.action_search), onClick = { browser.browse(scope, browser.input) })
                }
                Row(Modifier.horizontalScroll(rememberScrollState())) {
                    TextButton(text = stringResource(Res.string.vod_latest), onClick = { browser.browse(scope) })
                    browser.categories.forEach { (id, name) ->
                        TextButton(text = name, onClick = { browser.browse(scope, type = id) })
                    }
                }
            }
        }
    }
    if (detail != null) {
        item("cms:shared-detail") {
            val backdrop = top.yukonga.miuix.kmp.blur.rememberLayerBackdrop()
            val detailState = SharedMediaDetailState(
                title = detail.title,
                seasons = detail.sources.map { line ->
                    SharedDetailSeason(line.name, line.name, line.episodes.mapIndexed { index, episode ->
                        SharedDetailEpisode(
                            id = "${line.name}:$index:${episode.second}",
                            title = listOf(detail.title, episode.first).filter { it.isNotBlank() }.joinToString(" · "),
                            playable = SubscriptionContent.remote(episode.second),
                        )
                    })
                },
            )
            SharedMediaDetail(
                state = detailState, backdrop = backdrop, onBack = browser::back,
                onSeason = {},
                onEpisode = { episode ->
                    detail.sources.flatMap { it.episodes }.firstOrNull { pair ->
                        "${detail.title} · ${pair.first}" == episode.title
                    }?.let { play(listOf(it), 0) }
                }, onFavorite = {}, onMore = {},
            )
        }
        return
        /*
        val playable = detail.sources.map { line ->
            line.name to line.episodes.filter { SubscriptionContent.remote(it.second) }.map { (title, url) ->
                listOf(detail.title, title).filter { it.isNotBlank() }.joinToString(" · ") to url
            }
        }.filter { it.second.isNotEmpty() }
        if (playable.isEmpty()) item { SmallTitle(text = stringResource(Res.string.remote_play_failed)) }
        for ((line, episodes) in playable) {
            item { SmallTitle(text = line) }
            items(episodes.size) { index ->
                Card(modifier = Modifier.padding(horizontal = PageHorizontalPadding).padding(bottom = 8.dp)) {
                    BasicComponent(title = episodes[index].first, onClick = { play(episodes, index) })
                }
            }
        }
        */
    } else {
        items(browser.videos, key = { "cms:${it.id}" }) { video ->
            Card(modifier = Modifier.padding(horizontal = PageHorizontalPadding).padding(bottom = 8.dp)) {
                BasicComponent(title = video.title, summary = video.remarks, onClick = { browser.choose(scope, video) })
            }
        }
        item("cms:footer") {
            when {
                browser.loading -> InfiniteProgressIndicator()
                browser.failed -> TextButton(text = stringResource(Res.string.remote_retry), onClick = { browser.load(scope) })
                browser.videos.isEmpty() -> SmallTitle(text = stringResource(Res.string.search_empty))
                browser.more -> TextButton(text = stringResource(Res.string.aggregate_load_more), onClick = { browser.load(scope) })
            }
        }
    }
}
