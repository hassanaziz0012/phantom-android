package me.hassandev.phantom

import android.os.Looper
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.junit4.v2.createEmptyComposeRule
import androidx.compose.ui.test.performSemanticsAction
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import com.github.takahirom.roborazzi.RoborazziOptions
import com.github.takahirom.roborazzi.RoborazziTaskType
import com.github.takahirom.roborazzi.captureScreenRoboImage
import androidx.work.testing.WorkManagerTestInitHelper
import java.io.File
import java.time.Duration
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Opens the real app on the sample sheet, taps through it and saves a PNG, with no phone or emulator.
 * Not a real test: skipped unless SHOT_OUT is set. Use scripts/screenshot.sh.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], application = ScreenshotApp::class, qualifiers = "w411dp-h914dp-420dpi")
class Screenshot {
    @get:Rule val compose = createEmptyComposeRule()

    @Test fun save() {
        val out = System.getenv("SHOT_OUT")
        assumeTrue("only for scripts/screenshot.sh", !out.isNullOrEmpty())
        // Nothing here may reach the network.
        for (p in listOf("http", "https")) { System.setProperty("$p.proxyHost", "127.0.0.1"); System.setProperty("$p.proxyPort", "9") }
        if (System.getenv("SHOT_DARK") == "1") RuntimeEnvironment.setQualifiers("+night")
        compose.mainClock.autoAdvance = false

        val container = ApplicationProvider.getApplicationContext<PhantomApp>().container
        settle()
        var seeded = false
        CoroutineScope(Dispatchers.Main).launch {
            container.settings.update { it.copy(sampleData = true, notifyNew = false) }
            seeded = true
        }
        while (!seeded) settle(1)

        ActivityScenario.launch(MainActivity::class.java)
        load()
        System.getenv("SHOT_TAPS").orEmpty().split('\n').filter { it.isNotBlank() }.forEach(::tap)
        captureScreenRoboImage(File(out!!), RoborazziOptions(taskType = RoborazziTaskType.Record))
    }

    /** Lets coroutines, the database and animations finish: some real time, and as much on Android's and the test's clocks. */
    private fun settle(rounds: Int = 25) = repeat(rounds) {
        Thread.sleep(20)
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(100))
        compose.mainClock.advanceTimeBy(100)
    }

    /** Settles, then waits for loading spinners to go, for up to about 10 seconds. */
    private fun load() {
        settle()
        val spinner = SemanticsMatcher.expectValue(SemanticsProperties.ProgressBarRangeInfo, ProgressBarRangeInfo.Indeterminate)
        var tries = 0
        while (tries++ < 20 && compose.onAllNodes(spinner).fetchSemanticsNodes().isNotEmpty()) settle()
    }

    private fun tap(label: String) {
        val clickable = SemanticsMatcher.keyIsDefined(SemanticsActions.OnClick)
        val named = hasText(label) or hasContentDescription(label)
        val exact = compose.onAllNodes(clickable and named)
        val nodes = if (exact.fetchSemanticsNodes().isNotEmpty()) exact
            else compose.onAllNodes(clickable and (hasText(label, substring = true) or hasContentDescription(label, substring = true)))
        if (nodes.fetchSemanticsNodes().isEmpty()) error("nothing to tap named \"$label\". On screen: ${labels()}")
        nodes[0].performSemanticsAction(SemanticsActions.OnClick)
        load()
    }

    private fun labels(): List<String> = compose.onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsActions.OnClick) and !isRoot())
        .fetchSemanticsNodes().mapNotNull { n ->
            n.config.getOrNull(SemanticsProperties.Text)?.firstOrNull()?.text
                ?: n.config.getOrNull(SemanticsProperties.ContentDescription)?.firstOrNull()
        }
}

/** On a phone WorkManager is ready before the app starts; Robolectric starts the app first. */
class ScreenshotApp : PhantomApp() {
    override fun onCreate() {
        WorkManagerTestInitHelper.initializeTestWorkManager(this)
        super.onCreate()
    }
}
