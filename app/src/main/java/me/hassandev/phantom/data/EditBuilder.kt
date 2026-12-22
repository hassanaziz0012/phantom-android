package me.hassandev.phantom.data

import me.hassandev.phantom.data.edit.CellChange
import me.hassandev.phantom.data.model.ClipDecision
import me.hassandev.phantom.data.model.Col
import me.hassandev.phantom.data.model.Idea
import me.hassandev.phantom.data.model.IdeaDecision
import me.hassandev.phantom.data.model.PostStatus
import me.hassandev.phantom.data.model.SheetTab
import me.hassandev.phantom.data.model.ShortClip
import me.hassandev.phantom.data.model.ShortReview
import me.hassandev.phantom.data.model.WrittenPost
import me.hassandev.phantom.data.sheet.Cells
import me.hassandev.phantom.data.sheet.sameText

const val OWN_IDEA = "Own idea"

/** Turns the repository's writes into cell changes, so the real and the fake repository follow the same rules. */
abstract class EditBuilder : PhantomRepository {
    /** [key] and [prefer] identify the row by what the user saw. [changes] is never empty. */
    protected abstract suspend fun edit(tab: SheetTab, rowId: Long, key: Cells, prefer: Cells, label: String, changes: List<CellChange>)
    protected abstract suspend fun append(tab: SheetTab, cells: Cells, label: String)

    override suspend fun decideIdea(idea: Idea, decision: IdeaDecision?, reason: String?) = editIdea(
        idea,
        listOfNotNull(
            CellChange(Col.DECISION, idea.decisionText, decision?.label.orEmpty()),
            reason?.let { CellChange(Col.REASON, idea.reason, it.trim()) },
        ),
    )

    override suspend fun setIdeaReason(idea: Idea, reason: String) =
        editIdea(idea, listOf(CellChange(Col.REASON, idea.reason, reason.trim())))

    private suspend fun editIdea(idea: Idea, changes: List<CellChange>) {
        require(!idea.archived) { "Archived ideas are read-only" }
        // Two rows can hold the same idea; the decision says which one the user was looking at.
        val prefer = mapOf(Col.DECISION to idea.decisionText)
        change(SheetTab.Ideas, idea.id, mapOf(Col.IDEA to idea.idea, Col.SOURCE to idea.source), idea.idea, changes, prefer)
    }

    override suspend fun addIdea(text: String, source: String, formats: List<String>) {
        require(text.isNotBlank()) { "An idea needs some text" }
        val cells = mapOf(
            Col.IDEA to text.trim(),
            Col.SOURCE to source.trim(),
            Col.SOURCE_TYPE to OWN_IDEA,
            Col.BEST_FORMATS to formats.joinToString(", "),
        )
        append(SheetTab.Ideas, cells.filterValues { it.isNotEmpty() }, label = text.trim())
    }

    override suspend fun decideClip(clip: ShortClip, decision: ClipDecision?) =
        editClip(clip, CellChange(Col.DECISION, clip.decisionText, decision?.label.orEmpty()))

    override suspend fun reviewShort(clip: ShortClip, review: ShortReview) {
        require(clip.canReview) { "A Short that is \"${clip.status}\" can't be approved or rejected" }
        editClip(clip, CellChange(Col.STATUS, clip.status, review.status.label))
    }

    override suspend fun setShortTitle(clip: ShortClip, title: String) = editClip(clip, CellChange(Col.TITLE, clip.title, title.trim()))
    override suspend fun setShortNotes(clip: ShortClip, notes: String) = editClip(clip, CellChange(Col.NOTES, clip.notes, notes.trim()))

    private suspend fun editClip(clip: ShortClip, change: CellChange) =
        change(SheetTab.Shorts, clip.id, mapOf(Col.PROJECT to clip.project, Col.CLIP_ID to clip.clipId), clip.displayTitle, listOf(change))

    override suspend fun setPostText(post: WrittenPost, text: String) {
        require(text.isNotBlank()) { "A post can't be empty" }
        editPost(post, CellChange(Col.POST, post.text, clean(text)))
    }

    override suspend fun setPostStatus(post: WrittenPost, status: PostStatus) =
        editPost(post, CellChange(Col.STATUS, post.status, status.label))

    override suspend fun setPostLink(post: WrittenPost, url: String) {
        val link = CellChange(Col.URL, post.url, url.trim())
        if (url.isBlank()) editPost(post, link)
        else editPost(post, link, CellChange(Col.STATUS, post.status, PostStatus.Posted.label))
    }

    override suspend fun addDraft(text: String, platform: String) {
        require(text.isNotBlank()) { "A post can't be empty" }
        val cells = mapOf(Col.POST to clean(text), Col.PLATFORM to platform.trim(), Col.STATUS to PostStatus.Draft.label)
        append(SheetTab.Written, cells, label = firstLine(text))
    }

    private suspend fun editPost(post: WrittenPost, vararg changes: CellChange) =
        change(SheetTab.Written, post.id, mapOf(Col.POST to post.text, Col.PLATFORM to post.platform), firstLine(post.text), changes.toList())

    private suspend fun change(tab: SheetTab, rowId: Long, key: Cells, label: String, changes: List<CellChange>, prefer: Cells = emptyMap()) {
        val real = changes.filterNot { sameText(it.expected, it.new) }
        if (real.isNotEmpty()) edit(tab, rowId, key, prefer, label, real)
    }

    private fun clean(text: String) = text.replace("\r\n", "\n").trim()
    private fun firstLine(text: String) = text.trim().lineSequence().first().take(80)
}
