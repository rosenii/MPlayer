package com.rosenii.player.ui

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
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.rosenii.player.network.CommentPage
import com.rosenii.player.network.PluginComment
import com.rosenii.player.resources.Res
import com.rosenii.player.resources.music_comments
import com.rosenii.player.resources.music_comments_empty
import com.rosenii.player.resources.music_comments_failed
import com.rosenii.player.resources.music_comments_unsupported
import kotlinx.coroutines.CancellationException
import org.jetbrains.compose.resources.stringResource
import top.yukonga.miuix.kmp.basic.InfiniteProgressIndicator
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.blur.Backdrop
import top.yukonga.miuix.kmp.glass.GlassBottomSheet
import top.yukonga.miuix.kmp.theme.MiuixTheme

/** What the comments sheet shows while / after asking the music source. */
private sealed interface CommentsState {
    data object Loading : CommentsState
    data object Unsupported : CommentsState
    data class Failed(val message: String) : CommentsState
    data class Done(val comments: List<PluginComment>, val isEnd: Boolean, val page: Int, val loadingMore: Boolean = false) : CommentsState
}

/**
 * 评论: a glass bottom sheet with the comments of a music-source song. The platform supplies the plugin call
 * ([loadComments] -> one page) and the date format; the sheet, paging and rows are shared.
 */
@Composable
fun MusicCommentsSheet(
    show: Boolean,
    onDismiss: () -> Unit,
    backdrop: Backdrop?,
    sourceKey: String?,
    loadComments: (suspend (page: Int) -> CommentPage?)?,
    formatDate: (Long) -> String,
) {
    var state by remember { mutableStateOf<CommentsState>(CommentsState.Loading) }
    var reload by remember { mutableIntStateOf(0) }
    val listState = rememberLazyListState()

    // Asked afresh every time the sheet opens (or the song changes while it is shown).
    LaunchedEffect(show, sourceKey, reload) {
        if (!show) return@LaunchedEffect
        state = CommentsState.Loading
        if (sourceKey == null || loadComments == null) {
            state = CommentsState.Unsupported
            return@LaunchedEffect
        }
        state = try {
            val first = loadComments(1)
            if (first == null) CommentsState.Unsupported else CommentsState.Done(first.comments, first.isEnd, 1)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            CommentsState.Failed(e.message.orEmpty())
        }
    }

    LaunchedEffect(show, sourceKey) {
        if (!show || sourceKey == null || loadComments == null) return@LaunchedEffect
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
                    val next = loadComments(done.page + 1)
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
        material = AppGlass.sheetMaterial(),
        stroke = AppGlass.sheetStroke(),
        show = show,
        onDismissRequest = onDismiss,
        backdrop = backdrop,
        title = stringResource(Res.string.music_comments),
    ) {
        Box(
            modifier = Modifier.fillMaxWidth().heightIn(min = 160.dp, max = 520.dp).padding(horizontal = 16.dp),
        ) {
            when (val current = state) {
                CommentsState.Loading -> Box(Modifier.fillMaxWidth().padding(vertical = 48.dp), Alignment.Center) {
                    InfiniteProgressIndicator()
                }

                CommentsState.Unsupported -> CommentsMessage(stringResource(Res.string.music_comments_unsupported))
                is CommentsState.Failed -> CommentsMessage(stringResource(Res.string.music_comments_failed))
                is CommentsState.Done -> if (current.comments.isEmpty()) {
                    CommentsMessage(stringResource(Res.string.music_comments_empty))
                } else {
                    LazyColumn(state = listState, modifier = Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(18.dp)) {
                        itemsIndexed(current.comments, key = { index, c -> "$index|${c.id}" }) { _, comment ->
                            CommentRow(comment, formatDate)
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
private fun CommentRow(comment: PluginComment, formatDate: (Long) -> String) {
    val summary = MiuixTheme.colorScheme.onSurfaceVariantSummary
    val meta = remember(comment, formatDate) {
        listOfNotNull(
            comment.createAt.takeIf { it > 0 }?.let(formatDate),
            comment.location,
        ).joinToString(" · ")
    }
    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        RemoteImage(url = comment.avatar, modifier = Modifier.size(36.dp), cornerRadius = 18.dp)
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
