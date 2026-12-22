package me.hassandev.phantom.ui.update

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import me.hassandev.phantom.update.ChangelogEntry
import me.hassandev.phantom.update.UpdateState
import me.hassandev.phantom.update.Updater

/** Slides up when a newer release is found: what's new, and one button that downloads and installs it. */
@Composable
fun UpdateSheet(updater: Updater) {
    val state by updater.state.collectAsStateWithLifecycle()
    var open by remember { mutableStateOf(false) }
    var found by remember { mutableStateOf<UpdateState.Available?>(null) }
    LaunchedEffect(state) {
        (state as? UpdateState.Available)?.let { found = it; open = true }
    }
    val update = found ?: return
    if (!open) return
    UpdateSheetContent(update, state, updater::update) { open = false }
}

@Composable
private fun UpdateSheetContent(update: UpdateState.Available, state: UpdateState, onUpdate: () -> Unit, onDismiss: () -> Unit) {
    ModalBottomSheet(onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(Modifier.padding(start = 24.dp, end = 24.dp, bottom = 24.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
            Text("Phantom ${update.version} is here", style = MaterialTheme.typography.headlineMediumEmphasized)
            Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                ReleaseNotes(update.notes)
            }
            when (state) {
                is UpdateState.Downloading, UpdateState.Checking -> {
                    val progress = (state as? UpdateState.Downloading)?.progress
                    if (progress == null) LinearWavyProgressIndicator(Modifier.fillMaxWidth())
                    else LinearWavyProgressIndicator({ progress }, Modifier.fillMaxWidth())
                    Text("Downloading. You can keep using the app.", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                else -> {
                    if (state is UpdateState.Failed) Text(state.message, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.error)
                    val size = ButtonDefaults.MediumContainerHeight
                    Button(
                        onUpdate, modifier = Modifier.fillMaxWidth().heightIn(size),
                        shapes = ButtonDefaults.shapesFor(size), contentPadding = ButtonDefaults.contentPaddingFor(size),
                    ) {
                        val label = when (state) { is UpdateState.ReadyToInstall -> "Install"; is UpdateState.Failed -> "Try again"; else -> "Update now" }
                        Text(label, style = ButtonDefaults.textStyleFor(size))
                    }
                    TextButton(onDismiss, Modifier.align(Alignment.CenterHorizontally)) { Text("Later") }
                }
            }
        }
    }
}

/** Versions with their notes, newest first. */
@Composable
fun ReleaseNotes(entries: List<ChangelogEntry>) = entries.forEach { entry ->
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(
            entry.version + entry.date?.let { " · ${formatDate(it)}" }.orEmpty(),
            style = MaterialTheme.typography.titleMediumEmphasized, color = MaterialTheme.colorScheme.primary,
        )
        Text(entry.notes, style = MaterialTheme.typography.bodyMedium)
    }
}
