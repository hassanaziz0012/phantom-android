package me.hassandev.phantom.data.model

/**
 * The tabs of the content calendar. [keys] are the columns that identify a row, since row numbers move.
 * [states] say what still waits for the user: without them everything would look undecided.
 */
enum class SheetTab(val title: String, val keys: List<String>, val states: List<String> = emptyList()) {
    YouTube("YouTube", listOf(Col.PROJECT), listOf(Col.STATUS)),
    Ideas("Ideas", listOf(Col.IDEA, Col.SOURCE), listOf(Col.DECISION)),
    IdeasArchive("Ideas Archive", listOf(Col.IDEA, Col.SOURCE)),
    Written("Written", listOf(Col.POST, Col.PLATFORM), listOf(Col.STATUS)),
    Shorts("Short Videos", listOf(Col.PROJECT, Col.CLIP_ID), listOf(Col.DECISION, Col.STATUS)),
}

/** Column headers, exactly as row 1 of the tabs spells them. */
object Col {
    const val PROJECT = "Project"
    const val TITLE = "Title"
    const val STATUS = "Status"
    const val URL = "URL"
    const val PUBLISH_DATE = "Publish Date"
    const val PLATFORM = "Platform"
    const val NEXT_STEP = "Next step"

    const val IDEA = "Idea"
    const val SOURCE = "Source"
    const val SOURCE_TYPE = "Source Type"
    const val CONFIDENCE = "Confidence Score"
    const val BEST_FORMATS = "Best Formats"
    const val DECISION = "Decision"
    const val REASON = "Reason"
    const val REVIEWED = "Reviewed"

    const val POST = "Post"
    const val MEDIA = "Media"

    const val CLIP_ID = "Clip ID"
    const val RANK = "Rank"
    const val SCORE = "Score"
    const val VERDICT = "Verdict"
    const val DURATION = "Duration (s)"
    const val HOOK_LINE = "Hook line"
    const val HOOK = "Hook"
    const val ALONE = "Alone"
    const val PAYOFF = "Payoff"
    const val PULL = "Pull"
    const val TRANSCRIPT = "Transcript"
    const val SOURCE_TIMES = "Source times"
    const val B_ROLL = "B-roll"
    const val SHORT_PATH = "Short path"
    const val LONG_VIDEO_URL = "Long video URL"
    const val POSTED_URLS = "Posted URLs"
    const val NOTES = "Notes"
    const val DRIVE_FILE_ID = "Drive file ID"
}
