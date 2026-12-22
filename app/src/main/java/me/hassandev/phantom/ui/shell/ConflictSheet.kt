package me.hassandev.phantom.ui.shell

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import me.hassandev.phantom.data.ConflictReason
import me.hassandev.phantom.data.EditConflict
import me.hassandev.phantom.data.fake.FakePhantomRepository
import me.hassandev.phantom.ui.theme.PhantomTheme

/** Edits that weren't written because the sheet changed first. The user picks which value stays. */
@Composable
fun ConflictSheet(conflicts: List<EditConflict>, onResolve: (EditConflict, keepMine: Boolean) -> Unit, onDismiss: () -> Unit) {
    // Done with the last one.
    LaunchedEffect(conflicts.isEmpty()) { if (conflicts.isEmpty()) onDismiss() }
    ModalBottomSheet(onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(Modifier.verticalScroll(rememberScrollState()).padding(start = 16.dp, end = 16.dp, bottom = 24.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text("The sheet changed first", style = MaterialTheme.typography.headlineSmallEmphasized)
            Text("Nothing was overwritten. Choose what to keep.", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            conflicts.forEach { ConflictCard(it) { mine -> onResolve(it, mine) } }
        }
    }
}

@Composable
private fun ConflictCard(conflict: EditConflict, onResolve: (keepMine: Boolean) -> Unit) {
    Surface(Modifier.fillMaxWidth(), shape = MaterialTheme.shapes.large, color = MaterialTheme.colorScheme.surfaceContainerHighest) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(conflict.tab.title, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
            Text(conflict.label, style = MaterialTheme.typography.titleMediumEmphasized, maxLines = 3, overflow = TextOverflow.Ellipsis)
            Text(explain(conflict), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            conflict.changes.forEach { change ->
                Value("Your ${change.column.lowercase()}", change.mine)
                change.current?.let { Value("In the sheet", it) }
            }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (conflict.canKeepMine) {
                    Button({ onResolve(true) }) { Text(if (conflict.reason == ConflictReason.Refused) "Try again" else "Use mine") }
                    FilledTonalButton({ onResolve(false) }) { Text(if (conflict.reason == ConflictReason.Refused) "Drop my edit" else "Keep the sheet's") }
                } else {
                    FilledTonalButton({ onResolve(false) }) { Text("Drop my edit") }
                }
            }
        }
    }
}

/** Selectable, so a long text that can't be saved can still be copied out. */
@Composable
private fun Value(label: String, value: String) = Column {
    Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    SelectionContainer { Text(value.ifEmpty { "(empty)" }, style = MaterialTheme.typography.bodyLarge) }
}

private fun explain(c: EditConflict) = when (c.reason) {
    ConflictReason.Changed -> "This changed in the sheet after you last saw it."
    ConflictReason.RowGone -> "This row isn't in the sheet any more. It may have been archived or rewritten."
    ConflictReason.NotAllowed -> "This Short has moved on, so its status can't be changed here."
    ConflictReason.Refused -> c.message ?: "Google refused the change."
}

@Preview
@Composable
private fun ConflictPreview() = PhantomTheme { ConflictCard(FakePhantomRepository.sampleConflict) {} }
