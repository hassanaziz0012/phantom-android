package me.hassandev.phantom.sync

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import java.io.IOException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import me.hassandev.phantom.data.AppSettings
import me.hassandev.phantom.data.ConflictReason
import me.hassandev.phantom.data.OWN_IDEA
import me.hassandev.phantom.data.SettingsStore
import me.hassandev.phantom.data.SheetRepository
import me.hassandev.phantom.data.db.AppDatabase
import me.hassandev.phantom.data.edit.EditQueue
import me.hassandev.phantom.data.fake.SampleData
import me.hassandev.phantom.data.fake.SampleSheetsApi
import me.hassandev.phantom.data.model.Col
import me.hassandev.phantom.data.model.IdeaDecision
import me.hassandev.phantom.data.model.PostStatus
import me.hassandev.phantom.data.model.SheetTab
import me.hassandev.phantom.data.model.ShortReview
import me.hassandev.phantom.data.sheet.AuthRequiredException
import me.hassandev.phantom.data.sheet.SheetsHttpException
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** The repository, queue, cache and sync together, over an in-memory database and sheet. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = android.app.Application::class)
class SheetSyncTest {
    private val context: Context = ApplicationProvider.getApplicationContext()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).allowMainThreadQueries().build()
    private val settings = SettingsStore(context)
    private val sheet = SampleSheetsApi()
    private var scheduled = 0
    private val queue = EditQueue(db)
    private val sync = SheetSync(sheet, db, settings, queue)
    private val repo = SheetRepository(db, queue, sync, settings, scope) { scheduled++ }

    private val chair = "A beginner's guide to repairing a wooden chair"
    private suspend fun idea(text: String) = repo.ideas.first().first { it.idea == text }
    private fun decision(text: String) = sheet.cell(SheetTab.Ideas, Col.DECISION) { it[Col.IDEA] == text }
    private suspend fun pending() = repo.pendingCount.first()

    @Before fun start() = runBlocking {
        settings.update { AppSettings(signedIn = true, sheetId = "made-up") }
        assertEquals(SyncReport(SyncResult.Ok), sync.sync())
    }

    @After fun stop() { scope.cancel(); db.close() }

    @Test fun anEditShowsAtOnceAndReachesTheSheetWhenSent() = runBlocking<Unit> {
        repo.decideIdea(idea(chair), IdeaDecision.Yes, "Asked for a lot")
        assertEquals(1, scheduled)
        assertEquals("", decision(chair))
        idea(chair).let { assertTrue(it.pending && it.decision == IdeaDecision.Yes && it.reason == "Asked for a lot") }
        assertEquals(SyncResult.Ok, sync.sendEdits())
        assertEquals("Yes", decision(chair))
        assertEquals(0, pending())
        assertTrue(!idea(chair).pending && idea(chair).decision == IdeaDecision.Yes)
    }

    @Test fun undoingBeforeItIsSentSendsNothing() = runBlocking<Unit> {
        repo.decideIdea(idea(chair), IdeaDecision.Yes)
        repo.decideIdea(idea(chair), null)
        assertEquals(0, pending())
        sync.sendEdits()
        assertEquals(0, sheet.writes.size)
    }

    @Test fun undoingAfterItIsSentWritesTheOldValue() = runBlocking<Unit> {
        repo.decideIdea(idea(chair), IdeaDecision.No)
        sync.sendEdits()
        repo.decideIdea(idea(chair), null)
        sync.sendEdits()
        assertEquals("", decision(chair))
    }

    @Test fun rowsThatMovedAreFoundAgain() = runBlocking<Unit> {
        repo.decideIdea(idea(chair), IdeaDecision.Maybe)
        sheet.tabs.getValue("Ideas").add(1, mutableListOf("Someone added this", "s"))
        sync.sendEdits()
        assertEquals("Maybe", decision(chair))
        assertEquals("", decision("Someone added this").orEmpty())
    }

    @Test fun aClashIsNotOverwrittenUntilTheUserSaysSo() = runBlocking<Unit> {
        val text = SampleData.CONFLICT_IDEA
        repo.decideIdea(idea(text), IdeaDecision.Yes)
        sync.sendEdits()
        assertEquals("No", decision(text))
        assertEquals(IdeaDecision.No, idea(text).decision)
        val conflict = repo.conflicts.first().single()
        assertEquals(ConflictReason.Changed, conflict.reason)
        assertEquals("Yes" to "No", conflict.changes.single().let { it.mine to it.current })
        repo.resolveConflict(conflict, keepMine = true)
        sync.sendEdits()
        assertEquals("Yes", decision(text))
        assertTrue(repo.conflicts.first().isEmpty())
    }

    @Test fun decidingAgainReplacesTheClash() = runBlocking<Unit> {
        val text = SampleData.CONFLICT_IDEA
        repo.decideIdea(idea(text), IdeaDecision.Yes)
        sync.sendEdits()
        repo.decideIdea(idea(text), IdeaDecision.Maybe)
        assertTrue(repo.conflicts.first().isEmpty())
        sync.sendEdits()
        assertEquals("Maybe", decision(text))
    }

    @Test fun anArchivedRowIsReportedNotRecreated() = runBlocking<Unit> {
        repo.decideIdea(idea(chair), IdeaDecision.Yes)
        sheet.tabs.getValue("Ideas").removeIf { it[0] == chair }
        sync.sync()
        val conflict = repo.conflicts.first().single()
        assertEquals(ConflictReason.RowGone, conflict.reason)
        assertNull(conflict.changes.single().current)
        repo.resolveConflict(conflict, keepMine = true)
        assertEquals(0, pending() + repo.conflicts.first().size)
    }

    @Test fun offlineEditsWaitInOrder() = runBlocking<Unit> {
        val basil = "Testing five ways to keep herbs alive indoors"
        repo.decideIdea(idea(chair), IdeaDecision.Yes)
        repo.decideIdea(idea(basil), IdeaDecision.No)
        sheet.beforeCall = { throw IOException("offline") }
        assertEquals(SyncResult.Retry, sync.sendEdits())
        assertEquals(2, pending())
        assertTrue(repo.syncStatus.first { it.error != null }.error!!.startsWith("Couldn't reach Google"))
        sheet.beforeCall = {}
        sync.sendEdits()
        assertEquals(listOf("Yes", "No"), sheet.writes.map { it.value })
    }

    @Test fun aWriteWhoseAnswerGotLostIsNotSentTwice() = runBlocking<Unit> {
        repo.addIdea("Paint a kite")
        // The row lands, then the connection drops before the answer.
        var appended = false
        sheet.beforeCall = { if (it == "append" && !appended) { appended = true; sheet.tabs.getValue("Ideas") += mutableListOf("Paint a kite", "", OWN_IDEA); throw IOException() } }
        assertEquals(SyncResult.Retry, sync.sendEdits())
        assertEquals(SyncResult.Ok, sync.sync().result)
        assertEquals(1, sheet.tabs.getValue("Ideas").count { it[0] == "Paint a kite" })
        assertEquals(1, repo.ideas.first().count { it.idea == "Paint a kite" })
    }

    @Test fun signInProblemsKeepTheQueue() = runBlocking<Unit> {
        repo.decideIdea(idea(chair), IdeaDecision.Yes)
        sheet.beforeCall = { throw AuthRequiredException() }
        assertEquals(SyncResult.Blocked, sync.sendEdits())
        assertTrue(repo.syncStatus.first { it.needsSignIn }.needsSignIn)
        assertEquals(1, pending())
    }

    @Test fun aRefusedEditDoesntBlockTheOthers() = runBlocking<Unit> {
        val pan = "One pan breakfast for people who hate mornings"
        repo.decideIdea(idea(chair), IdeaDecision.Yes)
        repo.decideIdea(idea(pan), IdeaDecision.Yes)
        var first = true
        sheet.beforeCall = { if (it == "write" && first) { first = false; throw SheetsHttpException(400, "Protected cell") } }
        sync.sendEdits()
        assertEquals("Yes", decision(pan))
        assertEquals("Protected cell", repo.conflicts.first().single().message)
    }

    @Test fun aNewIdeaCanBeEditedBeforeAndAfterItIsSent() = runBlocking<Unit> {
        repo.addIdea("Paint a kite", formats = listOf("Short"))
        val waiting = idea("Paint a kite")
        assertTrue(waiting.pending && waiting.sourceType == OWN_IDEA)
        repo.decideIdea(waiting, IdeaDecision.Yes)
        assertEquals(1, pending())
        sync.sendEdits()
        assertEquals("Yes", decision("Paint a kite"))
        assertEquals(waiting.id, idea("Paint a kite").id)
        repo.decideIdea(idea("Paint a kite"), IdeaDecision.No)
        sync.sync()
        assertEquals("No", decision("Paint a kite"))
        assertEquals(waiting.id, idea("Paint a kite").id)
    }

    @Test fun aPostKeepsItsIdentityWhenItsTextChanges() = runBlocking<Unit> {
        val post = repo.posts.first().first { it.platform == "Twitter" }
        repo.setPostText(post, "=Moss everywhere")
        sync.sendEdits()
        val edited = repo.posts.first().first { it.id == post.id }
        assertEquals("=Moss everywhere", edited.text)
        repo.setPostText(edited, "Moss, again")
        // A stale screen still shows the first edit; its status change must land on the same row.
        repo.setPostStatus(edited, PostStatus.Draft)
        sync.sync()
        val after = repo.posts.first().first { it.id == post.id }
        assertEquals("Moss, again" to "Draft", after.text to after.status)
        assertTrue(repo.conflicts.first().isEmpty())
    }

    @Test fun savingALinkMarksThePostPosted() = runBlocking<Unit> {
        repo.setPostLink(repo.posts.first().first { it.platform == "Twitter" }, "https://example.com/p/1")
        sync.sendEdits()
        assertEquals("Posted", sheet.cell(SheetTab.Written, Col.STATUS) { it[Col.URL] == "https://example.com/p/1" })
    }

    @Test fun newDrafts() = runBlocking<Unit> {
        repo.addDraft("Hello\nthere", "LinkedIn")
        sync.sync()
        assertEquals("Draft", sheet.cell(SheetTab.Written, Col.STATUS) { it[Col.POST] == "Hello\nthere" && it[Col.PLATFORM] == "LinkedIn" })
    }

    @Test fun shortsPastReviewAreLeftAlone() = runBlocking<Unit> {
        val clips = repo.clips.first()
        assertThrows(IllegalArgumentException::class.java) { runBlocking { repo.reviewShort(clips.first { it.status == "Scheduled" }, ShortReview.Reject) } }
        val clip = clips.first { it.needsApproval }
        repo.reviewShort(clip, ShortReview.Approve)
        sheet.tabs.getValue("Short Videos").first { it[0] == clip.project && it[1] == clip.clipId }[7] = "Posted"
        sync.sendEdits()
        assertEquals(ConflictReason.NotAllowed, repo.conflicts.first().single().reason)
        assertEquals("Posted", sheet.cell(SheetTab.Shorts, Col.STATUS) { it[Col.PROJECT] == clip.project && it[Col.CLIP_ID] == clip.clipId })
    }

    @Test fun syncReportsNewRowsAndKeepsIds() = runBlocking<Unit> {
        val before = idea(chair).id
        sheet.tabs.getValue("Ideas").add(1, mutableListOf("Fresh", "s"))
        val report = sync.sync()
        assertEquals(listOf(idea("Fresh").id), report.added[SheetTab.Ideas])
        assertEquals(before, idea(chair).id)
    }

    @Test fun aRenamedDecisionColumnDoesntMakeEverythingUndecided() = runBlocking<Unit> {
        val before = repo.ideas.first()
        sheet.tabs.getValue("Ideas")[0].let { it[it.indexOf(Col.DECISION)] = "Verdict" }
        sync.sync()
        assertEquals(before, repo.ideas.first())
        assertTrue("Decision" in repo.syncStatus.first { it.tabProblems.isNotEmpty() }.tabProblems.getValue(SheetTab.Ideas))
    }

    @Test fun undoingAWriteWhoseAnswerGotLostStillReachesTheSheet() = runBlocking<Unit> {
        repo.decideIdea(idea(chair), IdeaDecision.Yes)
        // It lands, then the connection drops before the answer, and the next try can't even read.
        sheet.beforeCall = { if (it == "write") { val t = sheet.tabs.getValue("Ideas"); val row = t.first { r -> r[0] == chair }; val c = t[0].indexOf(Col.DECISION); while (row.size <= c) row += ""; row[c] = "Yes"; throw IOException() } }
        sync.sendEdits()
        sheet.beforeCall = { throw IOException() }
        sync.sendEdits()
        repo.decideIdea(idea(chair), null)
        sheet.beforeCall = {}
        sync.sync()
        assertEquals("", decision(chair))
        assertEquals(0, repo.conflicts.first().size + pending())
    }

    @Test fun aViewOnlySheetStillRefreshes() = runBlocking<Unit> {
        repo.decideIdea(idea(chair), IdeaDecision.Yes)
        sheet.tabs.getValue("Ideas").add(1, mutableListOf("Fresh", "s"))
        sheet.beforeCall = { if (it == "write") throw SheetsHttpException(403, "View only") }
        assertEquals(SyncResult.Blocked, sync.sync().result)
        idea("Fresh")
        assertEquals("View only", repo.syncStatus.first { it.error != null }.error)
        assertEquals(1, pending())
    }

    @Test fun anUnexpectedErrorDoesntCrashOrLoseEdits() = runBlocking<Unit> {
        repo.decideIdea(idea(chair), IdeaDecision.Yes)
        sheet.beforeCall = { error("bug") }
        repo.refresh()
        assertTrue(repo.syncStatus.first { it.error != null }.error!!.startsWith("Something went wrong"))
        assertEquals(1, pending())
    }

    @Test fun closingAScreenRightAfterATapKeepsTheEdit() = runBlocking<Unit> {
        val target = idea(chair)
        val screen = CoroutineScope(Job() + Dispatchers.Unconfined)
        screen.launch { repo.decideIdea(target, IdeaDecision.Yes) }
        screen.cancel()
        assertEquals(1, withTimeout(5_000) { repo.pendingCount.first { it > 0 } })
    }

    @Test fun aMissingTabKeepsItsOldCopy() = runBlocking<Unit> {
        sheet.tabs.remove("Written")
        sync.sync()
        assertEquals(4, repo.posts.first().size)
        assertEquals(setOf(SheetTab.Written), repo.syncStatus.first { it.tabProblems.isNotEmpty() }.tabProblems.keys)
    }

    @Test fun editsSurviveTheAppBeingKilledMidSend() = runBlocking<Unit> {
        repo.decideIdea(idea(chair), IdeaDecision.Yes)
        queue.takeNext()
        // A new process: same database, new objects.
        SheetSync(sheet, db, settings, EditQueue(db)).sendEdits()
        assertEquals("Yes", decision(chair))
    }
}
