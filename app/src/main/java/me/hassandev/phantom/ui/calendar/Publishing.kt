package me.hassandev.phantom.ui.calendar

import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.YearMonth
import java.time.temporal.ChronoUnit
import me.hassandev.phantom.data.model.ClipDecision
import me.hassandev.phantom.data.model.ClipVerdict
import me.hassandev.phantom.data.model.Project
import me.hassandev.phantom.data.model.ShortClip
import me.hassandev.phantom.data.model.ShortStatus
import me.hassandev.phantom.data.model.youTubeVideoId
import me.hassandev.phantom.data.sheet.parseDate

enum class PublishKind { Video, Short }

/**
 * One dated thing from the sheet. The sheet has no time zone: its dates are wall-clock times, read
 * as the phone's own.
 */
data class PublishItem(
    val kind: PublishKind,
    val rowId: Long,
    val title: String,
    val date: LocalDate,
    /** Null when the sheet only has a date, which is always so for long videos. */
    val time: LocalTime?,
    val status: String,
    val published: Boolean,
    val url: String?,
) {
    val key: String get() = "$kind-$rowId"

    /** Not out yet. Without a time, the whole day counts. */
    fun isUpcoming(now: LocalDateTime): Boolean =
        !published && if (time == null) date >= now.toLocalDate() else date.atTime(time) >= now
}

/** Everything with a date, in publishing order. Rejected, discarded and replaced clips are out. */
fun publishItems(projects: List<Project>, clips: List<ShortClip>): List<PublishItem> {
    val videos = projects.mapNotNull { p ->
        val date = p.publishDate ?: return@mapNotNull null
        PublishItem(PublishKind.Video, p.id, p.displayTitle, date, null, p.status, p.isPublished, p.url.ifBlank { null })
    }
    val shorts = clips.mapNotNull { c ->
        val at = c.publishAt ?: return@mapNotNull null
        if (c.stage == ShortStatus.Rejected || c.decision == ClipDecision.Discarded || c.verdict == ClipVerdict.Replaced) return@mapNotNull null
        PublishItem(
            PublishKind.Short, c.id, c.displayTitle, at.toLocalDate(),
            // publishAt makes a bare date midnight; that isn't a time worth showing.
            at.toLocalTime().takeIf { parseDate(c.publishDateText) == null },
            c.status, c.stage == ShortStatus.Posted,
            c.postedUrls.firstOrNull { youTubeVideoId(it) != null } ?: c.postedUrls.firstOrNull(),
        )
    }
    return (videos + shorts).sortedWith(compareBy({ it.date }, { it.time ?: LocalTime.MIN }, { it.kind }))
}

sealed interface AgendaEntry {
    data class Day(val date: LocalDate, val items: List<PublishItem>) : AgendaEntry
    /** Days in a row with nothing on them, both ends included. */
    data class Gap(val from: LocalDate, val to: LocalDate) : AgendaEntry {
        val days: Int get() = ChronoUnit.DAYS.between(from, to).toInt() + 1
    }
}

/** A month split at today, so what's still ahead comes first. Today counts as ahead. */
data class Agenda(val ahead: List<AgendaEntry>, val earlier: List<AgendaEntry>)

/** Shorter gaps show in the month grid only; as rows they'd bury the videos. */
const val MIN_GAP_DAYS = 3

fun agenda(month: YearMonth, items: List<PublishItem>, today: LocalDate): Agenda {
    val byDate = items.groupBy { it.date }
    val split = today.coerceIn(month.atDay(1), month.atEndOfMonth().plusDays(1))
    return Agenda(
        ahead = entries(split, month.atEndOfMonth(), byDate),
        earlier = entries(month.atDay(1), split.minusDays(1), byDate),
    )
}

private fun entries(from: LocalDate, to: LocalDate, byDate: Map<LocalDate, List<PublishItem>>): List<AgendaEntry> = buildList {
    var gapStart = from
    fun closeGap(end: LocalDate) {
        val gap = AgendaEntry.Gap(gapStart, end)
        if (gap.days >= MIN_GAP_DAYS) add(gap)
    }
    var day = from
    while (day <= to) {
        byDate[day]?.let {
            closeGap(day.minusDays(1))
            add(AgendaEntry.Day(day, it))
            gapStart = day.plusDays(1)
        }
        day = day.plusDays(1)
    }
    closeGap(to)
}
