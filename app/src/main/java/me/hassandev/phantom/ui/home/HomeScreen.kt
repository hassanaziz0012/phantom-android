package me.hassandev.phantom.ui.home

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.ContentCut
import androidx.compose.material.icons.filled.EditNote
import androidx.compose.material.icons.filled.Lightbulb
import androidx.compose.material.icons.filled.SmartDisplay
import androidx.compose.material.icons.outlined.CalendarMonth
import androidx.compose.material.icons.outlined.CloudOff
import androidx.compose.material.icons.outlined.EventBusy
import androidx.compose.material.icons.outlined.NotificationsActive
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedListItem
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.compose.rememberNavController
import java.time.LocalDateTime
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.combine
import me.hassandev.phantom.data.PhantomRepository
import me.hassandev.phantom.data.fake.FakePhantomRepository
import me.hassandev.phantom.ui.Nav
import me.hassandev.phantom.ui.calendar.CalendarRoute
import me.hassandev.phantom.ui.calendar.PublishItem
import me.hassandev.phantom.ui.calendar.PublishRow
import me.hassandev.phantom.ui.calendar.dayText
import me.hassandev.phantom.ui.calendar.openItem
import me.hassandev.phantom.ui.calendar.publishItems
import me.hassandev.phantom.ui.calendar.rememberNow
import me.hassandev.phantom.ui.components.EmptyState
import me.hassandev.phantom.ui.components.ScreenScaffold
import me.hassandev.phantom.ui.ideas.IdeasRoute
import me.hassandev.phantom.ui.settings.SettingsRoute
import me.hassandev.phantom.ui.settings.syncText
import me.hassandev.phantom.ui.shorts.ReviewShortsRoute
import me.hassandev.phantom.ui.shorts.ShortsRoute
import me.hassandev.phantom.ui.theme.PhantomTheme
import me.hassandev.phantom.ui.written.WrittenRoute

private const val NEXT_UP = 3

@Composable
fun HomeScreen(nav: Nav, repo: PhantomRepository) {
    val context = LocalContext.current
    val state by remember(repo) { combine(repo.ideas, repo.clips, repo.posts, ::homeState) }.collectAsStateWithLifecycle(null)
    val items by remember(repo) { combine(repo.projects, repo.clips, ::publishItems) }.collectAsStateWithLifecycle(null)
    val status by repo.syncStatus.collectAsStateWithLifecycle()
    val unsent by repo.pendingCount.collectAsStateWithLifecycle(0)
    val now by rememberNow()
    val notify = rememberNotifyChoice()

    ScreenScaffold(
        "Home",
        // Errors are the status banner's to show.
        subtitle = if (status.lastSyncAt == null) null else syncText(status.copy(error = null), unsent, now),
        onRefresh = repo::refresh,
        actions = {
            IconButton({ nav.open(CalendarRoute) }) { Icon(Icons.Outlined.CalendarMonth, "Publishing calendar") }
            IconButton({ nav.open(SettingsRoute) }) { Icon(Icons.Outlined.Settings, "Settings") }
        },
    ) { padding ->
        val home = state
        val dated = items
        when {
            home == null || dated == null || (status.lastSyncAt == null && status.error == null) -> Loading(padding)
            status.lastSyncAt == null -> EmptyState(Icons.Outlined.CloudOff, "Nothing here yet", "Your calendar appears after the first sync.", Modifier.padding(padding))
            else -> Home(
                home, dated.filter { it.isUpcoming(now) }.take(NEXT_UP), now, status.tabProblems.values.toList(), notify, padding,
                onReview = { if (it == Review.Shorts) nav.open(ReviewShortsRoute()) else nav.tab(it.route) },
                onCalendar = { nav.open(CalendarRoute) },
                onItem = { openItem(context, nav, it) },
            )
        }
    }
}

private val Review.route: Any get() = when (this) {
    Review.Shorts, Review.Clips -> ShortsRoute
    Review.Drafts -> WrittenRoute
    Review.Ideas -> IdeasRoute
}

private val Review.icon: ImageVector get() = when (this) {
    Review.Shorts -> Icons.Filled.SmartDisplay
    Review.Drafts -> Icons.Filled.EditNote
    Review.Clips -> Icons.Filled.ContentCut
    Review.Ideas -> Icons.Filled.Lightbulb
}

/** The saved copy usually beats this; it only shows when there's really a wait. */
@Composable
private fun Loading(padding: PaddingValues) {
    var slow by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { delay(400); slow = true }
    Box(Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.Center) { if (slow) LoadingIndicator() }
}

@Composable
private fun Home(
    state: HomeState,
    upcoming: List<PublishItem>,
    now: LocalDateTime,
    problems: List<String>,
    notify: NotifyChoice,
    padding: PaddingValues,
    onReview: (Review) -> Unit,
    onCalendar: () -> Unit,
    onItem: (PublishItem) -> Unit,
) {
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(padding).padding(horizontal = 16.dp).padding(top = 8.dp, bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        val first = state.waiting.firstOrNull()
        // A tab that couldn't be read may hold work, so then it isn't all clear.
        if (first == null && problems.isEmpty()) {
            AllClear(notify)
        } else {
            if (first != null) MainReview(first) { onReview(first.review) }
            OtherReviews(state.waiting.drop(1), onReview)
            doneText(state.done.filterNot { r -> problems.any { r.tab.title in it } })?.let { DoneLine(it) }
            if (notify.offer && LocalContext.current.isSettledIn()) NotifyOffer(notify)
        }
        problems.forEach {
            Text(it, Modifier.padding(horizontal = 16.dp), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.error)
        }
        Upcoming(upcoming, now, onCalendar, onItem)
    }
}

/** What's closest to being published: the one thing to do first. */
@Composable
private fun MainReview(w: Waiting, onClick: () -> Unit) {
    val c = MaterialTheme.colorScheme
    Surface(onClick, Modifier.fillMaxWidth(), shape = MaterialTheme.shapes.extraLargeIncreased, color = c.primaryContainer, contentColor = c.onPrimaryContainer) {
        Column(Modifier.padding(24.dp)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text("${w.count}", Modifier.weight(1f), style = MaterialTheme.typography.displayLargeEmphasized)
                Box(Modifier.size(80.dp).background(c.primary, MaterialShapes.Cookie7Sided.toShape()), contentAlignment = Alignment.Center) {
                    Icon(w.review.icon, null, Modifier.size(36.dp), tint = c.onPrimary)
                }
            }
            Text(w.review.label(w.count), style = MaterialTheme.typography.headlineSmallEmphasized)
            if (w.next.isNotBlank()) Text(w.next, Modifier.padding(top = 4.dp), style = MaterialTheme.typography.bodyLarge, maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
private fun OtherReviews(waiting: List<Waiting>, onReview: (Review) -> Unit) {
    if (waiting.isEmpty()) return
    Column(verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap)) {
        waiting.forEachIndexed { i, w ->
            SegmentedListItem(
                onClick = { onReview(w.review) },
                shapes = ListItemDefaults.segmentedShapes(i, waiting.size),
                colors = ListItemDefaults.segmentedColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
                leadingContent = { Icon(w.review.icon, null) },
                trailingContent = { Text("${w.count}", style = MaterialTheme.typography.titleLargeEmphasized, color = MaterialTheme.colorScheme.onSurface) },
            ) { Text(w.review.label(w.count).replaceFirstChar { it.uppercase() }) }
        }
    }
}

@Composable
private fun DoneLine(text: String) = Row(
    Modifier.padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically,
) {
    Icon(Icons.Filled.Check, null, Modifier.size(20.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
    Text(text, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

@Composable
private fun NotifyOffer(notify: NotifyChoice) {
    Surface(Modifier.fillMaxWidth(), shape = MaterialTheme.shapes.large, color = MaterialTheme.colorScheme.surfaceContainerHigh) {
        Column(Modifier.padding(start = 16.dp, end = 8.dp, top = 16.dp, bottom = 8.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                Icon(Icons.Outlined.NotificationsActive, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
                Text("Get notified about new ideas and Shorts?", Modifier.padding(end = 8.dp), style = MaterialTheme.typography.bodyLarge)
            }
            Row(Modifier.align(Alignment.End), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                TextButton({ notify.set(false) }) { Text("No thanks") }
                FilledTonalButton({ notify.set(true) }) { Text("Notify me") }
            }
        }
    }
}

@Composable
private fun Upcoming(items: List<PublishItem>, now: LocalDateTime, onCalendar: () -> Unit, onItem: (PublishItem) -> Unit) {
    Column {
        Row(Modifier.fillMaxWidth().padding(start = 16.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(
                "Publishing next", Modifier.weight(1f).semantics { heading() },
                style = MaterialTheme.typography.titleSmallEmphasized, color = MaterialTheme.colorScheme.primary,
            )
            TextButton(onCalendar) { Text("Calendar") }
        }
        Column(verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap)) {
            items.forEachIndexed { i, item -> PublishRow(item, i, items.size, { onItem(item) }, day = dayText(item.date, now.toLocalDate())) }
            if (items.isEmpty()) SegmentedListItem(
                onClick = onCalendar,
                shapes = ListItemDefaults.segmentedShapes(0, 1),
                colors = ListItemDefaults.segmentedColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
                leadingContent = { Icon(Icons.Outlined.EventBusy, null) },
            ) { Text("Nothing scheduled") }
        }
    }
}

@Composable
private fun HomePreview(state: HomeState, items: List<PublishItem> = emptyList()) = PhantomTheme {
    Surface { Home(state, items, LocalDateTime.of(2026, 12, 22, 9, 0), emptyList(), NotifyChoice(on = false, offer = true) {}, PaddingValues(), {}, {}, {}) }
}

@Preview
@Composable
private fun WaitingPreview() = HomePreview(HomeState(listOf(Waiting(Review.Shorts, 2, "One Roll, One Week"), Waiting(Review.Ideas, 7, "")), listOf(Review.Drafts, Review.Clips)))

@Preview
@Composable
private fun AllClearPreview() = HomePreview(HomeState(emptyList(), Review.entries))
