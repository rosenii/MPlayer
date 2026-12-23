package com.rosenii.player.ui

import androidx.compose.animation.core.FastOutLinearInEasing
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.blur.Backdrop
import top.yukonga.miuix.kmp.glass.glassPanel
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.VolumeOff
import top.yukonga.miuix.kmp.icon.symbol.VolumeUp
import top.yukonga.miuix.kmp.material.GlassShadows
import top.yukonga.miuix.kmp.symbol.toImageVector
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

/** Lowest brightness a swipe can reach; 0 would black the screen out. */
const val MinGestureBrightness = 0.01f

// Vertical band (fraction of the screen height) where the brightness / volume swipe is active.
private const val LEVEL_ZONE_TOP = 0.25f
private const val LEVEL_ZONE_BOTTOM = 0.75f
private const val MAX_ZOOM = 4f

/** The video the centre swipe would switch to. */
data class VideoSwitchTarget(val title: String, val position: Int, val total: Int)

/** What the video gestures need from a platform's player. */
interface VideoGestureHost {
    val isPlaying: Boolean
    val isLive: Boolean
    val positionMs: Long
    /** 0 or less when unknown. */
    val durationMs: Long
    var speed: Float
    /** Screen brightness, 0..1. */
    var brightness: Float
    /** Volume, 0..1. */
    var volume: Float
    fun seekTo(ms: Long)
    /** One double-tap step backwards or forwards. */
    fun seekStep(forward: Boolean)
    fun togglePlayPause()
    fun toggleControls()
    /** Restarts the controls' auto-hide timer. */
    fun onInteraction()

    /** A live session with more than one channel: the centre swipe changes channel. */
    val canSwitchChannel: Boolean
    fun switchTarget(up: Boolean): VideoSwitchTarget?
    /** (1-based place, total) of the playing video, for the hint when there is nothing to switch to. */
    val place: Pair<Int, Int>
    /** Switches (up = next) and returns once the new item is ready to be shown. */
    suspend fun switchAndAwait(up: Boolean)
}

/** What the transient gesture overlay is showing. */
sealed interface GestureHud {
    data class Brightness(val fraction: Float) : GestureHud
    data class Volume(val fraction: Float) : GestureHud
    data class Seek(val targetMs: Long, val deltaMs: Long, val durationMs: Long) : GestureHud
    data class Speed(val speed: Float) : GestureHud

    /** Centre swipe: [title] of the video it would switch to (null when there is none), [armed] once the swipe is long enough. */
    data class Switch(val up: Boolean, val title: String?, val position: Int, val total: Int, val armed: Boolean) : GestureHud
}

@Stable
class VideoGestureState(private val scope: CoroutineScope) {
    var hud by mutableStateOf<GestureHud?>(null)
        internal set
    internal var hudActive by mutableStateOf(false)

    /** Pinch-zoom / two-finger-move transform of the video picture. */
    var zoom by mutableFloatStateOf(1f)
        private set
    var panX by mutableFloatStateOf(0f)
        private set
    var panY by mutableFloatStateOf(0f)
        private set

    /** Vertical offset of the video page during the centre swipe. */
    var switchY by mutableFloatStateOf(0f)
        private set

    /** Speed to go back to when the long press ends. */
    internal var boostRestoreSpeed: Float? = null
    private var speedToggleRestore: Float? = null
    private var switchJob: Job? = null

    /** Never leaves the player stuck at the long-press speed. */
    fun endSpeedBoost(restore: (Float) -> Unit) {
        boostRestoreSpeed?.let {
            restore(it)
            boostRestoreSpeed = null
            hudActive = false
            hud = null
        }
    }

    /** The speed was picked somewhere else: a double-tap speed-up no longer has anything to restore. */
    fun forgetSpeedToggle() {
        speedToggleRestore = null
    }

    fun resetTransform() {
        zoom = 1f
        panX = 0f
        panY = 0f
    }

    fun reset(restoreSpeed: (Float) -> Unit) {
        endSpeedBoost(restoreSpeed)
        speedToggleRestore = null
        hud = null
        hudActive = false
        resetTransform()
    }

    internal fun transform(zoomChange: Float, pan: Offset, settings: GestureSettings, width: Float, height: Float) {
        if (settings.pinchZoom) zoom = (zoom * zoomChange).coerceIn(1f, MAX_ZOOM)
        if (settings.twoFingerPan) {
            panX += pan.x
            panY += pan.y
        }
        if (settings.pinchZoom || settings.twoFingerPan) {
            val limitX = width * maxOf(zoom - 1f, 0.5f) / 2f
            val limitY = height * maxOf(zoom - 1f, 0.5f) / 2f
            panX = panX.coerceIn(-limitX, limitX)
            panY = panY.coerceIn(-limitY, limitY)
        }
    }

    internal fun runAction(action: GestureAction, left: Boolean, host: VideoGestureHost, settings: GestureSettings) {
        when (action) {
            GestureAction.None -> Unit
            GestureAction.ToggleControls -> host.toggleControls()
            GestureAction.PlayPause -> host.togglePlayPause()
            GestureAction.SeekStep -> {
                host.seekStep(forward = !left)
                host.onInteraction()
            }
            GestureAction.Speed -> {
                val target = if (left) settings.leftSpeed else settings.rightSpeed
                val restore = speedToggleRestore
                if (restore != null && host.speed == target) {
                    host.speed = restore
                    speedToggleRestore = null
                } else {
                    if (restore == null) speedToggleRestore = host.speed
                    host.speed = target
                }
            }
        }
    }

    internal fun beginDrag() {
        switchJob?.cancel()
        switchY = 0f
    }

    internal fun dragSwitchPage(offset: Float) {
        switchY = offset
    }

    /** Like a short-video feed: the old page slides out, the media switches, the new page slides in from the other side. */
    internal fun playSwitch(up: Boolean, height: Float, host: VideoGestureHost) {
        val dir = if (up) -1f else 1f
        switchJob?.cancel()
        switchJob = scope.launch {
            animate(switchY, dir * height, animationSpec = tween(200, easing = FastOutLinearInEasing)) { value, _ -> switchY = value }
            host.switchAndAwait(up)
            switchY = -dir * height
            animate(-dir * height, 0f, animationSpec = tween(320, easing = LinearOutSlowInEasing)) { value, _ -> switchY = value }
        }
    }

    internal fun springBack() {
        switchJob?.cancel()
        switchJob = scope.launch {
            animate(switchY, 0f, animationSpec = spring(dampingRatio = 0.8f, stiffness = 500f)) { value, _ -> switchY = value }
        }
    }
}

@Composable
fun rememberVideoGestureState(): VideoGestureState {
    val scope = rememberCoroutineScope()
    val state = remember(scope) { VideoGestureState(scope) }
    // The overlay lingers briefly after the finger lifts.
    LaunchedEffect(state.hud, state.hudActive) {
        if (state.hud != null && !state.hudActive) {
            delay(600)
            state.hud = null
        }
    }
    return state
}

private enum class DragMode { Undecided, Seek, Brightness, Volume, Switch, Ignored }

/**
 * The gestures on the video: taps and double-taps run the configured actions, a long press speeds up while held, a
 * vertical swipe on the left / right half changes brightness / volume (only in the middle band, away from the bars),
 * a horizontal swipe seeks, a centre swipe switches video, two fingers zoom and move the picture.
 * [key] restarts the detectors when the player behind [host] changes.
 */
@Composable
fun Modifier.videoGestures(
    state: VideoGestureState,
    settings: GestureSettings,
    host: VideoGestureHost,
    key: Any? = Unit,
): Modifier {
    // The detectors live for the whole screen, so they read the session through these.
    val gs by rememberUpdatedState(settings)
    val target by rememberUpdatedState(host)
    val haptic = LocalHapticFeedback.current

    fun tick(enabled: Boolean) {
        if (enabled) haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
    }

    return this
        .pointerInput(key) {
            detectTapGestures(
                onPress = {
                    // Returns on release or cancel; if a long press boosted the speed, undo it.
                    tryAwaitRelease()
                    state.endSpeedBoost { target.speed = it }
                },
                onLongPress = { offset ->
                    if (!target.isLive && state.boostRestoreSpeed == null && target.isPlaying) {
                        val speed = if (offset.x < size.width / 2f) gs.leftSpeed else gs.rightSpeed
                        state.boostRestoreSpeed = target.speed
                        target.speed = speed
                        if (gs.hapticLongPress) haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                        state.hud = GestureHud.Speed(speed)
                        state.hudActive = true
                    }
                },
                onTap = { offset ->
                    val fraction = offset.x / size.width
                    val center = fraction in (1f / 3f)..(2f / 3f)
                    state.runAction(if (center) gs.tapCenter else gs.tapSides, fraction < 0.5f, target, gs)
                },
                onDoubleTap = { offset ->
                    val fraction = offset.x / size.width
                    val center = fraction in (1f / 3f)..(2f / 3f)
                    state.runAction(if (center) gs.doubleTapCenter else gs.doubleTapSides, fraction < 0.5f, target, gs)
                },
            )
        }
        // Declared after the tap detector, so it sees the events first and can claim a drag.
        .pointerInput(key) {
            var mode = DragMode.Ignored
            var startX = 0f
            var startY = 0f
            var totalX = 0f
            var totalY = 0f
            var startPosition = 0L
            var startLevel = 0f
            var seekTarget = 0L
            var lastTickSecond = -1L
            var switchArmed = false

            fun hasSwitchTarget(up: Boolean) =
                if (target.isLive) target.canSwitchChannel else target.switchTarget(up) != null

            fun reset() {
                mode = DragMode.Ignored
                switchArmed = false
                if (state.hud is GestureHud.Seek || state.hud is GestureHud.Switch) state.hud = null
                state.hudActive = false
            }

            fun finish() {
                when (mode) {
                    DragMode.Seek -> target.seekTo(seekTarget)
                    DragMode.Switch -> {
                        val up = totalY < 0f
                        if (abs(totalY) >= 72.dp.toPx() && hasSwitchTarget(up)) {
                            state.playSwitch(up, size.height.toFloat(), target)
                        } else {
                            state.springBack()
                        }
                    }
                    else -> Unit
                }
                reset()
            }

            detectDragGestures(
                onDragStart = { offset ->
                    totalX = 0f
                    totalY = 0f
                    startX = offset.x
                    startY = offset.y
                    lastTickSecond = -1L
                    state.beginDrag()
                    mode = if (state.boostRestoreSpeed != null) DragMode.Ignored else DragMode.Undecided
                },
                onDragEnd = { finish() },
                onDragCancel = {
                    if (mode == DragMode.Switch) state.springBack()
                    reset()
                },
                onDrag = { change, amount ->
                    if (mode == DragMode.Ignored) return@detectDragGestures
                    change.consume()
                    totalX += amount.x
                    totalY += amount.y
                    if (mode == DragMode.Undecided) {
                        val fraction = startX / size.width
                        if (abs(totalX) > abs(totalY)) {
                            if (gs.horizontalSeek && !target.isLive && target.durationMs > 0) {
                                mode = DragMode.Seek
                                startPosition = target.positionMs
                                seekTarget = startPosition
                            } else {
                                mode = DragMode.Ignored
                            }
                        } else {
                            val region = if (gs.centerSwitchMedia || target.isLive) {
                                when {
                                    fraction < 1f / 3f -> 0
                                    fraction > 2f / 3f -> 2
                                    else -> 1
                                }
                            } else {
                                if (fraction < 0.5f) 0 else 2
                            }
                            // Swipes that start near the top or bottom bar don't change brightness / volume.
                            val inLevelZone = startY / size.height in LEVEL_ZONE_TOP..LEVEL_ZONE_BOTTOM
                            when {
                                region != 1 && !inLevelZone -> mode = DragMode.Ignored
                                region == 0 && gs.leftBrightness -> {
                                    mode = DragMode.Brightness
                                    startLevel = target.brightness
                                }
                                region == 2 && gs.rightVolume -> {
                                    mode = DragMode.Volume
                                    startLevel = target.volume
                                }
                                region == 1 -> mode = DragMode.Switch
                                else -> mode = DragMode.Ignored
                            }
                        }
                        if (mode == DragMode.Ignored) return@detectDragGestures
                        state.hudActive = true
                    }
                    val levelHeight = size.height * when (gs.verticalSensitivity) {
                        Sensitivity.Low -> 0.9f
                        Sensitivity.Medium -> 0.6f
                        Sensitivity.High -> 0.4f
                    }
                    when (mode) {
                        DragMode.Seek -> {
                            val end = target.durationMs
                            val full = when (gs.horizontalSensitivity) {
                                Sensitivity.Low -> 60_000L
                                Sensitivity.Medium -> 120_000L
                                Sensitivity.High -> 240_000L
                            }
                            val delta = (totalX / size.width * minOf(full, end)).toLong()
                            seekTarget = (startPosition + delta).coerceIn(0L, end.coerceAtLeast(0L))
                            state.hud = GestureHud.Seek(seekTarget, seekTarget - startPosition, end)
                            if (seekTarget / 1000 != lastTickSecond) {
                                lastTickSecond = seekTarget / 1000
                                tick(gs.hapticSwipeSeek)
                            }
                            target.onInteraction()
                        }
                        DragMode.Switch -> {
                            val up = totalY < 0f
                            // The page follows the finger; with nothing to switch to it only stretches a little.
                            val limit = size.height * 0.12f
                            state.dragSwitchPage(
                                if (hasSwitchTarget(up)) totalY * 0.9f else (totalY * 0.25f).coerceIn(-limit, limit),
                            )
                            if (!target.isLive) {
                                val next = target.switchTarget(up)
                                val armed = next != null && abs(totalY) >= 72.dp.toPx()
                                if (armed && !switchArmed) tick(gs.hapticSwipeSeek)
                                switchArmed = armed
                                val (place, total) = target.place
                                state.hud = GestureHud.Switch(
                                    up = up,
                                    title = next?.title,
                                    position = next?.position ?: place,
                                    total = next?.total ?: total,
                                    armed = armed,
                                )
                                target.onInteraction()
                            }
                        }
                        DragMode.Brightness -> {
                            val level = (startLevel - totalY / levelHeight).coerceIn(MinGestureBrightness, 1f)
                            target.brightness = level
                            state.hud = GestureHud.Brightness(level)
                        }
                        DragMode.Volume -> {
                            val level = (startLevel - totalY / levelHeight).coerceIn(0f, 1f)
                            target.volume = level
                            state.hud = GestureHud.Volume(level)
                        }
                        else -> Unit
                    }
                },
            )
        }
        // Innermost: two-finger gestures (zoom, move, tap-to-reset). Single-finger input is left alone.
        .pointerInput(Unit) {
            awaitEachGesture {
                val down = awaitFirstDown(requireUnconsumed = false)
                var multiTouch = false
                var maxPointers = 1
                var panDistance = 0f
                var zoomDrift = 0f
                var lastUptime = down.uptimeMillis
                do {
                    val event = awaitPointerEvent()
                    val pressed = event.changes.count { it.pressed }
                    lastUptime = event.changes.first().uptimeMillis
                    if (pressed >= 2) {
                        multiTouch = true
                        maxPointers = maxOf(maxPointers, pressed)
                        val zoomChange = event.calculateZoom()
                        val pan = event.calculatePan()
                        panDistance += pan.getDistance()
                        zoomDrift += abs(zoomChange - 1f)
                        state.transform(zoomChange, pan, gs, size.width.toFloat(), size.height.toFloat())
                        event.changes.forEach { it.consume() }
                    }
                } while (event.changes.any { it.pressed })
                val quick = lastUptime - down.uptimeMillis < 400L
                if (multiTouch && maxPointers == 2 && quick && gs.twoFingerTapReset &&
                    panDistance < viewConfiguration.touchSlop * 2 && zoomDrift < 0.1f
                ) {
                    state.resetTransform()
                }
            }
        }
}

/** Glass pill shown at the top while a gesture is in progress (same material as the volume panel). */
@Composable
fun GestureHudPill(
    hud: GestureHud,
    backdrop: Backdrop?,
    modifier: Modifier = Modifier,
) {
    val style = AppGlass.style(true)
    val shape = AppGlass.shape(ButtonSize / 2)
    Row(
        modifier = modifier
            .height(ButtonSize)
            .glassPanel(
                backdrop = backdrop,
                shape = shape,
                style = style,
                shadow = AppGlass.shadow(GlassShadows.Float),
                fallback = Modifier.background(Color.White.copy(alpha = 0.16f), shape),
            )
            .padding(horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        when (hud) {
            is GestureHud.Brightness -> {
                BrightnessIcon()
                Spacer(Modifier.width(10.dp))
                LevelBar(hud.fraction)
                Spacer(Modifier.width(10.dp))
                Text(text = "${(hud.fraction * 100).roundToInt()}%", color = Color.White, fontSize = 14.sp)
            }
            is GestureHud.Volume -> {
                Icon(
                    imageVector = (if (hud.fraction <= 0f) MiuixIcons.Symbol.VolumeOff else MiuixIcons.Symbol.VolumeUp).toImageVector(),
                    contentDescription = null,
                    tint = Color.White,
                    modifier = Modifier.size(ButtonIconSize),
                )
                Spacer(Modifier.width(10.dp))
                LevelBar(hud.fraction)
                Spacer(Modifier.width(10.dp))
                Text(text = "${(hud.fraction * 100).roundToInt()}%", color = Color.White, fontSize = 14.sp)
            }
            is GestureHud.Seek -> {
                val sign = if (hud.deltaMs >= 0) "+" else "-"
                val deltaSeconds = abs(hud.deltaMs) / 1000
                Text(
                    text = "${formatTime(hud.targetMs)} / ${formatTime(hud.durationMs)}  ($sign${deltaSeconds}s)",
                    color = Color.White,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Medium,
                )
            }
            is GestureHud.Switch -> Text(
                text = (if (hud.up) "\u25B2 " else "\u25BC ") + (hud.title?.takeIf { it.isNotBlank() }?.let { "$it  " }.orEmpty()) +
                    "${hud.position} / ${hud.total}",
                color = Color.White.copy(alpha = if (hud.armed) 1f else 0.6f),
                fontSize = 14.sp,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.widthIn(max = 240.dp),
            )
            is GestureHud.Speed -> Text(
                text = "${playerSpeedLabel(hud.speed)}  \u25B6\u25B6",
                color = Color.White,
                fontSize = 14.sp,
                fontWeight = FontWeight.Medium,
            )
        }
    }
}

@Composable
private fun LevelBar(fraction: Float) {
    Box(
        modifier = Modifier
            .width(96.dp)
            .height(4.dp)
            .background(Color.White.copy(alpha = 0.3f), RoundedCornerShape(2.dp)),
    ) {
        Box(
            modifier = Modifier
                .fillMaxHeight()
                .fillMaxWidth(fraction.coerceIn(0f, 1f))
                .background(Color.White, RoundedCornerShape(2.dp)),
        )
    }
}

/** A sun: filled disc with eight rays (Miuix has no brightness symbol). */
@Composable
private fun BrightnessIcon() {
    Canvas(modifier = Modifier.size(ButtonIconSize)) {
        val u = size.width / 24f
        val c = Offset(size.width / 2f, size.height / 2f)
        drawCircle(Color.White, radius = 4.5f * u, center = c)
        for (i in 0 until 8) {
            val a = i * PI / 4
            val dx = cos(a).toFloat()
            val dy = sin(a).toFloat()
            drawLine(
                color = Color.White,
                start = Offset(c.x + dx * 7.5f * u, c.y + dy * 7.5f * u),
                end = Offset(c.x + dx * 10f * u, c.y + dy * 10f * u),
                strokeWidth = 2f * u,
                cap = StrokeCap.Round,
            )
        }
    }
}
