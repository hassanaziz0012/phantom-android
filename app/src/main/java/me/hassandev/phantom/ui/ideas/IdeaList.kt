package me.hassandev.phantom.ui.ideas

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Sort
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.FilterListOff
import androidx.compose.material.icons.outlined.Inbox
import androidx.compose.material3.ButtonGroupDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.SegmentedListItem
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.ToggleButton
import androidx.compose.material3.ToggleButtonDefaults
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import me.hassandev.phantom.data.model.Idea
import me.hassandev.phantom.data.model.IdeaDecision
import me.hassandev.phantom.ui.components.ChipTone
import me.hassandev.phantom.ui.components.EmptyState
import me.hassandev.phantom.ui.components.StatusChip

@Composable
fun IdeaList(state: IdeasState, query: ListQuery, onQuery: (ListQuery) -> Unit, onOpen: (Idea) -> Unit, modifier: Modifier = Modifier) {
    val shown = remember(state.ideas, state.archive, query) { query.apply(state.ideas, state.archive) }
    val all = remember(state.ideas, state.archive, query.filter) { if (query.filter == ListFilter.Archive) state.archive else state.ideas }
    val list = rememberLazyListState()
    // A new filter or order starts at the top; coming back to the screen doesn't.
    var seen by rememberSaveable { mutableStateOf(query.toString()) }
    LaunchedEffect(query) { if (seen != query.toString()) { seen = query.toString(); list.scrollToItem(0) } }

    Column(modifier.fillMaxSize()) {
        Chips {
            ListFilter.entries.forEach { filter ->
                val count = ListQuery(filter).apply(state.ideas, state.archive).size
                FilterChip(
                    selected = query.filter == filter,
                    onClick = { onQuery(query.copy(filter = filter)) },
                    label = { Text("${filter.label} $count") },
                    leadingIcon = if (query.filter == filter) ({ Icon(Icons.Filled.Check, null, Modifier.size(18.dp)) }) else null,
                )
            }
        }
        Chips {
            MenuChip(query.format ?: "Format", query.format != null, listOf("Any format") + formatsIn(all)) { i, name ->
                onQuery(query.copy(format = name.takeIf { i > 0 }))
            }
            MenuChip(query.sourceType ?: "Source", query.sourceType != null, listOf("Any source") + sourceTypesIn(all)) { i, name ->
                onQuery(query.copy(sourceType = name.takeIf { i > 0 }))
            }
            MenuChip(query.sort.label, false, IdeaSort.entries.map { it.label }, Icons.AutoMirrored.Filled.Sort) { i, _ -> onQuery(query.copy(sort = IdeaSort.entries[i])) }
        }
        if (shown.isEmpty()) {
            val narrowed = query.format != null || query.sourceType != null
            EmptyState(
                if (narrowed) Icons.Filled.FilterListOff else Icons.Outlined.Inbox,
                if (narrowed) "No matches" else "Nothing here",
                if (narrowed) "No ideas with this format and source" else "No ideas under \"${query.filter.label}\"",
            ) {
                if (narrowed) TextButton({ onQuery(query.copy(format = null, sourceType = null)) }) { Text("Clear filters") }
            }
        } else {
            LazyColumn(
                Modifier.fillMaxSize().padding(horizontal = 16.dp),
                state = list,
                contentPadding = PaddingValues(bottom = 16.dp),
                verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap),
            ) {
                itemsIndexed(shown, key = { _, idea -> idea.id }) { i, idea ->
                    IdeaRow(idea, i, shown.size, showDecision = query.filter == ListFilter.Archive, Modifier.animateItem()) { onOpen(idea) }
                }
            }
        }
    }
}

@Composable
private fun IdeaRow(idea: Idea, index: Int, count: Int, showDecision: Boolean, modifier: Modifier, onClick: () -> Unit) {
    SegmentedListItem(
        onClick = onClick,
        shapes = ListItemDefaults.segmentedShapes(index, count),
        modifier = modifier,
        colors = ListItemDefaults.segmentedColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
        supportingContent = {
            val about = (listOf(idea.sourceType) + idea.formats).filter { it.isNotBlank() }.joinToString(" · ")
            Column {
                if (about.isNotEmpty()) Text(about)
                if (idea.reason.isNotBlank()) Text("“${idea.reason}”", maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
        },
        trailingContent = {
            Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (idea.scoreText.isNotBlank()) Text(idea.scoreText, style = MaterialTheme.typography.titleMediumEmphasized)
                if (showDecision && idea.decisionText.isNotBlank()) DecisionChip(idea)
            }
        },
    ) { Text(idea.idea, style = MaterialTheme.typography.bodyLargeEmphasized, maxLines = 3, overflow = TextOverflow.Ellipsis) }
}

@Composable
private fun DecisionChip(idea: Idea) = StatusChip(
    idea.decisionText,
    tone = when (idea.decision) {
        IdeaDecision.Yes -> ChipTone.Primary
        IdeaDecision.No -> ChipTone.Error
        IdeaDecision.Maybe -> ChipTone.Tertiary
        null -> ChipTone.Neutral
    },
)

@Composable
private fun Chips(content: @Composable () -> Unit) = Row(
    Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp),
    horizontalArrangement = Arrangement.spacedBy(8.dp),
) { content() }

@Composable
private fun MenuChip(label: String, selected: Boolean, options: List<String>, icon: ImageVector? = null, onPick: (Int, String) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box {
        FilterChip(
            selected = selected,
            onClick = { open = true },
            label = { Text(label) },
            leadingIcon = icon?.let { { Icon(it, null, Modifier.size(18.dp)) } },
            trailingIcon = { Icon(Icons.Filled.ArrowDropDown, null, Modifier.size(18.dp)) },
            modifier = Modifier.semantics { role = Role.DropdownList },
        )
        DropdownMenu(open, { open = false }) {
            options.forEachIndexed { i, option -> DropdownMenuItem({ Text(option) }, { open = false; onPick(i, option) }) }
        }
    }
}

/** One idea from the list, with its decision open for changing unless it's archived. */
@Composable
fun IdeaSheet(idea: Idea, onDecide: (IdeaDecision?) -> Unit, onReason: () -> Unit, onDismiss: () -> Unit) {
    ModalBottomSheet(onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()).padding(horizontal = 24.dp)) {
            IdeaBody(idea, onReason.takeUnless { idea.archived })
        }
        if (idea.archived) {
            Row(Modifier.padding(24.dp), horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                if (idea.decisionText.isNotBlank()) DecisionChip(idea)
                Text(listOf("Archived", idea.reviewed).filter { it.isNotBlank() }.joinToString(" "), color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        } else {
            Row(Modifier.fillMaxWidth().padding(24.dp), horizontalArrangement = Arrangement.spacedBy(ButtonGroupDefaults.ConnectedSpaceBetween)) {
                val order = listOf(IdeaDecision.No, IdeaDecision.Maybe, IdeaDecision.Yes)
                order.forEachIndexed { i, decision ->
                    val on = idea.decision == decision
                    val look = decision.look
                    ToggleButton(
                        checked = on,
                        // The chosen one again takes the decision back.
                        onCheckedChange = { onDecide(if (on) null else decision) },
                        modifier = Modifier.weight(1f).semantics { role = Role.RadioButton; selected = on },
                        shapes = when (i) {
                            0 -> ButtonGroupDefaults.connectedLeadingButtonShapes()
                            order.lastIndex -> ButtonGroupDefaults.connectedTrailingButtonShapes()
                            else -> ButtonGroupDefaults.connectedMiddleButtonShapes()
                        },
                        colors = ToggleButtonDefaults.colors(
                            containerColor = MaterialTheme.colorScheme.secondaryContainer, contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                            checkedContainerColor = look.strong, checkedContentColor = look.onStrong,
                        ),
                    ) { Text(decision.label, maxLines = 1) }
                }
            }
        }
    }
}
