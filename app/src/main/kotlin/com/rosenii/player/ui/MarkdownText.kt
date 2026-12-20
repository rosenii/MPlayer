package com.rosenii.player.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.withLink
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import top.yukonga.miuix.kmp.theme.MiuixTheme

/** One block of a markdown document; the inline markup inside stays as raw text until it is drawn. */
internal sealed interface MdBlock {
    data class Heading(val level: Int, val text: String) : MdBlock
    data class Item(val depth: Int, val marker: String, val text: String) : MdBlock
    data class Quote(val text: String) : MdBlock
    data class Code(val text: String) : MdBlock
    data class Paragraph(val text: String) : MdBlock
    data object Rule : MdBlock
}

private val HEADING = Regex("^(#{1,6})\\s+(.*?)(?:\\s+#+)?$")
private val RULE = Regex("^([-*_])(\\s*\\1){2,}$")
private val BULLET = Regex("^(\\s*)[-*+]\\s+(.*)$")
private val ORDERED = Regex("^(\\s*)(\\d{1,9})[.)]\\s+(.*)$")
private val TASK = Regex("^\\[([ xX])]\\s+(.*)$")

/**
 * Block-level pass over the markdown subset a changelog uses: ATX headings, bullet / numbered / task lists (nested by
 * indentation), block quotes, fenced code, horizontal rules and paragraphs. Anything else is shown as plain text.
 */
internal fun parseMarkdown(source: String): List<MdBlock> {
    val blocks = mutableListOf<MdBlock>()
    val para = StringBuilder()
    fun flushParagraph() {
        if (para.isNotEmpty()) blocks += MdBlock.Paragraph(para.toString())
        para.clear()
    }

    val lines = source.replace("\r\n", "\n").replace('\r', '\n').split('\n')
    var i = 0
    var afterBlank = true
    while (i < lines.size) {
        val line = lines[i].trimEnd()
        val t = line.trimStart()
        i++
        when {
            t.startsWith("```") || t.startsWith("~~~") -> {
                flushParagraph()
                val fence = t.take(3)
                val code = StringBuilder()
                while (i < lines.size && !lines[i].trim().startsWith(fence)) {
                    if (code.isNotEmpty()) code.append('\n')
                    code.append(lines[i].trimEnd())
                    i++
                }
                i++ // closing fence (or past the end for an unclosed one)
                blocks += MdBlock.Code(code.toString())
                afterBlank = false
            }
            t.isEmpty() -> {
                flushParagraph()
                afterBlank = true
            }
            HEADING.matches(t) -> {
                flushParagraph()
                val m = HEADING.matchEntire(t)!!
                blocks += MdBlock.Heading(m.groupValues[1].length, m.groupValues[2])
                afterBlank = false
            }
            RULE.matches(t) -> {
                flushParagraph()
                blocks += MdBlock.Rule
                afterBlank = false
            }
            BULLET.matches(line) -> {
                flushParagraph()
                val m = BULLET.matchEntire(line)!!
                val task = TASK.matchEntire(m.groupValues[2])
                val marker = when {
                    task == null -> "\u2022"
                    task.groupValues[1] == " " -> "\u2610"
                    else -> "\u2611"
                }
                blocks += MdBlock.Item(indentDepth(m.groupValues[1]), marker, task?.groupValues?.get(2) ?: m.groupValues[2])
                afterBlank = false
            }
            ORDERED.matches(line) -> {
                flushParagraph()
                val m = ORDERED.matchEntire(line)!!
                blocks += MdBlock.Item(indentDepth(m.groupValues[1]), m.groupValues[2] + ".", m.groupValues[3])
                afterBlank = false
            }
            t.startsWith(">") -> {
                flushParagraph()
                val text = t.removePrefix(">").trim()
                val last = blocks.lastOrNull()
                if (last is MdBlock.Quote && !afterBlank) {
                    blocks[blocks.lastIndex] = MdBlock.Quote(last.text + "\n" + text)
                } else {
                    blocks += MdBlock.Quote(text)
                }
                afterBlank = false
            }
            else -> {
                val last = blocks.lastOrNull()
                if (para.isEmpty() && !afterBlank && lines[i - 1].startsWith(" ") && last is MdBlock.Item) {
                    // An indented continuation line of a list item.
                    blocks[blocks.lastIndex] = last.copy(text = last.text + " " + t)
                } else {
                    if (para.isNotEmpty()) para.append(if (para.endsWith("\\") || lines[i - 2].endsWith("  ")) "\n" else " ")
                    para.append(t)
                }
                afterBlank = false
            }
        }
    }
    flushParagraph()
    return blocks
}

private fun indentDepth(spaces: String): Int = (spaces.replace("\t", "    ").length / 2).coerceAtMost(4)

private class InlineTheme(val link: SpanStyle, val code: SpanStyle)

private const val ESCAPABLE = "\\`*_{}[]()#+-.!~>|"

/** Inline pass: `code`, **bold**, *italic* / _italic_, ~~strike~~, [label](url), bare http(s) links and backslash escapes. */
private fun AnnotatedString.Builder.appendInline(text: String, theme: InlineTheme, autoLink: Boolean = true) {
    val plain = StringBuilder()
    fun flush() {
        if (plain.isNotEmpty()) append(plain.toString())
        plain.clear()
    }

    var i = 0
    while (i < text.length) {
        val c = text[i]
        when {
            c == '\\' && i + 1 < text.length && text[i + 1] in ESCAPABLE -> {
                plain.append(text[i + 1])
                i += 2
            }
            c == '\\' && i + 1 == text.length -> i++ // trailing backslash is a hard-break marker
            c == '`' -> {
                val end = text.indexOf('`', i + 1)
                if (end > i + 1) {
                    flush()
                    withStyle(theme.code) { append(text.substring(i + 1, end)) }
                    i = end + 1
                } else {
                    plain.append(c)
                    i++
                }
            }
            text.startsWith("**", i) || text.startsWith("__", i) -> {
                val d = text.substring(i, i + 2)
                val end = text.indexOf(d, i + 2)
                if (end > i + 2) {
                    flush()
                    withStyle(SpanStyle(fontWeight = FontWeight.Bold)) { appendInline(text.substring(i + 2, end), theme, autoLink) }
                    i = end + 2
                } else {
                    plain.append(d)
                    i += 2
                }
            }
            text.startsWith("~~", i) -> {
                val end = text.indexOf("~~", i + 2)
                if (end > i + 2) {
                    flush()
                    withStyle(SpanStyle(textDecoration = TextDecoration.LineThrough)) {
                        appendInline(text.substring(i + 2, end), theme, autoLink)
                    }
                    i = end + 2
                } else {
                    plain.append("~~")
                    i += 2
                }
            }
            c == '*' || c == '_' -> {
                // `_` only counts at word edges so snake_case_names stay literal.
                val opens = i + 1 < text.length && !text[i + 1].isWhitespace() &&
                    (c == '*' || i == 0 || !text[i - 1].isLetterOrDigit())
                var end = if (opens) text.indexOf(c, i + 1) else -1
                while (end > 0 && c == '_' && end + 1 < text.length && text[end + 1].isLetterOrDigit()) {
                    end = text.indexOf(c, end + 1)
                }
                if (end > i + 1 && !text[end - 1].isWhitespace()) {
                    flush()
                    withStyle(SpanStyle(fontStyle = FontStyle.Italic)) { appendInline(text.substring(i + 1, end), theme, autoLink) }
                    i = end + 1
                } else {
                    plain.append(c)
                    i++
                }
            }
            c == '[' -> {
                val mid = text.indexOf("](", i + 1)
                val close = if (mid > 0) text.indexOf(')', mid + 2) else -1
                val url = if (close > 0) text.substring(mid + 2, close).trim() else ""
                if (close > 0 && isSafeUrl(url)) {
                    flush()
                    withLink(LinkAnnotation.Url(url, TextLinkStyles(theme.link))) {
                        appendInline(text.substring(i + 1, mid), theme, autoLink = false)
                    }
                    i = close + 1
                } else {
                    plain.append(c)
                    i++
                }
            }
            autoLink && (text.startsWith("https://", i) || text.startsWith("http://", i)) &&
                (i == 0 || !text[i - 1].isLetterOrDigit()) -> {
                var end = i
                while (end < text.length && !text[end].isWhitespace() && text[end] != '<' && text[end] != '>') end++
                while (end > i && text[end - 1] in ".,;:!?)\u3002\uff0c\uff1b\uff01\uff1f\uff09") end--
                val url = text.substring(i, end)
                flush()
                withLink(LinkAnnotation.Url(url, TextLinkStyles(theme.link))) { append(url) }
                i = end
            }
            else -> {
                plain.append(c)
                i++
            }
        }
    }
    flush()
}

private fun isSafeUrl(url: String): Boolean =
    url.startsWith("https://", ignoreCase = true) || url.startsWith("http://", ignoreCase = true) ||
        url.startsWith("mailto:", ignoreCase = true)

/** Renders [markdown] (headings, lists, quotes, code, bold / italic / code / links) with the app's theme colours. */
@Composable
fun MarkdownText(
    markdown: String,
    modifier: Modifier = Modifier,
    color: Color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
    headingColor: Color = MiuixTheme.colorScheme.onSurface,
    linkColor: Color = MiuixTheme.colorScheme.primary,
    fontSize: TextUnit = 13.sp,
) {
    val blocks = remember(markdown) { parseMarkdown(markdown) }
    val theme = remember(linkColor, color) {
        InlineTheme(
            link = SpanStyle(color = linkColor, textDecoration = TextDecoration.Underline),
            code = SpanStyle(fontFamily = FontFamily.Monospace, background = color.copy(alpha = 0.14f)),
        )
    }
    val lineHeight = fontSize * 1.5f
    fun md(text: String) = buildAnnotatedString { appendInline(text, theme) }
    val body = TextStyle(color = color, fontSize = fontSize, lineHeight = lineHeight)

    Column(modifier = modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        blocks.forEach { block ->
            when (block) {
                is MdBlock.Heading -> {
                    val size = fontSize * when (block.level) {
                        1 -> 1.35f
                        2 -> 1.2f
                        3 -> 1.08f
                        else -> 1f
                    }
                    BasicText(
                        text = md(block.text),
                        style = TextStyle(
                            color = headingColor,
                            fontSize = size,
                            lineHeight = size * 1.35f,
                            fontWeight = FontWeight.SemiBold,
                        ),
                        modifier = Modifier.padding(top = if (block.level <= 2) 4.dp else 2.dp),
                    )
                }
                is MdBlock.Item -> Row(modifier = Modifier.padding(start = (block.depth * 14).dp)) {
                    BasicText(
                        text = block.marker,
                        style = body,
                        modifier = Modifier.width(if (block.marker.length > 2) 26.dp else 16.dp),
                    )
                    BasicText(text = md(block.text), style = body, modifier = Modifier.weight(1f))
                }
                is MdBlock.Quote -> Row(modifier = Modifier.height(IntrinsicSize.Min)) {
                    Box(
                        modifier = Modifier
                            .width(3.dp)
                            .fillMaxHeight()
                            .clip(RoundedCornerShape(2.dp))
                            .background(color.copy(alpha = 0.4f)),
                    )
                    BasicText(
                        text = md(block.text),
                        style = body,
                        modifier = Modifier.padding(start = 10.dp).weight(1f),
                    )
                }
                is MdBlock.Code -> BasicText(
                    text = block.text,
                    style = body.copy(fontFamily = FontFamily.Monospace, fontSize = fontSize * 0.92f),
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(8.dp))
                        .background(color.copy(alpha = 0.12f))
                        .padding(10.dp),
                )
                is MdBlock.Paragraph -> BasicText(text = md(block.text), style = body)
                MdBlock.Rule -> Box(
                    modifier = Modifier
                        .padding(vertical = 4.dp)
                        .fillMaxWidth()
                        .height(1.dp)
                        .background(color.copy(alpha = 0.25f)),
                )
            }
        }
    }
}
