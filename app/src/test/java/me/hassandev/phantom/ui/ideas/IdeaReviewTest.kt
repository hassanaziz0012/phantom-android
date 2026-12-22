package me.hassandev.phantom.ui.ideas

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import me.hassandev.phantom.data.AppSettings
import me.hassandev.phantom.data.SettingsStore
import me.hassandev.phantom.data.SheetRepository
import me.hassandev.phantom.data.db.AppDatabase
import me.hassandev.phantom.data.edit.EditQueue
import me.hassandev.phantom.data.fake.SampleSheetsApi
import me.hassandev.phantom.data.model.Col
import me.hassandev.phantom.data.model.IdeaDecision
import me.hassandev.phantom.data.model.SheetTab
import me.hassandev.phantom.sync.SheetSync
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Deciding and undoing over the real repository, queue and sync, with a sheet in memory. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = android.app.Application::class)
class IdeaReviewTest {
    private val context: Context = ApplicationProvider.getApplicationContext()
    private val background = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).allowMainThreadQueries().build()
    private val said = mutableListOf<String>()
    private lateinit var sheet: SampleSheetsApi
    private lateinit var sync: SheetSync
    private lateinit var repo: SheetRepository

    @After fun stop() { background.cancel(); db.close() }

    private val headers = listOf("Idea", "Source", "Source Type", "Confidence Score", "Best Formats", "Decision", "Reason")
    private fun row(text: String, score: String = "5") = listOf(text, "Same - https://example.com/1", "Comments", score, "Short", "", "")

    /** [block] runs on the thread the review lives on, as on the phone. */
    private fun review(vararg rows: List<String>, block: suspend CoroutineScope.(IdeaReview) -> Unit) = runBlocking {
        sheet = SampleSheetsApi(grids = SheetTab.entries.associateWith { if (it == SheetTab.Ideas) listOf(headers) + rows else emptyList() })
        // The sample sheet acts out a conflict on the first lone read of Ideas; harmless here, no row has that text.
        val settings = SettingsStore(context)
        val queue = EditQueue(db)
        sync = SheetSync(sheet, db, settings, queue)
        repo = SheetRepository(db, queue, sync, settings, background) {}
        settings.update { AppSettings(signedIn = true, sheetId = "made-up") }
        sync.sync()
        val scope = CoroutineScope(coroutineContext + SupervisorJob())
        val review = IdeaReview(repo, scope) { said += it }
        until { review.state.loaded }
        block(review)
        scope.cancel()
    }

    private suspend fun until(done: suspend () -> Boolean) = withTimeout(5_000) { while (!done()) delay(5) }
    private suspend fun stored() = repo.ideas.first().map { it.decisionText }
    private fun inSheet() = sheet.tabs.getValue("Ideas").drop(1).map { it[5] }
    private fun IdeaReview.names() = state.deck.map { it.idea }
    private fun IdeaReview.top(decision: IdeaDecision) = decide(state.deck.first().id, decision)

    @Test fun fortyFastDecisionsAllArriveOnce() = review(*Array(40) { row("Idea $it") }) { review ->
        val choices = List(40) { IdeaDecision.entries[it % 3] }
        choices.forEach { assertTrue(review.top(it)) }
        assertTrue(review.state.deck.isEmpty())
        until { stored().none { it.isEmpty() } }
        sync.sync()
        assertEquals(choices.map { it.label }, inSheet())
        assertEquals(40, sheet.writes.size)
    }

    @Test fun theSameCardCantBeDecidedTwice() = review(row("A"), row("B")) { review ->
        val id = review.state.deck.first().id
        assertTrue(review.decide(id, IdeaDecision.Yes))
        assertFalse(review.decide(id, IdeaDecision.Yes))
        assertEquals(listOf("B"), review.names())
        assertEquals(1, review.state.history.size)
    }

    @Test fun undoGoesBackStepByStepBeforeAnythingIsSent() = review(row("A"), row("B"), row("C")) { review ->
        review.top(IdeaDecision.Yes); review.top(IdeaDecision.No)
        assertEquals("B", review.undo()?.idea?.idea)
        assertEquals(listOf("B", "C"), review.names())
        assertEquals("A", review.undo()?.idea?.idea)
        assertEquals(listOf("A", "B", "C"), review.names())
        assertEquals(null, review.undo())
        until { repo.pendingCount.first() == 0 }
        sync.sync()
        assertEquals(listOf("", "", ""), inSheet())
        assertTrue(sheet.writes.isEmpty())
    }

    @Test fun undoAfterTheDecisionWasSent() = review(row("A"), row("B")) { review ->
        review.top(IdeaDecision.Yes)
        until { stored()[0] == "Yes" }
        sync.sync()
        assertEquals(listOf("Yes", ""), inSheet())
        review.undo()
        assertEquals(listOf("A", "B"), review.names())
        until { stored()[0] == "" }
        sync.sync()
        assertEquals(listOf("", ""), inSheet())
        review.top(IdeaDecision.No)
        until { stored()[0] == "No" }
        sync.sync()
        assertEquals(listOf("No", ""), inSheet())
        assertTrue(said.isEmpty() && repo.conflicts.first().isEmpty())
    }

    @Test fun identicalIdeasAreSeparateCards() = review(row("Twin"), row("Twin")) { review ->
        review.top(IdeaDecision.Yes)
        assertEquals(1, review.state.deck.size)
        review.top(IdeaDecision.No)
        until { stored().none { it.isEmpty() } }
        sync.sync()
        assertEquals(listOf("No", "Yes"), inSheet().sorted())
        review.undo()
        until { "No" !in stored() }
        sync.sync()
        assertEquals(listOf("", "Yes"), inSheet().sorted())
    }

    @Test fun undoingIdenticalIdeasClearsBothEvenIfASyncSwappedThem() = review(row("Twin"), row("Twin")) { review ->
        review.top(IdeaDecision.Yes); review.top(IdeaDecision.Yes)
        until { stored() == listOf("Yes", "Yes") }
        sync.sync()
        repeat(2) {
            review.undo()
            until { stored().count { it.isEmpty() } == it + 1 }
            sync.sync()
        }
        assertEquals(listOf("", ""), inSheet())
        assertTrue(said.isEmpty())
    }

    @Test fun undoLeavesAChangeMadeOnThePcAlone() = review(row("A")) { review ->
        review.top(IdeaDecision.Yes)
        until { stored() == listOf("Yes") }
        sync.sync()
        sheet.tabs.getValue("Ideas")[1][5] = "No"
        sync.sync()
        review.undo()
        until { said.isNotEmpty() }
        assertEquals(listOf("No"), inSheet())
        assertEquals(emptyList<String>(), review.names())
        assertEquals("No", review.state.ideas.single().decisionText)
    }

    @Test fun aReasonOutlivesTheUndo() = review(row("A")) { review ->
        val id = review.state.deck.first().id
        review.top(IdeaDecision.Maybe)
        review.setReason(id, " Later ")
        review.undo()
        assertEquals("Later", review.state.deck.single().reason)
        until { repo.ideas.first().single().let { it.reason == "Later" && it.decisionText.isEmpty() } }
        sync.sync()
        assertEquals("Later", sheet.cell(SheetTab.Ideas, Col.REASON) { true })
    }

    @Test fun newArrivalsWaitBehindTheCardInHand() = review(row("Mid", "5"), row("Low", "2")) { review ->
        assertEquals(listOf("Mid", "Low"), review.names())
        sheet.tabs.getValue("Ideas") += row("Top", "9").toMutableList()
        sync.sync()
        until { review.state.deck.size == 3 }
        assertEquals(listOf("Mid", "Low", "Top"), review.names())
    }

    @Test fun leavingTheScreenDoesntLoseTheLastSwipe() = review(row("A")) { review ->
        // The scope ends right after the decision, as when the app is closed.
        val scope = CoroutineScope(coroutineContext + SupervisorJob())
        val other = IdeaReview(repo, scope) {}
        until { other.state.loaded }
        other.top(IdeaDecision.Yes)
        scope.cancel()
        until { stored() == listOf("Yes") }
        until { review.state.deck.isEmpty() }
    }
}
