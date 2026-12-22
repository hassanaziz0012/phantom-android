package me.hassandev.phantom.ui.calendar

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Today
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.compose.rememberNavController
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.TextStyle
import java.time.temporal.ChronoUnit
import java.time.temporal.WeekFields
import java.util.Locale
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch
import me.hassandev.phantom.data.PhantomRepository
import me.hassandev.phantom.data.fake.FakePhantomRepository
import me.hassandev.phantom.ui.Nav
import me.hassandev.phantom.ui.components.ScreenScaffold
import me.hassandev.phantom.ui.components.SectionHeader
import me.hassandev.phantom.ui.theme.PhantomTheme

/** Months either way of the one the screen opened on. */
private const val REACH = 600

/**
 * The month as a grid, where empty days stand out, then the same month as an agenda that has room
 * for titles, times and the length of each gap.
 */
@Composable
fun CalendarScreen(nav: Nav, repo: PhantomRepository) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val items by remember(repo) { combine(repo.projects, repo.clips, ::publishItems) }.collectAsStateWithLifecycle(null)
    val now by rememberNow()
    val today = now.toLocalDate()
    val start = rememberSaveable { today.withDayOfMonth(1).toEpochDay() }
    val startMonth = YearMonth.from(LocalDate.ofEpochDay(start))
    val pager = rememberPagerState(REACH) { REACH * 2 + 1 }
    val month = startMonth.plusMonths((pager.currentPage - REACH).toLong())
    val list = rememberLazyListState()
    /** A tapped day, until its row has been scrolled to. */
    var target by remember { mutableStateOf<LocalDate?>(null) }
    fun show(m: YearMonth) { scope.launch { pager.animateScrollToPage(REACH + ChronoUnit.MONTHS.between(startMonth, m).toInt()) } }

    val rows = remember(items, month, today) { items?.let { agendaRows(agenda(month, it, today)) }.orEmpty() }
    LaunchedEffect(target, month, rows) {
        val day = target ?: return@LaunchedEffect
        val index = rows.indexOfFirst { it is AgendaRow.Entry && (it.entry as? AgendaEntry.Day)?.date == day }
        if (YearMonth.from(day) != month || index < 0) return@LaunchedEffect
        // After the grid, which is item 0.
        list.animateScrollToItem(index + 1)
        target = null
    }

    ScreenScaffold(
        month.localized("LLLLy"),
        onBack = nav::back,
        onRefresh = repo::refresh,
        actions = {
            if (month != YearMonth.from(today)) IconButton({ show(YearMonth.from(today)) }) { Icon(Icons.Filled.Today, "Go to today") }
            IconButton({ show(month.minusMonths(1)) }) { Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, "Previous month") }
            IconButton({ show(month.plusMonths(1)) }) { Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, "Next month") }
        },
    ) { padding ->
        val all = items ?: return@ScreenScaffold
        val byDate = remember(all) { all.groupBy { it.date } }
        val direction = LocalLayoutDirection.current
        LazyColumn(
            Modifier.fillMaxSize(),
            state = list,
            contentPadding = PaddingValues(
                start = padding.calculateStartPadding(direction) + 16.dp,
                end = padding.calculateEndPadding(direction) + 16.dp,
                top = padding.calculateTopPadding(),
                bottom = padding.calculateBottomPadding() + 24.dp,
            ),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item("grid") {
                Column(Modifier.padding(bottom = 4.dp)) {
                    WeekdayNames()
                    HorizontalPager(pager, pageSpacing = 16.dp) { page ->
                        MonthGrid(startMonth.plusMonths((page - REACH).toLong()), today, byDate) { day ->
                            target = day
                            if (YearMonth.from(day) != month) show(YearMonth.from(day))
                        }
                    }
                }
            }
            items(rows, key = { it.key }) { row ->
                when (row) {
                    is AgendaRow.Header -> SectionHeader(row.text, Modifier.animateItem())
                    is AgendaRow.Entry -> when (val e = row.entry) {
                        is AgendaEntry.Day -> DayRow(e, today, Modifier.animateItem()) { openItem(context, nav, it) }
                        is AgendaEntry.Gap -> GapRow(e, past = e.to < today, Modifier.animateItem())
                    }
                }
            }
        }
    }
}

private sealed interface AgendaRow {
    val key: String
    data class Header(val text: String) : AgendaRow { override val key get() = text }
    data class Entry(val entry: AgendaEntry) : AgendaRow {
        override val key get() = when (entry) { is AgendaEntry.Day -> "day ${entry.date}"; is AgendaEntry.Gap -> "gap ${entry.from}" }
    }
}

/** Headers only where a month holds both. */
private fun agendaRows(agenda: Agenda): List<AgendaRow> {
    val (ahead, earlier) = agenda.ahead.map(AgendaRow::Entry) to agenda.earlier.map(AgendaRow::Entry)
    if (ahead.isEmpty() || earlier.isEmpty()) return ahead + earlier
    return listOf(AgendaRow.Header("Coming up")) + ahead + AgendaRow.Header("Earlier this month") + earlier
}

@Composable
private fun WeekdayNames() {
    val first = WeekFields.of(Locale.getDefault()).firstDayOfWeek
    // Every day below says its weekday, so a screen reader can skip these.
    Row(Modifier.fillMaxWidth().padding(vertical = 8.dp).clearAndSetSemantics {}) {
        repeat(7) {
            Text(
                first.plus(it.toLong()).getDisplayName(TextStyle.NARROW_STANDALONE, Locale.getDefault()), Modifier.weight(1f),
                style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center,
            )
        }
    }
}

/** Always six weeks, so the agenda doesn't jump between months. */
@Composable
private fun MonthGrid(month: YearMonth, today: LocalDate, items: Map<LocalDate, List<PublishItem>>, onDay: (LocalDate) -> Unit) {
    val first = month.atDay(1).with(WeekFields.of(Locale.getDefault()).dayOfWeek(), 1)
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        repeat(6) { week ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                repeat(7) { d ->
                    val day = first.plusDays(week * 7L + d)
                    DayCell(day, YearMonth.from(day) == month, day == today, items[day].orEmpty(), Modifier.weight(1f)) { onDay(day) }
                }
            }
        }
    }
}

/** A filled cell has something on it, in the colour its row below has: a bar for a long video, a dot for each Short. */
@Composable
private fun DayCell(day: LocalDate, inMonth: Boolean, isToday: Boolean, items: List<PublishItem>, modifier: Modifier, onClick: () -> Unit) {
    val c = MaterialTheme.colorScheme
    val videos = items.count { it.kind == PublishKind.Video }
    val shorts = items.size - videos
    val (fill, content) = when {
        videos > 0 -> c.primary to c.onPrimary
        shorts > 0 -> c.tertiaryContainer to c.onTertiaryContainer
        else -> Color.Transparent to if (isToday) c.primary else c.onSurfaceVariant
    }
    val shape = MaterialTheme.shapes.medium
    val description = listOfNotNull(
        day.localized("EEEEMMMMd"),
        "today".takeIf { isToday },
        when (videos) { 0 -> null; 1 -> "1 long video"; else -> "$videos long videos" },
        when (shorts) { 0 -> null; 1 -> "1 Short"; else -> "$shorts Shorts" },
        "empty".takeIf { items.isEmpty() },
    ).joinToString()
    Column(
        modifier
            .alpha(if (inMonth) 1f else 0.5f)
            .heightIn(min = 48.dp)
            .clip(shape)
            .then(if (items.isEmpty()) Modifier else Modifier.clickable(onClick = onClick))
            // Today's ring stands clear of the fill, so it shows on any colour.
            .then(if (isToday) Modifier.border(2.dp, c.primary, shape).padding(4.dp) else Modifier)
            .background(fill, if (isToday) MaterialTheme.shapes.small else shape)
            .padding(vertical = 4.dp)
            .semantics(mergeDescendants = true) { contentDescription = description },
        verticalArrangement = Arrangement.spacedBy(2.dp, Alignment.CenterVertically),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            "${day.dayOfMonth}", Modifier.clearAndSetSemantics {},
            style = if (isToday || items.isNotEmpty()) MaterialTheme.typography.bodyMediumEmphasized else MaterialTheme.typography.bodyMedium,
            color = content,
        )
        Row(Modifier.height(6.dp), horizontalArrangement = Arrangement.spacedBy(3.dp), verticalAlignment = Alignment.CenterVertically) {
            if (videos > 0) Box(Modifier.size(16.dp, 6.dp).background(content, CircleShape))
            repeat(shorts.coerceAtMost(3)) { Box(Modifier.size(6.dp).background(content, CircleShape)) }
        }
    }
}

/** Wide enough for "19–24" at any font size (Android grows big sizes less, so it goes by the text's own), and the same on every row. */
@Composable
private fun dateColumn() = Modifier.width(with(LocalDensity.current) { 14.sp.toDp() * 3.3f })

@Composable
private fun DayRow(entry: AgendaEntry.Day, today: LocalDate, modifier: Modifier, onItem: (PublishItem) -> Unit) {
    val isToday = entry.date == today
    val color = if (isToday) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface
    Row(modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Column(dateColumn().padding(top = 8.dp).semantics(mergeDescendants = true) {}, horizontalAlignment = Alignment.CenterHorizontally) {
            Text("${entry.date.dayOfMonth}", style = MaterialTheme.typography.titleLargeEmphasized, color = color)
            Text(entry.date.localized("EEE"), style = MaterialTheme.typography.labelMedium, color = if (isToday) color else MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap)) {
            entry.items.forEachIndexed { i, item -> PublishRow(item, i, entry.items.size, { onItem(item) }) }
        }
    }
}

/** Outlined and hollow, where days with something are filled. Gaps still ahead can be filled, so they speak up. */
@Composable
private fun GapRow(gap: AgendaEntry.Gap, past: Boolean, modifier: Modifier) {
    val c = MaterialTheme.colorScheme
    Row(modifier.fillMaxWidth().semantics(mergeDescendants = true) {}, horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(
            "${gap.from.dayOfMonth}–${gap.to.dayOfMonth}", dateColumn(), maxLines = 1, softWrap = false,
            style = MaterialTheme.typography.labelLarge, color = c.onSurfaceVariant, textAlign = TextAlign.Center,
        )
        Text(
            "${gap.days} empty days",
            Modifier.weight(1f).border(1.dp, c.outlineVariant, MaterialTheme.shapes.large).padding(16.dp, 12.dp),
            style = if (past) MaterialTheme.typography.bodyMedium else MaterialTheme.typography.bodyMediumEmphasized,
            color = if (past) c.onSurfaceVariant else c.onSurface,
        )
    }
}

@Preview
@Composable
private fun CalendarPreview() = PhantomTheme { CalendarScreen(Nav(rememberNavController()), FakePhantomRepository()) }
