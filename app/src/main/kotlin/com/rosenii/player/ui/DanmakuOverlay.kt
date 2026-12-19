package com.rosenii.player.ui

import android.graphics.Paint
import android.graphics.Typeface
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
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.media3.common.Player
import com.rosenii.player.R
import com.rosenii.player.player.DanmakuItem
import com.rosenii.player.player.DanmakuSettings
import top.yukonga.miuix.kmp.blur.Backdrop
import top.yukonga.miuix.kmp.glass.GlassDialog
import top.yukonga.miuix.kmp.material.GlassDefaults
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * Draws bullet comments over the picture, in step with [player]'s position (so they stop on pause and follow a seek).
 * The canvas takes no touches, the player's gestures work through it.
 */
@Composable
fun DanmakuOverlay(items: List<DanmakuItem>, player: Player, settings: DanmakuSettings, modifier: Modifier = Modifier) {
    val density = LocalDensity.current.density
    val engine = remember(items) { DanmakuEngine(items) }
    var frame by remember { mutableLongStateOf(0L) }
    LaunchedEffect(engine) {
        while (true) withFrameNanos { frame = it }
    }
    Canvas(modifier = modifier.fillMaxSize()) {
        frame // read: every frame redraws
        drawIntoCanvas { canvas ->
            engine.draw(canvas.nativeCanvas, size.width, size.height, player.currentPosition, settings, density)
        }
    }
}

/** Lays the comments out on tracks (lines) and draws them. Only touched from the main thread. */
private class DanmakuEngine(private val items: List<DanmakuItem>) {
    private class Active(val item: DanmakuItem, val track: Int, val startMs: Long, val width: Float)

    private val active = ArrayList<Active>()
    private var next = 0
    private var lastNow = Long.MIN_VALUE
    private var scrollLast = arrayOfNulls<Active>(0)
    private var topUntil = LongArray(0)
    private var bottomUntil = LongArray(0)

    private val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply { typeface = Typeface.DEFAULT_BOLD }
    private val outline = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        typeface = Typeface.DEFAULT_BOLD
        style = Paint.Style.STROKE
        color = 0xFF000000.toInt()
    }

    fun draw(canvas: android.graphics.Canvas, width: Float, height: Float, now: Long, s: DanmakuSettings, density: Float) {
        if (items.isEmpty() || width <= 0f || height <= 0f) return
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
        fill.textSize = textPx
        outline.textSize = textPx
        outline.strokeWidth = textPx * 0.12f
        val alpha = (s.alpha * 255).roundToInt().coerceIn(25, 255)

        // New comments whose time has come (one that is far behind, e.g. after a stall, is skipped).
        while (next < items.size && items[next].timeMs <= now) {
            val item = items[next++]
            if (now - item.timeMs > 1_500) continue
            val w = fill.measureText(item.text)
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
        val iterator = active.iterator()
        while (iterator.hasNext()) {
            val a = iterator.next()
            val elapsed = now - a.startMs
            val x: Float
            val y: Float
            when (a.item.mode) {
                DanmakuItem.SCROLL -> {
                    x = width - elapsed * pxPerMs
                    if (x + a.width < 0f) {
                        if (scrollLast.getOrNull(a.track) === a) scrollLast[a.track] = null
                        iterator.remove()
                        continue
                    }
                    y = a.track * lineH + textPx
                }

                DanmakuItem.TOP -> {
                    if (elapsed > fixedMs) { iterator.remove(); continue }
                    x = (width - a.width) / 2
                    y = a.track * lineH + textPx
                }

                else -> {
                    if (elapsed > fixedMs) { iterator.remove(); continue }
                    x = (width - a.width) / 2
                    y = areaH - a.track * lineH - textPx * 0.3f
                }
            }
            fill.color = 0xFF000000.toInt() or a.item.color
            fill.alpha = alpha
            outline.alpha = alpha
            canvas.drawText(a.item.text, x, y, outline)
            canvas.drawText(a.item.text, x, y, fill)
        }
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
    GlassDialog(material = AppGlass.dialogMaterial(), stroke = AppGlass.dialogStroke(), show = show, onDismissRequest = onDismiss, backdrop = backdrop, title = stringResource(R.string.danmaku_settings)) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.fillMaxWidth().heightIn(max = 420.dp).verticalScroll(rememberScrollState())) {
                SwitchRow(
                    title = stringResource(R.string.danmaku_show),
                    checked = draft.on,
                    onCheckedChange = { draft = draft.copy(on = it) },
                )
                SliderRow(
                    label = stringResource(R.string.danmaku_opacity),
                    valueText = "${(draft.alpha * 100).roundToInt()}%",
                    fraction = (draft.alpha - 0.1f) / 0.9f,
                    glass = glass,
                    onFraction = { f -> draft = draft.copy(alpha = step(0.1f + f * 0.9f).coerceIn(0.1f, 1f)) },
                    onReset = { draft = draft.copy(alpha = DanmakuSettings().alpha) },
                )
                SliderRow(
                    label = stringResource(R.string.danmaku_size),
                    valueText = "%.2fx".format(draft.size),
                    fraction = (draft.size - 0.5f) / 1.5f,
                    glass = glass,
                    onFraction = { f -> draft = draft.copy(size = step(0.5f + f * 1.5f).coerceIn(0.5f, 2f)) },
                    onReset = { draft = draft.copy(size = DanmakuSettings().size) },
                )
                SliderRow(
                    label = stringResource(R.string.danmaku_speed),
                    valueText = "%.2fx".format(draft.speed),
                    fraction = (draft.speed - 0.5f) / 1.5f,
                    glass = glass,
                    onFraction = { f -> draft = draft.copy(speed = step(0.5f + f * 1.5f).coerceIn(0.5f, 2f)) },
                    onReset = { draft = draft.copy(speed = DanmakuSettings().speed) },
                )
                SliderRow(
                    label = stringResource(R.string.danmaku_area),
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
