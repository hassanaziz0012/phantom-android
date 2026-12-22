package me.hassandev.phantom.sync

import android.util.Log
import java.io.IOException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import me.hassandev.phantom.data.AppSettings
import me.hassandev.phantom.data.ConflictReason
import me.hassandev.phantom.data.SettingsStore
import me.hassandev.phantom.data.SyncStatus
import me.hassandev.phantom.data.db.AppDatabase
import me.hassandev.phantom.data.db.EditEntity
import me.hassandev.phantom.data.db.RowEntity
import me.hassandev.phantom.data.edit.EditPlan
import me.hassandev.phantom.data.edit.EditQueue
import me.hassandev.phantom.data.edit.planAppend
import me.hassandev.phantom.data.edit.planEdit
import me.hassandev.phantom.data.model.Col
import me.hassandev.phantom.data.model.SheetTab
import me.hassandev.phantom.data.model.ShortStatus
import me.hassandev.phantom.data.model.byLabel
import me.hassandev.phantom.data.sheet.AuthRequiredException
import me.hassandev.phantom.data.sheet.Cells
import me.hassandev.phantom.data.sheet.SheetFormatException
import me.hassandev.phantom.data.sheet.SheetTable
import me.hassandev.phantom.data.sheet.SheetsApi
import me.hassandev.phantom.data.sheet.SheetsHttpException
import me.hassandev.phantom.data.sheet.keyFor
import me.hassandev.phantom.data.sheet.normalised

enum class SyncResult {
    Ok,
    /** Offline, rate limited or a Google hiccup: try again later. */
    Retry,
    /** Trying again won't help until the user signs in or fixes the sheet. */
    Blocked,
}

/**
 * What a sync did, compared with the one before (so both lists are empty on the first). [added] has the
 * ids of new rows. [rendered] has the Shorts, in new or known rows, whose status became Rendered.
 */
data class SyncReport(val result: SyncResult, val added: Map<SheetTab, List<Long>> = emptyMap(), val rendered: List<Long> = emptyList())

/**
 * The only code that reads or writes the sheet. One thing happens at a time: a read can't overwrite
 * the result of a write that finished after it started.
 */
class SheetSync(
    private val api: SheetsApi,
    private val db: AppDatabase,
    private val settings: SettingsStore,
    private val queue: EditQueue,
    private val now: () -> Long = System::currentTimeMillis,
) {
    private val mutex = Mutex()
    private val _status = MutableStateFlow(SyncStatus())
    val status: StateFlow<SyncStatus> = _status.asStateFlow()

    /** Sends the waiting edits, then reads every tab. */
    suspend fun sync(): SyncReport = run { id ->
        // Edits Google won't take (a view-only sheet, say) mustn't leave the phone with an old copy as well.
        val refused = try {
            sendAll(id)
            null
        } catch (e: SheetsHttpException) {
            if (e.isTemporary) throw e
            e
        }
        readAll(id).also { if (refused != null) throw refused }
    }

    /** Only sends the waiting edits. */
    suspend fun sendEdits(): SyncResult = run { id ->
        sendAll(id)
        SyncReport(SyncResult.Ok)
    }.result

    /** Forgets the phone's copy and every unsent edit, then applies [change] to the settings. For another sheet or account. */
    suspend fun reset(change: (AppSettings) -> AppSettings) = mutex.withLock {
        db.transaction {
            db.edits().clearAll()
            db.rows().clearAll()
        }
        settings.update { change(it).copy(lastSyncAt = null) }
        _status.value = SyncStatus()
    }

    private suspend fun run(block: suspend (sheetId: String) -> SyncReport): SyncReport = mutex.withLock {
        val s = settings.get()
        val sheetId = (if (s.sampleData) "sample" else s.sheetId.takeIf { s.signedIn }) ?: return@withLock SyncReport(SyncResult.Blocked)
        _status.update { it.copy(syncing = true) }
        try {
            block(sheetId).also { finish(null) }
        } catch (e: CancellationException) {
            _status.update { it.copy(syncing = false) }
            throw e
        } catch (e: AuthRequiredException) {
            finish(e.message, needsSignIn = true)
            SyncReport(SyncResult.Blocked)
        } catch (e: SheetsHttpException) {
            finish(e.message)
            SyncReport(if (e.isTemporary) SyncResult.Retry else SyncResult.Blocked)
        } catch (_: IOException) {
            finish("Couldn't reach Google. Showing the saved copy.")
            SyncReport(SyncResult.Retry)
        } catch (e: Exception) {
            // Runs each time the app opens: a crash here would lock the user out of their unsent edits.
            Log.e("SheetSync", "Sync failed: ${e.javaClass.name}")
            finish("Something went wrong while syncing. Showing the saved copy.")
            SyncReport(SyncResult.Blocked)
        }
    }

    private fun finish(error: String?, needsSignIn: Boolean = false) =
        _status.update { it.copy(syncing = false, error = error, needsSignIn = needsSignIn) }

    private suspend fun sendAll(sheetId: String) {
        while (true) {
            val taken = queue.takeNext() ?: return
            val edit = taken.edit
            try {
                send(sheetId, edit, taken.retried)
            } catch (e: SheetsHttpException) {
                // 400 is about this edit alone; anything else stops the queue with the edit still in it.
                if (e.code != 400) throw e
                queue.conflicted(edit, EditPlan.Conflict(ConflictReason.Refused, message = e.message))
            } catch (e: SheetFormatException) {
                queue.conflicted(edit, EditPlan.Conflict(ConflictReason.Refused, message = e.message))
            }
        }
    }

    /** Re-reads the tab, finds the row by key and checks it before writing. Row numbers never outlive this function. */
    private suspend fun send(sheetId: String, edit: EditEntity, retried: Boolean) {
        val table = SheetTable.parse(edit.tab, api.read(sheetId, listOf(edit.tab.title)).getValue(edit.tab.title))
        if (edit.isNewRow) {
            planAppend(table, edit.changes.associate { it.column to it.new })?.let { api.append(sheetId, edit.tab.title, it) }
            queue.sent(edit)
            return
        }
        when (val plan = planEdit(table, edit.key, edit.prefer, edit.changes, retried)) {
            is EditPlan.Write -> {
                api.write(sheetId, plan.cells)
                queue.sent(edit)
            }
            EditPlan.AlreadyDone -> queue.sent(edit)
            is EditPlan.Conflict -> queue.conflicted(edit, plan)
        }
    }

    private suspend fun readAll(sheetId: String): SyncReport {
        // Not "the tab was empty": an Ideas tab the user has just cleared is where new ideas matter most.
        val first = settings.get().lastSyncAt == null
        val titles = api.info(sheetId).tabs.toSet()
        val grids = api.read(sheetId, SheetTab.entries.map { it.title }.filter { it in titles })
        val problems = LinkedHashMap<SheetTab, String>()
        val added = LinkedHashMap<SheetTab, List<Long>>()
        var rendered = emptyList<Long>()
        for (tab in SheetTab.entries) {
            val grid = grids[tab.title]
            if (grid == null) {
                problems[tab] = "There's no ${tab.title} tab in the sheet."
                continue
            }
            try {
                // A tab without even headers is one phantom hasn't filled yet.
                val news = store(tab, if (grid.isEmpty()) emptyList() else SheetTable.parse(tab, grid).requireStates().rows.map { it.cells })
                if (first) continue
                if (news.added.isNotEmpty()) added[tab] = news.added
                if (tab == SheetTab.Shorts) rendered = news.rendered
            } catch (e: SheetFormatException) {
                problems[tab] = e.message!!
            }
        }
        val time = now()
        settings.update { it.copy(lastSyncAt = time) }
        _status.update { it.copy(lastSyncAt = time, tabProblems = problems) }
        return SyncReport(SyncResult.Ok, added, rendered)
    }

    private suspend fun store(tab: SheetTab, rows: List<Cells>): News = db.transaction {
        val old = db.rows().all(tab)
        val new = reconcile(tab, old, rows)
        if (new == old) return@transaction News()
        db.rows().clear(tab)
        val ids = db.rows().insert(new)
        val before = old.associateBy { it.id }
        News(
            added = ids.filterIndexed { i, _ -> new[i].id == 0L },
            rendered = ids.filterIndexed { i, id -> new[i].isRendered && before[id]?.isRendered != true },
        )
    }

    private class News(val added: List<Long> = emptyList(), val rendered: List<Long> = emptyList())
    private val RowEntity.isRendered get() = ShortStatus.entries.byLabel(cells[Col.STATUS].orEmpty()) == ShortStatus.Rendered
}

/** [rows] as cache rows, each keeping the id of the old row with the same key. Rows not seen before get id 0. */
fun reconcile(tab: SheetTab, old: List<RowEntity>, rows: List<Cells>): List<RowEntity> {
    fun keyOf(cells: Cells) = cells.keyFor(tab).mapValues { it.value.normalised() }
    val ids = old.groupBy { keyOf(it.cells) }.mapValues { (_, same) -> ArrayDeque(same.map { it.id }) }
    return rows.mapIndexed { i, cells ->
        RowEntity(id = ids[keyOf(cells)]?.removeFirstOrNull() ?: 0, tab = tab, position = i, cells = cells)
    }
}
