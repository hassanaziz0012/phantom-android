package me.hassandev.phantom.ui.ideas

import androidx.compose.animation.core.AnimationSpec
import androidx.compose.animation.core.VectorConverter
import androidx.compose.animation.core.animate
import androidx.compose.foundation.ScrollState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import kotlin.math.abs
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import me.hassandev.phantom.data.model.IdeaDecision

/** When a drag becomes a decision. Distances in px, speeds in px per second. */
class SwipeRules(private val side: Float, private val up: Float, private val flingSpeed: Float, private val flingTravel: Float) {
    fun direction(offset: Offset): IdeaDecision? = when {
        -offset.y > abs(offset.x) -> IdeaDecision.Maybe
        offset.x > 0 -> IdeaDecision.Yes
        offset.x < 0 -> IdeaDecision.No
        else -> null
    }

    /** From 0 to 1, where letting go decides. */
    fun progress(offset: Offset): Float {
        val decision = direction(offset) ?: return 0f
        return (along(decision, offset) / if (decision == IdeaDecision.Maybe) up else side).coerceIn(0f, 1f)
    }

    /** What letting go here does: far enough decides, so does a flick the same way, and a flick back never does. */
    fun release(offset: Offset, velocity: Offset, flicks: Boolean = true): IdeaDecision? {
        val decision = direction(offset) ?: return null
        val speed = along(decision, velocity)
        return decision.takeIf {
            speed > -flingSpeed && (progress(offset) >= 1f || (flicks && speed >= flingSpeed && along(decision, offset) >= flingTravel))
        }
    }

    private fun along(decision: IdeaDecision, v: Offset) = when (decision) {
        IdeaDecision.Yes -> v.x
        IdeaDecision.No -> -v.x
        IdeaDecision.Maybe -> -v.y
    }
}

/** Where a card is. A drag, a spring back and the flight out share it, so each can take over from the other at any point. */
class CardMotion(start: Offset = Offset.Zero) {
    var offset by mutableStateOf(start)
        private set
    val scroll = ScrollState(0)
    /** When the text was last scrolled by hand, so a scroll that runs into the end isn't taken for a swipe. */
    var scrolledAt = 0L
    private var job: Job? = null

    fun stop() { job?.cancel() }

    fun drag(delta: Offset) {
        stop()
        // Down means nothing, so it resists.
        val y = offset.y + if (offset.y + delta.y > 0) delta.y * 0.3f else delta.y
        offset = Offset(offset.x + delta.x, y)
    }

    /** With the system's animations off this lands at once. */
    fun spring(scope: CoroutineScope, target: Offset, velocity: Offset, spec: AnimationSpec<Offset>, onEnd: () -> Unit = {}) {
        stop()
        job = scope.launch {
            animate(Offset.VectorConverter, offset, target, velocity, spec) { value, _ -> offset = value }
            onEnd()
        }
    }
}
