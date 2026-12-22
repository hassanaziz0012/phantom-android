package me.hassandev.phantom.data

import me.hassandev.phantom.data.edit.CellChange
import me.hassandev.phantom.data.edit.EditPlan
import me.hassandev.phantom.data.edit.findRow
import me.hassandev.phantom.data.edit.isAllowed
import me.hassandev.phantom.data.edit.mergeChanges
import me.hassandev.phantom.data.edit.planAppend
import me.hassandev.phantom.data.edit.planEdit
import me.hassandev.phantom.data.model.Col
import me.hassandev.phantom.data.model.SheetTab
import me.hassandev.phantom.data.sheet.CellWrite
import me.hassandev.phantom.data.sheet.SheetFormatException
import me.hassandev.phantom.data.sheet.SheetTable
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class EditRulesTest {
    private val header = listOf("Idea", "Source", "Decision", "Reason")
    private fun ideas(vararg rows: List<String>) = SheetTable.parse(SheetTab.Ideas, listOf(header) + rows)
    private fun key(idea: String, source: String = "s") = mapOf(Col.IDEA to idea, Col.SOURCE to source)
    private val yes = CellChange(Col.DECISION, "", "Yes")

    @Test fun writesOnlyTheChangedCellOfTheRowWhereverItMoved() {
        val plan = planEdit(ideas(listOf("other", "s"), emptyList(), listOf("mine", "s")), key("mine"), emptyMap(), listOf(yes))
        assertEquals(listOf(CellWrite("'Ideas'!C4", "Yes")), (plan as EditPlan.Write).cells)
    }

    @Test fun aChangedCellIsAConflictAndStopsTheWholeEdit() {
        val plan = planEdit(ideas(listOf("mine", "s", "No", "")), key("mine"), emptyMap(), listOf(yes, CellChange(Col.REASON, "", "fun")))
        assertEquals(EditPlan.Conflict(ConflictReason.Changed, mapOf(Col.DECISION to "No", Col.REASON to "")), plan)
    }

    @Test fun aMissingRowIsAConflict() {
        assertEquals(ConflictReason.RowGone, (planEdit(ideas(), key("mine"), emptyMap(), listOf(yes)) as EditPlan.Conflict).reason)
        // Same idea from another source is another row.
        assertEquals(ConflictReason.RowGone, (planEdit(ideas(listOf("mine", "else")), key("mine"), emptyMap(), listOf(yes)) as EditPlan.Conflict).reason)
    }

    @Test fun anEditThatIsAlreadyThereNeedsNoWrite() {
        assertEquals(EditPlan.AlreadyDone, planEdit(ideas(listOf("mine", "s", "Yes")), key("mine"), emptyMap(), listOf(yes)))
    }

    @Test fun duplicatesUseTheFirstUndecided() {
        val table = ideas(listOf("mine", "s", "No"), listOf("mine", "s", ""), listOf("mine", "s", ""))
        assertEquals(3, findRow(table, key("mine"))!!.number)
        // An undo is about the decided one.
        assertEquals(2, findRow(table, key("mine"), mapOf(Col.DECISION to "No"))!!.number)
        assertEquals(2, findRow(ideas(listOf("mine", "s", "No"), listOf("mine", "s", "Yes")), key("mine"))!!.number)
    }

    @Test fun lineEndingsAndOuterSpacesDontCountAsChanges() {
        val table = SheetTable.parse(SheetTab.Written, listOf(listOf("Post", "Platform", "Status"), listOf("a\r\nb ", "X", "Draft")))
        val plan = planEdit(table, mapOf(Col.POST to "a\nb", Col.PLATFORM to "X"), emptyMap(), listOf(CellChange(Col.POST, "a\nb", "=c")))
        assertEquals(listOf(CellWrite("'Written'!A2", "=c")), (plan as EditPlan.Write).cells)
    }

    @Test fun shortStatusOnlyMovesBetweenRenderedApprovedAndRejected() {
        fun ok(from: String, to: String) = isAllowed(SheetTab.Shorts, Col.STATUS, from, to)
        assertTrue(ok("Rendered", "Approved") && ok("Approved", "Rejected") && ok("Rejected", "Approved"))
        assertFalse(ok("Candidate", "Approved") || ok("Scheduled", "Rejected") || ok("Posted", "Approved") || ok("", "Approved") || ok("Approved", "Rendered"))
        val table = SheetTable.parse(SheetTab.Shorts, listOf(listOf("Project", "Clip ID", "Status"), listOf("p", "c", "Scheduled")))
        val plan = planEdit(table, mapOf(Col.PROJECT to "p", Col.CLIP_ID to "c"), emptyMap(), listOf(CellChange(Col.STATUS, "Rendered", "Rejected")))
        assertEquals(ConflictReason.NotAllowed, (plan as EditPlan.Conflict).reason)
    }

    @Test fun onlyTheSpecsColumnsAreWritable() {
        assertFalse(isAllowed(SheetTab.YouTube, Col.STATUS, "New", "Scripted"))
        assertFalse(isAllowed(SheetTab.IdeasArchive, Col.DECISION, "", "Yes"))
        assertFalse(isAllowed(SheetTab.Ideas, Col.IDEA, "a", "b"))
        assertFalse(isAllowed(SheetTab.Shorts, Col.VERDICT, "a", "b"))
        assertTrue(isAllowed(SheetTab.Written, Col.URL, "", "https://example.com"))
    }

    @Test fun aMissingColumnIsRefused() {
        val table = SheetTable.parse(SheetTab.Ideas, listOf(listOf("Idea", "Source", "Decision"), listOf("mine", "s")))
        assertEquals(ConflictReason.Refused, (planEdit(table, key("mine"), emptyMap(), listOf(CellChange(Col.REASON, "", "x"))) as EditPlan.Conflict).reason)
    }

    @Test fun aRetryWithDuplicatesDoesntAlsoWriteToTheTwin() {
        val table = ideas(listOf("mine", "s", "Yes"), listOf("mine", "s", ""))
        val undecided = mapOf(Col.DECISION to "")
        assertEquals(EditPlan.AlreadyDone, planEdit(table, key("mine"), undecided, listOf(yes), retried = true))
        // A first try is about the undecided one.
        assertEquals("'Ideas'!C3", (planEdit(table, key("mine"), undecided, listOf(yes)) as EditPlan.Write).cells.single().range)
    }

    @Test fun aNewRowNeverLosesAValueToAMissingColumn() {
        val table = SheetTable.parse(SheetTab.Written, listOf(listOf("Post", "Platform", "State")))
        assertThrows(SheetFormatException::class.java) { planAppend(table, mapOf(Col.POST to "a", Col.PLATFORM to "X", Col.STATUS to "Draft")) }
        val twice = SheetTable.parse(SheetTab.Written, listOf(listOf("Post", "Platform", "Status", "status")))
        assertEquals(listOf("a", "X", "Draft", ""), planAppend(twice, mapOf(Col.POST to "a", Col.PLATFORM to "X", Col.STATUS to "Draft")))
    }

    @Test fun merging() {
        assertEquals(listOf(CellChange(Col.DECISION, "", "No")), mergeChanges(listOf(yes), listOf(CellChange(Col.DECISION, "Yes", "No"))))
        assertEquals(emptyList<CellChange>(), mergeChanges(listOf(yes), listOf(CellChange(Col.DECISION, "Yes", ""))))
        assertEquals(2, mergeChanges(listOf(yes), listOf(CellChange(Col.REASON, "", "fun")))!!.size)
        assertNull(mergeChanges(listOf(yes), listOf(CellChange(Col.DECISION, "", "No"))))
    }

    @Test fun appendsFollowTheTabsColumns() {
        val row = mapOf(Col.IDEA to "new", Col.SOURCE_TYPE to "Own idea")
        val table = SheetTable.parse(SheetTab.Ideas, listOf(listOf("Source Type", "Extra", "Idea", "Source"), listOf("", "", "old", "")))
        assertEquals(listOf("Own idea", "", "new", ""), planAppend(table, row))
        assertNull(planAppend(table, mapOf(Col.IDEA to "old")))
    }
}
