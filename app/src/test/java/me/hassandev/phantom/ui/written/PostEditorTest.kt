package me.hassandev.phantom.ui.written

import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import java.io.File
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import me.hassandev.phantom.data.fake.FakePhantomRepository
import me.hassandev.phantom.data.fake.SampleData
import me.hassandev.phantom.data.model.SheetTab
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = android.app.Application::class)
class PostEditorTest {
    @get:Rule val folder = TemporaryFolder()
    private val file by lazy { File(folder.root, "unsaved.json") }
    private val repo = FakePhantomRepository()
    private suspend fun posts() = repo.posts.first()

    private fun open(id: Long, repository: FakePhantomRepository = repo) = PostEditorViewModel(id, repository, DraftStore(file)).also { settle(); assertTrue(it.ready) }
    private fun settle() = shadowOf(android.os.Looper.getMainLooper()).idle()
    private fun PostEditorViewModel.type(text: String) = field.setTextAndPlaceCursorAtEnd(text)

    /** What a killed process leaves behind is only the file. */
    private fun PostEditorViewModel.leaveApp() = keep()

    @Test fun typedTextOutlivesTheProcess() = runBlocking<Unit> {
        val post = posts().first()
        open(post.id).run { assertEquals(post.text, field.text.toString()); assertFalse(dirty); type("Half a thou"); leaveApp() }
        val again = open(post.id)
        assertEquals("Half a thou", again.field.text.toString())
        assertTrue(again.dirty && again.save())
        assertEquals("Half a thou", posts().first().text)
        assertEquals(emptyMap<Long, UnsavedText>(), DraftStore(file).all.value)
    }

    @Test fun aNewDraftKeepsItsPlatform() = runBlocking<Unit> {
        open(DraftStore.NEW).run { platform = "Threads"; type("Hello"); leaveApp() }
        val again = open(DraftStore.NEW)
        assertEquals("Threads" to "Hello", again.platform to again.field.text.toString())
        assertTrue(again.save())
        // A second tap on Save adds nothing.
        assertFalse(again.save())
        assertEquals(listOf("Hello" to "Threads"), posts().drop(4).map { it.text to it.platform })
        assertEquals("", open(DraftStore.NEW).field.text.toString())
    }

    @Test fun aRotationInTheMiddleOfSavingStillSaves() = runBlocking<Unit> {
        val post = posts().first()
        val editor = open(post.id)
        editor.type("Turned")
        val screen = CoroutineScope(Job() + Dispatchers.Unconfined)
        screen.launch { editor.save() }
        screen.cancel()
        settle()
        assertTrue(editor.saved)
        assertEquals("Turned", posts().first().text)
        assertTrue(DraftStore(file).all.value.isEmpty())
    }

    @Test fun nothingIsKeptAfterDiscardingOrChangingBack() = runBlocking<Unit> {
        val post = posts().first()
        open(post.id).run { type("x"); leaveApp(); type(post.text); leaveApp() }
        assertTrue(DraftStore(file).all.value.isEmpty())
        open(post.id).run { type("y"); leaveApp(); discard(); leaveApp() }
        assertTrue(DraftStore(file).all.value.isEmpty())
        assertEquals(post.text, posts().first().text)
    }

    @Test fun textOfAPostThatLeftTheSheetBecomesANewDraft() = runBlocking<Unit> {
        val post = posts().first()
        open(post.id).run { type("Precious"); leaveApp() }
        val emptied = FakePhantomRepository(SampleData.grids().mapValues { (tab, rows) -> if (tab == SheetTab.Written) rows.take(1) else rows })
        val editor = open(post.id, emptied)
        assertTrue(editor.gone && editor.save())
        assertEquals("Precious" to post.platform, emptied.posts.first().single().let { it.text to it.platform })
    }

    @Test fun aDamagedFileIsIgnored() {
        file.writeText("{not json")
        assertTrue(DraftStore(file).all.value.isEmpty())
    }
}
