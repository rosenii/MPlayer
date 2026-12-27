package com.rosenii.player.ui

import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.foundation.layout.offset
import android.graphics.Typeface
import android.text.Spanned
import android.text.style.ForegroundColorSpan
import android.text.style.StrikethroughSpan
import android.text.style.StyleSpan
import android.text.style.UnderlineSpan
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.media3.common.text.Cue
import com.rosenii.player.player.SubtitleBus
import com.rosenii.player.player.SubtitleStyle

/** Base font size of a subtitle line before [SubtitleStyle.sizeScale]. */
private const val BASE_SIZE_SP = 18f

/**
 * Draws the primary subtitle (bottom) and the secondary one (stacked above it). The cues come from the two text
 * renderers of the playback service via [SubtitleBus]; this view only decides what is visible and how it looks.
 *
 * [lift] raises the block, e.g. above the control bar while the controls are on screen.
 */
@Composable
fun SubtitleOverlay(style: SubtitleStyle, lift: Dp, modifier: Modifier = Modifier) {
    val cues0 by SubtitleBus.slot0.collectAsState()
    val cues1 by SubtitleBus.slot1.collectAsState()
    val primarySlot by SubtitleBus.primarySlot.collectAsState()
    val secondarySlot by SubtitleBus.secondarySlot.collectAsState()

    fun cuesOf(slot: Int): List<Cue> = when (slot) {
        0 -> cues0
        1 -> cues1
        else -> emptyList()
    }

    val primary = if (style.primaryOn) cuesOf(primarySlot) else emptyList()
    val secondary = if (style.secondaryOn) cuesOf(secondarySlot) else emptyList()
    if (primary.isEmpty() && secondary.isEmpty()) return

    BoxWithConstraints(modifier = modifier.fillMaxSize()) {
        val height = maxHeight
        // The measured height of the secondary block: a primary above it moves up so they never overlap.
        var secondaryHeight by remember { mutableStateOf(0.dp) }
        val density = LocalDensity.current
        fun bottomOf(look: SubtitleStyle) = 20.dp + height * (0.5f * look.position.coerceIn(-0.2f, 1.8f)) + lift

        @Composable
        fun Block(cues: List<Cue>, look: SubtitleStyle, bottom: Dp, measured: Modifier = Modifier) {
            Column(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .offset(y = -bottom)
                    .padding(horizontal = 24.dp)
                    .then(measured),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) { CueBlock(cues, look, scale = 1f) }
        }

        val below = style.secondaryView()
        if (secondary.isNotEmpty()) {
            Block(secondary, below, bottomOf(below), Modifier.onSizeChanged { secondaryHeight = with(density) { it.height.toDp() } })
        }
        if (primary.isNotEmpty()) {
            var bottom = bottomOf(style)
            if (secondary.isNotEmpty() && below.position <= style.position) {
                bottom = maxOf(bottom, bottomOf(below) + secondaryHeight + 4.dp)
            }
            Block(primary, style, bottom)
        }
    }
}

@Composable
private fun CueBlock(cues: List<Cue>, style: SubtitleStyle, scale: Float) {
    cues.forEach { cue ->
        val bitmap = cue.bitmap
        val text = cue.text
        when {
            bitmap != null -> Image(
                bitmap = bitmap.asImageBitmap(),
                contentDescription = null,
                contentScale = ContentScale.Fit,
                modifier = Modifier.fillMaxWidth(0.8f).heightIn(max = 160.dp),
            )
            !text.isNullOrBlank() -> OutlinedSubtitle(
                text = text.toAnnotated(keepStyles = !style.forceOverride),
                style = style,
                fontSizeSp = BASE_SIZE_SP * style.sizeScale * scale,
            )
        }
    }
}

@Composable
private fun OutlinedSubtitle(text: AnnotatedString, style: SubtitleStyle, fontSizeSp: Float) {
    val density = LocalDensity.current
    val base = TextStyle(fontSize = fontSizeSp.sp, fontWeight = FontWeight.Medium, textAlign = TextAlign.Center)
    Box {
        if (style.borderWidth > 0f) {
            // The stroke is centred on the glyph edge, so double it to get `borderWidth` of visible outline.
            val strokePx = with(density) { (style.borderWidth * 2f).dp.toPx() }
            BasicText(
                text = text.text,
                style = base.copy(
                    color = Color(style.borderColor),
                    drawStyle = Stroke(width = strokePx, join = StrokeJoin.Round),
                ),
            )
        }
        BasicText(
            text = text,
            style = base.copy(
                color = Color(style.textColor),
                // Without an outline a soft shadow keeps the text readable on bright pictures.
                shadow = if (style.borderWidth > 0f) null else Shadow(Color.Black.copy(alpha = 0.8f), Offset(0f, 2f), 6f),
            ),
        )
    }
}

/** Keeps colour, bold, italic, underline and strike-through of a styled cue; [keepStyles] false gives plain text. */
private fun CharSequence.toAnnotated(keepStyles: Boolean): AnnotatedString {
    val plain = toString()
    val spanned = this as? Spanned
    if (!keepStyles || spanned == null) return AnnotatedString(plain)
    return buildAnnotatedString {
        append(plain)
        spanned.getSpans(0, plain.length, Any::class.java).forEach { span ->
            val start = spanned.getSpanStart(span)
            val end = spanned.getSpanEnd(span)
            if (start < 0 || end <= start) return@forEach
            when (span) {
                is ForegroundColorSpan -> addStyle(SpanStyle(color = Color(span.foregroundColor)), start, end)
                is StyleSpan -> when (span.style) {
                    Typeface.BOLD -> addStyle(SpanStyle(fontWeight = FontWeight.Bold), start, end)
                    Typeface.ITALIC -> addStyle(SpanStyle(fontStyle = FontStyle.Italic), start, end)
                    Typeface.BOLD_ITALIC -> addStyle(SpanStyle(fontWeight = FontWeight.Bold, fontStyle = FontStyle.Italic), start, end)
                }
                is UnderlineSpan -> addStyle(SpanStyle(textDecoration = TextDecoration.Underline), start, end)
                is StrikethroughSpan -> addStyle(SpanStyle(textDecoration = TextDecoration.LineThrough), start, end)
            }
        }
    }
}

/** Media3 cues are drawn here, so the secondary track can have its own colours and size. */
const val SECONDARY_STYLABLE = true
