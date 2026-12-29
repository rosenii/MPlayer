package com.rosenii.player.desktop

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.rosenii.player.resources.*
import java.io.File
import org.jetbrains.compose.resources.stringResource
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.IconButton
import top.yukonga.miuix.kmp.basic.Scaffold
import top.yukonga.miuix.kmp.basic.TopAppBar
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.Back
import top.yukonga.miuix.kmp.symbol.toImageVector
import top.yukonga.miuix.kmp.theme.MiuixTheme

@Composable
internal fun DesktopFoldersPage(
    folders: List<File>,
    onAdd: () -> Unit,
    onRemove: (File) -> Unit,
    onBack: () -> Unit,
) {
    val cardModifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp).padding(bottom = 12.dp)
    Scaffold(
        modifier = Modifier.fillMaxSize(),
        topBar = {
            TopAppBar(
                title = stringResource(Res.string.media_folders_title),
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(
                            imageVector = MiuixIcons.Symbol.Back.toImageVector(),
                            contentDescription = stringResource(Res.string.player_back),
                            modifier = Modifier.size(28.dp),
                        )
                    }
                },
            )
        },
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState())) {
            Text(
                text = stringResource(Res.string.media_folders_hint),
                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                modifier = Modifier.padding(horizontal = 28.dp, vertical = 12.dp),
            )
            folders.forEach { folder ->
                // An unplugged drive stays in the list and is scanned again once it is back.
                val missing = remember(folder) { !folder.isDirectory }
                Card(cardModifier) {
                    Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f).padding(end = 12.dp)) {
                            Text(folder.name.ifEmpty { folder.absolutePath })
                            Text(folder.absolutePath, color = MiuixTheme.colorScheme.onSurfaceVariantSummary)
                            if (missing) {
                                Text(stringResource(Res.string.media_folders_missing), color = MiuixTheme.colorScheme.error)
                            }
                        }
                        TextButton(text = stringResource(Res.string.play_history_remove), onClick = { onRemove(folder) })
                    }
                }
            }
            TextButton(text = stringResource(Res.string.media_folders_add), onClick = onAdd, modifier = cardModifier)
        }
    }
}
