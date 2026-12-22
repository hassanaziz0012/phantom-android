package me.hassandev.phantom.data.fake

import java.io.IOException
import kotlinx.coroutines.delay
import me.hassandev.phantom.data.model.Col
import me.hassandev.phantom.data.model.SheetTab
import me.hassandev.phantom.data.sheet.CellWrite
import me.hassandev.phantom.data.sheet.SheetInfo
import me.hassandev.phantom.data.sheet.SheetsApi

/**
 * A sheet held in memory, starting from [SampleData]. Debug builds can run on it, so the whole app
 * (cache, queue, conflicts) works without a Google account; it starts over when the app restarts.
 */
class SampleSheetsApi(private val latencyMs: Long = 0, grids: Map<SheetTab, List<List<String>>> = SampleData.grids()) : SheetsApi {
    val tabs: MutableMap<String, MutableList<MutableList<String>>> =
        grids.entries.associateTo(LinkedHashMap()) { (tab, rows) -> tab.title to rows.mapTo(ArrayList()) { it.toMutableList() } }
    /** Throw from here to act out a failure. */
    var beforeCall: (String) -> Unit = {}
    val writes = mutableListOf<CellWrite>()
    private var changed = false

    override suspend fun info(sheetId: String): SheetInfo {
        call("info")
        return SheetInfo("Sample calendar", tabs.keys.toList())
    }

    override suspend fun read(sheetId: String, tabs: List<String>): Map<String, List<List<String>>> {
        call("read")
        // Only a check before a write reads the Ideas tab alone.
        if (!changed && tabs == listOf(SheetTab.Ideas.title)) { changed = true; changeOnThePc() }
        return tabs.associateWith { name -> this.tabs.getValue(name).map { it.toList() } }
    }

    override suspend fun write(sheetId: String, cells: List<CellWrite>) {
        call("write")
        cells.forEach { cell ->
            val (tab, column, row) = Regex("""'(.+)'!([A-Z]+)(\d+)""").matchEntire(cell.range)?.destructured ?: throw IOException("Bad range ${cell.range}")
            val line = tabs.getValue(tab)[row.toInt() - 1]
            val index = column.fold(0) { n, c -> n * 26 + (c - 'A' + 1) } - 1
            while (line.size <= index) line += ""
            line[index] = cell.value
            writes += cell
        }
    }

    override suspend fun append(sheetId: String, tab: String, values: List<String>) {
        call("append")
        tabs.getValue(tab) += values.toMutableList()
    }

    /** The value a test or a debug session sees in the sheet itself. */
    fun cell(tab: SheetTab, column: String, where: (Map<String, String>) -> Boolean): String? {
        val grid = tabs.getValue(tab.title)
        return grid.drop(1).map { row -> grid[0].withIndex().associate { (i, name) -> name to row.getOrElse(i) { "" } } }.firstOrNull(where)?.get(column)
    }

    private fun changeOnThePc() {
        val grid = tabs[SheetTab.Ideas.title] ?: return
        val column = grid.firstOrNull()?.indexOf(Col.DECISION)?.takeIf { it >= 0 } ?: return
        grid.firstOrNull { it.firstOrNull() == SampleData.CONFLICT_IDEA }?.set(column, "No")
    }

    private suspend fun call(name: String) {
        if (latencyMs > 0) delay(latencyMs)
        beforeCall(name)
    }
}
