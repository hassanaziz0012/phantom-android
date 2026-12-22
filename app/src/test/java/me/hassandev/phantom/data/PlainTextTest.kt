package me.hassandev.phantom.data

import me.hassandev.phantom.data.model.markdownToPlainText
import org.junit.Assert.assertEquals
import org.junit.Test

class PlainTextTest {
    private fun check(markdown: String, plain: String) = assertEquals(plain, markdownToPlainText(markdown))

    @Test fun emphasisAndHeadings() = check("## Big news ##\n\nThis is **very *much* bold**, *soft*, _soft_, ~~gone~~ and `code`.", "Big news\n\nThis is very much bold, soft, soft, gone and code.")
    @Test fun lists() = check("- one\n* two\n  + three\n1. four\n- [x] done", "• one\n• two\n  • three\n1. four\n• done")
    @Test fun links() = check("Read [this](https://example.com/a_b_c) or <https://example.com>.\n![pic](x.png)", "Read this (https://example.com/a_b_c) or https://example.com.")
    @Test fun leavesPlainCharactersAlone() = check("snake_case_name, 2 * 3 * 4, #hashtag, https://example.com/a_b_c?x=*y*", "snake_case_name, 2 * 3 * 4, #hashtag, https://example.com/a_b_c?x=*y*")
    @Test fun escapesAndCodeKeepTheirMarkers() = check("\\*not bold\\* and `**raw**`", "*not bold* and **raw**")
    @Test fun quotesRulesAndFences() = check("> quoted\n\n---\n\n```kotlin\nval a_b = \"**\"\n```\nend", "quoted\n\nval a_b = \"**\"\nend")
    @Test fun listsWithFormatting() = check(
        "**Three things:**\n\n1. **Glue**: the cheap one\n2) *Clamps*\n- [ ] [Buy more](https://example.com/shop)\n\n  - ***nested***",
        "Three things:\n\n1. Glue: the cheap one\n2) Clamps\n• Buy more (https://example.com/shop)\n\n  • nested",
    )
    @Test fun headingsKeepTheirTextOnly() = check("Title\n=====\n\n### **Why** it _matters_\nBecause.", "Title\n\nWhy it matters\nBecause.")
    @Test fun linksWithBracketsAndTitles() = check(
        "[Chair](https://example.com/Chair_(seat)), [**bold**](https://example.com/b \"Hi\") and [example.com/a](https://www.example.com/a/)",
        "Chair (https://example.com/Chair_(seat)), bold (https://example.com/b) and https://www.example.com/a/",
    )
    @Test fun lineBreakMarkersGo() = check("One\\\nTwo  \nThree", "One\nTwo\nThree")
    @Test fun boldAcrossLines() = check("**One\ntwo** three", "One\ntwo three")
}
