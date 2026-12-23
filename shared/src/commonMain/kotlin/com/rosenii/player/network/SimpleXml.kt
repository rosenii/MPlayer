package com.rosenii.player.network

/**
 * A small XML reader for the answers of type 0 VOD sites (elements, attributes, text, CDATA). Document type
 * declarations are rejected, so there are no custom entities to expand.
 */
internal class XmlElement(val name: String, val attributes: Map<String, String>) {
    private sealed interface Node
    private class Text(val value: String) : Node
    private class Child(val element: XmlElement) : Node

    private val nodes = ArrayList<Node>()

    fun attribute(key: String): String = attributes[key].orEmpty()

    /** All text below this element. */
    val textContent: String
        get() = buildString { appendText(this) }

    private fun appendText(out: StringBuilder) {
        for (node in nodes) when (node) {
            is Text -> out.append(node.value)
            is Child -> node.element.appendText(out)
        }
    }

    /** Every descendant named [tag], in document order. */
    fun elements(tag: String): List<XmlElement> = ArrayList<XmlElement>().also { collect(tag, it) }

    private fun collect(tag: String, out: MutableList<XmlElement>) {
        for (node in nodes) if (node is Child) {
            if (node.element.name == tag) out.add(node.element)
            node.element.collect(tag, out)
        }
    }

    /** The trimmed text of the first descendant named [tag], "" without one. */
    fun childText(tag: String): String = elements(tag).firstOrNull()?.textContent?.trim().orEmpty()

    companion object {
        private const val MAX_DEPTH = 64
        private val ATTRIBUTE = Regex("""([^\s=/]+)\s*=\s*(?:"([^"]*)"|'([^']*)')""")

        /** A document node holding the root element; throws on text that is not well formed. */
        fun parse(text: String): XmlElement {
            val document = XmlElement("", emptyMap())
            val stack = ArrayList<XmlElement>().apply { add(document) }
            var i = 0
            fun skipPast(end: String, from: Int): Int {
                val at = text.indexOf(end, from)
                require(at >= 0) { "Unclosed markup" }
                return at + end.length
            }
            while (i < text.length) {
                if (text[i] != '<') {
                    val end = text.indexOf('<', i).let { if (it < 0) text.length else it }
                    stack.last().nodes.add(Text(decodeEntities(text.substring(i, end))))
                    i = end
                    continue
                }
                when {
                    text.startsWith("<!--", i) -> i = skipPast("-->", i + 4)
                    text.startsWith("<![CDATA[", i) -> {
                        val next = skipPast("]]>", i + 9)
                        stack.last().nodes.add(Text(text.substring(i + 9, next - 3)))
                        i = next
                    }

                    text.startsWith("<?", i) -> i = skipPast("?>", i + 2)
                    text.startsWith("<!", i) -> throw IllegalArgumentException("Document types are not allowed")
                    text.startsWith("</", i) -> {
                        val next = skipPast(">", i + 2)
                        val name = text.substring(i + 2, next - 1).trim()
                        require(stack.size > 1 && stack.last().name == name) { "Mismatched end tag $name" }
                        stack.removeAt(stack.lastIndex)
                        i = next
                    }

                    else -> {
                        // A quoted attribute value may hold '>'.
                        var j = i + 1
                        var quote: Char? = null
                        while (j < text.length && (quote != null || text[j] != '>')) {
                            val c = text[j]
                            if (quote == null && (c == '"' || c == '\'')) quote = c else if (c == quote) quote = null
                            j++
                        }
                        require(j < text.length) { "Unclosed tag" }
                        var body = text.substring(i + 1, j)
                        val empty = body.endsWith('/')
                        if (empty) body = body.dropLast(1)
                        val name = body.takeWhile { !it.isWhitespace() }
                        require(name.isNotEmpty()) { "Unnamed tag" }
                        val attributes = ATTRIBUTE.findAll(body.substring(name.length)).associate {
                            it.groupValues[1] to decodeEntities(it.groupValues[2].ifEmpty { it.groupValues[3] })
                        }
                        val element = XmlElement(name, attributes)
                        stack.last().nodes.add(Child(element))
                        if (!empty) {
                            require(stack.size <= MAX_DEPTH) { "Nested too deep" }
                            stack.add(element)
                        }
                        i = j + 1
                    }
                }
            }
            require(stack.size == 1 && document.nodes.any { it is Child }) { "Incomplete document" }
            return document
        }
    }
}
