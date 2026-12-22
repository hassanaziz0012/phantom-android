package me.hassandev.phantom.ui

import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import me.hassandev.phantom.data.fake.FakePhantomRepository
import me.hassandev.phantom.ui.home.Review
import me.hassandev.phantom.ui.home.doneText
import me.hassandev.phantom.ui.home.homeState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class HomeStateTest {
    @Test fun countsWhatWaitsClosestToPublishingFirst() = runBlocking {
        val repo = FakePhantomRepository()
        val state = homeState(repo.ideas.first(), repo.clips.first(), repo.posts.first())
        assertEquals(listOf(Review.Shorts to 2, Review.Drafts to 2, Review.Clips to 4, Review.Ideas to 7), state.waiting.map { it.review to it.count })
        assertEquals("One Roll, One Week", state.waiting[0].next)
        // Markdown is gone from the preview.
        assertEquals("I waited six years to fix a chair.", state.waiting[1].next)
        assertEquals(emptyList<Review>(), state.done)
    }

    @Test fun finishedOnesStepBack() = runBlocking {
        val repo = FakePhantomRepository()
        val state = homeState(emptyList(), repo.clips.first(), emptyList())
        assertEquals(listOf(Review.Shorts, Review.Clips), state.waiting.map { it.review })
        assertEquals(listOf(Review.Drafts, Review.Ideas), state.done)
    }

    @Test fun doneLine() {
        assertNull(doneText(emptyList()))
        assertEquals("Ideas are done", doneText(listOf(Review.Ideas)))
        assertEquals("Shorts, drafts and ideas are done", doneText(listOf(Review.Shorts, Review.Drafts, Review.Ideas)))
    }
}
