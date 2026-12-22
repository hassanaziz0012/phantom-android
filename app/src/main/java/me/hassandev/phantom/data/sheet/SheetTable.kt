package me.hassandev.phantom.data.sheet

import me.hassandev.phantom.data.model.Col
import me.hassandev.phantom.data.model.SheetTab

/** Cell text by header name. */
typealias Cells = Map<String, String>

/** A row as just read. [number] is its 1-based sheet row, good only for the write that follows this read. */
data class SheetRow(val number: Int, val cells: Cells)

/** The tab doesn't look like the content calendar. */
class SheetFormatException(message: String) : Exception(message)

/** One tab, read by header name so columns can be reordered, added or removed in the sheet. */
class SheetTable(val tab: SheetTab, val headers: List<String>, val rows: List<SheetRow>) {
    fun columnIndex(name: String): Int? = headers.indexOf(name).takeIf { it >= 0 }

    /** Throws when a column that says what's decided is missing or renamed. */
    fun requireStates(): SheetTable = apply {
        tab.states.firstOrNull { columnIndex(it) == null }?.let { throw SheetFormatException("The ${tab.title} tab has no \"$it\" column.") }
    }

    companion object {
        /** [grid] is the API's answer: row 1 is headers, and trailing empty cells and rows are missing. */
        fun parse(tab: SheetTab, grid: List<List<String>>): SheetTable {
            val headers = grid.firstOrNull().orEmpty().map(::canonicalHeader)
            tab.keys.firstOrNull { it !in headers }?.let {
                throw SheetFormatException("The ${tab.title} tab has no \"$it\" column.")
            }
            val rows = grid.drop(1).mapIndexedNotNull { i, line ->
                if (line.all { it.isBlank() }) return@mapIndexedNotNull null
                val cells = LinkedHashMap<String, String>()
                headers.forEachIndexed { c, name -> if (name.isNotEmpty()) cells.putIfAbsent(name, line.getOrElse(c) { "" }) }
                SheetRow(i + 2, cells)
            }
            return SheetTable(tab, headers, rows)
        }
    }
}

private val knownHeaders: Map<String, String> = with(Col) {
    listOf(
        PROJECT, TITLE, STATUS, URL, PUBLISH_DATE, PLATFORM, NEXT_STEP, IDEA, SOURCE, SOURCE_TYPE, CONFIDENCE, BEST_FORMATS, DECISION, REASON,
        REVIEWED, POST, MEDIA, CLIP_ID, RANK, SCORE, VERDICT, DURATION, HOOK_LINE, HOOK, ALONE, PAYOFF, PULL, TRANSCRIPT,
        SOURCE_TIMES, B_ROLL, SHORT_PATH, LONG_VIDEO_URL, POSTED_URLS, NOTES, DRIVE_FILE_ID,
    )
}.associateBy { it.lowercase() }

/** Case and spacing don't matter in headers ("publish date" is Publish Date); unknown ones are kept as they are. */
internal fun canonicalHeader(text: String): String {
    val clean = text.trim().replace(Regex("""\s+"""), " ")
    return knownHeaders[clean.lowercase()] ?: clean
}

/** Whether two cells hold the same text; line endings and outer spaces are noise from round trips. */
fun sameText(a: String?, b: String?): Boolean = a.orEmpty().normalised() == b.orEmpty().normalised()

internal fun String.normalised() = replace("\r\n", "\n").trim()

fun Cells.keyFor(tab: SheetTab): Cells = tab.keys.associateWith { this[it].orEmpty() }

/** 0 → A, 25 → Z, 26 → AA. */
fun columnLetter(index: Int): String {
    var n = index + 1
    val out = StringBuilder()
    while (n > 0) {
        out.insert(0, 'A' + (n - 1) % 26)
        n = (n - 1) / 26
    }
    return out.toString()
}

/** A1 name of a tab: quoted, with quotes inside doubled. */
fun quotedTab(title: String) = "'" + title.replace("'", "''") + "'"
