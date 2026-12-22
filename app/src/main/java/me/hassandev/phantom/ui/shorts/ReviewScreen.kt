@file:OptIn(UnstableApi::class)

package me.hassandev.phantom.ui.shorts

import android.os.SystemClock
import androidx.annotation.OptIn
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.TaskAlt
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.LifecycleStartEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.media3.common.util.UnstableApi
import androidx.media3.ui.compose.ContentFrame
import androidx.media3.ui.compose.SURFACE_TYPE_TEXTURE_VIEW
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import me.hassandev.phantom.container
import me.hassandev.phantom.data.PhantomRepository
import me.hassandev.phantom.data.model.ShortClip
import me.hassandev.phantom.data.model.ShortReview
import me.hassandev.phantom.data.model.ShortStatus
import me.hassandev.phantom.ui.Nav
import me.hassandev.phantom.ui.components.EmptyState
import me.hassandev.phantom.ui.setup.rememberSignIn
import me.hassandev.phantom.ui.shorts.video.ShortPlayer
import me.hassandev.phantom.ui.shorts.video.ShortVideos
import me.hassandev.phantom.ui.shorts.video.VideoProblem

private const val DOUBLE_TAP_MS = 500L

/** The line of Shorts being reviewed and the player, kept through a rotation. */
class ReviewSession(videos: ShortVideos) : ViewModel() {
    val player = ShortPlayer(videos)
    /** Fixed when the screen opens, so a sync can't move the user to another Short. */
    var queue by mutableStateOf<List<Long>?>(null)
        private set
    var index by mutableIntStateOf(0)
    var finished by mutableStateOf(false)

    /** [startId] on its own when it isn't waiting: that's someone changing their mind about one Short. */
    fun open(clips: List<ShortClip>, startId: Long?) {
        if (queue != null) return
        val waiting = shortsToApprove(clips).map { it.id }
        val line = if (startId == null || startId in waiting) waiting else listOf(startId)
        index = line.indexOf(startId).coerceAtLeast(0)
        finished = line.isEmpty()
        queue = line
    }

    override fun onCleared() = player.stop()
}

@Composable
fun ReviewScreen(nav: Nav, repo: PhantomRepository, startId: Long?) {
    val videos = LocalContext.current.container.shortVideos
    val session = viewModel { ReviewSession(videos) }
    val clips by repo.clips.collectAsStateWithLifecycle(null)
    val scope = rememberCoroutineScope()
    val loaded = clips
    LaunchedEffect(loaded != null) { if (loaded != null) session.open(loaded, startId) }

    Surface(Modifier.fillMaxSize()) {
        val queue = session.queue
        Column(Modifier.fillMaxSize().systemBarsPadding()) {
            TopRow(session, queue.orEmpty().size, nav::back)
            when {
                loaded == null || queue == null -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { LoadingIndicator() }
                session.finished -> Finished(loaded.filter { it.id in queue }, nav::back)
                else -> {
                    val clip = loaded.firstOrNull { it.id == queue[session.index] }
                    if (clip == null) EmptyState(Icons.Outlined.TaskAlt, "Short not found", "It isn't in the sheet any more.")
                    else {
                        val next = nextWaiting(queue, session.index, loaded)
                        Review(clip, session.player, loaded.firstOrNull { next != null && it.id == queue[next] }?.driveFileId, repo) { review ->
                            scope.launch { repo.reviewShort(clip, review) }
                            // One opened just to change its answer has no line to move along.
                            if (queue.size == 1 && clip.stage != ShortStatus.Rendered) nav.back()
                            else if (next == null) session.finished = true
                            else session.index = next
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun TopRow(session: ReviewSession, count: Int, onBack: () -> Unit) {
    Row(Modifier.fillMaxWidth().heightIn(min = 56.dp).padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        IconButton(onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") }
        val moving = count > 1
        Text(
            if (moving && !session.finished) "${session.index + 1} of $count" else "",
            Modifier.weight(1f).padding(horizontal = 8.dp), style = MaterialTheme.typography.titleMediumEmphasized,
        )
        if (moving) {
            IconButton(
                { if (session.finished) session.finished = false else session.index = (session.index - 1).coerceAtLeast(0) },
                enabled = session.finished || session.index > 0,
            ) { Icon(Icons.Filled.SkipPrevious, "Previous Short") }
            IconButton({ session.index = (session.index + 1).coerceAtMost(count - 1) }, enabled = !session.finished && session.index < count - 1) { Icon(Icons.Filled.SkipNext, "Next Short") }
        }
    }
}

@Composable
private fun Finished(reviewed: List<ShortClip>, onDone: () -> Unit) {
    val approved = reviewed.count { it.stage == ShortStatus.Approved }
    val rejected = reviewed.count { it.stage == ShortStatus.Rejected }
    EmptyState(Icons.Outlined.TaskAlt, "All reviewed", if (reviewed.isEmpty()) "Rendered Shorts land here." else "$approved approved, $rejected rejected") {
        Button(onDone, shapes = ButtonDefaults.shapes()) { Text("Done") }
    }
}

@Composable
private fun Review(clip: ShortClip, player: ShortPlayer, nextFile: String?, repo: PhantomRepository, onReview: (ShortReview) -> Unit) {
    val scope = rememberCoroutineScope()
    var editing by rememberSaveable(clip.id) { mutableStateOf(false) }
    // The next Short takes this one's place at once: a double tap mustn't answer for it too.
    val shownAt = remember(clip.id) { SystemClock.uptimeMillis() }
    fun answer(review: ShortReview) { if (SystemClock.uptimeMillis() - shownAt >= DOUBLE_TAP_MS) onReview(review) }

    LifecycleStartEffect(player) {
        player.start()
        onStopOrDispose { player.stop() }
    }
    LifecycleResumeEffect(player) { onPauseOrDispose { player.pause() } }
    LaunchedEffect(player.player, clip.id, clip.driveFileId, player.attempt) { player.load(clip.id, clip.driveFileId, nextFile) }
    val view = LocalView.current
    DisposableEffect(player.playing) {
        view.keepScreenOn = player.playing
        onDispose { view.keepScreenOn = false }
    }

    val controls: @Composable () -> Unit = {
        if (player.problem == null) SeekRow(player)
        Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(clip.displayTitle, Modifier.weight(1f), style = MaterialTheme.typography.titleMediumEmphasized, maxLines = 2, overflow = TextOverflow.Ellipsis)
            IconButton({ player.pause(); editing = true }) { Icon(Icons.Outlined.Edit, "Edit title and notes") }
        }
        if (clip.canReview) ChoiceButtons(
            no = if (clip.isAlready(ShortReview.Reject)) "Rejected" else "Reject", canNo = !clip.isAlready(ShortReview.Reject),
            yes = if (clip.isAlready(ShortReview.Approve)) "Approved" else "Approve", canYes = !clip.isAlready(ShortReview.Approve),
            onNo = { answer(ShortReview.Reject) }, onYes = { answer(ShortReview.Approve) },
            modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 12.dp),
        ) else Text(
            // It moved on while this was open.
            clip.status, Modifier.padding(16.dp), style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
    BoxWithConstraints(Modifier.fillMaxSize()) {
        if (maxWidth > maxHeight) Row(Modifier.fillMaxSize()) {
            Video(clip, player, Modifier.fillMaxHeight().weight(1f))
            Column(Modifier.weight(1f).fillMaxHeight().verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.Center) { controls() }
        } else Column(Modifier.fillMaxSize()) {
            Video(clip, player, Modifier.fillMaxWidth().weight(1f))
            controls()
        }
    }

    if (editing) EditClipDialog(clip, { editing = false }) { seen, title, notes ->
        editing = false
        scope.launch { repo.saveClipTexts(seen, title, notes) }
    }
}

@Composable
private fun Video(clip: ShortClip, player: ShortPlayer, modifier: Modifier) {
    Box(modifier.padding(horizontal = 16.dp), contentAlignment = Alignment.Center) {
        val problem = player.problem
        if (problem != null) {
            ProblemCard(problem, player)
            return@Box
        }
        Box(
            Modifier.aspectRatio(9f / 16f, matchHeightConstraintsFirst = true).clip(MaterialTheme.shapes.large)
                .background(MaterialTheme.colorScheme.surfaceContainerHighest)
                .clickable(onClickLabel = if (player.playing) "Pause" else "Play", onClick = player::toggle)
                .semantics { contentDescription = "Video of ${clip.displayTitle}" },
            contentAlignment = Alignment.Center,
        ) {
            // A texture, not a surface: it follows the rounded corners and the screen's transitions.
            ContentFrame(player.player, Modifier.fillMaxSize(), SURFACE_TYPE_TEXTURE_VIEW, shutter = {})
            if (player.loading) LoadingIndicator()
            AnimatedVisibility(!player.loading && !player.playing, enter = fadeIn(), exit = fadeOut()) {
                Box(Modifier.size(72.dp).background(MaterialTheme.colorScheme.primaryContainer, CircleShape), contentAlignment = Alignment.Center) {
                    Icon(Icons.Filled.PlayArrow, null, Modifier.size(36.dp), tint = MaterialTheme.colorScheme.onPrimaryContainer)
                }
            }
        }
    }
}

/** Under the video, never over it: the captions have to stay readable. */
@Composable
private fun SeekRow(player: ShortPlayer) {
    var now by remember { mutableLongStateOf(player.position) }
    var dragging by remember { mutableStateOf(false) }
    var dragTo by remember { mutableFloatStateOf(0f) }
    LaunchedEffect(player, player.player) {
        while (true) {
            now = player.position
            delay(100)
        }
    }
    val length = player.duration
    val shown = if (dragging) (dragTo * length).toLong() else now
    Row(Modifier.fillMaxWidth().padding(start = 4.dp, end = 16.dp), verticalAlignment = Alignment.CenterVertically) {
        IconButton(player::toggle) { Icon(if (player.playing) Icons.Filled.Pause else Icons.Filled.PlayArrow, if (player.playing) "Pause" else "Play") }
        Slider(
            value = if (length > 0) (shown.toFloat() / length).coerceIn(0f, 1f) else 0f,
            onValueChange = { dragging = true; dragTo = it },
            onValueChangeFinished = {
                player.seekTo((dragTo * length).toLong())
                now = (dragTo * length).toLong()
                dragging = false
            },
            enabled = length > 0,
            modifier = Modifier.weight(1f).padding(horizontal = 8.dp).semantics {
                contentDescription = "Position"
                stateDescription = "${clock(shown)} of ${clock(length)}"
            },
        )
        Text("${clock(shown)} / ${clock(length)}", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun ProblemCard(problem: VideoProblem, player: ShortPlayer) {
    val signIn = rememberSignIn(onDone = player::retry)
    val (title, text) = when (problem) {
        VideoProblem.NotUploaded -> "Not in Drive yet" to "Run \"phantom shorts sync\" on the PC to upload it."
        VideoProblem.Gone -> "Video not found" to "It was removed from Drive, or Google doesn't let Phantom open it. If every Short says this, Phantom isn't allowed to read the ones uploaded from the PC."
        VideoProblem.NoAccess -> "No access" to "Google Drive refused to open the video for Phantom."
        VideoProblem.SignIn -> "Sign in again" to (signIn.error ?: "Google needs you before it plays videos from Drive.")
        VideoProblem.Offline -> "No connection" to "This Short isn't saved on the phone."
        VideoProblem.Busy -> "Drive is busy" to "Try again in a moment."
        VideoProblem.CantPlay -> "Can't play this video" to "This phone couldn't decode it."
        VideoProblem.Damaged -> "Can't play this video" to "The file in Drive looks damaged."
        VideoProblem.Other -> "Can't play this video" to "Something went wrong loading it from Drive."
    }
    Surface(shape = MaterialTheme.shapes.large, color = MaterialTheme.colorScheme.surfaceContainerHigh) {
        Column(
            Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(24.dp).semantics { liveRegion = LiveRegionMode.Polite },
            verticalArrangement = Arrangement.spacedBy(8.dp), horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(title, style = MaterialTheme.typography.titleLargeEmphasized, textAlign = TextAlign.Center)
            Text(text, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
            when (problem) {
                VideoProblem.NotUploaded -> Unit
                VideoProblem.SignIn -> Button(signIn::start, shapes = ButtonDefaults.shapes()) { Text("Sign in") }
                else -> FilledTonalButton(player::retry, shapes = ButtonDefaults.shapes()) { Text("Try again") }
            }
        }
    }
}
