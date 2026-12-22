package me.hassandev.phantom.ui.written

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.outlined.EditNote
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedListItem
import androidx.compose.material3.SmallExtendedFloatingActionButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.compose.rememberNavController
import java.io.File
import me.hassandev.phantom.data.PhantomRepository
import me.hassandev.phantom.data.fake.FakePhantomRepository
import me.hassandev.phantom.data.model.PostStatus
import me.hassandev.phantom.data.model.markdownToPlainText
import me.hassandev.phantom.ui.Nav
import me.hassandev.phantom.ui.components.ChipTone
import me.hassandev.phantom.ui.components.EmptyState
import me.hassandev.phantom.ui.components.ScreenScaffold
import me.hassandev.phantom.ui.components.SectionHeader
import me.hassandev.phantom.ui.components.StatusChip
import me.hassandev.phantom.ui.theme.PhantomTheme

/** Social posts by status, drafts first. */
@Composable
fun WrittenScreen(nav: Nav, repo: PhantomRepository, drafts: DraftStore) {
    val posts by repo.posts.collectAsStateWithLifecycle(null)
    val status by repo.syncStatus.collectAsStateWithLifecycle()
    val unsaved by drafts.all.collectAsStateWithLifecycle()
    // Null shows every status.
    var filter by rememberSaveable { mutableStateOf<String?>(null) }

    ScreenScaffold(
        "Written",
        onRefresh = repo::refresh,
        floatingActionButton = {
            SmallExtendedFloatingActionButton({ nav.open(PostEditorRoute()) }) {
                Icon(Icons.Filled.Add, null)
                Text("New draft", Modifier.padding(start = 8.dp))
            }
        },
    ) { padding ->
        val all = posts ?: return@ScreenScaffold
        val groups = remember(all) { groupPosts(all) }
        // Unsaved text whose post isn't in the list: a new draft, or a post that has left the sheet.
        val loose = unsaved.values.filter { u -> all.none { it.id == u.postId } }
        when {
            all.isEmpty() && loose.isEmpty() && status.lastSyncAt == null && status.error == null ->
                Box(Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.Center) { LoadingIndicator() }
            all.isEmpty() && loose.isEmpty() -> EmptyState(Icons.Outlined.EditNote, "Nothing written yet", status.error ?: "Drafts from phantom and your own show up here.", Modifier.padding(padding))
            else -> LazyColumn(
                Modifier.fillMaxSize(),
                contentPadding = PaddingValues(top = padding.calculateTopPadding(), bottom = padding.calculateBottomPadding() + 96.dp),
                verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap),
            ) {
                // A filter whose last post just moved on stays put, so the list doesn't jump.
                val choices = (PostStatus.entries.map { it.label } + groups.map { it.status }).distinct()
                item("filters") {
                    Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Filter("All ${all.size}", filter == null) { filter = null }
                        choices.forEach { s -> Filter("$s ${groups.firstOrNull { it.status == s }?.posts?.size ?: 0}", filter == s) { filter = s } }
                    }
                }
                if (loose.isNotEmpty()) {
                    item("unsaved") { SectionHeader("Not saved yet", Modifier.padding(start = 16.dp, end = 16.dp, top = 8.dp)) }
                    itemsIndexed(loose, key = { _, it -> "unsaved ${it.postId}" }) { i, draft ->
                        PostItem(draft.platform, markdownToPlainText(draft.text), false, false, i, loose.size, Modifier.animateItem().padding(horizontal = 16.dp)) { nav.open(PostEditorRoute(draft.postId)) }
                    }
                }
                val shown = groups.filter { filter == null || it.status == filter }
                shown.forEach { group ->
                    item("group ${group.status}") { SectionHeader("${group.status} · ${group.posts.size}", Modifier.padding(start = 16.dp, end = 16.dp, top = 8.dp)) }
                    itemsIndexed(group.posts, key = { _, it -> it.id }) { i, post ->
                        PostItem(
                            listOf(post.platform, post.statusLabel).filter { it.isNotBlank() }.joinToString(" · "), post.cleanText,
                            post.pending, post.id in unsaved, i, group.posts.size, Modifier.animateItem().padding(horizontal = 16.dp),
                        ) { nav.open(PostRoute(post.id)) }
                    }
                }
                if (shown.isEmpty()) item("none") {
                    Text(
                        "No ${filter.orEmpty().lowercase()} posts", Modifier.padding(horizontal = 16.dp, vertical = 48.dp),
                        style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}

@Composable
private fun Filter(label: String, selected: Boolean, onClick: () -> Unit) = FilterChip(
    selected, onClick, { Text(label) },
    leadingIcon = if (selected) ({ Icon(Icons.Filled.Check, null, Modifier.size(FilterChipDefaults.IconSize)) }) else null,
)

@Composable
private fun PostItem(overline: String, cleanText: String, pending: Boolean, unsaved: Boolean, index: Int, count: Int, modifier: Modifier, onClick: () -> Unit) {
    val (first, rest) = remember(cleanText) { excerpt(cleanText) }
    SegmentedListItem(
        onClick = onClick,
        shapes = ListItemDefaults.segmentedShapes(index, count),
        modifier = modifier,
        colors = ListItemDefaults.segmentedColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
        overlineContent = { Text(overline) },
        supportingContent = if (rest.isEmpty() && !pending && !unsaved) null else ({
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (rest.isNotEmpty()) Text(rest, maxLines = 2, overflow = TextOverflow.Ellipsis)
                if (pending || unsaved) FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (unsaved) StatusChip("Unsaved changes", tone = ChipTone.Tertiary)
                    if (pending) PendingChip()
                }
            }
        }),
    ) { Text(first.ifEmpty { "(empty)" }, style = MaterialTheme.typography.titleMedium, maxLines = 2, overflow = TextOverflow.Ellipsis) }
}

@Composable
internal fun PendingChip() = StatusChip("Waiting to send", icon = Icons.Outlined.Schedule)

@Preview
@Composable
private fun WrittenPreview() = PhantomTheme { WrittenScreen(Nav(rememberNavController()), FakePhantomRepository(), DraftStore(File("preview"))) }
