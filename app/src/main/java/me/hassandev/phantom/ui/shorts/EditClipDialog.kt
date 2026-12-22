package me.hassandev.phantom.ui.shorts

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import me.hassandev.phantom.data.PhantomRepository
import me.hassandev.phantom.data.model.ShortClip

/** Edits the title and notes. A tap outside does nothing, so typed text isn't lost by accident. [onSave] gets the clip as it was when this opened. */
@Composable
fun EditClipDialog(clip: ShortClip, onDismiss: () -> Unit, onSave: (seen: ShortClip, title: String, notes: String) -> Unit) {
    val seen = remember { clip }
    var title by rememberSaveable { mutableStateOf(clip.title) }
    var notes by rememberSaveable { mutableStateOf(clip.notes) }
    val length = titleLength(title.trim())
    // An old title that's already too long mustn't block a change to the notes.
    val tooLong = length > MAX_TITLE
    val canSave = !tooLong || title.trim() == seen.title
    AlertDialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(dismissOnClickOutside = false),
        title = { Text("Title and notes") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedTextField(
                    title,
                    // Pasted line breaks have no place in a title.
                    { title = it.replace(Regex("\\s*\\n\\s*"), " ") },
                    Modifier.fillMaxWidth(),
                    label = { Text("Title") },
                    isError = tooLong,
                    supportingText = { Text(if (tooLong) "$length/$MAX_TITLE, too long for YouTube" else "$length/$MAX_TITLE") },
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences, imeAction = ImeAction.Next),
                    maxLines = 5,
                )
                OutlinedTextField(
                    notes, { notes = it }, Modifier.fillMaxWidth(),
                    label = { Text("Notes") },
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                    minLines = 2, maxLines = 6,
                )
            }
        },
        confirmButton = { TextButton({ onSave(seen, title, notes) }, enabled = canSave) { Text("Save") } },
        dismissButton = { TextButton(onDismiss) { Text("Cancel") } },
    )
}

suspend fun PhantomRepository.saveClipTexts(seen: ShortClip, title: String, notes: String) = withContext(NonCancellable) {
    setShortTitle(seen, title)
    setShortNotes(seen, notes)
}
