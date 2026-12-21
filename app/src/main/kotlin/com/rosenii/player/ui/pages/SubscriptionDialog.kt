package com.rosenii.player.ui.pages

import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import com.rosenii.player.R
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.blur.Backdrop

/**
 * The 添加订阅 / 编辑订阅 dialog of the 订阅 tab: name, address (a URL, JSON or pasted content), pick a file.
 * Shared by the Network page and the music page's 添加音源订阅 menu entry; both feed it a [NetworkPageState].
 * The address may be a TVBox configuration, an IPTV list or a MusicFree music-source subscription (plugin
 * JSON, or a plugin script); [audio] marks the music page's use, so the result lands under 音源订阅.
 */
@Composable
fun SubscriptionDialog(
    state: NetworkPageState,
    backdrop: Backdrop,
    audio: Boolean = false,
) {
    val context = LocalContext.current
    val readFailed = stringResource(R.string.subscription_read_failed)
    val pickJson = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        if (uri != null) {
            val text = readTextLimited(context, uri)
            if (text.isNullOrBlank()) {
                Toast.makeText(context, readFailed, Toast.LENGTH_SHORT).show()
            } else {
                state.subscriptionAddress = text.trim()
            }
        }
    }
    SubscriptionEditor(state, backdrop,
        pickFile = { pickJson.launch(arrayOf("application/json", "text/plain", "audio/x-mpegurl", "application/vnd.apple.mpegurl", "text/javascript", "application/javascript", "*/*")) },
        save = { json, iptv, music -> state.saveSubscription(json, iptv, music, audio = audio, notify = audio) },
    )
}
