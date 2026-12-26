package com.rosenii.player

import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.painter.Painter
import com.rosenii.player.resources.Res
import com.rosenii.player.resources.app_icon
import org.jetbrains.compose.resources.painterResource

@Composable
actual fun rememberAppIcon(): Painter? = painterResource(Res.drawable.app_icon)
