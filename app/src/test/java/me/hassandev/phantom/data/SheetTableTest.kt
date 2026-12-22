package me.hassandev.phantom.data

import java.time.LocalDate
import java.time.LocalDateTime
import me.hassandev.phantom.data.fake.SampleData
import me.hassandev.phantom.data.model.Col
import me.hassandev.phantom.data.model.IdeaDecision
import me.hassandev.phantom.data.model.ProjectStage
import me.hassandev.phantom.data.model.SheetTab
import me.hassandev.phantom.data.model.youTubeVideoId
import me.hassandev.phantom.data.sheet.LocalRow
import me.hassandev.phantom.data.sheet.SheetFormatException
import me.hassandev.phantom.data.sheet.SheetTable
import me.hassandev.phantom.data.sheet.columnLetter
import me.hassandev.phantom.data.sheet.parseDate
import me.hassandev.phantom.data.sheet.parseDateTime
import me.hassandev.phantom.data.sheet.parseSheetLink
import me.hassandev.phantom.data.sheet.toClip
import me.hassandev.phantom.data.sheet.toIdea
import me.hassandev.phantom.data.sheet.toProject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class SheetTableTest {
    private fun rows(tab: SheetTab, vararg grid: List<String>) = SheetTable.parse(tab, grid.toList()).rows.map { LocalRow(it.number.toLong(), it.cells) }

    @Test fun findsColumnsByHeaderWhateverTheirOrder() {
        val idea = rows(
            SheetTab.Ideas,
            listOf("decision ", "Something new", "Best  Formats", "IDEA", "Source"),
            listOf("yes", "x", "Short, , Long video", "Fix a chair", "Please show it - https://example.com/c/1"),
        ).single().toIdea(archived = false)
        assertEquals("Fix a chair", idea.idea)
        assertEquals(IdeaDecision.Yes, idea.decision)
        assertEquals(listOf("Short", "Long video"), idea.formats)
        assertEquals("https://example.com/c/1", idea.sourceUrl)
        assertEquals("Please show it", idea.sourceText)
        assertEquals("", idea.reason)
    }

    @Test fun keepsSheetRowNumbersPastBlankRows() {
        val table = SheetTable.parse(SheetTab.YouTube, listOf(listOf("Project"), emptyList(), listOf("a"), listOf(" "), listOf("b")))
        assertEquals(listOf(3, 5), table.rows.map { it.number })
    }

    @Test fun shortRowsAndMissingColumnsReadAsEmpty() {
        val p = rows(SheetTab.YouTube, listOf("Project", "Title", "Status"), listOf("robot")).single().toProject()
        assertEquals("robot", p.displayTitle)
        assertEquals("", p.nextStep)
        assertNull(p.stage)
        assertNull(p.publishDate)
    }

    @Test fun aTabWithoutItsKeyColumnIsAnError() {
        assertThrows(SheetFormatException::class.java) { SheetTable.parse(SheetTab.Ideas, listOf(listOf("Idea", "Decision"))) }
    }

    @Test fun unknownStatusStillShows() {
        val p = rows(SheetTab.YouTube, listOf("Project", "Status"), listOf("a", "Waiting for music")).single().toProject()
        assertEquals("Waiting for music", p.status)
        assertNull(p.stage)
    }

    @Test fun thumbnailsAreForPublishedVideosOnly() {
        fun project(status: String, url: String) = rows(SheetTab.YouTube, listOf("Project", "Status", "URL"), listOf("a", status, url)).single().toProject()
        assertEquals("https://i.ytimg.com/vi/abcdefghijk/hqdefault.jpg", project("Uploaded", "https://youtu.be/abcdefghijk?si=x").thumbnailUrl)
        assertNull(project("Scheduled", "https://youtu.be/abcdefghijk").thumbnailUrl)
        assertNull(project("Uploaded", "").thumbnailUrl)
        assertEquals(ProjectStage.NeedsRepackaging, project("needs repackaging", "").stage)
        assertEquals("abcdefghijk", youTubeVideoId("https://www.youtube.com/watch?app=x&v=abcdefghijk&t=3"))
        assertEquals("abcdefghijk", youTubeVideoId("https://studio.youtube.com/video/abcdefghijk/edit"))
        assertNull(youTubeVideoId("https://example.com/video/abcdefghijklmnop"))
    }

    @Test fun clipsKnowWhatTheyNeed() {
        val clips = rows(SheetTab.Shorts, *SampleData.grids().getValue(SheetTab.Shorts).toTypedArray()).map { it.toClip() }
        assertEquals(listOf("c01", "c02", "c03", "c07"), clips.filter { it.needsPick }.map { it.clipId })
        assertEquals(listOf("c04"), clips.filter { it.isUndecided && it.isDropped }.map { it.clipId })
        assertEquals(2, clips.count { it.needsApproval })
        val scheduled = clips.first { it.status == "Scheduled" }
        assertFalse(scheduled.canReview)
        assertEquals(LocalDateTime.of(2026, 12, 29, 18, 30), scheduled.publishAt)
        assertEquals(41.5, clips.first().durationSeconds!!, 0.0)
        assertTrue(clips.any { it.driveFileId == null } && clips.any { it.driveFileId != null })
    }

    @Test fun readsEveryDateFormatTheSheetMayShow() {
        val day = LocalDate.of(2026, 12, 2)
        listOf("December 2, 2026", "Dec 2, 2026", "2026-12-02", "12/2/2026").forEach { assertEquals(it, day, parseDate(it)) }
        assertNull(parseDate("soon"))
        assertEquals(day.atTime(18, 28), parseDateTime("2026-12-02 18:28"))
        assertEquals(day.atStartOfDay(), parseDateTime("2026-12-02"))
        assertNull(parseDateTime(""))
    }

    @Test fun columnLetters() {
        assertEquals(listOf("A", "Z", "AA", "AZ", "BA", "ZZ", "AAA"), listOf(0, 25, 26, 51, 52, 701, 702).map(::columnLetter))
    }

    @Test fun sheetLinks() {
        val id = "madeUpSheetId_0123456789-abcdefghij"
        assertEquals(id, parseSheetLink(" https://docs.google.com/spreadsheets/d/$id/edit?usp=sharing#gid=0 "))
        assertEquals(id, parseSheetLink("https://docs.google.com/spreadsheets/u/1/d/$id/edit"))
        assertEquals(id, parseSheetLink(id))
        assertNull(parseSheetLink("https://docs.google.com/document/d/$id/edit"))
        assertNull(parseSheetLink("hello"))
    }

    @Test fun duplicateHeadersUseTheFirst() {
        val table = SheetTable.parse(SheetTab.YouTube, listOf(listOf("Project", "Project"), listOf("a", "b")))
        assertEquals("a", table.rows.single().cells[Col.PROJECT])
        assertEquals(0, table.columnIndex(Col.PROJECT))
    }
}
