package me.hassandev.phantom.data.edit

import kotlinx.serialization.Serializable
import me.hassandev.phantom.data.ConflictReason
import me.hassandev.phantom.data.model.Col
import me.hassandev.phantom.data.model.SheetTab
import me.hassandev.phantom.data.model.ShortStatus
import me.hassandev.phantom.data.model.byLabel
import me.hassandev.phantom.data.sheet.CellWrite
import me.hassandev.phantom.data.sheet.Cells
import me.hassandev.phantom.data.sheet.SheetFormatException
import me.hassandev.phantom.data.sheet.SheetRow
import me.hassandev.phantom.data.sheet.SheetTable
import me.hassandev.phantom.data.sheet.columnLetter
import me.hassandev.phantom.data.sheet.quotedTab
import me.hassandev.phantom.data.sheet.sameText

/** One cell's edit: [expected] is what the user saw, [new] what they want. */
@Serializable
data class CellChange(val column: String, val expected: String, val new: String)

/** What sending an edit should do, decided from a fresh read of the tab. */
sealed interface EditPlan {
    data class Write(val row: SheetRow, val cells: List<CellWrite>) : EditPlan
    /** The sheet already says so: an earlier try got through, or the user made the same edit elsewhere. */
    data object AlreadyDone : EditPlan
    /** [current] has the changed columns as the sheet holds them now; empty when the row is gone. */
    data class Conflict(val reason: ConflictReason, val current: Cells = emptyMap(), val message: String? = null) : EditPlan
}

/**
 * The row with [key], wherever it is now. Ideas can have duplicates: [prefer] (values the user saw)
 * picks between them, then the first undecided one, then the first.
 */
fun findRow(table: SheetTable, key: Cells, prefer: Cells = emptyMap()): SheetRow? {
    val matches = table.rows.filter { row -> key.all { (column, value) -> sameText(row.cells[column], value) } }
    if (matches.size < 2) return matches.firstOrNull()
    return matches.firstOrNull { row -> prefer.isNotEmpty() && prefer.all { (column, value) -> sameText(row.cells[column], value) } }
        ?: matches.firstOrNull { table.tab == SheetTab.Ideas && it.cells[Col.DECISION].isNullOrBlank() }
        ?: matches.first()
}

/**
 * Checks an edit against the sheet as it is now. Any mismatch stops the whole edit, so it's never half written.
 * [retried]: an earlier try may have landed, so with duplicate rows one that already says so counts as done
 * rather than writing the same to its twin.
 */
fun planEdit(table: SheetTable, key: Cells, prefer: Cells, changes: List<CellChange>, retried: Boolean = false): EditPlan {
    fun landed(row: SheetRow) = key.all { (column, value) -> sameText(row.cells[column], value) } && changes.all { sameText(row.cells[it.column], it.new) }
    if (retried && table.rows.any(::landed)) return EditPlan.AlreadyDone
    // An edit of the key itself may have landed on an earlier try whose answer got lost: then the row has the new key.
    val newKey = key + changes.filter { it.column in key }.associate { it.column to it.new }
    val row = findRow(table, key, prefer) ?: findRow(table, newKey, prefer) ?: return EditPlan.Conflict(ConflictReason.RowGone)
    val current = changes.associate { it.column to row.cells[it.column].orEmpty() }
    changes.firstOrNull { table.columnIndex(it.column) == null }?.let {
        return EditPlan.Conflict(ConflictReason.Refused, current, "The ${table.tab.title} tab has no \"${it.column}\" column.")
    }
    val todo = changes.filterNot { sameText(current[it.column], it.new) }
    if (todo.isEmpty()) return EditPlan.AlreadyDone
    if (todo.any { !isAllowed(table.tab, it.column, current[it.column].orEmpty(), it.new) }) {
        return EditPlan.Conflict(ConflictReason.NotAllowed, current)
    }
    if (todo.any { !sameText(current[it.column], it.expected) }) return EditPlan.Conflict(ConflictReason.Changed, current)
    return EditPlan.Write(
        row,
        todo.map { CellWrite("${quotedTab(table.tab.title)}!${columnLetter(table.columnIndex(it.column)!!)}${row.number}", it.new) },
    )
}

private val writable = mapOf(
    SheetTab.Ideas to setOf(Col.DECISION, Col.REASON),
    SheetTab.Written to setOf(Col.POST, Col.STATUS, Col.URL),
    SheetTab.Shorts to setOf(Col.DECISION, Col.STATUS, Col.TITLE, Col.NOTES),
)

/** The spec's "the app may write" column, plus the Shorts status rule. */
fun isAllowed(tab: SheetTab, column: String, from: String, to: String): Boolean {
    if (column !in writable[tab].orEmpty()) return false
    if (tab == SheetTab.Shorts && column == Col.STATUS) {
        return ShortStatus.entries.byLabel(from) in ShortStatus.reviewable &&
            ShortStatus.entries.byLabel(to).let { it == ShortStatus.Approved || it == ShortStatus.Rejected }
    }
    return true
}

/**
 * [first] followed by [later] on the same row, as one edit; changes that end where they started drop
 * out, so an undo leaves an empty list. Null when [later] doesn't follow from [first].
 */
fun mergeChanges(first: List<CellChange>, later: List<CellChange>): List<CellChange>? {
    val merged = first.associateByTo(LinkedHashMap()) { it.column }
    for (change in later) {
        val before = merged[change.column]
        merged[change.column] = when {
            before == null -> change
            sameText(before.new, change.expected) -> before.copy(new = change.new)
            else -> return null
        }
    }
    return merged.values.filterNot { sameText(it.expected, it.new) }
}

/** A row to append, in the tab's column order. Null when one with the same key is already there (an earlier try got through). Never drops a value for want of a column. */
fun planAppend(table: SheetTable, cells: Cells): List<String>? {
    val key = table.tab.keys
    if (table.rows.any { row -> key.all { sameText(row.cells[it], cells[it]) } }) return null
    cells.keys.firstOrNull { cells[it].orEmpty().isNotBlank() && table.columnIndex(it) == null }?.let {
        throw SheetFormatException("The ${table.tab.title} tab has no \"$it\" column.")
    }
    return table.headers.mapIndexed { i, name -> if (table.columnIndex(name) == i) cells[name].orEmpty() else "" }
}
