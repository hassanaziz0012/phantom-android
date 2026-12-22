package me.hassandev.phantom.ui.ideas

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import me.hassandev.phantom.data.PhantomRepository
import me.hassandev.phantom.ui.Nav
import me.hassandev.phantom.ui.components.ScreenScaffold

/** Quick add, also the target for text shared from other apps. Works, but is still plain. */
@Composable
fun AddIdeaScreen(shared: String, nav: Nav, repo: PhantomRepository) {
    var text by rememberSaveable { mutableStateOf(shared) }
    val scope = rememberCoroutineScope()
    ScreenScaffold("Add an idea", onBack = nav::back) { padding ->
        Column(Modifier.padding(padding).padding(16.dp).imePadding(), verticalArrangement = Arrangement.spacedBy(16.dp)) {
            OutlinedTextField(text, { text = it }, Modifier.fillMaxWidth(), label = { Text("Idea") }, minLines = 3)
            Button({ scope.launch { repo.addIdea(text); nav.back() } }, Modifier.fillMaxWidth(), enabled = text.isNotBlank()) { Text("Add") }
        }
    }
}
