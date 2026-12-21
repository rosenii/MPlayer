package com.rosenii.player.ui.pages

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.rosenii.player.library.MediaEntry
import com.rosenii.player.network.*
import com.rosenii.player.resources.*
import com.rosenii.player.ui.MediaRowCard
import com.rosenii.player.ui.PageHorizontalPadding
import kotlinx.coroutines.*
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.stringResource
import top.yukonga.miuix.kmp.basic.*

internal class PluginSearch(private val client: MusicFreeClient) {
    var query by mutableStateOf("")
    var results by mutableStateOf<List<MusicFreeClient.Song>>(emptyList())
    var more by mutableStateOf(false)
    var busy by mutableStateOf(false)
    var error by mutableStateOf<StringResource?>(null)
    private var source: MusicFreeClient.Source? = null
    private var page = 0
    private var job: Job? = null

    fun clear() {
        job?.cancel(); job = null
        source = null; page = 0; more = false; busy = false; error = null; results = emptyList()
    }
    private fun run(scope: CoroutineScope, failure: StringResource, action: suspend () -> Unit) {
        job?.cancel()
        busy = true
        error = null
        job = scope.launch {
            try { action() }
            catch (e: CancellationException) { if (isActive) error = failure else throw e }
            catch (_: Exception) { error = failure }
            finally { if (isActive) busy = false }
        }
    }
    fun search(scope: CoroutineScope, entry: Subscription, plugin: MusicPlugin, append: Boolean) {
        if (!append) clear()
        val keyword = query.trim()
        if (keyword.isEmpty()) return
        run(scope, if (append) Res.string.music_search_more_failed else Res.string.music_search_failed) {
            val active = source ?: client.load(entry, plugin)
            val next = client.search(active, keyword, page + 1)
            currentCoroutineContext().ensureActive()
            val old = results.mapTo(hashSetOf()) { it.id }
            val fresh = next.songs.filterNot { it.id in old }
            source = active
            results = results + fresh
            page++
            more = !next.end && fresh.isNotEmpty()
            if (results.isEmpty()) error = Res.string.search_empty
        }
    }
    fun play(scope: CoroutineScope, song: MusicFreeClient.Song, start: (String, MediaEntry) -> Unit) {
        val active = source ?: return
        run(scope, Res.string.remote_play_failed) {
            val url = client.resolve(active, song)
            currentCoroutineContext().ensureActive()
            start(url, song.entry)
        }
    }
}

internal fun LazyListScope.pluginSearch(entries: List<Subscription>, search: PluginSearch, scope: CoroutineScope,
                                       play: (String, MediaEntry) -> Unit) {
    val sources = entries.filter { it.enabled }.flatMap { entry ->
        entry.plugins.filterNot { it.pluginKey in entry.disabledPlugins }.map { entry to it }
    }.distinctBy { it.first.id to it.second.pluginKey }
    if (sources.isEmpty()) return
    item("plugins:search") {
        SmallTitle(text = stringResource(Res.string.music_search_audio))
        Column(Modifier.padding(horizontal = PageHorizontalPadding)) {
            NetworkTextField(stringResource(Res.string.search_label_music), search.query, { search.clear(); search.query = it })
            if (search.busy) InfiniteProgressIndicator()
            search.error?.let { NetworkFieldHint(stringResource(it)) }
        }
    }
    items(sources) { (entry, plugin) ->
        Card(Modifier.padding(horizontal = PageHorizontalPadding).padding(bottom = 8.dp)) {
            BasicComponent(title = plugin.name, summary = entry.name,
                onClick = { search.search(scope, entry, plugin, false) })
        }
    }
    items(search.results, key = { it.entry.uri }) { song ->
        MediaRowCard(entry = song.entry, description = song.entry.artist, showPlayNext = false,
            onClick = { search.play(scope, song, play) })
    }
    if (search.more && !search.busy) item("plugins:more") {
        TextButton(text = stringResource(Res.string.aggregate_load_more), onClick = {
            val uri = search.results.firstOrNull()?.entry?.uri
            sources.firstOrNull { (entry, plugin) -> uri?.startsWith("audiosrc:${entry.id}:${plugin.pluginKey}:") == true }
                ?.let { (entry, plugin) -> search.search(scope, entry, plugin, true) }
        })
    }
}
