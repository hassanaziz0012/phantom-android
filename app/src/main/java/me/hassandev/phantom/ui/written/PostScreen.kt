package me.hassandev.phantom.ui.written

import android.content.ClipData
import android.content.Intent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.outlined.AddLink
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.ContentPaste
import androidx.compose.material.icons.outlined.EditNote
import androidx.compose.material.icons.outlined.Link
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonGroupDefaults
import androidx.compose.material3.FloatingToolbarDefaults
import androidx.compose.material3.HorizontalFloatingToolbar
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedListItem
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.ToggleButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.ClipEntry
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.net.toUri
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.compose.rememberNavController
import java.io.File
import java.text.NumberFormat
import kotlinx.coroutines.launch
import me.hassandev.phantom.data.PhantomRepository
import me.hassandev.phantom.data.fake.FakePhantomRepository
import me.hassandev.phantom.data.model.PostStatus
import me.hassandev.phantom.data.model.WrittenPost
import me.hassandev.phantom.ui.Nav
import me.hassandev.phantom.ui.components.ChipTone
import me.hassandev.phantom.ui.components.EmptyState
import me.hassandev.phantom.ui.components.ScreenScaffold
import me.hassandev.phantom.ui.components.SectionHeader
import me.hassandev.phantom.ui.components.StatusChip
import me.hassandev.phantom.ui.theme.PhantomTheme

/** One post, as it reads, with everything that can be done to it. */
@Composable
fun PostScreen(id: Long, nav: Nav, repo: PhantomRepository, drafts: DraftStore) {
    val posts by repo.posts.collectAsStateWithLifecycle(null)
    val unsaved by drafts.all.collectAsStateWithLifecycle()
    val post = posts?.firstOrNull { it.id == id }
    val scope = rememberCoroutineScope()
    var linking by rememberSaveable { mutableStateOf(false) }

    ScreenScaffold(
        post?.platform?.ifBlank { null } ?: "Post",
        onBack = nav::back,
        onRefresh = repo::refresh,
        floatingActionButton = { if (post != null) Toolbar(post, { linking = true }) { nav.open(PostEditorRoute(id)) } },
    ) { padding ->
        when {
            posts == null -> Unit
            post == null -> EmptyState(Icons.Outlined.EditNote, "Post not found", "It was removed from the sheet, or its text was changed there.", Modifier.padding(padding))
            else -> Column(
                Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(padding).padding(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 112.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                StatusPicker(post) { scope.launch { repo.setPostStatus(post, it) } }
                if (post.pending || id in unsaved || post.stage == null && post.status.isNotBlank()) {
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        // A status this version doesn't know isn't one of the buttons.
                        if (post.stage == null && post.status.isNotBlank()) StatusChip(post.status)
                        if (id in unsaved) StatusChip("Unsaved changes", tone = ChipTone.Tertiary)
                        if (post.pending) PendingChip()
                    }
                }
                MarkdownText(post.text, Modifier.padding(vertical = 8.dp))
                CharacterCount(post.cleanText.length, post.platform)
                if (post.url.isNotBlank()) PublishedLink(post.url)
                if (post.media.isNotBlank()) Column {
                    SectionHeader("Media notes")
                    Surface(Modifier.fillMaxWidth(), shape = MaterialTheme.shapes.large, color = MaterialTheme.colorScheme.surfaceContainer) {
                        SelectionContainer(Modifier.padding(16.dp)) { Text(post.media, style = MaterialTheme.typography.bodyMedium) }
                    }
                }
            }
        }
    }
    if (linking && post != null) LinkDialog(post, { linking = false }) { url ->
        linking = false
        scope.launch { repo.setPostLink(post, url) }
    }
}

@Composable
private fun StatusPicker(post: WrittenPost, onPick: (PostStatus) -> Unit) = Row(
    Modifier.widthIn(max = 480.dp).fillMaxWidth().selectableGroup(),
    horizontalArrangement = Arrangement.spacedBy(ButtonGroupDefaults.ConnectedSpaceBetween),
) {
    PostStatus.entries.forEachIndexed { i, status ->
        val selected = post.statusLabel == status.label
        ToggleButton(
            selected, { if (!selected) onPick(status) },
            Modifier.weight(1f).semantics { role = Role.RadioButton },
            shapes = when (i) {
                0 -> ButtonGroupDefaults.connectedLeadingButtonShapes()
                PostStatus.entries.lastIndex -> ButtonGroupDefaults.connectedTrailingButtonShapes()
                else -> ButtonGroupDefaults.connectedMiddleButtonShapes()
            },
        ) {
            // Shrinks rather than cuts off when the phone's font is large.
            val style = MaterialTheme.typography.labelLarge
            Text(status.label, maxLines = 1, softWrap = false, style = style, autoSize = TextAutoSize.StepBased(minFontSize = 8.sp, maxFontSize = style.fontSize, stepSize = 0.5.sp))
        }
    }
}

@Composable
private fun Toolbar(post: WrittenPost, onLink: () -> Unit, onEdit: () -> Unit) {
    val context = LocalContext.current
    val clipboard = LocalClipboard.current
    val scope = rememberCoroutineScope()
    HorizontalFloatingToolbar(
        expanded = true,
        floatingActionButton = { FloatingToolbarDefaults.StandardFloatingActionButton(onEdit) { Icon(Icons.Filled.Edit, "Edit post") } },
    ) {
        // Android shows its own confirmation.
        IconButton({ scope.launch { clipboard.setClipEntry(ClipEntry(ClipData.newPlainText("Post", post.cleanText))) } }) { Icon(Icons.Outlined.ContentCopy, "Copy text") }
        IconButton({
            context.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, post.cleanText), null))
        }) { Icon(Icons.Outlined.Share, "Share text") }
        IconButton(onLink) {
            if (post.url.isBlank()) Icon(Icons.Outlined.AddLink, "Add the published link") else Icon(Icons.Outlined.Link, "Change the published link")
        }
    }
}

/** How long the text is once posted, against the platform's limit where there is one. */
@Composable
internal fun CharacterCount(length: Int, platform: String, modifier: Modifier = Modifier) {
    val limit = characterLimit(platform)
    val n = NumberFormat.getIntegerInstance()
    Text(
        when {
            limit == null -> "${n.format(length)} characters"
            length > limit -> "${n.format(length)} of ${n.format(limit)} characters, ${n.format(length - limit)} too many"
            else -> "${n.format(length)} of ${n.format(limit)} characters"
        },
        modifier,
        style = MaterialTheme.typography.labelMedium,
        color = if (limit != null && length > limit) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

@Composable
private fun PublishedLink(url: String) {
    val context = LocalContext.current
    Column {
        SectionHeader("Published at")
        SegmentedListItem(
            onClick = { runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, url.toUri())) } },
            shapes = ListItemDefaults.segmentedShapes(0, 1),
            colors = ListItemDefaults.segmentedColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
            leadingContent = { Icon(Icons.Outlined.Link, null) },
        ) { Text(url) }
    }
}

@Composable
private fun LinkDialog(post: WrittenPost, onDismiss: () -> Unit, onSave: (String) -> Unit) {
    val clipboard = LocalClipboard.current
    val scope = rememberCoroutineScope()
    var text by rememberSaveable { mutableStateOf(post.url) }
    var wrong by rememberSaveable { mutableStateOf(false) }
    val removing = text.isBlank() && post.url.isNotBlank()
    fun save() {
        val url = if (removing) "" else parsePostLink(text)
        if (url == null) wrong = true else onSave(url)
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Published link") },
        text = {
            OutlinedTextField(
                text, { text = it; wrong = false }, Modifier.fillMaxWidth(),
                label = { Text("Link") },
                isError = wrong,
                supportingText = when {
                    wrong -> ({ Text("That isn't a web address") })
                    post.stage != PostStatus.Posted && !removing -> ({ Text("Also marks the post as Posted") })
                    else -> null
                },
                trailingIcon = {
                    IconButton({
                        scope.launch {
                            val data = clipboard.getClipEntry()?.clipData
                            val pasted = if (data != null && data.itemCount > 0) data.getItemAt(0).text?.toString() else null
                            if (pasted != null) { text = parsePostLink(pasted) ?: pasted; wrong = false }
                        }
                    }) { Icon(Icons.Outlined.ContentPaste, "Paste") }
                },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions { save() },
                maxLines = 4,
            )
        },
        confirmButton = { TextButton(::save, enabled = text.isNotBlank() || removing) { Text(if (removing) "Remove link" else "Save") } },
        dismissButton = { TextButton(onDismiss) { Text("Cancel") } },
    )
}

@Preview
@Composable
private fun PostPreview() = PhantomTheme {
    PostScreen(24, Nav(rememberNavController()), FakePhantomRepository(), DraftStore(File("preview")))
}
