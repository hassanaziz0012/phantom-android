package me.hassandev.phantom.ui.shorts

import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import me.hassandev.phantom.data.fake.FakePhantomRepository
import me.hassandev.phantom.data.model.ClipDecision
import me.hassandev.phantom.data.model.ShortClip
import me.hassandev.phantom.data.model.ShortReview
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ShortsListsTest {
    private var id = 0L
    private fun clip(
        name: String, project: String = "p", rank: Int? = null, score: String = "", verdict: String = "keep", decision: String = "",
        status: String = "Candidate", publish: String = "", times: String = "", url: String = "",
    ) = ShortClip(
        id = ++id, project = project, clipId = name, rank = rank, scoreText = score, verdictText = verdict, durationSeconds = null, decisionText = decision,
        status = status, title = "", hookLine = "", hook = "", alone = "", payoff = "", pull = "", idea = "", reason = "", transcript = "", sourceTimes = times,
        bRoll = "", shortPath = "", longVideoUrl = url, postedUrls = emptyList(), publishDateText = publish,
        publishAt = me.hassandev.phantom.data.sheet.parseDateTime(publish), notes = "", driveFileId = null,
    )
    private fun List<ShortClip>.names() = map { it.clipId }

    @Test fun picksAreGroupedNewestVideoFirstInRankOrder() {
        val clips = listOf(
            clip("a2", "old", 2), clip("a1", "old", 1), clip("low", "old", null, "3", "drop"), clip("high", "old", null, "4", "drop"),
            clip("b1", "new", 1), clip("chosen", "new", 2, decision = "Selected"), clip("gone", "new", null, verdict = "replaced"), clip("odd", "new", 3, verdict = "unsure"),
        )
        val groups = clipsToPick(clips, showDropped = false)
        assertEquals(listOf("new", "old"), groups.map { it.project })
        assertEquals(listOf(listOf("b1", "odd"), listOf("a1", "a2")), groups.map { it.clips.names() })
        assertEquals(listOf("a1", "a2", "high", "low"), clipsToPick(clips, showDropped = true)[1].clips.names())
        assertEquals(2, droppedCount(clips))
    }

    @Test fun aVideoWithOnlyDroppedClipsShowsOnRequest() {
        val clips = listOf(clip("x", verdict = "drop"))
        assertEquals(emptyList<ClipGroup>(), clipsToPick(clips, false))
        assertEquals(listOf("x"), clipsToPick(clips, true).single().clips.names())
    }

    @Test fun shelvesFollowTheClipsWayAndKeepUnknownStatuses() {
        val shelves = shelves(
            listOf(
                clip("later", status = "Scheduled", publish = "2026-12-30 18:00"), clip("undated", status = "Scheduled"), clip("sooner", status = "Scheduled", publish = "2026-12-29 18:00"),
                clip("first", status = "Posted", publish = "2026-12-01 18:00"), clip("latest", status = "Posted", publish = "2026-12-05 18:00"),
                clip("strange", status = "On hold"), clip("sel", decision = "Selected"), clip("no", decision = "Discarded"),
                clip("replaced", verdict = "replaced"), clip("kept", verdict = "replaced", status = "Approved"), clip("open"),
            ),
        )
        assertEquals(listOf("Selected", "Approved", "Scheduled", "Posted", "Discarded", UNDECIDED, "On hold"), shelves.map { it.first })
        val byName = shelves.toMap()
        assertEquals(listOf("sooner", "later", "undated"), byName["Scheduled"]!!.names())
        assertEquals(listOf("latest", "first"), byName["Posted"]!!.names())
    }

    @Test fun reviewingMovesOnThenComesBackToSkippedOnes() {
        val a = clip("a", status = "Rendered"); val b = clip("b", status = "Rendered"); val c = clip("c", status = "Rendered")
        val queue = listOf(a.id, b.id, c.id)
        assertEquals(1, nextWaiting(queue, 0, listOf(a, b, c)))
        assertEquals(2, nextWaiting(queue, 0, listOf(a, b.copy(status = "Approved"), c)))
        assertEquals("a was skipped", 0, nextWaiting(queue, 2, listOf(a, b.copy(status = "Rejected"), c)))
        assertNull("the current one doesn't count", nextWaiting(queue, 2, listOf(a.copy(status = "Approved"), c)))
    }

    @Test fun undoWalksBackThroughThePicks() = runTest {
        val repo = FakePhantomRepository()
        val picks = Picks()
        suspend fun clips() = repo.clips.first()
        val (one, two) = clips().filter { it.needsPick }
        picks.decide(repo, one, ClipDecision.Selected)
        picks.decide(repo, two, ClipDecision.Discarded)
        picks.undo(repo, picks.last(clips())!!)
        assertEquals("", clips().first { it.id == two.id }.decisionText)
        assertEquals("Selected", clips().first { it.id == one.id }.decisionText)
        picks.undo(repo, picks.last(clips())!!)
        assertEquals(one, clips().first { it.id == one.id })
        assertNull(picks.last(clips()))
    }

    @Test fun aPickChangedElsewhereCantBeUndone() {
        val a = clip("a"); val b = clip("b")
        val picks = listOf(Pick(a, ClipDecision.Selected), Pick(b, ClipDecision.Selected))
        assertEquals("a", picks.lastStanding(listOf(a.copy(decisionText = "Selected"), b.copy(decisionText = "Discarded")))?.before?.clipId)
        assertNull(picks.lastStanding(emptyList()))
    }

    @Test fun savingTextsAndReviewingBothStick() = runTest {
        val repo = FakePhantomRepository()
        val seen = repo.clips.first().first { it.needsApproval }
        repo.saveClipTexts(seen, " New title ", "Louder")
        repo.reviewShort(seen, ShortReview.Reject)
        val now = repo.clips.first().first { it.id == seen.id }
        assertEquals(listOf("New title", "Louder", "Rejected"), listOf(now.title, now.notes, now.status))
    }

    @Test fun titlesAreCountedLikePhantomDoes() {
        assertEquals(3, titleLength("a🎹b"))
    }

    @Test fun textsReadWell() {
        assertEquals(listOf("42 s", "1:05"), listOf(durationText(41.5), durationText(65.0)))
        assertEquals("Tue 29 Dec, 18:30", clip("a", publish = "2026-12-29 18:30").publishText())
        assertEquals("some day", clip("a", publish = "some day").publishText())
        assertEquals("https://youtu.be/x?t=190s", clip("a", times = "03:10.4-03:52.0, 05:00.0-05:04.0", url = "https://youtu.be/x").sourceLink())
        assertEquals("https://www.youtube.com/watch?v=x&t=3725s", clip("a", times = "01:02:05.0-01:03:00.0", url = "https://www.youtube.com/watch?v=x").sourceLink())
        assertEquals("https://youtu.be/x", clip("a", url = "https://youtu.be/x").sourceLink())
        assertNull(clip("a", times = "03:10-03:52").sourceLink())
    }
}
