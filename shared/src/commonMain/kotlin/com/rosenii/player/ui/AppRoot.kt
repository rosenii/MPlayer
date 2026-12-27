package com.rosenii.player.ui

import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.draw.blur
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.snapshots.SnapshotStateList
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import top.yukonga.miuix.kmp.nav.core.NavDisplay
import top.yukonga.miuix.kmp.nav.core.NavDisplayEffects
import top.yukonga.miuix.kmp.nav.core.NavEntryBuilder
import top.yukonga.miuix.kmp.nav.core.NavKey
import top.yukonga.miuix.kmp.theme.MiuixTheme

/**
 * The final assembly of the app root's navigation layer, shared by Android and iOS: the root [Box], miuix-nav's
 * [NavDisplay] with the common transition (keeping two layers composed below the top), the platform background and
 * the root overlays (dialogs, toasts and sheets hosted above every page). Platforms only supply the route entries
 * and their own overlays; the route stack itself is the shared [AppRouteStack].
 */
@Composable
fun SharedAppRouteHost(
    backStack: SnapshotStateList<NavKey>,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    cornerClipRadius: Dp = 0.dp,
    /** Overlay content is placed above the root Box, so it gets its scope (for `Modifier.align`). */
    overlays: @Composable BoxScope.() -> Unit = {},
    /** Set while the private space is locked: everything is blurred and covered. */
    lock: PrivateLock? = null,
    entries: NavEntryBuilder.() -> Unit,
) {
    Box(modifier = modifier.fillMaxSize()) {
        // Blurred as one layer, so dialogs and overlays are hidden along with the pages.
        Box(
            modifier = Modifier
                .fillMaxSize()
                .then(if (lock != null) Modifier.blur(48.dp).clearAndSetSemantics { } else Modifier),
        ) {
            NavDisplay(
                backStack = backStack,
                modifier = Modifier.fillMaxSize(),
                onBack = onBack,
                transition = KeepPagesBelowTransition,
                effects = NavDisplayEffects(
                    cornerClipRadius = cornerClipRadius,
                    backdropColor = MiuixTheme.colorScheme.surface,
                ),
            ) {
                entries()
            }
            overlays()
        }
        if (lock != null) PrivateLockCover(lock)
    }
}
