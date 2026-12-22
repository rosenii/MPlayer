package com.rosenii.player.ui

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalViewConfiguration
import androidx.compose.ui.unit.dp
import com.rosenii.player.KeyValueStore
import com.rosenii.player.library.LibraryKind
import com.rosenii.player.resources.Res
import com.rosenii.player.resources.aggregate_title
import com.rosenii.player.resources.browse_folders
import com.rosenii.player.resources.browse_images
import com.rosenii.player.resources.browse_music
import com.rosenii.player.resources.browse_videos
import com.rosenii.player.resources.home_default
import com.rosenii.player.resources.home_switch_title
import org.jetbrains.compose.resources.stringResource
import top.yukonga.miuix.kmp.basic.BasicComponent
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.blur.Backdrop
import top.yukonga.miuix.kmp.glass.GlassBottomSheet
import top.yukonga.miuix.kmp.glass.GlassNavigationBarDefaults
import top.yukonga.miuix.kmp.theme.MiuixTheme

/**
 * Pages the user made "the app's Home" from their More menu (Videos, Music, Folders), and which of them the Home tab
 * currently shows. [pages] keeps every page that was set and not unset, so the bottom bar's long-press menu can switch
 * between them; [current] null is the regular Home.
 */
data class HomePages(
    val pages: List<LibraryKind> = emptyList(),
    val current: LibraryKind? = null,
) {
    /** The page the Home tab shows instead of the regular Home, or null. */
    val active: LibraryKind? get() = current?.takeIf { it in pages }

    /** Adds [kind] to the list and makes it the Home tab. */
    fun set(kind: LibraryKind): HomePages = HomePages(if (kind in pages) pages else pages + kind, kind)

    /** Takes [kind] off the list; when it was the Home tab, the regular Home is back. */
    fun unset(kind: LibraryKind): HomePages = HomePages(pages - kind, current.takeIf { it != kind })

    /** Switches the Home tab to [kind] (null = regular Home) without changing the list. */
    fun select(kind: LibraryKind?): HomePages = copy(current = kind?.takeIf { it in pages })

    fun write(store: KeyValueStore) {
        store.edit()
            .putString(KEY_PAGES, pages.joinToString(",") { it.name })
            .putString(KEY_CURRENT, current?.name.orEmpty())
            .apply()
    }

    companion object {
        private const val KEY_PAGES = "home_pages"
        private const val KEY_CURRENT = "home_page_current"

        fun read(store: KeyValueStore): HomePages {
            fun kind(name: String) = LibraryKind.entries.firstOrNull { it.name == name }
            val pages = store.getString(KEY_PAGES, "").orEmpty().split(',').mapNotNull { kind(it) }.distinct()
            val current = kind(store.getString(KEY_CURRENT, "").orEmpty())
            return HomePages(pages, current?.takeIf { it in pages })
        }
    }
}

/** The bottom bar's switch-Home sheet: the regular Home plus every page in [pages]; a check mark shows [current]. */
@Composable
fun HomeSwitcherSheet(
    show: Boolean,
    onDismissRequest: () -> Unit,
    backdrop: Backdrop,
    pages: List<LibraryKind>,
    current: LibraryKind?,
    onSelect: (LibraryKind?) -> Unit,
) {
    GlassBottomSheet(
        material = AppGlass.sheetMaterial(),
        stroke = AppGlass.sheetStroke(),
        show = show,
        onDismissRequest = onDismissRequest,
        backdrop = backdrop,
        title = stringResource(Res.string.home_switch_title),
    ) {
        Column(modifier = Modifier.padding(horizontal = 12.dp).padding(bottom = 24.dp)) {
            Card(modifier = Modifier.fillMaxWidth()) {
                HomeChoiceRow(stringResource(Res.string.home_default), current == null) { onSelect(null) }
                pages.forEach { kind ->
                    HomeChoiceRow(homeKindLabel(kind), current == kind) { onSelect(kind) }
                }
            }
        }
    }
}

@Composable
private fun homeKindLabel(kind: LibraryKind): String = when (kind) {
    LibraryKind.Videos -> stringResource(Res.string.browse_videos)
    LibraryKind.Music -> stringResource(Res.string.browse_music)
    LibraryKind.Folders -> stringResource(Res.string.browse_folders)
    LibraryKind.Images -> stringResource(Res.string.browse_images)
    LibraryKind.Aggregate -> stringResource(Res.string.aggregate_title)
    LibraryKind.Emby -> "Emby"
}

@Composable
private fun HomeChoiceRow(title: String, selected: Boolean, onClick: () -> Unit) {
    BasicComponent(
        title = title,
        onClick = onClick,
        endActions = {
            if (selected) {
                Text(text = "\u2713", color = MiuixTheme.colorScheme.primary, fontSize = MiuixTheme.textStyles.body1.fontSize)
            }
        },
    )
}

/**
 * Calls [onLongPress] when the first item of a [top.yukonga.miuix.kmp.glass.GlassNavigationBar] with [itemCount] items
 * is held. The bar has no long-press of its own, so this watches the presses in the initial pass (without consuming
 * them) and works out the item from the bar's own even split. [hasTrailingAction]: the round button next to the bar,
 * which takes width away from the bar. After a long press the rest of the gesture is consumed, so lifting the finger
 * does not also select the item.
 */
@Composable
fun Modifier.navFirstItemLongPress(
    enabled: Boolean,
    itemCount: Int,
    hasTrailingAction: Boolean,
    onLongPress: () -> Unit,
): Modifier {
    val timeout = LocalViewConfiguration.current.longPressTimeoutMillis
    val slop = LocalViewConfiguration.current.touchSlop
    val action by rememberUpdatedState(onLongPress)
    if (!enabled) return this
    return pointerInput(itemCount, hasTrailingAction, timeout, slop) {
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
            val padding = GlassNavigationBarDefaults.ContentPaddingHorizontal.toPx()
            val trailing = if (hasTrailingAction) GlassNavigationBarDefaults.Height.toPx() + GlassNavigationBarDefaults.ActionSpacing.toPx() else 0f
            val barWidth = size.width - trailing
            val slotWidth = (barWidth - padding * 2) / itemCount
            if (down.position.x > padding + slotWidth) return@awaitEachGesture

            val released = withTimeoutOrNull(timeout) {
                while (true) {
                    val event = awaitPointerEvent(PointerEventPass.Initial)
                    val change = event.changes.firstOrNull { it.id == down.id }
                    if (change == null || !change.pressed || (change.position - down.position).getDistance() > slop) {
                        return@withTimeoutOrNull true
                    }
                }
                @Suppress("UNREACHABLE_CODE")
                false
            }
            if (released != null) return@awaitEachGesture

            action()
            while (true) {
                val event = awaitPointerEvent(PointerEventPass.Initial)
                event.changes.forEach { it.consume() }
                if (event.changes.none { it.pressed }) break
            }
        }
    }
}
