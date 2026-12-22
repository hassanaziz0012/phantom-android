package me.hassandev.phantom.ui.ideas

import androidx.compose.ui.geometry.Offset
import me.hassandev.phantom.data.model.Idea
import me.hassandev.phantom.data.model.IdeaDecision
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

private var nextId = 1L
private fun idea(text: String, source: String = "", type: String = "", score: String = "", formats: List<String> = emptyList(), decision: String = "") =
    Idea(nextId++, text, source, type, score, formats, decision, "")

class IdeaLogicTest {
    @Test fun sourceSplitsAtTheLastLink() {
        fun of(source: String) = IdeaSource.of(idea("x", source))
        assertEquals(IdeaSource("Nice one", "https://example.com/v"), of("Nice one - https://example.com/v"))
        assertEquals(IdeaSource("", "https://example.com/v"), of("https://example.com/v"))
        assertEquals(IdeaSource("Just words - no link", null), of("Just words - no link"))
        assertEquals(IdeaSource("Part 2 - please\nsee https://a.example/x", "https://b.example/y"), of("Part 2 - please\nsee https://a.example/x - https://b.example/y"))
        assertEquals(true, of("Hi - https://www.youtube.com/watch?v=sampleVid01").isYouTube)
        assertEquals(false, of("Hi - https://example.com/youtube.com/").isYouTube)
    }

    @Test fun sharedTextLosesItsOnlyLinkToTheSource() {
        assertEquals(SharedIdea("A good talk", "https://example.com/t"), SharedIdea.of("A good talk - https://example.com/t"))
        assertEquals(SharedIdea("", "https://example.com/t"), SharedIdea.of("https://example.com/t"))
        assertEquals(SharedIdea("Title\nMore", "https://example.com/t"), SharedIdea.of("Title\nMore https://example.com/t"))
        val two = "https://example.com/1 or https://example.com/2"
        assertEquals(SharedIdea(two, ""), SharedIdea.of(two))
    }

    @Test fun listFiltersAndSorts() {
        val low = idea("low", type = "Reddit", score = "3", formats = listOf("Short"))
        val none = idea("none", type = "reddit", formats = listOf("Short", "Post"))
        val high = idea("high", type = "Comments", score = "8.5", formats = listOf("Post"))
        val yes = idea("yes", score = "9", decision = "yes")
        val old = idea("old", decision = "No").copy(archived = true)
        fun ListQuery.names() = apply(listOf(low, none, high, yes), listOf(old)).map { it.idea }
        assertEquals(listOf("high", "low", "none"), ListQuery().names())
        assertEquals(listOf("low", "none", "high"), ListQuery(sort = IdeaSort.Sheet).names())
        assertEquals(listOf("low", "none"), ListQuery(sourceType = "Reddit").names())
        assertEquals(listOf("none"), ListQuery(sourceType = "Reddit", format = "Post").names())
        assertEquals(listOf("yes"), ListQuery(ListFilter.Yes).names())
        assertEquals(listOf("old"), ListQuery(ListFilter.Archive).names())
        assertEquals(listOf("Short", "Post"), formatsIn(listOf(low, none, high)))
    }

    private val rules = SwipeRules(side = 100f, up = 100f, flingSpeed = 500f, flingTravel = 20f)
    private val still = Offset.Zero

    @Test fun lettingGoFarEnoughDecides() {
        assertEquals(IdeaDecision.Yes, rules.release(Offset(100f, 20f), still))
        assertEquals(IdeaDecision.No, rules.release(Offset(-140f, -90f), still))
        assertEquals(IdeaDecision.Maybe, rules.release(Offset(40f, -120f), still))
        assertNull(rules.release(Offset(99f, 0f), still))
        assertNull(rules.release(Offset(0f, 300f), still))
    }

    @Test fun flicksDecideOnlyTheWayTheCardWent() {
        assertEquals(IdeaDecision.Yes, rules.release(Offset(30f, 0f), Offset(900f, 0f)))
        assertNull(rules.release(Offset(10f, 0f), Offset(900f, 0f)))
        assertNull("flicked back", rules.release(Offset(150f, 0f), Offset(-900f, 0f)))
        assertNull(rules.release(Offset(0f, -30f), Offset(0f, -900f), flicks = false))
    }
}
