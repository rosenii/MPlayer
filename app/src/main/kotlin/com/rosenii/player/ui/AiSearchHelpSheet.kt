package com.rosenii.player.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.widget.Toast
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.rosenii.player.R
import top.yukonga.miuix.kmp.basic.BasicComponent
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.blur.Backdrop
import top.yukonga.miuix.kmp.glass.GlassBottomSheet

/**
 * 订阅源 帮助: a glass bottom sheet with three ready-made prompts (MusicFree plugins, VOD / TVBox sources, IPTV
 * sources). Tapping a row copies its prompt and tells the person to paste it into an AI app to search.
 */
@Composable
fun AiSearchHelpSheet(
    show: Boolean,
    onDismiss: () -> Unit,
    backdrop: Backdrop,
) {
    val context = LocalContext.current
    val copiedToast = stringResource(R.string.ai_search_copied)
    val prompts = listOf(
        stringResource(R.string.ai_search_musicfree) to stringResource(R.string.ai_search_musicfree_prompt),
        stringResource(R.string.ai_search_vod) to stringResource(R.string.ai_search_vod_prompt),
        stringResource(R.string.ai_search_iptv) to stringResource(R.string.ai_search_iptv_prompt),
    )
    GlassBottomSheet(
        material = AppGlass.sheetMaterial(), stroke = AppGlass.sheetStroke(),
        show = show,
        onDismissRequest = onDismiss,
        backdrop = backdrop,
        title = stringResource(R.string.ai_search_title),
    ) {
        Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp).padding(bottom = 24.dp)) {
            Card {
                prompts.forEach { (title, prompt) ->
                    BasicComponent(
                        title = title,
                        summary = prompt,
                        onClick = {
                            val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                            clipboard?.setPrimaryClip(ClipData.newPlainText(title, prompt))
                            Toast.makeText(context, copiedToast, Toast.LENGTH_SHORT).show()
                        },
                    )
                }
            }
        }
    }
}
