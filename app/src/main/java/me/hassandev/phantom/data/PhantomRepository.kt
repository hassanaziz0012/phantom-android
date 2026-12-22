package me.hassandev.phantom.data

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow
import me.hassandev.phantom.data.model.ClipDecision
import me.hassandev.phantom.data.model.Idea
import me.hassandev.phantom.data.model.IdeaDecision
import me.hassandev.phantom.data.model.PostStatus
import me.hassandev.phantom.data.model.Project
import me.hassandev.phantom.data.model.SheetTab
import me.hassandev.phantom.data.model.ShortClip
import me.hassandev.phantom.data.model.ShortReview
import me.hassandev.phantom.data.model.WrittenPost

/**
 * Everything the screens read and write. Reads come from the phone's copy of the sheet with unsent
 * edits applied, so they work offline and change the moment a write is made.
 *
 * Writes return as soon as the edit is stored; it's sent when there's a connection. Pass the object
 * the user was looking at. If the sheet holds something else by then, nothing is overwritten and the
 * edit shows up in [conflicts]. To undo a write, write the old value back: if the first one hasn't
 * been sent yet, the two cancel out.
 *
 * These are all the writes the app is allowed to make (docs/SPEC.md).
 */
interface PhantomRepository {
    /** In sheet order. Read-only: phantom owns this tab. */
    val projects: Flow<List<Project>>
    val ideas: Flow<List<Idea>>
    val archivedIdeas: Flow<List<Idea>>
    val clips: Flow<List<ShortClip>>
    val posts: Flow<List<WrittenPost>>

    val syncStatus: StateFlow<SyncStatus>
    /** Edits waiting to be sent. */
    val pendingCount: Flow<Int>
    val conflicts: Flow<List<EditConflict>>

    /** Sends waiting edits, then reads the whole sheet. Never throws: problems show in [syncStatus]. */
    suspend fun refresh()

    /** Null [decision] clears it. Null [reason] leaves the reason as it is. */
    suspend fun decideIdea(idea: Idea, decision: IdeaDecision?, reason: String? = null)
    suspend fun setIdeaReason(idea: Idea, reason: String)
    /** Adds a row with Source Type "Own idea". */
    suspend fun addIdea(text: String, source: String = "", formats: List<String> = emptyList())

    /** Null clears the decision. */
    suspend fun decideClip(clip: ShortClip, decision: ClipDecision?)
    /** Only for a clip where [ShortClip.canReview]; throws IllegalArgumentException otherwise. */
    suspend fun reviewShort(clip: ShortClip, review: ShortReview)
    suspend fun setShortTitle(clip: ShortClip, title: String)
    suspend fun setShortNotes(clip: ShortClip, notes: String)

    /** The text can't be blank. */
    suspend fun setPostText(post: WrittenPost, text: String)
    suspend fun setPostStatus(post: WrittenPost, status: PostStatus)
    /** Saves where the post was published and sets its status to Posted. A blank [url] only removes the link. */
    suspend fun setPostLink(post: WrittenPost, url: String)
    /** Adds a row with Status Draft. */
    suspend fun addDraft(text: String, platform: String)

    /** [keepMine] writes the user's value over the sheet's (only when [EditConflict.canKeepMine]); false drops the edit. */
    suspend fun resolveConflict(conflict: EditConflict, keepMine: Boolean)
}

data class SyncStatus(
    val syncing: Boolean = false,
    /** When the sheet was last read in full, epoch millis. */
    val lastSyncAt: Long? = null,
    /** Why the last sync or send failed, for showing as is. */
    val error: String? = null,
    /** Google wants the user to sign in again; edits wait until then. */
    val needsSignIn: Boolean = false,
    /** Tabs that couldn't be read (missing or renamed), with the reason. The phone keeps its old copy of them. */
    val tabProblems: Map<SheetTab, String> = emptyMap(),
)

/** An edit that wasn't written because the sheet no longer matches what the user saw. */
data class EditConflict(
    val editId: Long,
    val tab: SheetTab,
    /** The idea, clip or post it's about. */
    val label: String,
    val reason: ConflictReason,
    val changes: List<ConflictChange>,
    /** Google's message when [reason] is Refused. */
    val message: String? = null,
) {
    val canKeepMine: Boolean get() = reason == ConflictReason.Changed || reason == ConflictReason.Refused
}

/** [before] is what the user saw, [mine] what they set, [current] what the sheet holds now (null if the row is gone). */
data class ConflictChange(val column: String, val before: String, val mine: String, val current: String?)

enum class ConflictReason {
    /** Someone else changed the cell first. */
    Changed,
    /** The row was archived, deleted or rewritten. */
    RowGone,
    /** The Short moved on (scheduled or posted), so its status is phantom's now. */
    NotAllowed,
    /** Google refused the write, or the column is missing. */
    Refused,
}
