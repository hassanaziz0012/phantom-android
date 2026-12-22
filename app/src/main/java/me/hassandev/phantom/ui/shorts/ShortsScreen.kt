package me.hassandev.phantom.ui.shorts

import android.content.Context
import android.content.Intent
import androidx.activity.compose.LocalActivity
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.outlined.ContentCut
import androidx.compose.material.icons.outlined.OpenInNew
import androidx.compose.material.icons.outlined.SmartDisplay
import androidx.compose.material.icons.outlined.TaskAlt
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ButtonGroupDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedIconButton
import androidx.compose.material3.SegmentedListItem
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.ToggleButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelStoreOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.LocalViewModelStoreOwner
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.compose.rememberNavController
import kotlinx.coroutines.launch
import me.hassandev.phantom.data.PhantomRepository
import me.hassandev.phantom.data.fake.FakePhantomRepository
import me.hassandev.phantom.data.model.ClipDecision
import me.hassandev.phantom.data.model.Project
import me.hassandev.phantom.data.model.SheetTab
import me.hassandev.phantom.data.model.ShortClip
import me.hassandev.phantom.ui.Nav
import me.hassandev.phantom.ui.components.EmptyState
import me.hassandev.phantom.ui.components.ScreenScaffold
import me.hassandev.phantom.ui.components.SectionHeader
import me.hassandev.phantom.ui.theme.PhantomTheme

private enum class Job { Pick, Approve, Browse }

/** The picks made since the app opened, shared by the list and the clip's own screen so either can be undone. */
class Picks : ViewModel() {
    private val made = mutableStateListOf<Pick>()

    fun last(clips: List<ShortClip>): Pick? = made.lastStanding(clips)

    suspend fun decide(repo: PhantomRepository, clip: ShortClip, decision: ClipDecision) {
        made += Pick(clip, decision)
        repo.decideClip(clip, decision)
    }

    suspend fun undo(repo: PhantomRepository, pick: Pick) {
        made -= pick
        repo.decideClip(pick.after, pick.before.decision)
    }
}

@Composable
fun rememberPicks(): Picks = viewModel(viewModelStoreOwner = LocalActivity.current as? ViewModelStoreOwner ?: LocalViewModelStoreOwner.current!!)

fun Context.openLink(url: String) { runCatching { startActivity(Intent(Intent.ACTION_VIEW, url.toUri())) } }

@Composable
fun ShortsScreen(nav: Nav, repo: PhantomRepository) {
    val loaded by repo.clips.collectAsStateWithLifecycle(null)
    val projects by repo.projects.collectAsStateWithLifecycle(emptyList())
    val status by repo.syncStatus.collectAsStateWithLifecycle()
    val picks = rememberPicks()
    val scope = rememberCoroutineScope()
    var chosen by rememberSaveable { mutableStateOf<Job?>(null) }

    ScreenScaffold("Shorts", onRefresh = repo::refresh) { padding ->
        val clips = loaded
        if (clips == null || (clips.isEmpty() && status.syncing)) {
            Box(Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.Center) { LoadingIndicator() }
            return@ScreenScaffold
        }
        if (clips.isEmpty()) {
            EmptyState(
                Icons.Outlined.SmartDisplay, "No clips yet",
                status.tabProblems[SheetTab.Shorts] ?: "They show up here once phantom has planned some.", Modifier.padding(padding),
            )
            return@ScreenScaffold
        }
        val toPick = clips.count { it.needsPick }
        val toApprove = clips.count { it.needsApproval }
        // Opens on the job that has something to do, and stays put while that job empties.
        val job = chosen ?: remember { if (toPick == 0 && toApprove > 0) Job.Approve else Job.Pick }

        Column(Modifier.fillMaxSize().padding(top = padding.calculateTopPadding())) {
            JobSwitch(job, toPick, toApprove, Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) { chosen = it }
            Box(Modifier.weight(1f)) {
                val bottom = padding.calculateBottomPadding()
                when (job) {
                    Job.Pick -> PickList(clips, projects, picks.last(clips) != null, bottom, { nav.open(ClipRoute(it.id)) }) { clip, decision ->
                        scope.launch { picks.decide(repo, clip, decision) }
                    }
                    Job.Approve -> ApproveList(clips, projects, bottom) { nav.open(ReviewShortsRoute(it?.id)) }
                    Job.Browse -> BrowseList(clips, projects, bottom) { nav.open(ClipRoute(it.id)) }
                }
                UndoBar(if (job == Job.Pick) picks.last(clips) else null, Modifier.align(Alignment.BottomCenter).padding(bottom = bottom)) {
                    scope.launch { picks.undo(repo, it) }
                }
            }
        }
    }
}

@Composable
private fun JobSwitch(job: Job, toPick: Int, toApprove: Int, modifier: Modifier, onChange: (Job) -> Unit) {
    Row(modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(ButtonGroupDefaults.ConnectedSpaceBetween)) {
        Job.entries.forEachIndexed { i, entry ->
            val count = when (entry) { Job.Pick -> toPick; Job.Approve -> toApprove; Job.Browse -> 0 }
            val label = entry.name + if (count > 0) " $count" else ""
            ToggleButton(
                checked = entry == job,
                onCheckedChange = { onChange(entry) },
                // Room by length, so large text still fits.
                modifier = Modifier.weight(label.length + 3f).semantics { role = Role.RadioButton },
                shapes = when (i) {
                    0 -> ButtonGroupDefaults.connectedLeadingButtonShapes()
                    Job.entries.lastIndex -> ButtonGroupDefaults.connectedTrailingButtonShapes()
                    else -> ButtonGroupDefaults.connectedMiddleButtonShapes()
                },
                contentPadding = PaddingValues(horizontal = 4.dp, vertical = 10.dp),
            ) {
                Text(label, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

private val gap = Arrangement.spacedBy(ListItemDefaults.SegmentedGap)

@Composable
private fun PickList(
    clips: List<ShortClip>, projects: List<Project>, undoShown: Boolean, bottom: Dp,
    onOpen: (ShortClip) -> Unit, onDecide: (ShortClip, ClipDecision) -> Unit,
) {
    var showDropped by rememberSaveable { mutableStateOf(false) }
    val dropped = droppedCount(clips)
    val groups = remember(clips, showDropped) { clipsToPick(clips, showDropped) }
    if (groups.isEmpty()) {
        EmptyState(Icons.Outlined.ContentCut, "Nothing to pick", "Every clip worth a look has a decision.") {
            if (dropped > 0) FilledTonalButton({ showDropped = true }) { Text("Show $dropped dropped") }
        }
        return
    }
    LazyColumn(
        Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = bottom + if (undoShown) 96.dp else 24.dp),
        verticalArrangement = gap,
    ) {
        if (dropped > 0) item(key = "dropped") {
            FilterChip(
                showDropped, { showDropped = !showDropped }, { Text("Show dropped · $dropped") },
                leadingIcon = if (showDropped) { { Icon(Icons.Filled.Check, null, Modifier.size(18.dp)) } } else null,
            )
        }
        groups.forEach { group ->
            item(key = "p:${group.project}") { GroupHeader(projectTitle(group.project, projects), Modifier.animateItem()) }
            itemsIndexed(group.clips, key = { _, clip -> clip.id }) { i, clip ->
                ClipRow(clip, i, group.clips.size, Modifier.animateItem(), clip.pickText(), onClick = { onOpen(clip) }) {
                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        OutlinedIconButton({ onDecide(clip, ClipDecision.Discarded) }, shapes = IconButtonDefaults.shapes()) {
                            Icon(Icons.Filled.Close, "Discard ${clip.displayTitle}")
                        }
                        FilledTonalIconButton({ onDecide(clip, ClipDecision.Selected) }, shapes = IconButtonDefaults.shapes()) {
                            Icon(Icons.Filled.Check, "Select ${clip.displayTitle}")
                        }
                    }
                }
            }
        }
    }
}

private fun ShortClip.pickText() = listOfNotNull(
    verdictText.replaceFirstChar { it.uppercase() }.ifBlank { null },
    scoreText.ifBlank { null },
    durationSeconds?.let(::durationText),
).joinToString(" · ")

@Composable
private fun ApproveList(clips: List<ShortClip>, projects: List<Project>, bottom: Dp, onWatch: (ShortClip?) -> Unit) {
    val waiting = remember(clips) { shortsToApprove(clips) }
    if (waiting.isEmpty()) {
        EmptyState(Icons.Outlined.TaskAlt, "Nothing to approve", "Rendered Shorts land here.")
        return
    }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = bottom + 24.dp), verticalArrangement = gap) {
        item(key = "watch") {
            Button(
                { onWatch(null) }, shapes = ButtonDefaults.shapes(),
                modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp).heightIn(min = ButtonDefaults.MediumContainerHeight),
            ) {
                Icon(Icons.Filled.PlayArrow, null, Modifier.size(ButtonDefaults.MediumIconSize))
                Text(if (waiting.size == 1) "Watch" else "Watch all ${waiting.size}", Modifier.padding(start = 8.dp), style = MaterialTheme.typography.titleMediumEmphasized)
            }
        }
        itemsIndexed(waiting, key = { _, clip -> clip.id }) { i, clip ->
            val about = listOfNotNull(clip.durationSeconds?.let(::durationText), projectTitle(clip.project, projects)).joinToString(" · ")
            ClipRow(clip, i, waiting.size, Modifier.animateItem(), if (clip.driveFileId == null) "Not in Drive yet · $about" else about, hook = false, onClick = { onWatch(clip) })
        }
    }
}

@Composable
private fun BrowseList(clips: List<ShortClip>, projects: List<Project>, bottom: Dp, onOpen: (ShortClip) -> Unit) {
    val context = LocalContext.current
    val all = remember(clips) { shelves(clips) }
    var only by rememberSaveable { mutableStateOf<String?>(null) }
    val shown = all.filter { it.first == only }.ifEmpty { all }
    Column {
        Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            all.forEach { (shelf, items) ->
                FilterChip(
                    only == shelf, { only = if (only == shelf) null else shelf }, { Text("$shelf · ${items.size}") },
                    leadingIcon = if (only == shelf) { { Icon(Icons.Filled.Check, null, Modifier.size(18.dp)) } } else null,
                )
            }
        }
        // A new filter starts at the top.
        val list = key(only) { rememberLazyListState() }
        LazyColumn(Modifier.fillMaxSize(), list, PaddingValues(start = 16.dp, end = 16.dp, bottom = bottom + 24.dp), verticalArrangement = gap) {
            shown.forEach { (shelf, items) -> shelf(shelf, items, projects, onOpen, context::openLink) }
        }
    }
}

private fun LazyListScope.shelf(shelf: String, items: List<ShortClip>, projects: List<Project>, onOpen: (ShortClip) -> Unit, onLink: (String) -> Unit) {
    item(key = "s:$shelf") { GroupHeader(shelf, Modifier.animateItem()) }
    itemsIndexed(items, key = { _, clip -> clip.id }) { i, clip ->
        val about = listOf(clip.publishText(), projectTitle(clip.project, projects)).filter { it.isNotBlank() }.joinToString(" · ")
        ClipRow(clip, i, items.size, Modifier.animateItem(), about, hook = false, onClick = { onOpen(clip) }) {
            clip.postedUrls.firstOrNull()?.let { url ->
                IconButton({ onLink(url) }) { Icon(Icons.Outlined.OpenInNew, "Open ${clip.displayTitle} on YouTube") }
            }
        }
    }
}

@Composable
private fun GroupHeader(text: String, modifier: Modifier) =
    SectionHeader(text, modifier.padding(top = 12.dp).semantics { heading() })

@Composable
private fun ClipRow(
    clip: ShortClip, index: Int, count: Int, modifier: Modifier, about: String, hook: Boolean = true,
    onClick: () -> Unit, trailing: (@Composable () -> Unit)? = null,
) {
    SegmentedListItem(
        onClick = onClick,
        modifier = modifier,
        shapes = ListItemDefaults.segmentedShapes(index, count),
        colors = ListItemDefaults.segmentedColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
        verticalAlignment = Alignment.CenterVertically,
        trailingContent = trailing,
        supportingContent = {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                if (hook && clip.title.isNotBlank() && clip.hookLine.isNotBlank()) {
                    Text(clip.hookLine, maxLines = 2, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodyMedium)
                }
                if (about.isNotBlank()) Text(about, maxLines = 2, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.labelLarge)
            }
        },
    ) { Text(clip.displayTitle, maxLines = 2, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.titleMediumEmphasized) }
}

/** Stays until the next pick, so nobody has to race a timer. */
@Composable
private fun UndoBar(pick: Pick?, modifier: Modifier, onUndo: (Pick) -> Unit) {
    // Keeps the text in place while the bar leaves.
    var last by remember { mutableStateOf(pick) }
    if (pick != null) last = pick
    AnimatedVisibility(
        pick != null, modifier,
        enter = slideInVertically(MaterialTheme.motionScheme.defaultSpatialSpec()) { it } + fadeIn(),
        exit = slideOutVertically { it } + fadeOut(),
    ) {
        val shown = last ?: return@AnimatedVisibility
        Surface(
            Modifier.padding(16.dp).widthIn(max = 480.dp).fillMaxWidth(),
            shape = MaterialTheme.shapes.extraLarge,
            color = MaterialTheme.colorScheme.inverseSurface,
            shadowElevation = 6.dp,
        ) {
            Row(Modifier.heightIn(min = 56.dp).padding(start = 20.dp, end = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    "${shown.decision.label}: ${shown.before.displayTitle}",
                    Modifier.weight(1f).padding(vertical = 8.dp).semantics { liveRegion = LiveRegionMode.Polite },
                    style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis,
                )
                TextButton({ if (pick != null) onUndo(pick) }, colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.inversePrimary)) {
                    Text("Undo", style = MaterialTheme.typography.labelLargeEmphasized)
                }
            }
        }
    }
}

@Preview
@Composable
private fun ShortsPreview() = PhantomTheme { ShortsScreen(Nav(rememberNavController()), FakePhantomRepository()) }
