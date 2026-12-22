package me.hassandev.phantom.ui.written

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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.withLink
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp

/** The parts of a post. Text still has its inline markdown. */
sealed interface Block {
    data class Heading(val level: Int, val text: String) : Block
    data class Paragraph(val text: String) : Block
    data class Item(val marker: String, val depth: Int, val text: String) : Block
    data class Quote(val text: String) : Block
    data class Code(val text: String) : Block
    data object Rule : Block
}

private val fence = Regex("""^\s*(```|~~~).*$""")
private val rule = Regex("""^\s*([-*_])(\s*\1){2,}\s*$""")
private val heading = Regex("""^\s{0,3}(#{1,6})\s+(.*?)(\s+#+)?\s*$""")
private val quote = Regex("""^\s{0,3}>\s?(.*)$""")
private val item = Regex("""^(\s*)([-*+]|\d{1,3}[.)])\s+(?:\[([ xX])]\s+)?(.*)$""")

/** Enough markdown for social posts. A single line break stays a line break, as it does when posted. */
fun parseMarkdown(markdown: String): List<Block> {
    val blocks = mutableListOf<Block>()
    var code: MutableList<String>? = null
    // Whether the last line can be continued by the next one.
    var open = false
    for (line in markdown.replace("\r\n", "\n").lines()) {
        val inCode = code
        if (inCode != null) {
            if (fence.matches(line)) { blocks += Block.Code(inCode.joinToString("\n")); code = null } else inCode += line
            continue
        }
        val last = blocks.lastOrNull().takeIf { open }
        open = true
        val headingMatch = heading.matchEntire(line)
        val quoteMatch = quote.matchEntire(line)
        val itemMatch = item.matchEntire(line)
        when {
            line.isBlank() -> open = false
            fence.matches(line) -> { code = mutableListOf(); open = false }
            rule.matches(line) -> { blocks += Block.Rule; open = false }
            headingMatch != null -> { blocks += Block.Heading(headingMatch.groupValues[1].length, headingMatch.groupValues[2]); open = false }
            quoteMatch != null -> {
                val text = quoteMatch.groupValues[1]
                if (last is Block.Quote) blocks[blocks.lastIndex] = Block.Quote(last.text + "\n" + text) else blocks += Block.Quote(text)
            }
            itemMatch != null -> {
                val (indent, marker, box, text) = itemMatch.destructured
                val shown = when { box.isBlank() && box.isNotEmpty() -> "☐"; box.isNotEmpty() -> "☑"; marker[0].isDigit() -> marker; else -> "•" }
                blocks += Block.Item(shown, (indent.replace("\t", "  ").length / 2).coerceAtMost(4), text)
            }
            last is Block.Paragraph -> blocks[blocks.lastIndex] = Block.Paragraph(last.text + "\n" + line.trim())
            last is Block.Item -> blocks[blocks.lastIndex] = last.copy(text = last.text + "\n" + line.trim())
            else -> blocks += Block.Paragraph(line.trim())
        }
    }
    code?.let { blocks += Block.Code(it.joinToString("\n")) }
    return blocks
}

private const val URL_PART = """[^\s()<>]*(?:\([^\s()<>]*\)[^\s()<>]*)*"""

/** Every inline form, first match wins at each position. */
private val inline = Regex(
    listOf(
        """\\([\\`*_{}\[\]()#+\-.!>~|])""", // 1 escaped
        """(`+)(.+?)\2""", // 3 code
        """!\[([^\]]*)]\($URL_PART[^)]*\)""", // 4 image's description
        """\[([^\]]+)]\(\s*<?($URL_PART)>?(?:\s+"[^"]*")?\s*\)""", // 5 link text, 6 address
        """<?(https?://[^\s<>]*[^\s<>.,;:!?"')*_])>?""", // 7 bare address
        """(\*\*|__)(?=\S)(.+?)(?<=\S)\8(?!\*)""", // 9 bold
        """(?<![\w*])\*(?=[^\s*])(.+?)(?<=[^\s*])\*(?![\w*])""", // 10 italic
        """(?<!\w)_(?=[^\s_])(.+?)(?<=[^\s_])_(?!\w)""", // 11 italic
        """~~(?=\S)(.+?)(?<=\S)~~""", // 12 struck out
    ).joinToString("|"),
    RegexOption.DOT_MATCHES_ALL,
)

fun inlineMarkdown(text: String, linkColor: Color = Color.Unspecified): AnnotatedString = buildAnnotatedString { inline(text, linkColor) }

private fun AnnotatedString.Builder.inline(text: String, linkColor: Color) {
    fun link(address: String, content: AnnotatedString.Builder.() -> Unit) {
        val url = LinkAnnotation.Url(address, TextLinkStyles(SpanStyle(color = linkColor, textDecoration = TextDecoration.Underline)))
        if (Regex("^(https?|mailto):.*", RegexOption.IGNORE_CASE).matches(address)) withLink(url) { content() } else content()
    }
    var at = 0
    while (true) {
        val m = inline.find(text, at) ?: break
        append(text, at, m.range.first)
        at = m.range.last + 1
        val g = m.groups
        fun styled(group: Int, style: SpanStyle) = withStyle(style) { inline(g[group]!!.value, linkColor) }
        when {
            g[1] != null -> append(g[1]!!.value)
            g[3] != null -> withStyle(SpanStyle(fontFamily = FontFamily.Monospace)) { append(g[3]!!.value) }
            g[4] != null -> append(g[4]!!.value.ifBlank { "Image" }.let { "[$it]" })
            g[5] != null -> link(g[6]!!.value) { inline(g[5]!!.value, linkColor) }
            g[7] != null -> link(g[7]!!.value) { append(g[7]!!.value) }
            g[9] != null -> styled(9, SpanStyle(fontWeight = FontWeight.Bold))
            g[10] != null -> styled(10, SpanStyle(fontStyle = FontStyle.Italic))
            g[11] != null -> styled(11, SpanStyle(fontStyle = FontStyle.Italic))
            else -> styled(12, SpanStyle(textDecoration = TextDecoration.LineThrough))
        }
    }
    append(text, at, text.length)
}

/** A post as it reads, selectable. */
@Composable
fun MarkdownText(markdown: String, modifier: Modifier = Modifier) {
    val blocks = remember(markdown) { parseMarkdown(markdown) }
    val type = MaterialTheme.typography
    SelectionContainer(modifier) {
        Column(Modifier.widthIn(max = 640.dp)) {
            blocks.forEachIndexed { i, block ->
                val previous = blocks.getOrNull(i - 1)
                val gap = when {
                    previous == null -> 0.dp
                    block is Block.Item && previous is Block.Item -> 6.dp
                    block is Block.Heading -> 24.dp
                    previous is Block.Heading -> 8.dp
                    else -> 16.dp
                }
                val m = Modifier.padding(top = gap)
                when (block) {
                    is Block.Heading -> Inline(
                        block.text, m.semantics { heading() },
                        when (block.level) { 1 -> type.headlineSmallEmphasized; 2 -> type.titleLargeEmphasized; else -> type.titleMediumEmphasized },
                    )
                    is Block.Paragraph -> Inline(block.text, m)
                    is Block.Item -> Row(m.padding(start = 20.dp * block.depth), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(block.marker, Modifier.widthIn(min = 16.dp), style = type.bodyLarge, color = MaterialTheme.colorScheme.primary)
                        Inline(block.text)
                    }
                    is Block.Quote -> Row(m.height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        Box(Modifier.width(4.dp).fillMaxHeight().background(MaterialTheme.colorScheme.secondary, CircleShape))
                        Inline(block.text)
                    }
                    is Block.Code -> Surface(m.fillMaxWidth(), shape = MaterialTheme.shapes.medium, color = MaterialTheme.colorScheme.surfaceContainerHigh) {
                        Text(block.text, Modifier.padding(12.dp), style = type.bodyMedium, fontFamily = FontFamily.Monospace)
                    }
                    Block.Rule -> HorizontalDivider(m)
                }
            }
        }
    }
}

@Composable
private fun Inline(text: String, modifier: Modifier = Modifier, style: TextStyle = MaterialTheme.typography.bodyLarge) {
    val link = MaterialTheme.colorScheme.primary
    Text(remember(text, link) { inlineMarkdown(text, link) }, modifier, style = style)
}
