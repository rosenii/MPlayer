package com.rosenii.player.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.luminance
import com.rosenii.player.resources.Res
import com.rosenii.player.resources.*
import org.jetbrains.compose.resources.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.blur.Backdrop
import top.yukonga.miuix.kmp.glass.GlassDialog
import top.yukonga.miuix.kmp.glass.GlassDialogButton
import top.yukonga.miuix.kmp.glass.GlassDialogButtonRole
import top.yukonga.miuix.kmp.glass.GlassTopAppBarDefaults
import top.yukonga.miuix.kmp.glass.glassPanel
import top.yukonga.miuix.kmp.material.GlassDefaults
import top.yukonga.miuix.kmp.material.GlassShadows
import top.yukonga.miuix.kmp.material.GlassShape
import top.yukonga.miuix.kmp.theme.MiuixTheme

/**
 * Space a list keeps free under its last item while [SelectionActionBar] is showing, so the bar never covers it.
 * (Bar height + the gap under it + a little air.)
 */
val SelectionBarClearance = 72.dp

/**
 * The floating bar every page shows at the bottom (above its bottom bar) while its "Select" mode is on: four glass
 * capsules, 全选 / 反选 / 全部删除 / 取消. "Delete" is dimmed and inert while nothing is selected. The pages own the
 * selection, so this only reports taps.
 *
 * Place it over the page, aligned to the bottom, with [backdrop] being the layer backdrop of the page's content
 * (like the Discover floating bar). [bottomInset] is the space under the capsules: the page's bottom bar plus a
 * small gap, or the navigation bar when there is none.
 */
@Composable
fun SelectionActionBar(
    visible: Boolean,
    backdrop: Backdrop?,
    selectedCount: Int,
    onSelectAll: () -> Unit,
    onInvert: () -> Unit,
    onDelete: () -> Unit,
    onCancel: () -> Unit,
    modifier: Modifier = Modifier,
    bottomInset: Dp = 0.dp,
    horizontalPadding: Dp = 16.dp,
    /** The destructive capsule's label: 全部删除, or 全部停用 where items are switched off instead. */
    deleteText: String = stringResource(Res.string.selection_delete_all),
    /** When set, the last capsule is this action (inert while nothing is selected) instead of 取消, e.g. 全部停用. */
    endText: String? = null,
    onEnd: (() -> Unit)? = null,
) {
    // A transition state, so the bar also animates in when a page composes it already visible.
    val visibleState = remember { MutableTransitionState(false) }
    visibleState.targetState = visible
    AnimatedVisibility(
        visibleState = visibleState,
        modifier = modifier,
        enter = fadeIn(tween(180)) + slideInVertically(tween(240)) { it / 2 },
        exit = fadeOut(tween(140)) + slideOutVertically(tween(180)) { it / 2 },
    ) {
        val isDark = MiuixTheme.colorScheme.background.luminance() < 0.5f
        val style = AppGlass.style(isDark)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = horizontalPadding)
                .padding(bottom = bottomInset),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            SelectionCapsule(
                text = stringResource(Res.string.selection_select_all),
                backdrop = backdrop,
                style = style,
                onClick = onSelectAll,
                modifier = Modifier.weight(1f),
            )
            SelectionCapsule(
                text = stringResource(Res.string.selection_invert),
                backdrop = backdrop,
                style = style,
                onClick = onInvert,
                modifier = Modifier.weight(1f),
            )
            SelectionCapsule(
                text = deleteText,
                backdrop = backdrop,
                style = style,
                enabled = selectedCount > 0,
                destructive = true,
                onClick = onDelete,
                modifier = Modifier.weight(1.3f),
            )
            if (endText != null && onEnd != null) {
                SelectionCapsule(
                    text = endText,
                    backdrop = backdrop,
                    style = style,
                    enabled = selectedCount > 0,
                    onClick = onEnd,
                    modifier = Modifier.weight(1f),
                )
            } else {
                SelectionCapsule(
                    text = stringResource(Res.string.action_cancel),
                    backdrop = backdrop,
                    style = style,
                    onClick = onCancel,
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }
}

@Composable
private fun SelectionCapsule(
    text: String,
    backdrop: Backdrop?,
    style: top.yukonga.miuix.kmp.material.GlassStyle,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    destructive: Boolean = false,
) {
    // Exactly as tall as the top bar's round buttons, like the capsule of the Discover floating bar.
    val height = GlassTopAppBarDefaults.ButtonSize
    val shape = AppGlass.shape(height / 2)
    val base = if (destructive) MiuixTheme.colorScheme.error else MiuixTheme.colorScheme.onSurface
    Box(
        modifier = modifier
            .height(height)
            .glassPanel(
                backdrop = backdrop,
                shape = shape,
                style = style,
                material = AppGlass.buttonMaterial(),
                stroke = AppGlass.buttonStroke(),
                shadow = AppGlass.shadow(GlassShadows.Float),
                fallback = Modifier.clip(shape).background(MiuixTheme.colorScheme.surfaceContainerHigh),
            )
            .clip(shape)
            .clickable(
                enabled = enabled,
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onClick,
            ),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = text,
            color = base.copy(alpha = if (enabled) 1f else 0.38f),
            fontSize = 14.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(horizontal = 6.dp),
        )
    }
}

/** The confirmation every page asks before 全部删除 removes the selected items. */
@Composable
fun SelectionDeleteDialog(
    show: Boolean,
    backdrop: Backdrop?,
    summary: String,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
    title: String = stringResource(Res.string.selection_delete_title),
) {
    GlassDialog(
        material = AppGlass.dialogMaterial(), stroke = AppGlass.dialogStroke(),
        show = show,
        onDismissRequest = onDismiss,
        backdrop = backdrop,
        title = title,
        summary = summary,
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            GlassDialogButton(onClick = onDismiss, modifier = Modifier.weight(1f)) {
                Text(text = stringResource(Res.string.action_cancel), style = MiuixTheme.textStyles.button)
            }
            GlassDialogButton(
                onClick = onConfirm,
                modifier = Modifier.weight(1f),
                role = GlassDialogButtonRole.Destructive,
            ) {
                Text(text = stringResource(Res.string.selection_delete_all), style = MiuixTheme.textStyles.button)
            }
        }
    }
}
