package me.hassandev.phantom.data

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.withContext
import me.hassandev.phantom.data.db.AppDatabase
import me.hassandev.phantom.data.db.EditEntity
import me.hassandev.phantom.data.db.EditState
import me.hassandev.phantom.data.edit.CellChange
import me.hassandev.phantom.data.edit.EditQueue
import me.hassandev.phantom.data.edit.applyEdits
import me.hassandev.phantom.data.model.SheetTab
import me.hassandev.phantom.data.sheet.Cells
import me.hassandev.phantom.data.sheet.LocalRow
import me.hassandev.phantom.data.sheet.toClip
import me.hassandev.phantom.data.sheet.toIdea
import me.hassandev.phantom.data.sheet.toPost
import me.hassandev.phantom.data.sheet.toProject
import me.hassandev.phantom.sync.SheetSync

/** The real repository: Room for reading, the edit queue for writing. [scheduleSend] gets the queue sent. */
class SheetRepository(
    private val db: AppDatabase,
    private val queue: EditQueue,
    private val sync: SheetSync,
    settings: SettingsStore,
    scope: CoroutineScope,
    private val scheduleSend: () -> Unit,
) : EditBuilder() {
    private val edits = db.edits().observe()

    private fun <T> tab(tab: SheetTab, map: (LocalRow) -> T): Flow<List<T>> =
        combine(db.rows().observe(tab), edits) { rows, edits -> applyEdits(tab, rows, edits).map(map) }
            .distinctUntilChanged()
            .flowOn(Dispatchers.Default)

    override val projects = tab(SheetTab.YouTube) { it.toProject() }
    override val ideas = tab(SheetTab.Ideas) { it.toIdea(archived = false) }
    override val archivedIdeas = tab(SheetTab.IdeasArchive) { it.toIdea(archived = true) }
    override val clips = tab(SheetTab.Shorts) { it.toClip() }
    override val posts = tab(SheetTab.Written) { it.toPost() }

    // The time of the last sync outlives the process; the rest is about this run.
    override val syncStatus: StateFlow<SyncStatus> =
        combine(sync.status, settings.flow) { status, s -> status.copy(lastSyncAt = status.lastSyncAt ?: s.lastSyncAt) }
            .stateIn(scope, SharingStarted.Eagerly, SyncStatus())
    override val pendingCount = edits.map { all -> all.count { it.state != EditState.Conflict } }.distinctUntilChanged()
    override val conflicts = edits.map { all -> all.filter { it.state == EditState.Conflict }.map { it.toConflict() } }.distinctUntilChanged()

    override suspend fun refresh() { sync.sync() }

    // Not cancellable: closing a screen right after a tap must not take the edit with it.
    override suspend fun edit(tab: SheetTab, rowId: Long, key: Cells, prefer: Cells, label: String, changes: List<CellChange>) = withContext(NonCancellable) {
        queue.add(tab, rowId, key, prefer, label, changes)
        scheduleSend()
    }

    override suspend fun append(tab: SheetTab, cells: Cells, label: String) = withContext(NonCancellable) {
        queue.addNewRow(tab, cells, label)
        scheduleSend()
    }

    override suspend fun resolveConflict(conflict: EditConflict, keepMine: Boolean) = withContext(NonCancellable) {
        queue.resolve(conflict.editId, keepMine)
        if (keepMine) scheduleSend()
    }
}

private fun EditEntity.toConflict() = EditConflict(
    editId = id,
    tab = tab,
    label = label,
    reason = reason ?: ConflictReason.Changed,
    changes = changes.map { ConflictChange(it.column, it.expected, it.new, current[it.column]) },
    message = message,
)
