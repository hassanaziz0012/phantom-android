package me.hassandev.phantom.ui.projects

import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.outlined.SearchOff
import androidx.compose.material.icons.outlined.VideoLibrary
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedListItem
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.compose.rememberNavController
import me.hassandev.phantom.data.PhantomRepository
import me.hassandev.phantom.data.fake.FakePhantomRepository
import me.hassandev.phantom.data.model.Project
import me.hassandev.phantom.ui.Nav
import me.hassandev.phantom.ui.components.EmptyState
import me.hassandev.phantom.ui.components.ScreenScaffold
import me.hassandev.phantom.ui.components.SectionHeader
import me.hassandev.phantom.ui.components.VideoThumbnail
import me.hassandev.phantom.ui.theme.PhantomTheme
import me.hassandev.phantom.ui.update.formatDate

/** Every YouTube project by stage, what needs work first. View only: phantom owns this tab. */
@Composable
fun ProjectsScreen(nav: Nav, repo: PhantomRepository) {
    val projects by repo.projects.collectAsStateWithLifecycle(null)
    val status by repo.syncStatus.collectAsStateWithLifecycle()
    var filter by rememberSaveable { mutableStateOf(ProjectFilter.Active) }
    var query by rememberSaveable { mutableStateOf("") }

    ScreenScaffold("Projects", onRefresh = repo::refresh) { padding ->
        val all = projects
        when {
            all == null -> Unit
            all.isEmpty() && status.lastSyncAt == null && status.error == null ->
                Box(Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.Center) { LoadingIndicator() }
            all.isEmpty() -> EmptyState(Icons.Outlined.VideoLibrary, "No projects yet", status.error ?: "Projects show up after phantom syncs them to the sheet.", Modifier.padding(padding))
            else -> ProjectList(all, filter, { filter = it }, query, { query = it }, padding) { nav.open(ProjectRoute(it.id)) }
        }
    }
}

@Composable
private fun ProjectList(
    all: List<Project>, filter: ProjectFilter, onFilter: (ProjectFilter) -> Unit,
    query: String, onQuery: (String) -> Unit, padding: PaddingValues, onOpen: (Project) -> Unit,
) {
    val groups = remember(all, filter, query) { groupProjects(all, filter, query) }
    LazyColumn(
        Modifier.fillMaxSize().consumeWindowInsets(padding).imePadding(),
        contentPadding = PaddingValues(top = padding.calculateTopPadding() + 8.dp, bottom = padding.calculateBottomPadding() + 24.dp),
        verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap),
    ) {
        item("search") { SearchField(query, onQuery) }
        item("filters") { Filters(all, filter, onFilter) }
        groups.forEach { group ->
            item("group ${group.label.lowercase()}") { SectionHeader("${group.label} · ${group.projects.size}", Modifier.padding(start = 16.dp, end = 16.dp, top = 8.dp)) }
            itemsIndexed(group.projects, key = { _, it -> it.id }) { i, project ->
                ProjectItem(project, i, group.projects.size, Modifier.animateItem().padding(horizontal = 16.dp)) { onOpen(project) }
            }
        }
        if (groups.isEmpty()) item("none") {
            // A search looks where the filter does; say so when the match is elsewhere.
            val elsewhere = ProjectFilter.entries.firstOrNull { it != filter && groupProjects(all, it, query).isNotEmpty() }.takeIf { query.isNotBlank() }
            NoMatches(if (query.isBlank()) "No ${filter.label.lowercase()} projects" else "No ${filter.label.lowercase()} projects match") {
                if (elsewhere != null) FilledTonalButton({ onFilter(elsewhere) }) { Text("Show ${elsewhere.label.lowercase()} matches") }
            }
        }
    }
}

@Composable
private fun NoMatches(text: String, action: @Composable () -> Unit) = Column(
    Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 48.dp),
    verticalArrangement = Arrangement.spacedBy(16.dp),
    horizontalAlignment = Alignment.CenterHorizontally,
) {
    Icon(Icons.Outlined.SearchOff, null, Modifier.size(48.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
    Text(text, style = MaterialTheme.typography.titleMedium)
    action()
}

@Composable
private fun SearchField(query: String, onQuery: (String) -> Unit) {
    val focus = LocalFocusManager.current
    TextField(
        query, onQuery, Modifier.fillMaxWidth().padding(horizontal = 16.dp),
        placeholder = { Text("Search projects") },
        leadingIcon = { Icon(Icons.Filled.Search, null) },
        trailingIcon = if (query.isEmpty()) null else ({ IconButton({ onQuery("") }) { Icon(Icons.Filled.Close, "Clear search") } }),
        singleLine = true,
        shape = CircleShape,
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
        keyboardActions = KeyboardActions { focus.clearFocus() },
        colors = TextFieldDefaults.colors(
            focusedContainerColor = MaterialTheme.colorScheme.surfaceContainerHigh, unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
            focusedIndicatorColor = Color.Transparent, unfocusedIndicatorColor = Color.Transparent,
        ),
    )
}

@Composable
private fun Filters(all: List<Project>, selected: ProjectFilter, onSelect: (ProjectFilter) -> Unit) =
    Row(Modifier.horizontalScroll(rememberScrollState()).padding(start = 16.dp, end = 16.dp, top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        ProjectFilter.entries.forEach { filter ->
            FilterChip(
                filter == selected, { onSelect(filter) }, { Text("${filter.label} ${all.count(filter::accepts)}") },
                leadingIcon = if (filter == selected) ({ Icon(Icons.Filled.Check, null, Modifier.size(FilterChipDefaults.IconSize)) }) else null,
            )
        }
    }

@Composable
private fun ProjectItem(project: Project, index: Int, count: Int, modifier: Modifier, onClick: () -> Unit) = SegmentedListItem(
    onClick = onClick,
    shapes = ListItemDefaults.segmentedShapes(index, count),
    modifier = modifier,
    colors = ListItemDefaults.segmentedColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
    verticalAlignment = Alignment.Top,
    leadingContent = { VideoThumbnail(project.thumbnailUrl, Modifier.width(96.dp)) },
    supportingContent = {
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            if (project.nextStep.isNotEmpty()) Text(project.nextStep, style = MaterialTheme.typography.bodyMedium, maxLines = 3, overflow = TextOverflow.Ellipsis)
            PipelineBar(project, 4.dp, Modifier.padding(top = 2.dp))
            Text(
                listOfNotNull(project.stageLabel, project.stage.step?.takeIf { !project.isPublished }?.let { "$it of $PIPELINE_STEPS" }, project.publishDateLabel).joinToString(" · "),
                style = MaterialTheme.typography.labelMedium,
            )
        }
    },
) { Text(project.displayTitle, style = MaterialTheme.typography.titleMedium, maxLines = 3, overflow = TextOverflow.Ellipsis) }

/** One segment per pipeline step. The text beside it says the same, so screen readers skip it. Nothing for a stage without a step. */
@Composable
internal fun PipelineBar(project: Project, height: Dp, modifier: Modifier = Modifier) {
    val step = project.stage.step ?: return
    val done = if (project.stage.isFollowUp) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.primary
    val left = MaterialTheme.colorScheme.outlineVariant
    Row(modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(3.dp)) {
        repeat(PIPELINE_STEPS) { Box(Modifier.weight(1f).height(height).background(if (it < step) done else left, CircleShape)) }
    }
}

/** Null when there isn't one. A date in a format this version can't read shows as the sheet has it. */
internal val Project.publishDateLabel: String? get() = publishDate?.let(::formatDate) ?: publishDateText.ifBlank { null }

@Preview
@Composable
private fun ProjectsPreview() = PhantomTheme { ProjectsScreen(Nav(rememberNavController()), FakePhantomRepository()) }
