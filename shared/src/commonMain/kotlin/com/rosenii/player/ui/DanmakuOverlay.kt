package com.rosenii.player.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.rosenii.player.player.DanmakuItem
import com.rosenii.player.player.DanmakuSettings
import com.rosenii.player.resources.*
import org.jetbrains.compose.resources.stringResource
import top.yukonga.miuix.kmp.blur.Backdrop
import top.yukonga.miuix.kmp.glass.GlassDialog
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * Draws bullet comments over the picture, in step with [positionMs] (so they stop on pause and follow a seek).
 * The canvas takes no touches, the player's gestures work through it.
 */
@Composable
fun DanmakuOverlay(
    items: List<DanmakuItem>,
    positionMs: () -> Long,
    settings: DanmakuSettings,
    modifier: Modifier = Modifier,
) {
    val density = LocalDensity.current.density
    val measurer = rememberTextMeasurer()
    val style = remember(settings.size) {
        TextStyle(fontSize = (18f * settings.size).sp, fontWeight = FontWeight.Bold)
    }
    val cache = remember(items, style) { HashMap<String, Float>() }
    val engine = remember(items) { DanmakuEngine(items) }
    var frame by remember { mutableLongStateOf(0L) }
    LaunchedEffect(engine) {
        while (true) withFrameNanos { frame = it }
    }
    Canvas(modifier = modifier.fillMaxSize()) {
        frame // read: every frame redraws
        if (items.isEmpty() || size.width <= 0f || size.height <= 0f) return@Canvas
        val active = engine.frame(size.width, size.height, positionMs(), settings, density) { text ->
            cache.getOrPut(text) { measurer.measure(AnnotatedString(text), style).size.width.toFloat() }
        }
        val outline = 1.5f
        for (a in active) {
            val layout = measurer.measure(AnnotatedString(a.item.text), style)
            val top = Offset(a.x, a.y - layout.size.height)
            val alpha = (settings.alpha * 255).roundToInt().coerceIn(25, 255) / 255f
            val dark = Color.Black.copy(alpha = alpha)
            drawText(layout, topLeft = Offset(top.x - outline, top.y), color = dark)
            drawText(layout, topLeft = Offset(top.x + outline, top.y), color = dark)
            drawText(layout, topLeft = Offset(top.x, top.y - outline), color = dark)
            drawText(layout, topLeft = Offset(top.x, top.y + outline), color = dark)
            drawText(
                layout,
                topLeft = top,
                color = Color(0xFF000000.toInt() or a.item.color).copy(alpha = alpha),
            )
        }
    }
}

/** One comment on screen: engine layout position and the comment itself. */
private class ActiveDanmaku(val item: DanmakuItem, val track: Int, val startMs: Long, val width: Float, val x: Float, val y: Float)

/** Lays the comments out on tracks (lines); drawing is done by the caller. Only touched from the main thread. */
private class DanmakuEngine(private val items: List<DanmakuItem>) {
    private class Active(val item: DanmakuItem, val track: Int, val startMs: Long, val width: Float)

    private val active = ArrayList<Active>()
    private var next = 0
    private var lastNow = Long.MIN_VALUE
    private var scrollLast = arrayOfNulls<Active>(0)
    private var topUntil = LongArray(0)
    private var bottomUntil = LongArray(0)

    fun frame(
        width: Float,
        height: Float,
        now: Long,
        s: DanmakuSettings,
        density: Float,
        measure: (String) -> Float,
    ): List<ActiveDanmaku> {
        if (items.isEmpty() || width <= 0f || height <= 0f) return emptyList()
        // A seek (or the first frame): forget what is on screen and continue from the new position.
        if (lastNow == Long.MIN_VALUE || now < lastNow - 300 || now > lastNow + 2_000) {
            active.clear()
            scrollLast.fill(null)
            topUntil.fill(0L)
            bottomUntil.fill(0L)
            next = lowerBound(now)
        }
        lastNow = now

        val textPx = 18f * density * s.size
        val lineH = textPx * 1.4f
        val tracks = max(1, (height * s.area / lineH).toInt())
        if (scrollLast.size != tracks) {
            scrollLast = scrollLast.copyOf(tracks)
            topUntil = topUntil.copyOf(tracks)
            bottomUntil = bottomUntil.copyOf(tracks)
        }
        val scrollMs = 8_000f / s.speed
        val pxPerMs = width / scrollMs
        val fixedMs = (4_000f / s.speed).toLong()
        val gap = textPx

        // New comments whose time has come (one that is far behind, e.g. after a stall, is skipped).
        while (next < items.size && items[next].timeMs <= now) {
            val item = items[next++]
            if (now - item.timeMs > 1_500) continue
            val w = measure(item.text)
            when (item.mode) {
                DanmakuItem.SCROLL -> {
                    val t = (0 until tracks).firstOrNull { t ->
                        val last = scrollLast[t]
                        last == null || (now - last.startMs) * pxPerMs >= last.width + gap
                    } ?: continue
                    val a = Active(item, t, now, w)
                    scrollLast[t] = a
                    active += a
                }

                DanmakuItem.TOP -> {
                    val t = (0 until tracks).firstOrNull { topUntil[it] <= now } ?: continue
                    topUntil[t] = now + fixedMs
                    active += Active(item, t, now, w)
                }

                else -> {
                    val t = (0 until tracks).firstOrNull { bottomUntil[it] <= now } ?: continue
                    bottomUntil[t] = now + fixedMs
                    active += Active(item, t, now, w)
                }
            }
        }

        val areaH = height * s.area
        val out = ArrayList<ActiveDanmaku>(active.size)
        val iterator = active.iterator()
        while (iterator.hasNext()) {
            val a = iterator.next()
            val elapsed = now - a.startMs
            when (a.item.mode) {
                DanmakuItem.SCROLL -> {
                    val x = width - elapsed * pxPerMs
                    if (x + a.width < 0f) {
                        if (scrollLast.getOrNull(a.track) === a) scrollLast[a.track] = null
                        iterator.remove()
                        continue
                    }
                    out += ActiveDanmaku(a.item, a.track, a.startMs, a.width, x, a.track * lineH + textPx)
                }

                DanmakuItem.TOP -> {
                    if (elapsed > fixedMs) { iterator.remove(); continue }
                    out += ActiveDanmaku(a.item, a.track, a.startMs, a.width, (width - a.width) / 2, a.track * lineH + textPx)
                }

                else -> {
                    if (elapsed > fixedMs) { iterator.remove(); continue }
                    out += ActiveDanmaku(a.item, a.track, a.startMs, a.width, (width - a.width) / 2, areaH - a.track * lineH - textPx * 0.3f)
                }
            }
        }
        return out
    }

    /** Index of the first comment at or after [timeMs]. */
    private fun lowerBound(timeMs: Long): Int {
        var lo = 0
        var hi = items.size
        while (lo < hi) {
            val mid = (lo + hi) ushr 1
            if (items[mid].timeMs < timeMs) lo = mid + 1 else hi = mid
        }
        return lo
    }
}

/** Dialog for the comment look: on / off, opacity, size, speed and the share of the picture they may use. */
@Composable
fun DanmakuSettingsDialog(
    show: Boolean,
    onDismiss: () -> Unit,
    backdrop: Backdrop?,
    settings: DanmakuSettings,
    onChange: (DanmakuSettings) -> Unit,
) {
    val glass = AppGlass.style(true)
    var draft by remember(show) { mutableStateOf(settings) }
    fun step(value: Float) = (value * 20f).roundToInt() / 20f
    fun scaleLabel(value: Float) = "${(value * 100f).roundToInt() / 100f}x"
    GlassDialog(
        material = AppGlass.dialogMaterial(),
        stroke = AppGlass.dialogStroke(),
        show = show,
        onDismissRequest = onDismiss,
        backdrop = backdrop,
        title = stringResource(Res.string.danmaku_settings),
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.fillMaxWidth().heightIn(max = 420.dp).verticalScroll(rememberScrollState())) {
                SwitchRow(
                    title = stringResource(Res.string.danmaku_show),
                    checked = draft.on,
                    onCheckedChange = { draft = draft.copy(on = it) },
                )
                SliderRow(
                    label = stringResource(Res.string.danmaku_opacity),
                    valueText = "${(draft.alpha * 100).roundToInt()}%",
                    fraction = (draft.alpha - 0.1f) / 0.9f,
                    glass = glass,
                    onFraction = { f -> draft = draft.copy(alpha = step(0.1f + f * 0.9f).coerceIn(0.1f, 1f)) },
                    onReset = { draft = draft.copy(alpha = DanmakuSettings().alpha) },
                )
                SliderRow(
                    label = stringResource(Res.string.danmaku_size),
                    valueText = scaleLabel(draft.size),
                    fraction = (draft.size - 0.5f) / 1.5f,
                    glass = glass,
                    onFraction = { f -> draft = draft.copy(size = step(0.5f + f * 1.5f).coerceIn(0.5f, 2f)) },
                    onReset = { draft = draft.copy(size = DanmakuSettings().size) },
                )
                SliderRow(
                    label = stringResource(Res.string.danmaku_speed),
                    valueText = scaleLabel(draft.speed),
                    fraction = (draft.speed - 0.5f) / 1.5f,
                    glass = glass,
                    onFraction = { f -> draft = draft.copy(speed = step(0.5f + f * 1.5f).coerceIn(0.5f, 2f)) },
                    onReset = { draft = draft.copy(speed = DanmakuSettings().speed) },
                )
                SliderRow(
                    label = stringResource(Res.string.danmaku_area),
                    valueText = "${(draft.area * 100).roundToInt()}%",
                    fraction = (draft.area - 0.2f) / 0.8f,
                    glass = glass,
                    onFraction = { f -> draft = draft.copy(area = step(0.2f + f * 0.8f).coerceIn(0.2f, 1f)) },
                    onReset = { draft = draft.copy(area = DanmakuSettings().area) },
                )
            }
            ResetSaveButtons(
                onReset = { draft = DanmakuSettings(on = draft.on) },
                onSave = {
                    onChange(draft)
                    onDismiss()
                },
            )
        }
    }
}
