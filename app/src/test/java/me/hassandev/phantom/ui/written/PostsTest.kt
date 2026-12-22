package me.hassandev.phantom.ui.written

import me.hassandev.phantom.data.model.WrittenPost
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PostsTest {
    private fun post(id: Long, status: String, platform: String = "LinkedIn") = WrittenPost(id, "Text", platform, status, "", "")

    @Test fun draftsFirstNewestFirst() {
        val groups = groupPosts(listOf(post(1, "Posted"), post(2, "Draft"), post(3, "On hold"), post(4, ""), post(5, "reviewed")))
        assertEquals(listOf("Draft" to listOf(4L, 2L), "Reviewed" to listOf(5L), "On hold" to listOf(3L), "Posted" to listOf(1L)), groups.map { g -> g.status to g.posts.map { it.id } })
    }

    @Test fun platformsFromTheSheetAreOffered() =
        assertEquals(listOf("LinkedIn", "Substack", "Twitter", "Threads", "Mastodon"), platformChoices(listOf(post(1, "", "linkedin"), post(2, "", "Mastodon"), post(3, "", ""))))

    @Test fun excerpts() {
        assertEquals("One" to "Two Three", excerpt("One\n\nTwo\nThree"))
        assertEquals("" to "", excerpt(""))
    }

    @Test fun goodLinks() {
        assertEquals("https://example.com/p/1?a=b", parsePostLink(" https://example.com/p/1?a=b\n"))
        assertEquals("https://www.example.com/p", parsePostLink("www.example.com/p"))
        assertEquals("https://example.com/p/1", parsePostLink("Look at this: https://example.com/p/1."))
        assertEquals("https://example.com/Chair_(seat)", parsePostLink("https://example.com/Chair_(seat)"))
    }

    @Test fun badLinks() {
        for (bad in listOf("", "hello", "hello there", "https://", "https://nodots", "me@example.com", "ftp://example.com/x", "1.5", "https://exa mple", "javascript:alert(1)")) {
            assertNull(bad, parsePostLink(bad))
        }
    }
}
