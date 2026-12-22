package me.hassandev.phantom.ui.shell

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CloudOff
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.SyncProblem
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.ButtonDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.launch
import me.hassandev.phantom.data.PhantomRepository
import me.hassandev.phantom.ui.setup.rememberSignIn

private data class Problem(val icon: ImageVector, val text: String, val action: String, val urgent: Boolean, val onClick: () -> Unit)

/** What's in the way of the sheet, above the bottom bar on every tab: sign in, conflicts, or no connection. */
@Composable
fun StatusBanner(repo: PhantomRepository) {
    val status by repo.syncStatus.collectAsStateWithLifecycle()
    val conflicts by repo.conflicts.collectAsStateWithLifecycle(emptyList())
    val waiting by repo.pendingCount.collectAsStateWithLifecycle(0)
    var showConflicts by rememberSaveable { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    fun refresh() { scope.launch { repo.refresh() } }
    val signIn = rememberSignIn(onDone = ::refresh)

    val problem = when {
        status.needsSignIn -> Problem(Icons.Filled.Key, signIn.error ?: status.error ?: "Sign in with Google again.", "Sign in", true, signIn::start)
        conflicts.isNotEmpty() -> Problem(
            Icons.Filled.SyncProblem,
            if (conflicts.size == 1) "1 edit clashes with the sheet" else "${conflicts.size} edits clash with the sheet",
            "Review", true,
        ) { showConflicts = true }
        status.error != null -> Problem(
            Icons.Filled.CloudOff,
            status.error + when (waiting) { 0 -> ""; 1 -> " 1 edit is waiting."; else -> " $waiting edits are waiting." },
            "Retry", false, ::refresh,
        )
        else -> null
    }
    // Keeps the text in place while the banner slides away.
    var last by remember { mutableStateOf(problem) }
    if (problem != null) last = problem

    AnimatedVisibility(problem != null, enter = expandVertically() + fadeIn(), exit = shrinkVertically() + fadeOut()) {
        last?.let { Banner(it) }
    }
    if (showConflicts) ConflictSheet(conflicts, { c, mine -> scope.launch { repo.resolveConflict(c, mine) } }) { showConflicts = false }
}

@Composable
private fun Banner(p: Problem) {
    val c = MaterialTheme.colorScheme
    val content = if (p.urgent) c.onTertiaryContainer else c.onSurfaceVariant
    Surface(
        Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
        shape = MaterialTheme.shapes.large,
        color = if (p.urgent) c.tertiaryContainer else c.surfaceContainerHigh,
        contentColor = content,
    ) {
        Row(Modifier.heightIn(min = 56.dp).padding(start = 16.dp, end = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(p.icon, null)
            Text(p.text, Modifier.weight(1f).padding(horizontal = 12.dp, vertical = 8.dp), style = MaterialTheme.typography.bodyMedium)
            TextButton(p.onClick, colors = ButtonDefaults.textButtonColors(contentColor = content)) {
                Text(p.action, style = MaterialTheme.typography.labelLargeEmphasized)
            }
        }
    }
}
