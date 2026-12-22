package me.hassandev.phantom.ui.ideas

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.EditNote
import androidx.compose.material.icons.filled.FormatQuote
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import me.hassandev.phantom.data.model.Idea
import me.hassandev.phantom.ui.components.ChipTone
import me.hassandev.phantom.ui.components.StatusChip

/** Everything about an idea, on its card and in the list's sheet: two blocks, the content and what goes with it. */
@Composable
fun IdeaBody(idea: Idea, onReason: (() -> Unit)?) {
    val source = remember(idea.source) { IdeaSource.of(idea) }
    val type = MaterialTheme.typography
    val quiet = MaterialTheme.colorScheme.onSurfaceVariant
    Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
        Row(Modifier.fillMaxWidth().heightIn(min = 56.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(idea.sourceType, Modifier.weight(1f).padding(end = 12.dp), color = quiet, style = type.titleSmallEmphasized)
            if (idea.scoreText.isNotBlank()) Score(idea.scoreText)
        }
        Text(
            idea.idea,
            color = MaterialTheme.colorScheme.onSurface,
            style = when {
                idea.idea.length <= 50 -> type.displaySmallEmphasized
                idea.idea.length <= 90 -> type.headlineLargeEmphasized
                idea.idea.length <= 150 -> type.headlineMediumEmphasized
                idea.idea.length <= 240 -> type.headlineSmallEmphasized
                else -> type.titleLargeEmphasized
            },
        )
        if (source.comment.isNotEmpty()) {
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Icon(Icons.Filled.FormatQuote, null, Modifier.size(24.dp), tint = MaterialTheme.colorScheme.tertiary)
                Text(source.comment, Modifier.weight(1f), color = quiet, style = type.bodyLarge)
            }
        }
    }
    Column(Modifier.padding(top = 24.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        if (idea.reason.isNotBlank()) {
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Icon(Icons.Filled.EditNote, "Your reason", Modifier.size(24.dp), tint = quiet)
                Text(idea.reason, Modifier.weight(1f), color = MaterialTheme.colorScheme.onSurface, style = type.bodyLarge)
            }
        }
        if (idea.formats.isNotEmpty()) {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                idea.formats.forEach { StatusChip(it, tone = ChipTone.Secondary) }
            }
        }
        val uris = LocalUriHandler.current
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            source.url?.let { url ->
                // openUri throws when no app takes the link.
                FilledTonalButton({ runCatching { uris.openUri(url) } }) {
                    Icon(if (source.isYouTube) Icons.Filled.PlayArrow else Icons.AutoMirrored.Filled.OpenInNew, null, Modifier.padding(end = 8.dp).size(20.dp))
                    Text(if (source.isYouTube) "Watch video" else "Open link")
                }
            }
            if (onReason != null) TextButton(onReason) { Text(if (idea.reason.isBlank()) "Add reason" else "Edit reason") }
        }
    }
}

@Composable
private fun Score(text: String) {
    Box(
        Modifier.size(56.dp).background(MaterialTheme.colorScheme.tertiaryContainer, MaterialShapes.Cookie7Sided.toShape())
            .clearAndSetSemantics { contentDescription = "Confidence score $text" },
        contentAlignment = Alignment.Center,
    ) { Text(text, color = MaterialTheme.colorScheme.onTertiaryContainer, style = MaterialTheme.typography.titleMediumEmphasized, maxLines = 1) }
}

/** The last decision, with undo as many steps back as were made. Keeps its height when there's none, so the deck never jumps. */
@Composable
fun UndoBar(state: IdeasState, onReason: (Long) -> Unit, onUndo: () -> Unit, modifier: Modifier = Modifier) {
    val large = LocalDensity.current.fontScale >= 1.4f
    AnimatedContent(
        state.last,
        modifier.fillMaxWidth().heightIn(min = 48.dp),
        transitionSpec = { fadeIn(effects()) togetherWith fadeOut(effects()) },
        contentAlignment = Alignment.CenterStart,
        label = "undo",
    ) { last ->
        if (last != null) Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            // The live row: its reason may have been added since. Gone once phantom has archived it.
            val idea = state.find(last.idea.id)
            Text(
                "${last.decision?.label ?: "Undecided"}: ${last.idea.idea}",
                Modifier.weight(1f).padding(start = 8.dp),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                style = MaterialTheme.typography.bodyMedium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (idea != null) {
                val label = if (idea.reason.isBlank()) "Add reason" else "Edit reason"
                if (large) IconButton({ onReason(idea.id) }) { Icon(Icons.Filled.EditNote, label) }
                else TextButton({ onReason(idea.id) }) { Text(label, maxLines = 1) }
            }
            TextButton(onUndo) { Text("Undo", style = MaterialTheme.typography.labelLargeEmphasized, maxLines = 1) }
        }
    }
}

private fun effects() = androidx.compose.animation.core.spring<Float>(dampingRatio = 1f, stiffness = 1600f)

@Composable
fun ReasonDialog(idea: Idea, onSave: (String) -> Unit, onDismiss: () -> Unit) {
    var text by rememberSaveable(idea.id, stateSaver = TextFieldValue.Saver) { mutableStateOf(TextFieldValue(idea.reason, TextRange(idea.reason.length))) }
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { focus.requestFocus() }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Reason") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
                Text(idea.idea, maxLines = 2, overflow = TextOverflow.Ellipsis)
                OutlinedTextField(
                    text, { text = it }, Modifier.fillMaxWidth().focusRequester(focus),
                    label = { Text("Why") }, maxLines = 4,
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                )
            }
        },
        confirmButton = { TextButton({ onSave(text.text); onDismiss() }) { Text("Save") } },
        dismissButton = { TextButton(onDismiss) { Text("Cancel") } },
    )
}
