package me.hassandev.phantom.ui.ideas

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import me.hassandev.phantom.data.PhantomRepository
import me.hassandev.phantom.data.model.Idea
import me.hassandev.phantom.data.model.IdeaDecision
import me.hassandev.phantom.data.sheet.sameText

/** A decision that can be undone. [idea] is how it was before; null [decision] cleared it. */
data class Decided(val idea: Idea, val decision: IdeaDecision?)

data class IdeasState(
    val loaded: Boolean = false,
    val ideas: List<Idea> = emptyList(),
    val archive: List<Idea> = emptyList(),
    /** Undecided ideas in the order they're asked about. */
    val deck: List<Idea> = emptyList(),
    /** Oldest first. */
    val history: List<Decided> = emptyList(),
) {
    val last: Decided? get() = history.lastOrNull()
    fun find(id: Long): Idea? = ideas.firstOrNull { it.id == id }
}

/**
 * Deciding on ideas, for the deck and the list. Main thread only.
 *
 * A decision changes [state] before [decide] returns, so the next swipe already sees the next card,
 * and is written behind it, in order. Until a write has settled, the user's value covers whatever the
 * repository says: its flow may still deliver a copy from before the write.
 */
class IdeaReview(
    private val repo: PhantomRepository,
    private val scope: CoroutineScope,
    /** Says something went wrong. */
    private val say: (String) -> Unit,
) {
    var state by mutableStateOf(IdeasState())
        private set

    private class Local(val decision: String?, val reason: String?, val token: Long)

    private var stored = emptyList<Idea>()
    private val local = HashMap<Long, Local>()
    private var order = emptyList<Long>()
    private var lastToken = 0L
    private val writes = Mutex()

    init {
        scope.launch { repo.ideas.collect { stored = it; update(state.copy(loaded = true)) } }
        scope.launch { repo.archivedIdeas.collect { state = state.copy(archive = it) } }
    }

    /** False when there was nothing to do: the idea is gone or already says so. */
    fun decide(id: Long, decision: IdeaDecision?): Boolean {
        val idea = state.find(id) ?: return false
        if (sameText(idea.decisionText, decision?.label.orEmpty())) return false
        write(id, decision = decision?.label.orEmpty(), history = state.history + Decided(idea, decision)) {
            repo.decideIdea(idea, decision)
            null
        }
        return true
    }

    /** Takes back the last decision and returns it. A reason written in the meantime stays with the idea. */
    fun undo(): Decided? {
        val step = state.last ?: return null
        val before = step.idea
        if (before.needsReview) order = listOf(before.id) + (order - before.id)
        write(before.id, decision = before.decisionText, history = state.history.dropLast(1)) {
            // The write may have been sent, refused or overtaken by now, so look at the stored value first.
            val now = repo.ideas.first()
            val target = undoTarget(now, step)
            if (target != null) repo.decideIdea(target, before.decision)
            val done = target != null || now.any { it.id == before.id && sameText(it.decisionText, before.decisionText) }
            if (done) null else "That idea has changed in the sheet since"
        }
        return step
    }

    fun setReason(id: Long, reason: String) {
        val idea = state.find(id) ?: return
        if (sameText(idea.reason, reason)) return
        write(id, reason = reason.trim()) {
            repo.setIdeaReason(idea, reason)
            null
        }
    }

    /** [block] returns what went wrong, if anything; the repository's own value shows again then. */
    private fun write(id: Long, decision: String? = null, reason: String? = null, history: List<Decided> = state.history, block: suspend () -> String?) {
        val token = ++lastToken
        val earlier = local[id]
        local[id] = Local(decision ?: earlier?.decision, reason ?: earlier?.reason, token)
        update(state.copy(history = history))
        // Undispatched and not cancellable: leaving the screen right after a swipe can't lose it.
        scope.launch(start = CoroutineStart.UNDISPATCHED) {
            val problem = withContext(NonCancellable) {
                try {
                    writes.withLock { block() }
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Exception) {
                    "Couldn't save that. Try again."
                }
            }
            if (problem != null) say(problem) else delay(SETTLE_MS)
            if (local[id]?.token == token) {
                local.remove(id)
                update()
            }
        }
    }

    private fun update(base: IdeasState = state) {
        val ideas = stored.map { idea ->
            val mine = local[idea.id] ?: return@map idea
            idea.copy(decisionText = mine.decision ?: idea.decisionText, reason = mine.reason ?: idea.reason)
        }
        val open = ideas.filter { it.needsReview }.associateBy { it.id }
        // New arrivals go to the back: the card being read never changes under the finger.
        val known = order.filter { it in open }
        order = known + (open.values.toList().byScore().map { it.id } - known.toSet())
        state = base.copy(ideas = ideas, deck = order.map { open.getValue(it) })
    }

    private companion object {
        /** How long the repository's flow gets to catch up with a finished write. */
        const val SETTLE_MS = 1_000L
    }
}

/**
 * The row to undo [step] on: the one that still holds the decision. Two rows with the same idea and
 * source can't be told apart in the sheet, so after a sync they may have swapped ids; if ours is
 * already back to what it was, the decision is on the twin.
 */
internal fun undoTarget(now: List<Idea>, step: Decided): Idea? {
    val mine = step.decision?.label.orEmpty()
    val row = now.firstOrNull { it.id == step.idea.id } ?: return null
    if (sameText(row.decisionText, mine)) return row
    if (!sameText(row.decisionText, step.idea.decisionText)) return null
    return now.firstOrNull { sameText(it.idea, row.idea) && sameText(it.source, row.source) && sameText(it.decisionText, mine) }
}

class IdeasViewModel(repo: PhantomRepository, say: (String) -> Unit) : ViewModel() {
    val review = IdeaReview(repo, viewModelScope, say)
}
