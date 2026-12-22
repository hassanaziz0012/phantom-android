package me.hassandev.phantom.ui.ideas

import android.os.Looper
import android.os.SystemClock
import android.view.MotionEvent
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.key
import androidx.compose.ui.Modifier
import java.time.Duration
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import me.hassandev.phantom.data.fake.FakePhantomRepository
import me.hassandev.phantom.data.model.SheetTab
import me.hassandev.phantom.ui.theme.PhantomTheme
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Real touches on the deck. Everything is in one test: Compose's dispatcher outlives a Robolectric
 * test and stops drawing in the next one of the same process.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], application = android.app.Application::class, qualifiers = "w411dp-h820dp-xhdpi")
class IdeaDeckTest {
    private val activity = Robolectric.buildActivity(ComponentActivity::class.java).setup().get()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var pressedAt = 0L

    private fun pass(ms: Long) = shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(ms))
    private fun settle() = repeat(100) { pass(16) }

    private fun touch(action: Int, x: Float, y: Float) {
        val d = activity.resources.displayMetrics.density
        val now = SystemClock.uptimeMillis()
        if (action == MotionEvent.ACTION_DOWN) pressedAt = now
        activity.window.decorView.dispatchTouchEvent(MotionEvent.obtain(pressedAt, now, action, x * d, y * d, 0))
        pass(8)
    }

    /** From the middle of the card, in dp. */
    private fun swipe(dx: Float, dy: Float, steps: Int = 6, end: Int = MotionEvent.ACTION_UP) {
        touch(MotionEvent.ACTION_DOWN, 200f, 400f)
        for (i in 1..steps) touch(MotionEvent.ACTION_MOVE, 200f + dx * i / steps, 400f + dy * i / steps)
        touch(end, 200f + dx, 400f + dy)
    }

    private fun tapUndo() { touch(MotionEvent.ACTION_DOWN, 375f, 790f); touch(MotionEvent.ACTION_UP, 375f, 790f) }

    private fun show(vararg rows: Pair<String, String>): IdeaReview {
        val headers = listOf("Idea", "Source", "Source Type", "Confidence Score", "Best Formats", "Decision", "Reason")
        val repo = FakePhantomRepository(mapOf(SheetTab.Ideas to listOf(headers) + rows.map { (idea, source) -> listOf(idea, source, "Comments", "", "", "", "") }))
        val review = IdeaReview(repo, scope) {}
        activity.setContent { PhantomTheme { key(review) { IdeaDeck(review.state, review, {}, Modifier.fillMaxSize()) {} } } }
        settle()
        return review
    }

    private val IdeaReview.decisions get() = state.ideas.map { it.decisionText }

    @Test fun touches() {
        val fast = show(*Array(40) { "Idea $it" to "" })
        // No pause in between: each card is still flying when the next one is swiped.
        repeat(39) { if (it % 3 == 2) swipe(0f, -200f) else swipe(if (it % 3 == 0) 200f else -200f, 0f) }
        assertEquals(List(39) { listOf("Yes", "No", "Maybe")[it % 3] } + "", fast.decisions)
        settle()
        assertEquals(1, fast.state.deck.size)

        // Undo while the card is still leaving, then decide on it again.
        swipe(200f, 0f)
        tapUndo()
        assertEquals("", fast.decisions.last())
        swipe(-200f, 0f)
        assertEquals("No", fast.decisions.last())

        val short = show("Short one" to "")
        swipe(60f, 0f, steps = 60)
        swipe(0f, 200f)
        swipe(200f, 0f, end = MotionEvent.ACTION_CANCEL)
        settle()
        assertEquals("too short, downwards, or taken by the system", listOf(""), short.decisions)

        val long = show("Long one" to "Many words here. ".repeat(120))
        repeat(12) { swipe(0f, -200f) }
        assertEquals("scrolling to the end is not a Maybe", listOf(""), long.decisions)
        settle()
        swipe(0f, -200f)
        assertEquals("a new swipe up from the end is", listOf("Maybe"), long.decisions)
        settle()
        tapUndo()
        settle()
        swipe(200f, 0f)
        assertEquals("sideways works anywhere", listOf("Yes"), long.decisions)
        scope.cancel()
    }
}
