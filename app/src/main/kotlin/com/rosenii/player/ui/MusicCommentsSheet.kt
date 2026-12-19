package com.rosenii.player.ui

import android.text.format.DateFormat
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.rosenii.player.R
import com.rosenii.player.network.AudioSource
import com.rosenii.player.network.MusicPluginEngine
import com.rosenii.player.network.PluginComment
import kotlinx.coroutines.CancellationException
import top.yukonga.miuix.kmp.basic.InfiniteProgressIndicator
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.blur.Backdrop
import top.yukonga.miuix.kmp.glass.GlassBottomSheet
import top.yukonga.miuix.kmp.theme.MiuixTheme
import java.util.Date

/** What the comments sheet shows while / after asking the music source. */
private sealed interface CommentsState {
    data object Loading : CommentsState
    data object Unsupported : CommentsState
    data class Failed(val message: String) : CommentsState
    data class Done(val comments: List<PluginComment>, val isEnd: Boolean, val page: Int, val loadingMore: Boolean = false) : CommentsState
}

/**
 * 评论: a glass bottom sheet with the comments the music source (the plugin's `getMusicComments`) has for the
 * song whose own item is [raw]; the next page is asked for as the end of the list comes into view.
 */
@Composable
fun MusicCommentsSheet(
    show: Boolean,
    onDismiss: () -> Unit,
    backdrop: Backdrop,
    source: AudioSource?,
    raw: String,
) {
    var state by remember { mutableStateOf<CommentsState>(CommentsState.Loading) }
    var reload by remember { mutableIntStateOf(0) }
    val listState = rememberLazyListState()

    // Asked afresh every time the sheet opens (or the song changes while it is shown).
    LaunchedEffect(show, source?.key, raw, reload) {
        if (!show) return@LaunchedEffect
        state = CommentsState.Loading
        if (source == null) {
            state = CommentsState.Unsupported
            return@LaunchedEffect
        }
        state = try {
            val first = MusicPluginEngine.comments(source, raw, 1)
            if (first == null) CommentsState.Unsupported else CommentsState.Done(first.comments, first.isEnd, 1)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            CommentsState.Failed(e.message.orEmpty())
        }
    }

    LaunchedEffect(show, source?.key, raw) {
        if (!show || source == null) return@LaunchedEffect
        snapshotFlow {
            val info = listState.layoutInfo
            val last = info.visibleItemsInfo.lastOrNull()?.index ?: 0
            val done = state as? CommentsState.Done
            done != null && !done.isEnd && !done.loadingMore && last >= info.totalItemsCount - 3
        }.collect { wantMore ->
            val done = state as? CommentsState.Done
            if (wantMore && done != null) {
                state = done.copy(loadingMore = true)
                state = try {
                    val next = MusicPluginEngine.comments(source, raw, done.page + 1)
                    val known = done.comments.mapTo(HashSet()) { it.id.ifEmpty { it.text } }
                    val fresh = next?.comments.orEmpty().filter { it.id.ifEmpty { it.text } !in known }
                    // A page with nothing new ends the list (some plugins ignore the page number).
                    CommentsState.Done(done.comments + fresh, next == null || next.isEnd || fresh.isEmpty(), done.page + 1)
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Exception) {
                    done.copy(isEnd = true, loadingMore = false)
                }
            }
        }
    }

    GlassBottomSheet(
        material = AppGlass.sheetMaterial(), stroke = AppGlass.sheetStroke(),
        show = show,
        onDismissRequest = onDismiss,
        backdrop = backdrop,
        title = stringResource(R.string.music_comments),
    ) {
        Box(
            modifier = Modifier.fillMaxWidth().heightIn(min = 160.dp, max = 520.dp).padding(horizontal = 16.dp),
        ) {
            when (val current = state) {
                CommentsState.Loading -> Box(Modifier.fillMaxWidth().padding(vertical = 48.dp), Alignment.Center) {
                    InfiniteProgressIndicator()
                }

                CommentsState.Unsupported -> CommentsMessage(stringResource(R.string.music_comments_unsupported))
                is CommentsState.Failed -> CommentsMessage(stringResource(R.string.music_comments_failed))
                is CommentsState.Done -> if (current.comments.isEmpty()) {
                    CommentsMessage(stringResource(R.string.music_comments_empty))
                } else {
                    LazyColumn(state = listState, modifier = Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(18.dp)) {
                        itemsIndexed(current.comments, key = { index, c -> "$index|${c.id}" }) { _, comment ->
                            CommentRow(comment)
                        }
                        if (current.loadingMore) {
                            item(key = "more") {
                                Box(Modifier.fillMaxWidth().padding(vertical = 12.dp), Alignment.Center) { InfiniteProgressIndicator() }
                            }
                        }
                        item(key = "end") { Box(Modifier.padding(bottom = 24.dp)) }
                    }
                }
            }
        }
    }
}

@Composable
private fun CommentsMessage(text: String) {
    Box(Modifier.fillMaxWidth().padding(vertical = 48.dp), Alignment.Center) {
        Text(
            text = text,
            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
            fontSize = 14.sp,
            textAlign = TextAlign.Center,
        )
    }
}

@Composable
private fun CommentRow(comment: PluginComment) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val summary = MiuixTheme.colorScheme.onSurfaceVariantSummary
    val meta = remember(comment) {
        listOfNotNull(
            comment.createAt.takeIf { it > 0 }?.let { DateFormat.getMediumDateFormat(context).format(Date(it)) },
            comment.location,
        ).joinToString(" · ")
    }
    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        CoverUrlImage(url = comment.avatar, modifier = Modifier.size(36.dp), cornerRadius = 18.dp, iconSize = 18.dp)
        Column(modifier = Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = comment.nickName,
                    color = summary,
                    fontSize = 13.sp,
                    maxLines = 1,
                    modifier = Modifier.weight(1f),
                )
                if (comment.likes > 0) {
                    Text(text = "♥ ${comment.likes}", color = summary, fontSize = 12.sp)
                }
            }
            Text(
                text = comment.text,
                color = MiuixTheme.colorScheme.onSurface,
                fontSize = 15.sp,
                modifier = Modifier.padding(top = 4.dp),
            )
            if (meta.isNotEmpty()) {
                Text(text = meta, color = summary, fontSize = 11.sp, modifier = Modifier.padding(top = 4.dp))
            }
            comment.replies.take(3).forEach { reply ->
                Text(
                    text = "${reply.nickName}: ${reply.text}",
                    color = summary,
                    fontSize = 13.sp,
                    modifier = Modifier.padding(top = 6.dp),
                )
            }
        }
    }
}
