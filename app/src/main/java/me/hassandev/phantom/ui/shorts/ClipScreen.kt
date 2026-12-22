package me.hassandev.phantom.ui.shorts

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.OpenInNew
import androidx.compose.material.icons.outlined.SearchOff
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.compose.rememberNavController
import kotlinx.coroutines.launch
import me.hassandev.phantom.data.PhantomRepository
import me.hassandev.phantom.data.fake.FakePhantomRepository
import me.hassandev.phantom.data.model.ClipDecision
import me.hassandev.phantom.data.model.ClipVerdict
import me.hassandev.phantom.data.model.ShortClip
import me.hassandev.phantom.data.model.ShortStatus
import me.hassandev.phantom.ui.Nav
import me.hassandev.phantom.ui.components.ChipTone
import me.hassandev.phantom.ui.components.EmptyState
import me.hassandev.phantom.ui.components.ScreenScaffold
import me.hassandev.phantom.ui.components.StatusChip
import me.hassandev.phantom.ui.theme.PhantomTheme

@Composable
fun ClipScreen(nav: Nav, repo: PhantomRepository, id: Long) {
    val clips by repo.clips.collectAsStateWithLifecycle(null)
    val projects by repo.projects.collectAsStateWithLifecycle(emptyList())
    val picks = rememberPicks()
    val scope = rememberCoroutineScope()
    var editing by rememberSaveable { mutableStateOf(false) }
    val clip = clips?.firstOrNull { it.id == id }

    ScreenScaffold(
        "Clip",
        onBack = nav::back,
        actions = { if (clip != null) IconButton({ editing = true }) { Icon(Icons.Outlined.Edit, "Edit title and notes") } },
    ) { padding ->
        when {
            clips == null -> Box(Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.Center) { LoadingIndicator() }
            clip == null -> EmptyState(Icons.Outlined.SearchOff, "Clip not found", "It isn't in the sheet any more.", Modifier.padding(padding))
            else -> Column(Modifier.fillMaxSize().padding(top = padding.calculateTopPadding())) {
                Details(clip, projectTitle(clip.project, projects), Modifier.weight(1f)) { nav.open(ReviewShortsRoute(clip.id)) }
                if (clip.status.isBlank() || clip.stage == ShortStatus.Candidate) DecideBar(clip) { decision ->
                    scope.launch { picks.decide(repo, clip, decision) }
                    nav.back()
                }
            }
        }
    }
    if (editing && clip != null) EditClipDialog(clip, { editing = false }) { seen, title, notes ->
        editing = false
        scope.launch { repo.saveClipTexts(seen, title, notes) }
    }
}

@Composable
private fun Details(clip: ShortClip, video: String, modifier: Modifier, onWatch: () -> Unit) {
    val context = LocalContext.current
    Column(modifier.verticalScroll(rememberScrollState()).padding(horizontal = 16.dp).padding(bottom = 24.dp), verticalArrangement = Arrangement.spacedBy(20.dp)) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(video, style = MaterialTheme.typography.titleSmallEmphasized, color = MaterialTheme.colorScheme.primary)
            Text(clip.displayTitle, Modifier.semantics { heading() }, style = MaterialTheme.typography.headlineSmallEmphasized)
            if (clip.title.isNotBlank() && clip.hookLine.isNotBlank()) {
                Text(clip.hookLine, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            FlowRow(Modifier.padding(top = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                val shelf = clip.shelf()
                if (shelf != UNDECIDED) StatusChip(shelf, tone = ChipTone.Primary)
                if (clip.verdictText.isNotBlank()) StatusChip(clip.verdictText.replaceFirstChar { it.uppercase() }, tone = verdictTone(clip.verdict))
                clip.durationSeconds?.let { StatusChip(durationText(it)) }
                if (clip.bRoll.isNotBlank()) StatusChip("${clip.bRoll} B-roll")
            }
        }
        if (clip.publishDateText.isNotBlank()) Block("Publish date", clip.publishText())
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (clip.canReview) FilledTonalButton(onWatch, shapes = ButtonDefaults.shapes()) { Labelled(Icons.Filled.PlayArrow, "Watch") }
            clip.postedUrls.firstOrNull()?.let { url ->
                FilledTonalButton({ context.openLink(url) }, shapes = ButtonDefaults.shapes()) { Labelled(Icons.Outlined.OpenInNew, "Short on YouTube") }
            }
            clip.sourceLink()?.let { url ->
                OutlinedButton({ context.openLink(url) }, shapes = ButtonDefaults.shapes()) { Labelled(Icons.Outlined.OpenInNew, "Long video") }
            }
        }
        Scores(clip)
        Block("Notes", clip.notes)
        Block("Why", clip.reason)
        Block("Idea", clip.idea)
        Block("Transcript", clip.transcript)
        Block("Source times", clip.sourceTimes)
    }
}

private fun verdictTone(verdict: ClipVerdict?) = when (verdict) {
    ClipVerdict.Keep -> ChipTone.Tertiary
    ClipVerdict.Maybe -> ChipTone.Secondary
    else -> ChipTone.Neutral
}

/** The total beside the four scores it comes from. */
@Composable
private fun Scores(clip: ShortClip) {
    val parts = listOf("Hook" to clip.hook, "Alone" to clip.alone, "Payoff" to clip.payoff, "Pull" to clip.pull).filter { it.second.isNotBlank() }
    if (parts.isEmpty() && clip.scoreText.isBlank()) return
    Surface(Modifier.fillMaxWidth(), shape = MaterialTheme.shapes.large, color = MaterialTheme.colorScheme.surfaceContainer) {
        FlowRow(
            Modifier.padding(horizontal = 20.dp, vertical = 16.dp),
            horizontalArrangement = Arrangement.SpaceBetween, verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (clip.scoreText.isNotBlank()) Score("Score", clip.scoreText, main = true)
            parts.forEach { (label, value) -> Score(label, value, main = false) }
        }
    }
}

@Composable
private fun Score(label: String, value: String, main: Boolean) = Column(Modifier.semantics(mergeDescendants = true) {}.padding(end = 8.dp)) {
    val c = MaterialTheme.colorScheme
    Text(value, style = if (main) MaterialTheme.typography.headlineSmallEmphasized else MaterialTheme.typography.headlineSmall, color = if (main) c.primary else c.onSurface)
    Text(label, style = MaterialTheme.typography.labelLarge, color = c.onSurfaceVariant)
}

@Composable
private fun Block(label: String, text: String) {
    if (text.isBlank()) return
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(label, Modifier.semantics { heading() }, style = MaterialTheme.typography.titleSmallEmphasized, color = MaterialTheme.colorScheme.primary)
        SelectionContainer { Text(text, style = MaterialTheme.typography.bodyLarge) }
    }
}

@Composable
internal fun Labelled(icon: ImageVector, text: String) {
    Icon(icon, null, Modifier.size(ButtonDefaults.IconSize))
    Text(text, Modifier.padding(start = ButtonDefaults.IconSpacing))
}

@Composable
private fun DecideBar(clip: ShortClip, onDecide: (ClipDecision) -> Unit) {
    Surface(color = MaterialTheme.colorScheme.surfaceContainer) {
        ChoiceButtons(
            no = if (clip.decision == ClipDecision.Discarded) "Discarded" else "Discard", canNo = clip.decision != ClipDecision.Discarded,
            yes = if (clip.decision == ClipDecision.Selected) "Selected" else "Select", canYes = clip.decision != ClipDecision.Selected,
            onNo = { onDecide(ClipDecision.Discarded) }, onYes = { onDecide(ClipDecision.Selected) },
            modifier = Modifier.navigationBarsPadding().padding(horizontal = 16.dp, vertical = 12.dp),
        )
    }
}

/** The two answers side by side; the one already given is off. */
@Composable
internal fun ChoiceButtons(no: String, canNo: Boolean, yes: String, canYes: Boolean, onNo: () -> Unit, onYes: () -> Unit, modifier: Modifier = Modifier) {
    val height = Modifier.heightIn(min = ButtonDefaults.MediumContainerHeight)
    Row(modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        FilledTonalButton(onNo, shapes = ButtonDefaults.shapes(), modifier = height.weight(1f), enabled = canNo) { Labelled(Icons.Filled.Close, no) }
        Button(onYes, shapes = ButtonDefaults.shapes(), modifier = height.weight(1f), enabled = canYes) { Labelled(Icons.Filled.Check, yes) }
    }
}

@Preview
@Composable
private fun ClipPreview() = PhantomTheme { ClipScreen(Nav(rememberNavController()), FakePhantomRepository(), 1 + 9 + 10 + 3 + 4) }
