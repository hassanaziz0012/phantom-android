package me.hassandev.phantom.data.model

import java.time.LocalDate
import java.time.LocalDateTime

/**
 * What the screens show. Each object is one sheet row with the user's unsent edits already applied
 * ([pending] is true while one waits). [id] is local to this phone and survives syncs, so it's safe
 * for navigation and list keys. Statuses keep the sheet's text, and the typed value beside it is
 * null when the sheet holds something this version doesn't know.
 *
 * Pass the object the user was looking at to the repository's write functions: its values are what
 * the write is checked against.
 */
data class Project(
    val id: Long,
    val project: String,
    val title: String,
    val status: String,
    val url: String,
    val publishDateText: String,
    val publishDate: LocalDate?,
    val platform: String,
    /** What to do next, written by phantom. Empty when the sheet doesn't have it. */
    val nextStep: String = "",
) {
    val stage: ProjectStage? get() = ProjectStage.entries.byLabel(status)
    val isArchived: Boolean get() = stage == ProjectStage.Archived
    val displayTitle: String get() = title.ifBlank { project }
    val isPublished: Boolean get() = stage in ProjectStage.published
    /** YouTube's own thumbnail, for published videos only: it doesn't exist publicly before that. */
    val thumbnailUrl: String? get() = youTubeVideoId(url)?.takeIf { isPublished }?.let { "https://i.ytimg.com/vi/$it/hqdefault.jpg" }
}

enum class ProjectStage(override val label: String) : Labelled {
    New("New"),
    Scripted("Scripted"),
    AddedThumbnail("Added Thumbnail"),
    Recorded("Recorded"),
    Reviewed("Reviewed"),
    ReadyToSchedule("Ready to Schedule"),
    Scheduled("Scheduled"),
    Uploaded("Uploaded"),
    NeedsRepackaging("Needs Repackaging"),
    Repurpose("Repurpose"),
    Archived("Archived");

    companion object {
        val published = setOf(Uploaded, NeedsRepackaging, Repurpose, Archived)
    }
}

/** A row of Ideas, or of Ideas Archive when [archived]. */
data class Idea(
    val id: Long,
    val idea: String,
    /** The raw cell: usually "comment - url". */
    val source: String,
    val sourceType: String,
    val scoreText: String,
    val formats: List<String>,
    val decisionText: String,
    val reason: String,
    /** When it was archived, as the sheet shows it. Empty in the Ideas tab. */
    val reviewed: String = "",
    val archived: Boolean = false,
    val pending: Boolean = false,
) {
    val decision: IdeaDecision? get() = IdeaDecision.entries.byLabel(decisionText)
    val score: Double? get() = scoreText.number()
    val sourceUrl: String? get() = firstUrl(source)
    /** The source without its link: the viewer's comment, for ideas that came from one. */
    val sourceText: String get() = sourceUrl?.let { source.replace(it, "").trim().removeSuffix("-").trim() } ?: source
    val needsReview: Boolean get() = !archived && decisionText.isBlank()
}

enum class IdeaDecision(override val label: String) : Labelled { Yes("Yes"), No("No"), Maybe("Maybe") }

data class WrittenPost(
    val id: Long,
    /** Markdown. */
    val text: String,
    val platform: String,
    val status: String,
    val url: String,
    val media: String,
    val pending: Boolean = false,
) {
    val stage: PostStatus? get() = PostStatus.entries.byLabel(status)
    val isDraft: Boolean get() = stage == PostStatus.Draft || status.isBlank()
    /** The post without markdown, for copying and sharing. */
    val cleanText: String get() = markdownToPlainText(text)
}

enum class PostStatus(override val label: String) : Labelled { Draft("Draft"), Reviewed("Reviewed"), Posted("Posted") }

/** A row of Short Videos: a candidate clip, and later the rendered Short. */
data class ShortClip(
    val id: Long,
    val project: String,
    val clipId: String,
    val rank: Int?,
    val scoreText: String,
    val verdictText: String,
    val durationSeconds: Double?,
    val decisionText: String,
    val status: String,
    val title: String,
    val hookLine: String,
    /** Sub-scores and texts as the sheet has them. */
    val hook: String,
    val alone: String,
    val payoff: String,
    val pull: String,
    val idea: String,
    val reason: String,
    val transcript: String,
    val sourceTimes: String,
    val bRoll: String,
    val shortPath: String,
    val longVideoUrl: String,
    val postedUrls: List<String>,
    val publishDateText: String,
    val publishAt: LocalDateTime?,
    val notes: String,
    /** The rendered Short in Drive; null until phantom has uploaded it. */
    val driveFileId: String?,
    val pending: Boolean = false,
) {
    val score: Double? get() = scoreText.number()
    val verdict: ClipVerdict? get() = ClipVerdict.entries.byLabel(verdictText)
    val decision: ClipDecision? get() = ClipDecision.entries.byLabel(decisionText)
    val stage: ShortStatus? get() = ShortStatus.entries.byLabel(status)
    val displayTitle: String get() = title.ifBlank { hookLine.ifBlank { clipId } }

    /** A candidate without a decision, whatever the ranker thought of it. Clips replaced by a new plan are out. */
    val isUndecided: Boolean
        get() = decisionText.isBlank() && (status.isBlank() || stage == ShortStatus.Candidate) && verdict != ClipVerdict.Replaced
    /** One the ranker dropped: hidden behind "Show dropped". */
    val isDropped: Boolean get() = verdict == ClipVerdict.Drop
    /** What the user is asked to pick from: undecided keep and maybe clips. */
    val needsPick: Boolean get() = isUndecided && !isDropped
    /** Rendered and waiting for Approved or Rejected. */
    val needsApproval: Boolean get() = stage == ShortStatus.Rendered
    /** Whether the app may set Approved or Rejected; once scheduled or posted it's phantom's. */
    val canReview: Boolean get() = stage in ShortStatus.reviewable
}

enum class ClipVerdict(override val label: String) : Labelled { Keep("keep"), Maybe("maybe"), Drop("drop"), Replaced("replaced") }
enum class ClipDecision(override val label: String) : Labelled { Selected("Selected"), Discarded("Discarded") }
enum class ShortStatus(override val label: String) : Labelled {
    Candidate("Candidate"), Rendered("Rendered"), Approved("Approved"), Rejected("Rejected"), Scheduled("Scheduled"), Posted("Posted");

    companion object {
        /** The only statuses the app may change. */
        val reviewable = setOf(Rendered, Approved, Rejected)
    }
}

/** The two statuses the app may set on a Short. */
enum class ShortReview(val status: ShortStatus) { Approve(ShortStatus.Approved), Reject(ShortStatus.Rejected) }

/** An enum whose [label] is the text in the sheet. */
interface Labelled { val label: String }

fun <E : Labelled> Iterable<E>.byLabel(text: String): E? = firstOrNull { it.label.equals(text.trim(), ignoreCase = true) }

private val videoId = Regex("""(?:[?&]v=|youtu\.be/|/shorts/|/video/|/embed/|/live/)([A-Za-z0-9_-]{11})(?![A-Za-z0-9_-])""")
fun youTubeVideoId(url: String): String? = videoId.find(url)?.groupValues?.get(1)

private val urlPattern = Regex("""https?://[^\s,]+""")
internal fun firstUrl(text: String): String? = urlPattern.find(text)?.value
internal fun allUrls(text: String): List<String> = urlPattern.findAll(text).map { it.value }.toList()
internal fun String.number(): Double? = trim().removeSuffix("%").replace(',', '.').toDoubleOrNull()
