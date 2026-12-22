package me.hassandev.phantom.data.edit

import me.hassandev.phantom.data.ConflictReason
import me.hassandev.phantom.data.db.AppDatabase
import me.hassandev.phantom.data.db.EditEntity
import me.hassandev.phantom.data.db.EditState
import me.hassandev.phantom.data.db.RowEntity
import me.hassandev.phantom.data.model.SheetTab
import me.hassandev.phantom.data.sheet.Cells
import me.hassandev.phantom.data.sheet.LocalRow
import me.hassandev.phantom.data.sheet.keyFor

/** The stored edits. Every step is one transaction, so nothing is lost if the app dies midway. */
class EditQueue(private val db: AppDatabase, private val now: () -> Long = System::currentTimeMillis) {

    /**
     * Queues [changes] to a row. Joins an edit of the same row that hasn't been sent, and replaces an
     * unresolved conflict about the same cells, since the user has now seen the sheet's value.
     * [seenKey] and [prefer] come from what the user was looking at.
     */
    suspend fun add(tab: SheetTab, rowId: Long, seenKey: Cells, prefer: Cells, label: String, changes: List<CellChange>): Unit = db.transaction {
        if (changes.isEmpty()) return@transaction
        val newRow = if (rowId < 0) db.edits().get(-rowId)?.takeIf { it.isNewRow } else null
        if (newRow != null && newRow.state != EditState.Sending) {
            // Not in the sheet yet: just change what will be added.
            val values = newRow.changes.associate { it.column to it.new } + changes.associate { it.column to it.new }
            db.edits().update(newRow.copy(changes = values.map { (column, value) -> CellChange(column, "", value) }))
            return@transaction
        }
        val earlier = db.edits().forRow(rowId)
        val columns = changes.map { it.column }.toSet()
        earlier.filter { it.state == EditState.Conflict }.forEach { old ->
            val left = old.changes.filterNot { it.column in columns }
            if (left.isEmpty()) db.edits().delete(old.id) else db.edits().update(old.copy(changes = left))
        }
        val last = earlier.lastOrNull { it.state == EditState.Queued }
        val merged = last?.let { mergeChanges(it.changes, changes) }
        when {
            last == null || merged == null -> db.edits().insert(
                EditEntity(
                    tab = tab,
                    rowId = rowId,
                    // The cache has the key as the sheet does; what the user saw may include an unsent text edit.
                    key = db.rows().get(rowId)?.cells?.keyFor(tab) ?: seenKey,
                    prefer = prefer,
                    changes = changes,
                    label = label,
                    createdAt = now(),
                ),
            )
            merged.isEmpty() -> db.edits().delete(last.id)
            else -> db.edits().update(last.copy(changes = merged))
        }
    }

    suspend fun addNewRow(tab: SheetTab, cells: Cells, label: String) {
        val changes = cells.map { (column, value) -> CellChange(column, "", value) }
        db.edits().insert(EditEntity(tab = tab, rowId = 0, key = cells.keyFor(tab), changes = changes, label = label, createdAt = now()))
    }

    /** An edit to send. [retried] when an earlier try was cut off, so it may be in the sheet already. */
    class Taken(val edit: EditEntity, val retried: Boolean)

    /** Takes the oldest waiting edit, marking it as being sent. */
    suspend fun takeNext(): Taken? = db.transaction {
        val next = db.edits().nextToSend() ?: return@transaction null
        val edit = next.copy(state = EditState.Sending)
        if (next != edit) db.edits().update(edit)
        Taken(edit, retried = next.state == EditState.Sending)
    }

    /** [edit] is in the sheet: the cache takes over from it, and later edits of the row follow its new key. */
    suspend fun sent(edit: EditEntity): Unit = db.transaction {
        db.edits().delete(edit.id)
        val values = edit.changes.associate { it.column to it.new }
        if (edit.isNewRow) {
            val position = (db.rows().all(edit.tab).maxOfOrNull { it.position } ?: 0) + 1
            db.rows().insert(listOf(RowEntity(id = -edit.id, tab = edit.tab, position = position, cells = values)))
            return@transaction
        }
        updateCache(edit.rowId, values)
        val newKey = values.filterKeys { it in edit.tab.keys }
        db.edits().forRow(edit.rowId).forEach { later ->
            db.edits().update(later.copy(key = later.key + newKey))
        }
    }

    /** Stops [edit] for the user to decide. Later edits of the same cells join it, so there's one question to answer. */
    suspend fun conflicted(edit: EditEntity, conflict: EditPlan.Conflict): Unit = db.transaction {
        if (conflict.current.isNotEmpty()) updateCache(edit.rowId, conflict.current)
        var changes = edit.changes
        if (!edit.isNewRow) {
            for (later in db.edits().forRow(edit.rowId).filter { it.id > edit.id && it.state == EditState.Queued }) {
                if (later.changes.none { l -> changes.any { it.column == l.column } }) continue
                changes = mergeChanges(changes, later.changes) ?: continue
                db.edits().delete(later.id)
            }
        }
        if (changes.isEmpty()) {
            db.edits().delete(edit.id)
        } else {
            db.edits().update(
                edit.copy(state = EditState.Conflict, changes = changes, reason = conflict.reason, current = conflict.current, message = conflict.message),
            )
        }
    }

    suspend fun resolve(id: Long, keepMine: Boolean): Unit = db.transaction {
        val edit = db.edits().get(id)?.takeIf { it.state == EditState.Conflict } ?: return@transaction
        val allowed = edit.reason == ConflictReason.Changed || edit.reason == ConflictReason.Refused
        if (!keepMine || !allowed) {
            db.edits().delete(id)
            return@transaction
        }
        // The user has now seen the sheet's value, so that's what the next try is checked against.
        val changes = edit.changes.map { it.copy(expected = edit.current[it.column] ?: it.expected) }
        val prefer = edit.prefer + edit.current.filterKeys { it in edit.prefer }
        db.edits().update(edit.copy(state = EditState.Queued, changes = changes, prefer = prefer, reason = null, current = emptyMap(), message = null))
    }

    private suspend fun updateCache(rowId: Long, values: Cells) {
        db.rows().get(rowId)?.let { db.rows().update(it.copy(cells = it.cells + values)) }
    }
}

/** The cached rows as the user should see them: unsent edits applied, new rows last. Conflicts show the sheet's value. */
fun applyEdits(tab: SheetTab, rows: List<RowEntity>, edits: List<EditEntity>): List<LocalRow> {
    val live = edits.filter { it.tab == tab && it.state != EditState.Conflict }.sortedBy { it.id }
    val byRow = live.filterNot { it.isNewRow }.groupBy { it.rowId }
    // Both lists come from separate queries: for a moment a just-sent row can be in each.
    val known = rows.mapTo(HashSet()) { it.id }
    val added = live.filter { it.isNewRow && -it.id !in known }
        .map { LocalRow(-it.id, it.changes.associate { c -> c.column to c.new }, pending = true) }
    return (rows.map { LocalRow(it.id, it.cells) } + added).map { row ->
        val mine = byRow[row.id] ?: return@map row
        row.copy(cells = row.cells + mine.flatMap { it.changes }.associate { it.column to it.new }, pending = true)
    }
}
