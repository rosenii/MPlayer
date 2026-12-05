package com.rosenii.player.ui

import android.os.SystemClock
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.key
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.lerp
import top.yukonga.miuix.kmp.theme.MiuixTheme

/**
 * Where the last file / folder card was pressed (window pixels). A card records itself on touch-down
 * ([tapOriginSource]); whoever opens the destination takes it with [consume], which only returns a value
 * pressed a moment ago, so a stale rectangle can never animate an unrelated open.
 */
object TapOrigin {
    private var rect: Rect? = null
    private var at = 0L

    fun record(bounds: Rect) {
        rect = bounds
        at = SystemClock.uptimeMillis()
    }

    fun consume(): Rect? {
        val r = rect
        val fresh = r != null && SystemClock.uptimeMillis() - at < 1500L
        rect = null
        return if (fresh) r else null
    }
}

/** Marks a card as the source of a container transform: remembers its bounds and records them on touch-down. */
fun Modifier.tapOriginSource(): Modifier = composed {
    val bounds = remember { arrayOfNulls<Rect>(1) }
    this
        .onGloballyPositioned { bounds[0] = it.boundsInWindow() }
        .pointerInput(Unit) {
            awaitPointerEventScope {
                while (true) {
                    val event = awaitPointerEvent(PointerEventPass.Initial)
                    if (event.changes.any { it.pressed && !it.previousPressed }) {
                        bounds[0]?.let(TapOrigin::record)
                    }
                }
            }
        }
}

/**
 * A full-screen page that grows out of [origin] (the tapped card) and shrinks back into it: one spring value
 * drives the clip rectangle, its corner radius, the content scale and the content fade, so the card and the
 * page read as one object ("one take"). Like [CircularReveal] it is reversible at any moment, and leaves the
 * composition once fully closed. A null [origin] grows from the middle of the screen.
 */
@Composable
fun ContainerReveal(
    visible: Boolean,
    origin: Rect?,
    modifier: Modifier = Modifier,
    cornerRadius: Dp = 16.dp,
    content: @Composable BoxScope.() -> Unit,
) {
    val progress = remember { Animatable(0f) }
    LaunchedEffect(visible) {
        progress.animateTo(
            targetValue = if (visible) 1f else 0f,
            animationSpec = spring(dampingRatio = 1f, stiffness = 380f, visibilityThreshold = 0.002f),
        )
    }
    if (!visible && progress.value <= 0f) return

    val cornerPx = with(LocalDensity.current) { cornerRadius.toPx() }
    var self by remember { mutableStateOf(Offset.Zero) }
    val currentOrigin by androidx.compose.runtime.rememberUpdatedState(origin)

    fun startRect(size: Size): Rect =
        currentOrigin?.translate(-self.x, -self.y)
            ?: Rect(size.width * 0.12f, size.height * 0.4f, size.width * 0.88f, size.height * 0.6f)

    val shape = remember(cornerPx) {
        object : Shape {
            override fun createOutline(size: Size, layoutDirection: LayoutDirection, density: Density): Outline {
                val p = progress.value.coerceIn(0f, 1f)
                val o = startRect(size)
                val rect = Rect(
                    lerp(o.left, 0f, p), lerp(o.top, 0f, p),
                    lerp(o.right, size.width, p), lerp(o.bottom, size.height, p),
                )
                return Outline.Rounded(RoundRect(rect, CornerRadius(lerp(cornerPx, 0f, p))))
            }
        }
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .onGloballyPositioned { self = it.positionInWindow() }
            .graphicsLayer {
                this.shape = shape
                clip = true
            }
            .background(MiuixTheme.colorScheme.surface),
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer {
                    val p = progress.value.coerceIn(0f, 1f)
                    val o = startRect(size)
                    // Page content is laid out at full size and shrunk into the card: uniform scale, top-left anchored.
                    val s = if (size.width > 0f) lerp(o.width / size.width, 1f, p) else 1f
                    transformOrigin = TransformOrigin(0f, 0f)
                    scaleX = s
                    scaleY = s
                    translationX = lerp(o.left, 0f, p)
                    translationY = lerp(o.top, 0f, p)
                    // The page appears once the box has started to open, so the card's own look shows first.
                    alpha = ((p - 0.08f) / 0.35f).coerceIn(0f, 1f)
                },
            content = content,
        )
    }
}

private class StackState<T> {
    var held: List<T> = emptyList()
    var prevSize = 0
    val origins = HashMap<Int, Rect?>()
}

/**
 * A base page plus one [ContainerReveal] layer per entry of [stack] (folder levels, deepest last). Each push grows
 * out of the card that was tapped, each pop collapses back into it, and a level keeps its content while it is
 * closing. [page] draws level 0 (the base, `item == null`) and level n (`item == stack[n - 1]`); [active] is true
 * only for the top level, which is the one that should own the back gesture.
 */
@Composable
fun <T : Any> FolderStack(
    stack: List<T>,
    modifier: Modifier = Modifier,
    page: @Composable (level: Int, item: T?, active: Boolean) -> Unit,
) {
    val st = remember { StackState<T>() }
    // Entries of the stack always win; levels above it keep their old item only while they collapse.
    st.held = stack + st.held.drop(stack.size)
    if (stack.size > st.prevSize) st.origins[stack.size] = TapOrigin.consume()
    st.prevSize = stack.size

    Box(modifier = modifier.fillMaxSize()) {
        page(0, null, stack.isEmpty())
        for (level in 1..st.held.size) {
            key(level) {
                ContainerReveal(visible = stack.size >= level, origin = st.origins[level]) {
                    page(level, st.held[level - 1], stack.size == level)
                }
            }
        }
    }
}
