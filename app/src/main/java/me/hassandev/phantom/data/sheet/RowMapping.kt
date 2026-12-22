package me.hassandev.phantom.data.sheet

import java.time.LocalDate
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.time.format.DateTimeFormatterBuilder
import java.util.Locale
import me.hassandev.phantom.data.model.Col
import me.hassandev.phantom.data.model.Idea
import me.hassandev.phantom.data.model.Project
import me.hassandev.phantom.data.model.ShortClip
import me.hassandev.phantom.data.model.WrittenPost
import me.hassandev.phantom.data.model.allUrls
import me.hassandev.phantom.data.model.number

/** A cached row with the unsent edits applied, ready to become a model. */
data class LocalRow(val id: Long, val cells: Cells, val pending: Boolean = false)

private fun LocalRow.text(column: String) = cells[column].orEmpty().trim()

fun LocalRow.toProject() = Project(
    id = id,
    project = text(Col.PROJECT),
    title = text(Col.TITLE),
    status = text(Col.STATUS),
    url = text(Col.URL),
    publishDateText = text(Col.PUBLISH_DATE),
    publishDate = parseDate(text(Col.PUBLISH_DATE)),
    platform = text(Col.PLATFORM),
    nextStep = text(Col.NEXT_STEP),
)

fun LocalRow.toIdea(archived: Boolean) = Idea(
    id = id,
    idea = text(Col.IDEA),
    source = text(Col.SOURCE),
    sourceType = text(Col.SOURCE_TYPE),
    scoreText = text(Col.CONFIDENCE),
    formats = text(Col.BEST_FORMATS).split(',').map { it.trim() }.filter { it.isNotEmpty() },
    decisionText = text(Col.DECISION),
    reason = text(Col.REASON),
    reviewed = text(Col.REVIEWED),
    archived = archived,
    pending = pending,
)

fun LocalRow.toPost() = WrittenPost(
    id = id,
    text = cells[Col.POST].orEmpty(),
    platform = text(Col.PLATFORM),
    status = text(Col.STATUS),
    url = text(Col.URL),
    media = text(Col.MEDIA),
    pending = pending,
)

fun LocalRow.toClip() = ShortClip(
    id = id,
    project = text(Col.PROJECT),
    clipId = text(Col.CLIP_ID),
    rank = text(Col.RANK).number()?.toInt(),
    scoreText = text(Col.SCORE),
    verdictText = text(Col.VERDICT),
    durationSeconds = text(Col.DURATION).number(),
    decisionText = text(Col.DECISION),
    status = text(Col.STATUS),
    title = text(Col.TITLE),
    hookLine = text(Col.HOOK_LINE),
    hook = text(Col.HOOK),
    alone = text(Col.ALONE),
    payoff = text(Col.PAYOFF),
    pull = text(Col.PULL),
    idea = text(Col.IDEA),
    reason = text(Col.REASON),
    transcript = text(Col.TRANSCRIPT),
    sourceTimes = text(Col.SOURCE_TIMES),
    bRoll = text(Col.B_ROLL),
    shortPath = text(Col.SHORT_PATH),
    longVideoUrl = text(Col.LONG_VIDEO_URL),
    postedUrls = allUrls(text(Col.POSTED_URLS)),
    publishDateText = text(Col.PUBLISH_DATE),
    publishAt = parseDateTime(text(Col.PUBLISH_DATE)),
    notes = text(Col.NOTES),
    driveFileId = text(Col.DRIVE_FILE_ID).ifEmpty { null },
    pending = pending,
)

private fun pattern(p: String): DateTimeFormatter =
    DateTimeFormatterBuilder().parseCaseInsensitive().appendPattern(p).toFormatter(Locale.ENGLISH)

// The formats phantom itself accepts for this column, in the same order.
private val dateFormats = listOf("yyyy-M-d", "MMMM d, yyyy", "MMM d, yyyy", "M/d/yyyy", "d/M/yyyy").map(::pattern)
private val dateTimeFormats = listOf("yyyy-M-d H:mm", "yyyy-M-d H:mm:ss", "M/d/yyyy H:mm", "M/d/yyyy H:mm:ss").map(::pattern)

fun parseDate(text: String): LocalDate? =
    dateFormats.firstNotNullOfOrNull { f -> runCatching { LocalDate.parse(text.trim(), f) }.getOrNull() }

/** A date without a time counts as midnight. */
fun parseDateTime(text: String): LocalDateTime? {
    val clean = text.trim().replace('T', ' ')
    return dateTimeFormats.firstNotNullOfOrNull { f -> runCatching { LocalDateTime.parse(clean, f) }.getOrNull() }
        ?: parseDate(clean)?.atStartOfDay()
}
