package com.rosenii.player.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import top.yukonga.miuix.kmp.basic.Scaffold
import top.yukonga.miuix.kmp.theme.MiuixTheme

/** Outer Scaffold keeps the popup host outside the page that the glass bars record. */
@Composable
fun ShellHost(
    modifier: Modifier = Modifier,
    containerColor: Color = MiuixTheme.colorScheme.surface,
    content: @Composable BoxScope.() -> Unit,
) {
    Scaffold(modifier = modifier, containerColor = containerColor, contentWindowInsets = WindowInsets(0)) {
        Box(modifier = Modifier.fillMaxSize(), content = content)
    }
}
