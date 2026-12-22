package me.hassandev.phantom.ui

import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.YearMonth
import me.hassandev.phantom.data.model.Col
import me.hassandev.phantom.data.model.Project
import me.hassandev.phantom.data.model.ShortClip
import me.hassandev.phantom.data.sheet.LocalRow
import me.hassandev.phantom.data.sheet.toClip
import me.hassandev.phantom.data.sheet.toProject
import me.hassandev.phantom.ui.calendar.AgendaEntry
import me.hassandev.phantom.ui.calendar.AgendaEntry.Gap
import me.hassandev.phantom.ui.calendar.PublishItem
import me.hassandev.phantom.ui.calendar.PublishKind
import me.hassandev.phantom.ui.calendar.agenda
import me.hassandev.phantom.ui.calendar.publishItems
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PublishingTest {
    private var id = 1L
    private fun video(title: String, date: String, status: String = "Scheduled"): Project =
        LocalRow(id++, mapOf(Col.PROJECT to title, Col.TITLE to title, Col.STATUS to status, Col.PUBLISH_DATE to date)).toProject()
    private fun short(title: String, date: String, status: String = "Scheduled", vararg more: Pair<String, String>): ShortClip {
        return LocalRow(id++, mapOf(Col.TITLE to title, Col.STATUS to status, Col.PUBLISH_DATE to date) + more).toClip()
    }
    private fun day(d: Int) = LocalDate.of(2026, 12, d)
    private fun item(d: Int, time: LocalTime? = null, published: Boolean = false) =
        PublishItem(PublishKind.Short, id++, "x", day(d), time, "", published, null)
    private fun gaps(entries: List<AgendaEntry>) = entries.filterIsInstance<Gap>().map { it.from.dayOfMonth to it.to.dayOfMonth }
    private fun days(entries: List<AgendaEntry>) = entries.filterIsInstance<AgendaEntry.Day>().map { it.date.dayOfMonth }

    @Test fun bothDateFormatsLandInOneOrder() {
        val items = publishItems(
            listOf(video("Late", "December 28, 2026"), video("Undated", ""), video("Early", "December 2, 2026")),
            listOf(short("Evening", "2026-12-28 18:28"), short("Morning", "2026-12-28 09:00")),
        )
        assertEquals(listOf("Early", "Late", "Morning", "Evening"), items.map { it.title })
        assertEquals(listOf(null, null, LocalTime.of(9, 0), LocalTime.of(18, 28)), items.map { it.time })
    }

    @Test fun aShortWithOnlyADateHasNoTime() = assertNull(publishItems(emptyList(), listOf(short("A", "2026-12-17"))).single().time)

    @Test fun shortsThatWontBePublishedAreOut() {
        val date = "2026-12-28 18:00"
        val clips = listOf(
            short("Rejected", date, "Rejected"),
            short("Discarded", date, "Candidate", Col.DECISION to "Discarded"),
            short("Replaced", date, "Candidate", Col.VERDICT to "replaced"),
            short("Fine", date, "Approved"),
        )
        assertEquals(listOf("Fine"), publishItems(emptyList(), clips).map { it.title })
    }

    @Test fun theYouTubeLinkIsPreferred() {
        val urls = "https://example.com/reel/1, https://youtube.com/shorts/abcdefghijk"
        assertEquals("https://youtube.com/shorts/abcdefghijk", publishItems(emptyList(), listOf(short("A", "2026-12-17 10:00", "Posted", Col.POSTED_URLS to urls))).single().url)
    }

    @Test fun upcomingGoesByTheMinuteOrTheWholeDay() {
        val now = LocalDateTime.of(2026, 12, 22, 18, 0)
        assertTrue(item(22, LocalTime.of(18, 30)).isUpcoming(now))
        assertFalse(item(22, LocalTime.of(17, 30)).isUpcoming(now))
        assertTrue(item(22).isUpcoming(now))
        assertFalse(item(22, published = true).isUpcoming(now))
        assertFalse(item(21).isUpcoming(now))
    }

    @Test fun theCurrentMonthSplitsAtToday() {
        val a = agenda(YearMonth.of(2026, 12), listOf(item(5), item(20), item(22), item(28), item(28)), day(22))
        assertEquals(listOf(22, 28), days(a.ahead))
        assertEquals(listOf(23 to 27, 29 to 31), gaps(a.ahead))
        assertEquals(listOf(5, 20), days(a.earlier))
        assertEquals(listOf(1 to 4, 6 to 19), gaps(a.earlier))
        assertEquals(2, (a.ahead.last { it is AgendaEntry.Day } as AgendaEntry.Day).items.size)
    }

    @Test fun shortGapsArentRows() {
        val a = agenda(YearMonth.of(2026, 12), listOf(item(24), item(27)), day(22))
        assertEquals(listOf(28 to 31), gaps(a.ahead))
    }

    @Test fun otherMonthsAreAllAheadOrAllEarlier() {
        val today = day(22)
        val january = agenda(YearMonth.of(2027, 1), emptyList(), today)
        assertEquals(listOf(1 to 31) to emptyList<AgendaEntry>(), gaps(january.ahead) to january.earlier)
        val november = agenda(YearMonth.of(2026, 11), emptyList(), today)
        assertEquals(emptyList<AgendaEntry>() to listOf(1 to 30), november.ahead to gaps(november.earlier))
        // The first and the last day of a month are the edges to get wrong.
        assertEquals(listOf(1 to 31), gaps(agenda(YearMonth.of(2026, 12), emptyList(), day(1)).ahead))
        assertEquals(listOf(1 to 30), gaps(agenda(YearMonth.of(2026, 12), listOf(item(31)), day(31)).earlier))
    }
}
