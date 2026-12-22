package me.hassandev.phantom.ui.ideas

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Lightbulb
import androidx.compose.material.icons.filled.Link
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.InputChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.launch
import me.hassandev.phantom.container
import me.hassandev.phantom.data.PhantomRepository
import me.hassandev.phantom.data.sheet.sameText
import me.hassandev.phantom.ui.Nav

/** Quick add, also the target for text and links shared from other apps. Saved on the phone first, so it works offline. */
@Composable
fun AddIdeaScreen(shared: String, nav: Nav, repo: PhantomRepository) {
    var text by rememberSaveable(stateSaver = TextFieldValue.Saver) { mutableStateOf(TextFieldValue()) }
    var link by rememberSaveable { mutableStateOf("") }
    var formats by rememberSaveable { mutableStateOf(listOf<String>()) }
    var taken by rememberSaveable { mutableStateOf("") }
    var saving by remember { mutableStateOf(false) }
    val ideas by repo.ideas.collectAsStateWithLifecycle(emptyList())
    val options = remember(ideas) { formatOptions(ideas) }
    val exists = remember(ideas, text.text, link) { ideas.any { sameText(it.idea, text.text) && sameText(it.source, link) } }
    val scope = rememberCoroutineScope()
    val toaster = LocalContext.current.container.toaster
    val focus = remember { FocusRequester() }

    // Something shared while this screen is already open adds to what's been typed.
    LaunchedEffect(shared) {
        if (shared != taken) {
            taken = shared
            val new = SharedIdea.of(shared)
            val all = listOf(text.text, new.text).filter { it.isNotBlank() }.joinToString("\n")
            text = TextFieldValue(all, TextRange(all.length))
            if (new.link.isNotEmpty()) link = new.link
        }
        focus.requestFocus()
    }

    Scaffold(
        topBar = {
            TopAppBar({ Text("Add an idea") }, navigationIcon = { IconButton(nav::back) { Icon(Icons.Filled.Close, "Close") } })
        },
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding).consumeWindowInsets(padding).imePadding()) {
            val clear = Color.Transparent
            val style = MaterialTheme.typography.headlineSmallEmphasized
            TextField(
                text, { text = it },
                Modifier.fillMaxWidth().weight(1f).focusRequester(focus),
                textStyle = style,
                placeholder = { Text("What's the idea?", style = style) },
                supportingText = if (exists) ({ Text("This one is already in your ideas") }) else null,
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                colors = TextFieldDefaults.colors(
                    focusedContainerColor = clear, unfocusedContainerColor = clear, focusedIndicatorColor = clear, unfocusedIndicatorColor = clear,
                ),
            )
            if (link.isNotEmpty()) {
                InputChip(
                    selected = false,
                    onClick = { link = "" },
                    label = { Text(link.substringAfter("://"), maxLines = 1, overflow = TextOverflow.Ellipsis) },
                    modifier = Modifier.padding(horizontal = 16.dp),
                    leadingIcon = { Icon(Icons.Filled.Link, "Source", Modifier.size(18.dp)) },
                    trailingIcon = { Icon(Icons.Filled.Close, "Remove the link", Modifier.size(18.dp)) },
                )
            }
            Row(
                Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                options.forEach { format ->
                    val on = format in formats
                    FilterChip(
                        on, { formats = if (on) formats - format else formats + format }, { Text(format) },
                        leadingIcon = if (on) ({ Icon(Icons.Filled.Check, null, Modifier.size(18.dp)) }) else null,
                    )
                }
            }
            Button(
                {
                    saving = true
                    scope.launch {
                        repo.addIdea(text.text, link, formats)
                        toaster.show("Idea added", Icons.Filled.Lightbulb)
                        nav.back()
                    }
                },
                shapes = ButtonDefaults.shapesFor(ButtonDefaults.MediumContainerHeight),
                modifier = Modifier.fillMaxWidth().padding(16.dp).heightIn(min = ButtonDefaults.MediumContainerHeight),
                enabled = text.text.isNotBlank() && !exists && !saving,
            ) { Text("Add idea", style = MaterialTheme.typography.titleMediumEmphasized) }
        }
    }
}
