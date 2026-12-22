package me.hassandev.phantom.ui.calendar

import android.content.Context
import android.content.Intent
import android.text.format.DateFormat
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.SmartDisplay
import androidx.compose.material.icons.filled.VideoLibrary
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedListItem
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.time.temporal.TemporalAccessor
import java.util.Locale
import kotlinx.coroutines.delay
import me.hassandev.phantom.ui.Nav
import me.hassandev.phantom.ui.projects.ProjectsRoute
import me.hassandev.phantom.ui.shorts.ClipRoute

/** The phone's time, kept current each minute and on return, so "today" and the time zone never go stale. */
@Composable
fun rememberNow(): State<LocalDateTime> {
    val now = remember { mutableStateOf(LocalDateTime.now()) }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(lifecycle) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            while (true) {
                now.value = LocalDateTime.now()
                delay(60_000L - System.currentTimeMillis() % 60_000L)
            }
        }
    }
    return now
}

/** [this] in the phone's language, with the fields of [skeleton] in the order that language uses. */
fun TemporalAccessor.localized(skeleton: String): String {
    val locale = Locale.getDefault()
    return DateTimeFormatter.ofPattern(DateFormat.getBestDateTimePattern(locale, skeleton), locale).format(this)
}

fun timeText(context: Context, time: LocalTime): String = time.localized(if (DateFormat.is24HourFormat(context)) "Hm" else "hm")

/** "Today", "Tomorrow", or the date. */
fun dayText(date: LocalDate, today: LocalDate): String = when (date) {
    today -> "Today"
    today.plusDays(1) -> "Tomorrow"
    else -> date.localized("EEEMMMd")
}

/** Opens the video or Short itself. Without a link yet, a Short opens its details and a video the Projects tab. */
fun openItem(context: Context, nav: Nav, item: PublishItem) {
    val opened = item.url != null && runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, item.url.toUri())) }.isSuccess
    if (!opened) if (item.kind == PublishKind.Video) nav.tab(ProjectsRoute) else nav.open(ClipRoute(item.rowId))
}

/** One video or Short. [day] is left out where the date already stands beside it. */
@Composable
fun PublishRow(item: PublishItem, index: Int, count: Int, onClick: () -> Unit, modifier: Modifier = Modifier, day: String? = null) {
    val context = LocalContext.current
    val c = MaterialTheme.colorScheme
    val video = item.kind == PublishKind.Video
    SegmentedListItem(
        onClick = onClick,
        shapes = ListItemDefaults.segmentedShapes(index, count),
        modifier = modifier,
        colors = ListItemDefaults.segmentedColors(containerColor = c.surfaceContainer),
        leadingContent = {
            Box(
                Modifier.size(40.dp).background(if (video) c.primary else c.tertiaryContainer, MaterialTheme.shapes.medium),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    if (video) Icons.Filled.VideoLibrary else Icons.Filled.SmartDisplay,
                    if (video) "Long video" else "Short",
                    tint = if (video) c.onPrimary else c.onTertiaryContainer,
                )
            }
        },
        supportingContent = {
            Text(listOfNotNull(day, item.time?.let { timeText(context, it) }, item.status.ifBlank { null }).joinToString(" · "))
        },
    ) { Text(item.title, maxLines = 2, overflow = TextOverflow.Ellipsis) }
}
