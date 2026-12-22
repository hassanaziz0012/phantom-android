package me.hassandev.phantom.ui.shorts

import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.roundToInt
import me.hassandev.phantom.data.model.ClipDecision
import me.hassandev.phantom.data.model.ClipVerdict
import me.hassandev.phantom.data.model.Project
import me.hassandev.phantom.data.model.ShortClip
import me.hassandev.phantom.data.model.ShortReview
import me.hassandev.phantom.data.model.ShortStatus

/** YouTube's limit. The title written here is the one phantom renders and uploads. */
const val MAX_TITLE = 100

/** Counted as phantom counts it, so an emoji is one. */
fun titleLength(title: String): Int = title.codePointCount(0, title.length)

/** The clips of one long video. */
data class ClipGroup(val project: String, val clips: List<ShortClip>)

/** The ranker's order: its own ranking, then the unranked by score, with dropped clips last. */
private val rankOrder = compareBy<ShortClip>({ it.isDropped }, { it.rank ?: Int.MAX_VALUE }, { -(it.score ?: 0.0) })

/** By long video, newest first: phantom adds new clips at the bottom of the sheet. */
private fun List<ShortClip>.byProject(all: List<ShortClip>): List<ClipGroup> {
    val newest = all.withIndex().associate { (i, clip) -> clip.project to i }
    return groupBy { it.project }.map { (project, clips) -> ClipGroup(project, clips.sortedWith(rankOrder)) }
        .sortedByDescending { newest[it.project] }
}

fun clipsToPick(all: List<ShortClip>, showDropped: Boolean): List<ClipGroup> =
    all.filter { it.needsPick || (showDropped && it.isUndecided) }.byProject(all)

fun droppedCount(all: List<ShortClip>): Int = all.count { it.isUndecided && it.isDropped }

fun shortsToApprove(all: List<ShortClip>): List<ShortClip> = all.filter { it.needsApproval }.byProject(all).flatMap { it.clips }

/** Where a clip stands, for browsing: its status, or the decision while it's still a candidate. */
fun ShortClip.shelf(): String = when {
    status.isNotBlank() && stage != ShortStatus.Candidate -> stage?.label ?: status
    decisionText.isNotBlank() -> decision?.label ?: decisionText
    else -> UNDECIDED
}

const val UNDECIDED = "Undecided"

private val shelfOrder = listOf(
    ClipDecision.Selected.label, ShortStatus.Rendered.label, ShortStatus.Approved.label, ShortStatus.Scheduled.label,
    ShortStatus.Posted.label, ShortStatus.Rejected.label, ClipDecision.Discarded.label, UNDECIDED,
)

/** Every clip by where it stands, unknown statuses last. Candidates an older plan left behind are out. */
fun shelves(all: List<ShortClip>): List<Pair<String, List<ShortClip>>> =
    all.filterNot { it.verdict == ClipVerdict.Replaced && it.shelf() == UNDECIDED }.groupBy { it.shelf() }
        .map { (shelf, clips) ->
            val ranked = clips.byProject(all).flatMap { it.clips }
            shelf to when (shelf) {
                ShortStatus.Scheduled.label -> ranked.sortedWith(compareBy(nullsLast()) { it.publishAt })
                ShortStatus.Posted.label -> ranked.sortedWith(compareByDescending(nullsFirst()) { it.publishAt })
                else -> ranked
            }
        }
        .sortedBy { (shelf, _) -> shelfOrder.indexOf(shelf).let { if (it < 0) shelfOrder.size else it } }

/**
 * The next Short in [queue] still waiting, going round to ones skipped earlier. Null when that was
 * the last. The one at [current] doesn't count: its new status may not have arrived yet.
 */
fun nextWaiting(queue: List<Long>, current: Int, clips: List<ShortClip>): Int? {
    val waiting = clips.filter { it.needsApproval }.mapTo(HashSet()) { it.id }
    return ((current + 1 until queue.size) + (0 until current)).firstOrNull { queue[it] in waiting }
}

/** A choice made in the picking list. [before] is the clip as it was then. */
data class Pick(val before: ShortClip, val decision: ClipDecision) {
    /** The clip as the choice left it, which is what undoing it is checked against. */
    val after: ShortClip get() = before.copy(decisionText = decision.label)
}

/** The latest pick that still stands; ones changed since, here or in the sheet, can't be undone any more. */
fun List<Pick>.lastStanding(clips: List<ShortClip>): Pick? {
    val now = clips.associateBy { it.id }
    return lastOrNull { now[it.before.id]?.decision == it.decision }
}

/** The long video's title, or its folder name when it isn't in the YouTube tab. */
fun projectTitle(project: String, projects: List<Project>): String =
    projects.firstOrNull { it.project.equals(project, ignoreCase = true) }?.displayTitle ?: project

fun durationText(seconds: Double): String {
    val s = seconds.roundToInt()
    return if (s < 60) "$s s" else "%d:%02d".format(s / 60, s % 60)
}

fun clock(ms: Long): String = (ms / 1000).let { "%d:%02d".format(it / 60, it % 60) }

private val publishFormat = DateTimeFormatter.ofPattern("EEE d MMM, HH:mm", Locale.ENGLISH)
/** Falls back to the sheet's own text, so an unexpected format still shows. */
fun ShortClip.publishText(): String = publishAt?.format(publishFormat) ?: publishDateText

private val sourceStart = Regex("""(?:(\d+):)?(\d+):(\d+)""")

/** The long video at the moment the clip starts. Null without a link. */
fun ShortClip.sourceLink(): String? {
    if (!longVideoUrl.startsWith("https://")) return null
    val (h, m, s) = sourceStart.find(sourceTimes)?.destructured ?: return longVideoUrl
    val seconds = (h.toIntOrNull() ?: 0) * 3600 + m.toInt() * 60 + s.toInt()
    return longVideoUrl + (if ('?' in longVideoUrl) "&" else "?") + "t=${seconds}s"
}

/** What a review button says the Short already is, if anything. */
fun ShortClip.isAlready(review: ShortReview) = stage == review.status
