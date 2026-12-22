package me.hassandev.phantom.ui.written

import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import org.junit.Assert.assertEquals
import org.junit.Test

class MarkdownTest {
    @Test fun blocks() = assertEquals(
        listOf(
            Block.Heading(2, "Title"), Block.Paragraph("One\ntwo"), Block.Item("•", 0, "a\nmore"), Block.Item("•", 1, "b"), Block.Item("1.", 0, "c"),
            Block.Item("☑", 0, "done"), Block.Item("☐", 0, "to do"), Block.Quote("q\nr"), Block.Rule, Block.Code("x = **1**\n"), Block.Paragraph("#hashtag"),
        ),
        parseMarkdown("## Title ##\nOne\ntwo\n- a\n  more\n  * b\n1. c\n\n- [x] done\n- [ ] to do\n\n> q\n> r\n\n---\n```\nx = **1**\n\n```\n#hashtag"),
    )

    @Test fun anUnfinishedFenceStillShows() = assertEquals(listOf(Block.Code("a\nb")), parseMarkdown("```\na\nb"))

    @Test fun inlineStyles() {
        val text = inlineMarkdown("**bold *both*** _soft_ `a*b*` \\*x\\* 2 * 3 * 4 snake_case_name")
        assertEquals("bold both soft a*b* *x* 2 * 3 * 4 snake_case_name", text.text)
        fun styled(test: (androidx.compose.ui.text.SpanStyle) -> Boolean) = text.spanStyles.filter { test(it.item) }.map { text.text.substring(it.start, it.end) }
        assertEquals(listOf("bold both"), styled { it.fontWeight == FontWeight.Bold })
        assertEquals(listOf("both", "soft"), styled { it.fontStyle == FontStyle.Italic })
    }

    @Test fun links() {
        val text = inlineMarkdown("[**this**](https://example.com/a_(b)_c), https://example.com/x_y. and [no](javascript:x)")
        assertEquals("this, https://example.com/x_y. and no", text.text)
        assertEquals(
            listOf("this" to "https://example.com/a_(b)_c", "https://example.com/x_y" to "https://example.com/x_y"),
            text.getLinkAnnotations(0, text.length).map { text.text.substring(it.start, it.end) to (it.item as LinkAnnotation.Url).url },
        )
    }
}
