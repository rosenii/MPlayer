package com.rosenii.player.ui

import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import top.yukonga.miuix.kmp.basic.BasicComponent
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.InfiniteProgressIndicator

@Composable
fun NetworkInfoCard(text: String, loading: Boolean = false, onClick: (() -> Unit)? = null) {
    Card(modifier = Modifier.padding(horizontal = PageHorizontalPadding).padding(bottom = 12.dp)) {
        if (loading) {
            BasicComponent(title = text, endActions = { InfiniteProgressIndicator() })
        } else {
            BasicComponent(title = text, onClick = onClick)
        }
    }
}
