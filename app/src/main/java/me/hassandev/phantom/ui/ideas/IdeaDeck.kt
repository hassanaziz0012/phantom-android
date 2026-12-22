package me.hassandev.phantom.ui.ideas

import android.provider.Settings
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.QuestionMark
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.toPath
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Matrix
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChangeIgnoreConsumed
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.input.pointer.util.addPointerInputChange
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import androidx.graphics.shapes.Morph
import kotlin.math.abs
import kotlinx.coroutines.isActive
import me.hassandev.phantom.data.model.Idea
import me.hassandev.phantom.data.model.IdeaDecision

/** How a decision looks everywhere on the ideas screens. */
data class DecisionLook(val icon: ImageVector, val strong: Color, val onStrong: Color, val container: Color, val onContainer: Color)

val IdeaDecision.look: DecisionLook
    @Composable get() = with(MaterialTheme.colorScheme) {
        when (this@look) {
            IdeaDecision.Yes -> DecisionLook(Icons.Filled.Check, primary, onPrimary, primaryContainer, onPrimaryContainer)
            IdeaDecision.No -> DecisionLook(Icons.Filled.Close, error, onError, errorContainer, onErrorContainer)
            IdeaDecision.Maybe -> DecisionLook(Icons.Filled.QuestionMark, tertiary, onTertiary, tertiaryContainer, onTertiaryContainer)
        }
    }

private class Leaving(val idea: Idea, val motion: CardMotion)

/**
 * The review deck. A decision is made the moment the card is let go: it flies out on its own while
 * the next card already takes the finger, so the animation never holds anything up.
 */
@Composable
fun IdeaDeck(state: IdeasState, review: IdeaReview, onReason: (Long) -> Unit, modifier: Modifier = Modifier, finished: @Composable () -> Unit) {
    val scope = rememberCoroutineScope()
    val haptics = LocalHapticFeedback.current
    val density = LocalDensity.current
    val reduced = animationsOff()
    val rules = remember(density) { with(density) { SwipeRules(112.dp.toPx(), 112.dp.toPx(), 500.dp.toPx(), 24.dp.toPx()) } }
    val spring = MaterialTheme.motionScheme.defaultSpatialSpec<Offset>()
    val motions = remember { HashMap<Long, CardMotion>() }
    val leaving = remember { mutableStateListOf<Leaving>() }
    var size by remember { mutableStateOf(IntSize.Zero) }

    fun motion(id: Long) = motions.getOrPut(id) { CardMotion() }
    fun outside(decision: IdeaDecision?, y: Float = 0f) = when (decision) {
        IdeaDecision.Yes -> Offset(size.width * 1.3f, y)
        IdeaDecision.No -> Offset(size.width * -1.3f, y)
        else -> Offset(0f, size.height * -1.3f)
    }

    fun decide(idea: Idea, decision: IdeaDecision, velocity: Offset = Offset.Zero) {
        val motion = motion(idea.id)
        if (!review.decide(idea.id, decision)) {
            motion.spring(scope, Offset.Zero, velocity, spring)
            return
        }
        haptics.performHapticFeedback(if (decision == IdeaDecision.No) HapticFeedbackType.Reject else HapticFeedbackType.Confirm)
        val card = Leaving(idea, motion)
        leaving.add(0, card)
        val target = outside(decision, motion.offset.y + velocity.y * 0.1f).let {
            if (decision == IdeaDecision.Maybe) it.copy(x = motion.offset.x + velocity.x * 0.1f) else it
        }
        motion.spring(scope, target, velocity, spring) {
            leaving.remove(card)
            motions.remove(idea.id, motion)
        }
    }

    fun undo() {
        val step = review.undo() ?: return
        haptics.performHapticFeedback(HapticFeedbackType.ContextClick)
        val id = step.idea.id
        if (review.state.deck.firstOrNull()?.id != id) return
        // Turns around in mid-air when it's still on its way out.
        if (!leaving.removeAll { it.idea.id == id }) motions[id] = CardMotion(outside(step.decision))
        motion(id).spring(scope, Offset.Zero, Offset.Zero, spring)
    }

    val top = state.deck.firstOrNull()
    val topMotion = top?.let { motion(it.id) }
    // The gesture handler outlives any one card, so it asks for the current one.
    val onDecide by rememberUpdatedState(::decide)
    val currentSpring by rememberUpdatedState(spring)

    Column(modifier.padding(horizontal = 16.dp)) {
        Box(
            Modifier.weight(1f).fillMaxWidth().padding(bottom = PEEK * 2).onSizeChanged { size = it }
                .pointerInput(rules, review) {
                    awaitEachGesture {
                        // Watches before the card's own scrolling does, and takes over only what is a swipe.
                        val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                        val idea = review.state.deck.firstOrNull() ?: return@awaitEachGesture
                        val motion = motion(idea.id)
                        val scrolls = motion.scroll.maxValue > 0
                        val upSwipes = !scrolls || (!motion.scroll.canScrollForward && down.uptimeMillis - motion.scrolledAt > 400)
                        val speed = VelocityTracker().apply { addPointerInputChange(down) }
                        // A card on its way back is caught right where it is.
                        var swiping = motion.offset != Offset.Zero
                        var scrolling = false
                        if (swiping) { motion.stop(); down.consume() }
                        var armed = rules.progress(motion.offset) >= 1f
                        var moved = Offset.Zero
                        while (true) {
                            val change = awaitPointerEvent(PointerEventPass.Initial).changes.firstOrNull { it.id == down.id }
                            if (change == null || !change.pressed) {
                                if (scrolling) motion.scrolledAt = change?.uptimeMillis ?: 0
                                if (swiping) {
                                    val v = speed.calculateVelocity().let { Offset(it.x, it.y) }
                                    // Android takes the gesture back (the back swipe, say) with an already consumed release.
                                    val cancelled = change == null || change.isConsumed
                                    val decision = if (cancelled) null else rules.release(motion.offset, v, flicks = !scrolls || abs(motion.offset.x) > abs(motion.offset.y))
                                    if (decision != null && review.state.deck.firstOrNull()?.id == idea.id) onDecide(idea, decision, v)
                                    else motion.spring(scope, Offset.Zero, v, currentSpring)
                                    change?.consume()
                                }
                                break
                            }
                            if (scrolling) continue
                            speed.addPointerInputChange(change)
                            val delta = change.positionChangeIgnoreConsumed()
                            if (!swiping) {
                                moved += delta
                                val distance = moved.getDistance()
                                if (distance <= viewConfiguration.touchSlop) continue
                                if (abs(moved.x) > abs(moved.y) || (moved.y < 0 && upSwipes)) {
                                    swiping = true
                                    motion.drag(moved * (1 - viewConfiguration.touchSlop / distance))
                                } else {
                                    scrolling = true
                                    continue
                                }
                            } else {
                                motion.drag(delta)
                            }
                            change.consume()
                            val now = rules.progress(motion.offset) >= 1f
                            if (now != armed) {
                                armed = now
                                haptics.performHapticFeedback(if (now) HapticFeedbackType.GestureThresholdActivate else HapticFeedbackType.SegmentTick)
                            }
                        }
                    }
                },
        ) {
            // Under the last card while it flies out.
            if (top == null) finished()
            // One loop for both, so a card keeps its place in the composition when it leaves or comes back.
            val cards = leaving.mapIndexed { i, card -> card.idea to -1 - i } + state.deck.take(3).mapIndexed { depth, idea -> idea to depth }
            cards.forEach { (idea, depth) ->
                key(idea.id) { DeckCard(idea, motion(idea.id), depth, rules, reduced, { onReason(idea.id) }) { decide(idea, it) } }
            }
        }
        Box(Modifier.padding(top = 8.dp).fillMaxWidth().heightIn(min = ButtonDefaults.MediumContainerHeight)) {
            this@Column.AnimatedVisibility(top != null, enter = fadeIn(), exit = fadeOut()) {
                DecisionButtons({ topMotion?.offset ?: Offset.Zero }, rules) { decision -> review.state.deck.firstOrNull()?.let { decide(it, decision) } }
            }
        }
        UndoBar(state, onReason, ::undo, Modifier.padding(vertical = 4.dp))
    }
}

private val PEEK = 12.dp

/** [depth] 0 is the card in hand, higher ones wait behind it, negative ones are on their way out. */
@Composable
private fun DeckCard(
    idea: Idea,
    motion: CardMotion,
    depth: Int,
    rules: SwipeRules,
    reduced: Boolean,
    onReason: () -> Unit,
    onDecide: (IdeaDecision) -> Unit,
) {
    val rank = depth.coerceAtLeast(0).toFloat()
    val place = remember { Animatable(if (rank == 0f) 0f else rank + 1f) }
    val spring = MaterialTheme.motionScheme.defaultSpatialSpec<Float>()
    LaunchedEffect(rank) { place.animateTo(rank, spring) }

    val c = MaterialTheme.colorScheme
    val shape = MaterialTheme.shapes.extraLargeIncreased
    val direction by remember(motion, rules) { derivedStateOf { rules.direction(motion.offset) } }
    val tint = direction?.look?.container ?: c.surfaceContainerHigh

    Box(
        Modifier.zIndex(-depth.toFloat()).fillMaxSize()
            .graphicsLayer {
                val behind = place.value.coerceAtLeast(0f)
                val offset = motion.offset
                transformOrigin = TransformOrigin(0.5f, 1f)
                translationX = offset.x
                translationY = offset.y + behind * PEEK.toPx()
                scaleX = 1 - behind * 0.06f
                scaleY = scaleX
                alpha = (3 - behind).coerceIn(0f, 1f)
                if (!reduced) rotationZ = offset.x / size.width * 7f
            }
            .clip(shape)
            .drawBehind {
                val waiting = lerp(c.surfaceContainerHigh, c.surfaceContainerHighest, place.value.coerceIn(0f, 1f))
                drawRect(lerp(waiting, tint, rules.progress(motion.offset)))
            }
            .then(
                if (depth != 0) Modifier.clearAndSetSemantics {}
                else Modifier.semantics {
                    customActions = IdeaDecision.entries.map { CustomAccessibilityAction(it.label) { onDecide(it); true } }
                },
            ),
    ) {
        BoxWithConstraints {
            Column(
                Modifier.fillMaxWidth().verticalScroll(motion.scroll, enabled = depth == 0).heightIn(min = maxHeight).padding(24.dp),
                verticalArrangement = Arrangement.SpaceBetween,
            ) { IdeaBody(idea, onReason) }
        }
        // More below: the text runs into a fade.
        val fade by animateFloatAsState(if (motion.scroll.canScrollForward) 1f else 0f, MaterialTheme.motionScheme.defaultEffectsSpec())
        Box(
            Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(48.dp)
                .graphicsLayer { alpha = fade * (1 - rules.progress(motion.offset)) }
                .background(Brush.verticalGradient(listOf(c.surfaceContainerHigh.copy(alpha = 0f), c.surfaceContainerHigh))),
        )
        direction?.let { DecisionBadge(it, motion, rules, Modifier.align(Alignment.Center)) }
    }
}

/** Grows over the card while it's dragged and changes shape once letting go decides. */
@Composable
private fun DecisionBadge(decision: IdeaDecision, motion: CardMotion, rules: SwipeRules, modifier: Modifier) {
    val look = decision.look
    val armed by remember(motion, rules) { derivedStateOf { rules.progress(motion.offset) >= 1f } }
    val pop by animateFloatAsState(if (armed) 1f else 0f, MaterialTheme.motionScheme.fastSpatialSpec(), label = "armed")
    val morph = remember { Morph(MaterialShapes.Circle, MaterialShapes.Cookie9Sided) }
    Column(
        modifier.graphicsLayer {
            val progress = rules.progress(motion.offset)
            alpha = (progress * 1.6f - 0.2f).coerceIn(0f, 1f)
            scaleX = 0.5f + 0.35f * progress + 0.15f * pop
            scaleY = scaleX
        }.size(168.dp).drawWithCache {
            val path = Path()
            val matrix = Matrix()
            onDrawBehind {
                morph.toPath(pop.coerceIn(0f, 1f), path)
                matrix.reset()
                matrix.scale(size.width, size.height)
                path.transform(matrix)
                drawPath(path, look.strong)
            }
        }.clearAndSetSemantics {},
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Icon(look.icon, null, Modifier.size(56.dp), tint = look.onStrong)
        Text(decision.label, color = look.onStrong, style = MaterialTheme.typography.headlineSmallEmphasized, maxLines = 1)
    }
}

/** In swipe order: No on the left, Yes on the right. The one the card is heading for widens. */
@Composable
private fun DecisionButtons(
    offset: () -> Offset,
    rules: SwipeRules,
    onDecide: (IdeaDecision) -> Unit,
) {
    val order = listOf(IdeaDecision.No, IdeaDecision.Maybe, IdeaDecision.Yes)
    val icons = LocalDensity.current.fontScale < 1.4f
    Layout(
        modifier = Modifier.fillMaxWidth(),
        content = {
            order.forEach { decision ->
                val look = decision.look
                val yes = decision == IdeaDecision.Yes
                Button(
                    { onDecide(decision) },
                    shapes = ButtonDefaults.shapesFor(ButtonDefaults.MediumContainerHeight),
                    modifier = Modifier.heightIn(min = ButtonDefaults.MediumContainerHeight),
                    colors = ButtonDefaults.buttonColors(if (yes) look.strong else look.container, if (yes) look.onStrong else look.onContainer),
                    contentPadding = PaddingValues(horizontal = 4.dp),
                ) {
                    if (icons) Icon(look.icon, null, Modifier.padding(end = 8.dp).size(24.dp))
                    Text(decision.label, style = MaterialTheme.typography.titleMediumEmphasized, maxLines = 1, softWrap = false)
                }
            }
        },
    ) { buttons, constraints ->
        val gap = 8.dp.roundToPx()
        val at = offset()
        val heading = rules.direction(at)
        val weights = order.map { if (it == heading) 1f + 0.3f * rules.progress(at) else 1f }
        val room = constraints.maxWidth - gap * 2
        val placed = buttons.mapIndexed { i, button ->
            val width = (room * weights[i] / weights.sum()).toInt()
            button.measure(Constraints(minWidth = width, maxWidth = width, maxHeight = constraints.maxHeight))
        }
        layout(constraints.maxWidth, placed.maxOf { it.height }) {
            var x = 0
            placed.forEach { it.placeRelative(x, 0); x += it.width + gap }
        }
    }
}

/** "Remove animations" in the system's settings. Compose skips the animations itself; this is for what isn't one, like the tilt. */
@Composable
private fun animationsOff(): Boolean {
    val resolver = LocalContext.current.contentResolver
    return remember { Settings.Global.getFloat(resolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f }
}
