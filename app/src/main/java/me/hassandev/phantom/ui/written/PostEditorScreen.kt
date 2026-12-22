package me.hassandev.phantom.ui.written

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.compose.rememberNavController
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import me.hassandev.phantom.data.PhantomRepository
import me.hassandev.phantom.data.fake.FakePhantomRepository
import me.hassandev.phantom.data.model.markdownToPlainText
import me.hassandev.phantom.ui.Nav
import me.hassandev.phantom.ui.theme.PhantomTheme

/** The post's markdown on the whole screen. Leaving with unsaved changes asks first; anything else keeps them. */
@Composable
fun PostEditorScreen(id: Long, nav: Nav, repo: PhantomRepository, drafts: DraftStore) {
    val editor = viewModel { PostEditorViewModel(id, repo, drafts) }
    val scope = rememberCoroutineScope()
    var leaving by rememberSaveable { mutableStateOf(false) }
    val close = { if (editor.dirty) leaving = true else nav.back() }
    fun save() { scope.launch { editor.save() } }
    LaunchedEffect(editor.saved) { if (editor.saved) nav.back() }

    BackHandler(editor.dirty) { leaving = true }
    LifecycleEventEffect(Lifecycle.Event.ON_STOP) { editor.keep() }

    Scaffold(
        // Includes the keyboard, so the text and the cursor stay above it.
        contentWindowInsets = WindowInsets.safeDrawing,
        topBar = {
            TopAppBar(
                title = { Text(if (editor.isNew) "New draft" else "Edit post", maxLines = 1) },
                navigationIcon = { IconButton(close) { Icon(Icons.Filled.Close, "Close") } },
                actions = { Button({ save() }, Modifier.padding(end = 8.dp), enabled = editor.canSave) { Text("Save") } },
            )
        },
    ) { padding ->
        if (!editor.ready) return@Scaffold
        Column(Modifier.fillMaxSize().padding(padding)) {
            if (editor.isNew) Platforms(editor, repo)
            if (editor.gone) Surface(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp), shape = MaterialTheme.shapes.medium, color = MaterialTheme.colorScheme.tertiaryContainer) {
                Text("This post isn't in the sheet any more. Saving adds your text as a new draft.", Modifier.padding(16.dp), style = MaterialTheme.typography.bodyMedium)
            }
            TextArea(editor, Modifier.weight(1f))
            Count(editor)
        }
    }

    if (leaving) AlertDialog(
        onDismissRequest = { leaving = false },
        title = { Text(if (editor.isNew) "Save this draft?" else "Save your changes?") },
        confirmButton = { TextButton({ leaving = false; save() }, enabled = editor.canSave) { Text("Save") } },
        dismissButton = { TextButton({ leaving = false; editor.discard(); nav.back() }) { Text("Discard") } },
    )
}

@Composable
private fun TextArea(editor: PostEditorViewModel, modifier: Modifier) {
    val focus = remember { FocusRequester() }
    // A new draft is for typing; an existing post is usually read first.
    LaunchedEffect(Unit) { if (editor.isNew) focus.requestFocus() }
    val style = MaterialTheme.typography.bodyLarge.copy(color = LocalContentColor.current)
    BasicTextField(
        editor.field,
        modifier.fillMaxWidth().focusRequester(focus).semantics { contentDescription = "Post text" },
        textStyle = style,
        cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
        keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
        lineLimits = TextFieldLineLimits.MultiLine(),
        scrollState = rememberScrollState(),
        decorator = { field ->
            Box(Modifier.fillMaxSize().padding(horizontal = 16.dp, vertical = 8.dp)) {
                if (editor.field.text.isEmpty()) Text("Write your post", style = style, color = MaterialTheme.colorScheme.onSurfaceVariant)
                field()
            }
        },
    )
}

@Composable
private fun Platforms(editor: PostEditorViewModel, repo: PhantomRepository) {
    val posts by repo.posts.collectAsStateWithLifecycle(emptyList())
    Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        platformChoices(posts).forEach { platform ->
            val selected = platform == editor.platform
            FilterChip(
                selected, { editor.platform = platform }, { Text(platform) },
                leadingIcon = if (selected) ({ Icon(Icons.Filled.Check, null, Modifier.size(FilterChipDefaults.IconSize)) }) else null,
            )
        }
    }
}

/** Counts the text as it will be posted, off the main thread since it runs while typing. */
@Composable
private fun Count(editor: PostEditorViewModel) {
    var length by remember { mutableIntStateOf(0) }
    LaunchedEffect(editor) {
        snapshotFlow { editor.field.text.toString() }.conflate().map { markdownToPlainText(it).length }.flowOn(Dispatchers.Default).collect { length = it }
    }
    CharacterCount(length, editor.platform, Modifier.padding(horizontal = 16.dp, vertical = 12.dp))
}

@Preview
@Composable
private fun EditorPreview() = PhantomTheme { PostEditorScreen(DraftStore.NEW, Nav(rememberNavController()), FakePhantomRepository(), DraftStore(File("preview"))) }
