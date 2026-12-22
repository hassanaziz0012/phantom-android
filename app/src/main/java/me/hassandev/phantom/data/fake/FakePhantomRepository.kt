package me.hassandev.phantom.data.fake

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import me.hassandev.phantom.data.ConflictChange
import me.hassandev.phantom.data.ConflictReason
import me.hassandev.phantom.data.EditBuilder
import me.hassandev.phantom.data.EditConflict
import me.hassandev.phantom.data.SyncStatus
import me.hassandev.phantom.data.edit.CellChange
import me.hassandev.phantom.data.model.Col
import me.hassandev.phantom.data.model.SheetTab
import me.hassandev.phantom.data.sheet.Cells
import me.hassandev.phantom.data.sheet.LocalRow
import me.hassandev.phantom.data.sheet.SheetTable
import me.hassandev.phantom.data.sheet.toClip
import me.hassandev.phantom.data.sheet.toIdea
import me.hassandev.phantom.data.sheet.toPost
import me.hassandev.phantom.data.sheet.toProject

/** In-memory repository for previews and screen tests: starts from [SampleData] and applies writes at once. */
class FakePhantomRepository(
    grids: Map<SheetTab, List<List<String>>> = SampleData.grids(),
    status: SyncStatus = SyncStatus(lastSyncAt = 1_798_000_000_000),
    startConflicts: List<EditConflict> = emptyList(),
) : EditBuilder() {
    private var nextId = 1L
    private val rows = MutableStateFlow(
        grids.mapValues { (tab, grid) -> SheetTable.parse(tab, grid).rows.map { LocalRow(nextId++, it.cells) } },
    )

    private fun <T> tab(tab: SheetTab, map: (LocalRow) -> T): Flow<List<T>> = rows.map { it[tab].orEmpty().map(map) }

    override val projects = tab(SheetTab.YouTube) { it.toProject() }
    override val ideas = tab(SheetTab.Ideas) { it.toIdea(archived = false) }
    override val archivedIdeas = tab(SheetTab.IdeasArchive) { it.toIdea(archived = true) }
    override val clips = tab(SheetTab.Shorts) { it.toClip() }
    override val posts = tab(SheetTab.Written) { it.toPost() }

    override val syncStatus = MutableStateFlow(status)
    override val pendingCount = MutableStateFlow(0)
    override val conflicts = MutableStateFlow(startConflicts)

    override suspend fun refresh() = Unit

    override suspend fun edit(tab: SheetTab, rowId: Long, key: Cells, prefer: Cells, label: String, changes: List<CellChange>) = rows.update { all ->
        all + (tab to all[tab].orEmpty().map { row ->
            if (row.id == rowId) row.copy(cells = row.cells + changes.associate { it.column to it.new }) else row
        })
    }

    override suspend fun append(tab: SheetTab, cells: Cells, label: String) = rows.update { it + (tab to it[tab].orEmpty() + LocalRow(nextId++, cells)) }

    override suspend fun resolveConflict(conflict: EditConflict, keepMine: Boolean) = conflicts.update { it - conflict }

    companion object {
        val sampleConflict = EditConflict(
            editId = 1,
            tab = SheetTab.Ideas,
            label = SampleData.CONFLICT_IDEA,
            reason = ConflictReason.Changed,
            changes = listOf(ConflictChange(Col.DECISION, before = "", mine = "Yes", current = "No")),
        )
    }
}
