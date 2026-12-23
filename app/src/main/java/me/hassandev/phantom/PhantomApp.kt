package me.hassandev.phantom

import android.app.Application
import android.content.Context
import java.io.File
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.launch
import me.hassandev.phantom.auth.GoogleAuth
import me.hassandev.phantom.data.AppSettings
import me.hassandev.phantom.data.PhantomRepository
import me.hassandev.phantom.data.SettingsStore
import me.hassandev.phantom.data.SheetRepository
import me.hassandev.phantom.data.db.AppDatabase
import me.hassandev.phantom.data.edit.EditQueue
import me.hassandev.phantom.data.fake.SampleSheetsApi
import me.hassandev.phantom.data.sheet.CellWrite
import me.hassandev.phantom.data.sheet.HttpSheetsApi
import me.hassandev.phantom.data.sheet.SheetsApi
import me.hassandev.phantom.sync.NewItems
import me.hassandev.phantom.sync.SendEditsWorker
import me.hassandev.phantom.sync.SheetSync
import me.hassandev.phantom.sync.SyncWorker
import me.hassandev.phantom.ui.components.Toaster
import me.hassandev.phantom.ui.shorts.video.ShortVideos
import me.hassandev.phantom.ui.written.DraftStore
import me.hassandev.phantom.update.UpdateWorker
import me.hassandev.phantom.update.Updater

/** Open for the screenshot test, which prepares WorkManager first. */
open class PhantomApp : Application() {
    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        Updater.createChannel(this)
        container = AppContainer(this)
        container.newItems.createChannels()
        SyncWorker.schedule(this)
        // A debug build has another package name, so it can't install the releases.
        if (!BuildConfig.DEBUG) UpdateWorker.schedule(this)
    }
}

/** The app's objects, made once and reached through `context.container`. */
class AppContainer(private val app: Application) {
    val scope = MainScope()
    val settings = SettingsStore(app)
    val toaster = Toaster()
    val updater = Updater(app, scope, toaster, settings)

    /** Also the token source for Drive downloads. */
    val auth = GoogleAuth(app, settings)
    private val google = HttpSheetsApi(auth)
    val shortVideos = ShortVideos(app, auth, scope, isSample = { BuildConfig.DEBUG && settings.get().sampleData })
    val sheets: SheetsApi = if (BuildConfig.DEBUG) DebugSheetsApi(google, settings) else google

    private val db = AppDatabase.create(app)
    private val queue = EditQueue(db)
    val sheetSync = SheetSync(sheets, db, settings, queue)
    val repository: PhantomRepository =
        SheetRepository(db, queue, sheetSync, settings, scope, scheduleSend = { SendEditsWorker.schedule(app) })
    /** Post text typed but not saved yet. */
    val drafts by lazy { DraftStore(File(app.filesDir, "unsaved-posts.json")) }

    /** Whether the app is on screen. */
    @Volatile private var isOpen = false
    val newItems = NewItems(app, settings, repository, appIsOpen = { isOpen })

    /** Forgets the account, the sheet and everything stored from it, including unsent edits. */
    suspend fun signOut() {
        auth.signOut()
        shortVideos.clear()
        forgetSheet { it.copy(signedIn = false, account = null, sheetId = null, sheetTitle = null, sampleData = false) }
    }

    /** Forgets the sheet and everything stored from it, then applies [change] to the settings. */
    suspend fun forgetSheet(change: (AppSettings) -> AppSettings) {
        drafts.clear()
        sheetSync.reset(change)
    }

    fun onForeground() {
        isOpen = true
        newItems.clear()
        scope.launch { if (settings.get().isSetUp) repository.refresh() }
        if (!BuildConfig.DEBUG) updater.checkOnOpen()
    }

    fun onBackground() { isOpen = false }
}

/** Debug builds can use a made-up sheet (Setup > Use sample data); real use goes to Google. */
private class DebugSheetsApi(private val google: SheetsApi, private val settings: SettingsStore) : SheetsApi {
    private val sample = SampleSheetsApi(latencyMs = 400)
    private suspend fun api() = if (settings.get().sampleData) sample else google

    override suspend fun info(sheetId: String) = api().info(sheetId)
    override suspend fun read(sheetId: String, tabs: List<String>) = api().read(sheetId, tabs)
    override suspend fun write(sheetId: String, cells: List<CellWrite>) = api().write(sheetId, cells)
    override suspend fun append(sheetId: String, tab: String, values: List<String>) = api().append(sheetId, tab, values)
}

val Context.container: AppContainer get() = (applicationContext as PhantomApp).container
