package me.hassandev.phantom.sync

import android.Manifest
import android.app.Application
import android.app.Notification
import android.app.NotificationManager
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import me.hassandev.phantom.MainActivity
import me.hassandev.phantom.data.AppSettings
import me.hassandev.phantom.data.SettingsStore
import me.hassandev.phantom.data.SheetRepository
import me.hassandev.phantom.data.db.AppDatabase
import me.hassandev.phantom.data.edit.EditQueue
import me.hassandev.phantom.data.fake.SampleSheetsApi
import me.hassandev.phantom.data.model.IdeaDecision
import me.hassandev.phantom.data.model.ShortReview
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/** What a background sync tells the user about, from the sheet to the notification. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class NewItemsTest {
    private val app: Application = ApplicationProvider.getApplicationContext()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val db = Room.inMemoryDatabaseBuilder(app, AppDatabase::class.java).allowMainThreadQueries().build()
    private val settings = SettingsStore(app)
    private val sheet = SampleSheetsApi()
    private val queue = EditQueue(db)
    private val sync = SheetSync(sheet, db, settings, queue)
    private val repo = SheetRepository(db, queue, sync, settings, scope) {}
    private var open = false
    private val news = NewItems(app, settings, repo) { open }
    private val manager = app.getSystemService(NotificationManager::class.java)

    private val ideas get() = sheet.tabs.getValue("Ideas")
    private val shorts get() = sheet.tabs.getValue("Short Videos")
    private fun shown(kind: NewItemKind): Notification? = manager.activeNotifications.firstOrNull { it.id == kind.notificationId }?.notification
    private fun title(kind: NewItemKind) = shown(kind)?.extras?.getString(Notification.EXTRA_TITLE)
    private fun text(kind: NewItemKind) = shown(kind)?.extras?.getString(Notification.EXTRA_TEXT)
    private fun addIdea(text: String, type: String = "YouTube comment", decision: String = "") { ideas.add(1, mutableListOf(text, "s", type, "80", "Short", decision, "")) }
    private suspend fun background() = news.afterSync(sync.sync())

    @Before fun start() = runBlocking {
        shadowOf(app).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)
        news.createChannels()
        settings.update { AppSettings(signedIn = true, sheetId = "made-up", notifyNew = true) }
    }

    @After fun stop() { scope.cancel(); db.close() }

    @Test fun theFirstSyncIsSilent() = runBlocking<Unit> {
        background()
        assertEquals(0, manager.activeNotifications.size)
        background()
        assertEquals(0, manager.activeNotifications.size)
    }

    @Test fun oneNotificationPerKind() = runBlocking<Unit> {
        background()
        addIdea("One"); addIdea("Two")
        shorts.first { it[1] == "c01" && it[7] == "Candidate" }[7] = "Rendered"
        background()
        assertEquals("2 new ideas to review", title(NewItemKind.Ideas))
        assertEquals("New Short to approve", title(NewItemKind.Shorts))
        assertEquals("Moss Eats Keyboards", text(NewItemKind.Shorts))
        assertEquals("Shorts", shadowOf(shown(NewItemKind.Shorts)!!.contentIntent).savedIntent.getStringExtra(MainActivity.OPEN))
    }

    @Test fun anUnseenNotificationKeepsItsItems() = runBlocking<Unit> {
        background()
        addIdea("One"); addIdea("Two")
        background()
        repo.decideIdea(repo.ideas.first().first { it.idea == "One" }, IdeaDecision.No)
        addIdea("Three")
        background()
        assertEquals("2 new ideas to review", title(NewItemKind.Ideas))
    }

    @Test fun newIdeasCountAfterTheTabWasEmptied() = runBlocking<Unit> {
        background()
        ideas.subList(1, ideas.size).clear()
        background()
        addIdea("Fresh")
        background()
        assertEquals("Fresh", text(NewItemKind.Ideas))
    }

    @Test fun nothingAboutTheUsersOwnOrDecidedIdeas() = runBlocking<Unit> {
        background()
        repo.addIdea("Added on the phone")
        addIdea("Added on the PC", type = "Own idea")
        addIdea("Already decided", decision = "Yes")
        background()
        assertNull(shown(NewItemKind.Ideas))
    }

    @Test fun nothingAboutTheUsersOwnReviews() = runBlocking<Unit> {
        background()
        repo.reviewShort(repo.clips.first().first { it.needsApproval }, ShortReview.Approve)
        background()
        assertNull(shown(NewItemKind.Shorts))
    }

    @Test fun silentWhileOpenOrSwitchedOff() = runBlocking<Unit> {
        background()
        addIdea("One")
        open = true
        background()
        open = false
        settings.update { it.copy(notifyNew = false) }
        addIdea("Two")
        background()
        settings.update { it.copy(notifyNew = true) }
        background()
        assertEquals(0, manager.activeNotifications.size)
    }
}
