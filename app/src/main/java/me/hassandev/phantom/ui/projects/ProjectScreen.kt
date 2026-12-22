package me.hassandev.phantom.ui.projects

import android.content.ClipData
import android.content.Context
import android.content.Intent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.outlined.CalendarToday
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material.icons.outlined.SmartDisplay
import androidx.compose.material.icons.outlined.VideoLibrary
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedListItem
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.ClipEntry
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.compose.rememberNavController
import kotlinx.coroutines.launch
import me.hassandev.phantom.data.PhantomRepository
import me.hassandev.phantom.data.fake.FakePhantomRepository
import me.hassandev.phantom.data.model.Project
import me.hassandev.phantom.data.model.ShortClip
import me.hassandev.phantom.ui.Nav
import me.hassandev.phantom.ui.components.ChipTone
import me.hassandev.phantom.ui.components.EmptyState
import me.hassandev.phantom.ui.components.ScreenScaffold
import me.hassandev.phantom.ui.components.SectionHeader
import me.hassandev.phantom.ui.components.StatusChip
import me.hassandev.phantom.ui.components.VideoThumbnail
import me.hassandev.phantom.ui.shorts.ClipRoute
import me.hassandev.phantom.ui.theme.PhantomTheme

/** One project, view only. */
@Composable
fun ProjectScreen(id: Long, nav: Nav, repo: PhantomRepository) {
    val projects by repo.projects.collectAsStateWithLifecycle(null)
    val clips by repo.clips.collectAsStateWithLifecycle(emptyList())
    val project = projects?.firstOrNull { it.id == id }
    ScreenScaffold("Project", onBack = nav::back, onRefresh = repo::refresh) { padding ->
        when {
            projects == null -> Unit
            project == null -> EmptyState(Icons.Outlined.VideoLibrary, "Project not found", "It isn't in the sheet any more.", Modifier.padding(padding))
            else -> Details(project, remember(project, clips) { shortsOf(project, clips) }, padding) { nav.open(ClipRoute(it.id)) }
        }
    }
}

@Composable
private fun Details(project: Project, shorts: Map<String, List<ShortClip>>, padding: PaddingValues, onClip: (ShortClip) -> Unit) = LazyColumn(
    Modifier.fillMaxSize(),
    contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = padding.calculateTopPadding() + 8.dp, bottom = padding.calculateBottomPadding() + 24.dp),
    verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap),
) {
    item("top") {
        Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
            // Only published videos have one; an empty frame here would just push the rest down.
            project.thumbnailUrl?.let { VideoThumbnail(it, Modifier.fillMaxWidth()) }
            SelectionContainer {
                Text(project.displayTitle, Modifier.semantics { heading() }, style = MaterialTheme.typography.headlineSmallEmphasized)
            }
            Actions(project)
            Stage(project)
        }
    }
    val facts = listOfNotNull(
        project.publishDateLabel?.let { Triple(Icons.Outlined.CalendarToday, if (project.isPublished) "Published" else "Publish date", it) },
        project.platform.ifBlank { null }?.let { Triple(Icons.Outlined.SmartDisplay, "Platform", it) },
        project.project.ifBlank { null }?.let { Triple(Icons.Outlined.Folder, "Project folder", it) },
    )
    item("facts") { SectionHeader("Details", Modifier.padding(top = 16.dp)) }
    itemsIndexed(facts) { i, (icon, label, value) -> Fact(icon, label, value, i, facts.size) }

    if (shorts.isEmpty()) return@LazyColumn
    item("shorts") {
        Column {
            SectionHeader("Shorts · ${shorts.values.sumOf { it.size }}", Modifier.padding(top = 16.dp))
            FlowRow(Modifier.padding(bottom = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                shorts.forEach { (status, clips) -> StatusChip("${clips.size} $status", tone = tone(status)) }
            }
        }
    }
    val all = shorts.flatMap { (status, clips) -> clips.map { status to it } }
    itemsIndexed(all, key = { _, it -> "short ${it.second.id}" }) { i, (status, clip) ->
        SegmentedListItem(
            onClick = { onClip(clip) },
            shapes = ListItemDefaults.segmentedShapes(i, all.size),
            colors = ListItemDefaults.segmentedColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
            supportingContent = { Text(status) },
        ) { Text(clip.displayTitle) }
    }
}

private fun tone(status: String) = when (status) {
    "Rendered" -> ChipTone.Tertiary
    "Approved", "Scheduled", "Posted" -> ChipTone.Primary
    "Selected" -> ChipTone.Secondary
    else -> ChipTone.Neutral
}

@Composable
private fun Stage(project: Project) {
    Surface(Modifier.fillMaxWidth(), shape = MaterialTheme.shapes.large, color = MaterialTheme.colorScheme.surfaceContainerHigh) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(project.stageLabel, style = MaterialTheme.typography.titleLargeEmphasized)
            PipelineBar(project, 8.dp)
            project.stage.step?.let {
                Text(
                    if (project.isPublished) "All $PIPELINE_STEPS steps done" else "Step $it of $PIPELINE_STEPS",
                    style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            if (project.nextStep.isNotEmpty()) Column {
                Text("Next step", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                SelectionContainer { Text(project.nextStep, style = MaterialTheme.typography.bodyLarge) }
            }
        }
    }
}

@Composable
private fun Actions(project: Project) {
    val context = LocalContext.current
    val clipboard = LocalClipboard.current
    val scope = rememberCoroutineScope()
    // Android shows its own confirmation.
    val copy: () -> Unit = { scope.launch { clipboard.setClipEntry(ClipEntry(ClipData.newPlainText("Title", project.displayTitle))) } }
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (project.url.isNotBlank()) {
            Button({ context.view(project.url) }) { IconAndText(Icons.Filled.PlayArrow, "Open video") }
            FilledTonalIconButton({ context.shareLink(project.url) }) { Icon(Icons.Outlined.Share, "Share video link") }
            FilledTonalIconButton(copy) { Icon(Icons.Outlined.ContentCopy, "Copy title") }
        } else {
            FilledTonalButton(copy) { IconAndText(Icons.Outlined.ContentCopy, "Copy title") }
        }
    }
}

@Composable
private fun IconAndText(icon: ImageVector, text: String) {
    Icon(icon, null, Modifier.padding(end = ButtonDefaults.IconSpacing).size(ButtonDefaults.IconSize))
    Text(text)
}

@Composable
private fun Fact(icon: ImageVector, label: String, value: String, index: Int, count: Int) = SegmentedListItem(
    shapes = ListItemDefaults.segmentedShapes(index, count),
    colors = ListItemDefaults.segmentedColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
    leadingContent = { Icon(icon, null) },
    overlineContent = { Text(label) },
) { Text(value) }

private fun Context.view(url: String) { runCatching { startActivity(Intent(Intent.ACTION_VIEW, url.toUri())) } }

private fun Context.shareLink(url: String) =
    startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, url), null))

@Preview
@Composable
private fun ProjectPreview() = PhantomTheme { ProjectScreen(7, Nav(rememberNavController()), FakePhantomRepository()) }
