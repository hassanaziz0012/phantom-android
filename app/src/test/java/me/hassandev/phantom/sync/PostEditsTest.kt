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
import me.hassandev.phantom.data.SettingsStore
import me.hassandev.phantom.data.SheetRepository
import me.hassandev.phantom.data.db.AppDatabase
import me.hassandev.phantom.data.edit.EditQueue
import me.hassandev.phantom.data.fake.SampleSheetsApi
import me.hassandev.phantom.data.model.PostStatus
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** A post is found by its text, which is also what gets edited: every order of saving and sending has to end on the same row. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = android.app.Application::class)
class PostEditsTest {
    private val context: Context = ApplicationProvider.getApplicationContext()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).allowMainThreadQueries().build()
    private val settings = SettingsStore(context)
    private val sheet = SampleSheetsApi()
    private val queue = EditQueue(db)
    private val sync = SheetSync(sheet, db, settings, queue)
    private val repo = SheetRepository(db, queue, sync, settings, scope) {}

    private var id = 0L
    private suspend fun post() = repo.posts.first().first { it.id == id }
    private fun rows() = sheet.tabs.getValue("Written").drop(1)
    private fun sheetPost() = rows().single { it[1] == "Twitter" }.take(4)

    @Before fun start() = runBlocking {
        settings.update { AppSettings(signedIn = true, sheetId = "made-up") }
        sync.sync()
        id = repo.posts.first().first { it.platform == "Twitter" }.id
    }

    @After fun stop() { scope.cancel(); db.close() }

    private suspend fun assertInSheet(vararg cells: String) {
        assertEquals(emptyList<Any>(), repo.conflicts.first())
        assertEquals(0, repo.pendingCount.first())
        assertEquals(cells.toList(), sheetPost())
        assertEquals(4, rows().size)
        assertEquals(cells[0], post().text)
    }

    @Test fun editsBeforeTheFirstIsSent() = runBlocking<Unit> {
        repo.setPostText(post(), "Second")
        repo.setPostText(post(), "Third")
        repo.setPostStatus(post(), PostStatus.Draft)
        repo.setPostLink(post(), "https://example.com/1")
        sync.sync()
        assertInSheet("Third", "Twitter", "Posted", "https://example.com/1")
    }

    @Test fun editsAfterEachIsSent() = runBlocking<Unit> {
        for (text in listOf("Second", "Third", "Fourth")) { repo.setPostText(post(), text); sync.sync() }
        repo.setPostStatus(post(), PostStatus.Draft)
        sync.sync()
        assertInSheet("Fourth", "Twitter", "Draft", "")
    }

    @Test fun editsWhileTheFirstIsBeingSent() = runBlocking<Unit> {
        repo.setPostText(post(), "Second")
        // Saved in the moment between the check and the write.
        var saved = false
        sheet.beforeCall = { if (it == "write" && !saved) { saved = true; runBlocking { repo.setPostText(post(), "Third"); repo.setPostStatus(post(), PostStatus.Draft) } } }
        sync.sync()
        assertInSheet("Third", "Twitter", "Draft", "")
    }

    @Test fun editsWhileOfflineAfterAFailedTry() = runBlocking<Unit> {
        repo.setPostText(post(), "Second")
        sheet.beforeCall = { throw IOException() }
        sync.sync()
        repo.setPostText(post(), "Third")
        repo.setPostStatus(post(), PostStatus.Draft)
        sheet.beforeCall = {}
        sync.sync()
        assertInSheet("Third", "Twitter", "Draft", "")
    }

    @Test fun editsAfterAWriteWhoseAnswerGotLost() = runBlocking<Unit> {
        repo.setPostText(post(), "Second")
        repo.setPostStatus(post(), PostStatus.Draft)
        // The write lands, then the connection drops before the answer.
        sheet.beforeCall = { if (it == "write") { sheetRow()[0] = "Second"; sheetRow()[2] = "Draft"; throw IOException() } }
        sync.sync()
        sheet.beforeCall = {}
        repo.setPostText(post(), "Third")
        sync.sync()
        assertInSheet("Third", "Twitter", "Draft", "")
    }

    private fun sheetRow() = sheet.tabs.getValue("Written").first { it[1] == "Twitter" }

    @Test fun undoingAnEditBeforeItIsSent() = runBlocking<Unit> {
        val first = post().text
        repo.setPostText(post(), "Second")
        repo.setPostText(post(), first)
        sync.sync()
        assertInSheet(first, "Twitter", "Reviewed", "")
        assertEquals(0, sheet.writes.size)
    }

    @Test fun aNewDraftKeepsItsRowThroughEdits() = runBlocking<Unit> {
        repo.addDraft("One", "Threads")
        id = repo.posts.first().first { it.text == "One" }.id
        repo.setPostText(post(), "Two")
        var saved = false
        sheet.beforeCall = { if (it == "append" && !saved) { saved = true; runBlocking { repo.setPostText(post(), "Three"); repo.setPostStatus(post(), PostStatus.Reviewed) } } }
        sync.sync()
        repo.setPostText(post(), "Four")
        sync.sync()
        assertEquals(emptyList<Any>(), repo.conflicts.first())
        assertEquals(listOf("Four", "Threads", "Reviewed"), rows().last().take(3))
        assertEquals(5, rows().size)
        assertEquals("Four", post().text)
    }

    @Test fun textChangedInTheSheetIsNeverOverwritten() = runBlocking<Unit> {
        repo.setPostText(post(), "Mine")
        sheetRow()[0] = "Theirs"
        sync.sync()
        assertEquals("Theirs", sheetPost()[0])
        assertTrue(repo.conflicts.first().single().let { it.reason == ConflictReason.RowGone && it.changes.single().mine == "Mine" })
    }
}
