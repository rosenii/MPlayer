package com.rosenii.player.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.rosenii.player.resources.Res
import com.rosenii.player.resources.ai_search_iptv
import com.rosenii.player.resources.ai_search_iptv_prompt
import com.rosenii.player.resources.ai_search_musicfree
import com.rosenii.player.resources.ai_search_musicfree_prompt
import com.rosenii.player.resources.ai_search_title
import com.rosenii.player.resources.ai_search_vod
import com.rosenii.player.resources.ai_search_vod_prompt
import org.jetbrains.compose.resources.stringResource
import top.yukonga.miuix.kmp.basic.BasicComponent
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.blur.Backdrop
import top.yukonga.miuix.kmp.glass.GlassBottomSheet

/**
 * 订阅源 帮助: a glass bottom sheet with ready-made prompts (MusicFree plugins, VOD / TVBox sources,
 * IPTV sources). Tapping a row copies its prompt; the platform supplies the clipboard and confirmation.
 * Shared by Android and iOS (the Android app used to keep its own copy).
 */
@Composable
fun AiSearchHelpSheet(
    show: Boolean,
    onDismiss: () -> Unit,
    backdrop: Backdrop,
    onCopy: (String) -> Unit,
) {
    val prompts = listOf(
        stringResource(Res.string.ai_search_musicfree) to stringResource(Res.string.ai_search_musicfree_prompt),
        stringResource(Res.string.ai_search_vod) to stringResource(Res.string.ai_search_vod_prompt),
        stringResource(Res.string.ai_search_iptv) to stringResource(Res.string.ai_search_iptv_prompt),
    )
    GlassBottomSheet(
        material = AppGlass.sheetMaterial(),
        stroke = AppGlass.sheetStroke(),
        show = show,
        onDismissRequest = onDismiss,
        backdrop = backdrop,
        title = stringResource(Res.string.ai_search_title),
    ) {
        Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp).padding(bottom = 24.dp)) {
            Card {
                prompts.forEach { (title, prompt) ->
                    BasicComponent(
                        title = title,
                        summary = prompt,
                        onClick = { onCopy(prompt) },
                    )
                }
            }
        }
    }
}
