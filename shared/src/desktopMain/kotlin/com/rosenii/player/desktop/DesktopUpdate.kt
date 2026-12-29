package com.rosenii.player.desktop

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.unit.dp
import com.rosenii.player.AppLog
import com.rosenii.player.network.HttpClients
import com.rosenii.player.resources.*
import com.rosenii.player.ui.pages.PROJECT_URL
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.runInterruptible
import okhttp3.Request
import org.jetbrains.compose.resources.stringResource
import org.json.JSONObject
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.theme.MiuixTheme

private const val LATEST_URL = "https://api.github.com/repos/rosenii/mplayer/releases/latest"

private sealed interface UpdateState {
    data object Idle : UpdateState
    data object Checking : UpdateState
    data object Latest : UpdateState
    data object Failed : UpdateState
    class Available(val tag: String) : UpdateState
}

/** The tag of the newest release; throws when it cannot be had. */
private suspend fun latestTag(): String = runInterruptible(Dispatchers.IO) {
    val request = Request.Builder().url(LATEST_URL)
        .header("Accept", "application/vnd.github+json")
        .header("User-Agent", "MPlayer")
        .build()
    HttpClients.forPin("").newCall(request).execute().use { response ->
        check(response.isSuccessful) { "HTTP ${response.code}" }
        JSONObject(response.body!!.string()).getString("tag_name")
    }
}

/**
 * 检查更新 on the About page. Windows does not install it itself: the release page is opened in the browser, where the
 * installer for this architecture is.
 */
@Composable
internal fun DesktopUpdateCheck(currentVersion: String) {
    var state by remember { mutableStateOf<UpdateState>(UpdateState.Idle) }
    val scope = rememberCoroutineScope()
    val uriHandler = LocalUriHandler.current
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        val current = state
        TextButton(
            text = stringResource(
                when (current) {
                    UpdateState.Checking -> Res.string.update_checking
                    is UpdateState.Available -> Res.string.update_download
                    else -> Res.string.update_check
                },
            ),
            onClick = {
                if (current is UpdateState.Available) {
                    // Built here rather than taken from the answer, so it can only open this project's releases.
                    runCatching { uriHandler.openUri("$PROJECT_URL/releases/tag/${current.tag}") }
                } else if (current != UpdateState.Checking) {
                    state = UpdateState.Checking
                    scope.launch {
                        state = try {
                            val tag = latestTag()
                            if (isNewerVersion(tag, currentVersion)) UpdateState.Available(tag) else UpdateState.Latest
                        } catch (e: CancellationException) {
                            throw e
                        } catch (e: Exception) {
                            AppLog.other("update check", e)
                            UpdateState.Failed
                        }
                    }
                }
            },
        )
        val note = when (current) {
            UpdateState.Latest -> stringResource(Res.string.update_latest)
            UpdateState.Failed -> stringResource(Res.string.update_check_failed)
            is UpdateState.Available -> stringResource(
                Res.string.update_version_change,
                currentVersion,
                current.tag.removePrefix("v"),
            )
            else -> null
        }
        if (note != null) {
            Spacer(Modifier.height(8.dp))
            Text(note, color = MiuixTheme.colorScheme.onSurfaceVariantSummary)
        }
    }
}
