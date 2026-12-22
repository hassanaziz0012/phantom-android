package me.hassandev.phantom.ui.ideas

import android.content.Context
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ViewList
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.DoneAll
import androidx.compose.material.icons.outlined.Lightbulb
import androidx.compose.material.icons.outlined.Style
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.pulltorefresh.PullToRefreshDefaults
import androidx.compose.material3.pulltorefresh.rememberPullToRefreshState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.preferencesDataStore
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.compose.rememberNavController
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import me.hassandev.phantom.container
import me.hassandev.phantom.data.PhantomRepository
import me.hassandev.phantom.data.SyncStatus
import me.hassandev.phantom.data.fake.FakePhantomRepository
import me.hassandev.phantom.ui.Nav
import me.hassandev.phantom.ui.components.EmptyState
import me.hassandev.phantom.ui.components.ToastTone
import me.hassandev.phantom.ui.theme.PhantomTheme

private val Context.ideasStore by preferencesDataStore("ideas")
private val showListKey = booleanPreferencesKey("show_list")

@Composable
fun IdeasScreen(nav: Nav, repo: PhantomRepository) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val review = viewModel { IdeasViewModel(repo) { context.container.toaster.show(it, tone = ToastTone.Error) } }.review
    // Null for the moment it takes to load, so the wrong view doesn't flash.
    val showList by remember { context.ideasStore.data.map { it[showListKey] ?: false } }.collectAsStateWithLifecycle(null)
    val status by repo.syncStatus.collectAsStateWithLifecycle()
    IdeasContent(review, status, showList, { list -> scope.launch { context.ideasStore.edit { it[showListKey] = list } } }, { nav.open(AddIdeaRoute()) }, repo::refresh)
}

private val querySaver = listSaver<ListQuery, String?>(
    save = { listOf(it.filter.name, it.format, it.sourceType, it.sort.name) },
    restore = { (filter, format, source, sort) -> ListQuery(ListFilter.valueOf(filter!!), format, source, IdeaSort.valueOf(sort!!)) },
)

@Composable
private fun IdeasContent(
    review: IdeaReview,
    status: SyncStatus,
    showList: Boolean?,
    onShowList: (Boolean) -> Unit,
    onAdd: () -> Unit,
    onRefresh: suspend () -> Unit,
) {
    val state = review.state
    var query by rememberSaveable(stateSaver = querySaver) { mutableStateOf(ListQuery()) }
    var opened by rememberSaveable { mutableStateOf<Long?>(null) }
    var reasonFor by rememberSaveable { mutableStateOf<Long?>(null) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Ideas") },
                subtitle = { if (state.loaded) Text(if (state.deck.isEmpty()) "All decided" else "${state.deck.size} to decide") },
                actions = {
                    IconButton(onAdd) { Icon(Icons.Filled.Add, "Add an idea") }
                    FilledTonalIconButton({ onShowList(showList != true) }) {
                        if (showList == true) Icon(Icons.Outlined.Style, "Show as cards") else Icon(Icons.AutoMirrored.Outlined.ViewList, "Show as a list")
                    }
                },
            )
        },
        bottomBar = {
            if (showList == true && state.last != null) UndoBar(state, { reasonFor = it }, review::undo, Modifier.padding(horizontal = 16.dp, vertical = 4.dp))
        },
    ) { padding ->
        if (showList == null || !state.loaded) return@Scaffold
        val finished = @Composable { Finished(state) { query = ListQuery(it); onShowList(true) } }
        Crossfade(showList, Modifier.padding(padding), animationSpec = MaterialTheme.motionScheme.defaultEffectsSpec(), label = "view") { list ->
            when {
                state.ideas.isEmpty() && state.archive.isEmpty() && status.lastSyncAt == null && status.error == null ->
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { LoadingIndicator() }
                list -> Refreshable(onRefresh) { IdeaList(state, query, { query = it }, { opened = it.id }) }
                state.deck.isEmpty() && state.history.isEmpty() -> Refreshable(onRefresh) { finished() }
                else -> IdeaDeck(state, review, { reasonFor = it }, Modifier.fillMaxSize(), finished)
            }
        }
    }

    opened?.let { id ->
        val idea = state.find(id) ?: state.archive.firstOrNull { it.id == id }
        if (idea != null) IdeaSheet(idea, { review.decide(id, it) }, { reasonFor = id }) { opened = null }
    }
    reasonFor?.let { id ->
        state.find(id)?.let { ReasonDialog(it, { reason -> review.setReason(id, reason) }) { reasonFor = null } }
    }
}

/** Nothing left to decide. */
@Composable
private fun Finished(state: IdeasState, onOpen: (ListFilter) -> Unit) {
    if (state.ideas.isEmpty()) {
        EmptyState(Icons.Outlined.Lightbulb, "No ideas yet", "New ones show up here once they're in the sheet")
        return
    }
    val pop = remember { Animatable(0.8f) }
    val spring = MaterialTheme.motionScheme.slowSpatialSpec<Float>()
    LaunchedEffect(Unit) { pop.animateTo(1f, spring) }
    val done = state.history.map { it.idea.id }.distinct().size
    EmptyState(
        Icons.Filled.DoneAll,
        "All decided",
        when (done) { 0 -> "No ideas are waiting for you"; 1 -> "You went through 1 idea"; else -> "You went through $done ideas" },
        Modifier.graphicsLayer { scaleX = pop.value; scaleY = pop.value },
    ) {
        FlowRow(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally)) {
            listOf(ListFilter.No, ListFilter.Maybe, ListFilter.Yes).forEach { filter ->
                val count = state.ideas.count { it.decision == filter.decision }
                if (count > 0) FilledTonalButton({ onOpen(filter) }) { Text("$count ${filter.label}") }
            }
        }
    }
}

@Composable
private fun Refreshable(onRefresh: suspend () -> Unit, content: @Composable () -> Unit) {
    val scope = rememberCoroutineScope()
    val state = rememberPullToRefreshState()
    var refreshing by remember { mutableStateOf(false) }
    PullToRefreshBox(
        isRefreshing = refreshing,
        onRefresh = {
            refreshing = true
            scope.launch { try { onRefresh() } finally { refreshing = false } }
        },
        state = state,
        modifier = Modifier.fillMaxSize(),
        indicator = { PullToRefreshDefaults.LoadingIndicator(state, refreshing, Modifier.align(Alignment.TopCenter)) },
    ) { content() }
}

@Preview
@Composable
private fun DeckPreview() = PhantomTheme { IdeasPreview(list = false) }

@Preview
@Composable
private fun ListPreview() = PhantomTheme { IdeasPreview(list = true) }

@Composable
private fun IdeasPreview(list: Boolean) {
    val scope = rememberCoroutineScope()
    val review = remember { IdeaReview(FakePhantomRepository(), scope) {} }
    IdeasContent(review, SyncStatus(), list, {}, {}, {})
}
