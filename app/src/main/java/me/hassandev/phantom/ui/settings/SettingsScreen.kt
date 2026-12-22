package me.hassandev.phantom.ui.settings

import android.content.Intent
import android.text.format.DateUtils
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Logout
import androidx.compose.material.icons.outlined.NewReleases
import androidx.compose.material.icons.outlined.Notifications
import androidx.compose.material.icons.outlined.OpenInNew
import androidx.compose.material.icons.outlined.SwapHoriz
import androidx.compose.material.icons.outlined.Sync
import androidx.compose.material.icons.outlined.SystemUpdate
import androidx.compose.material.icons.outlined.TableChart
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedListItem
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.toggleableState
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.launch
import me.hassandev.phantom.container
import me.hassandev.phantom.data.AppSettings
import me.hassandev.phantom.data.PhantomRepository
import me.hassandev.phantom.data.SyncStatus
import me.hassandev.phantom.ui.Nav
import me.hassandev.phantom.ui.components.ScreenScaffold
import me.hassandev.phantom.ui.components.SectionHeader
import me.hassandev.phantom.ui.home.rememberNotifyChoice
import me.hassandev.phantom.update.UpdateState

private enum class Leaving { Sheet, Account }

@Composable
fun SettingsScreen(nav: Nav, repo: PhantomRepository) {
    val context = LocalContext.current
    val container = context.container
    val scope = rememberCoroutineScope()
    val settings by container.settings.flow.collectAsStateWithLifecycle(AppSettings())
    val status by repo.syncStatus.collectAsStateWithLifecycle()
    val waiting by repo.pendingCount.collectAsStateWithLifecycle(0)
    val conflicts by repo.conflicts.collectAsStateWithLifecycle(emptyList())
    val unsaved by container.drafts.all.collectAsStateWithLifecycle()
    val update by container.updater.state.collectAsStateWithLifecycle()
    val notify = rememberNotifyChoice(insist = true)
    var leaving by rememberSaveable { mutableStateOf<Leaving?>(null) }

    ScreenScaffold("Settings", onBack = nav::back) { padding ->
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(padding).padding(horizontal = 16.dp).padding(bottom = 24.dp)) {
            SectionHeader("Content calendar")
            Rows(
                Row(Icons.Outlined.TableChart, settings.sheetTitle?.ifBlank { null } ?: "Google Sheet", "Open in Google Sheets".takeIf { settings.sheetId != null }) {
                    settings.sheetId?.let { id ->
                        runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, "https://docs.google.com/spreadsheets/d/$id/edit".toUri())) }
                    }
                },
                Row(Icons.Outlined.Sync, "Sync now", syncText(status, waiting)) { scope.launch { repo.refresh() } },
                Row(Icons.Outlined.SwapHoriz, "Use another sheet", null) { leaving = Leaving.Sheet },
            )
            status.tabProblems.values.forEach {
                Text(it, Modifier.padding(horizontal = 16.dp, vertical = 8.dp), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.error)
            }
            SectionHeader("App", Modifier.padding(top = 16.dp))
            Rows(
                Row(Icons.Outlined.Notifications, "Notifications", "New ideas and Shorts", checked = notify.on) { notify.set(!notify.on) },
                Row(Icons.Outlined.SystemUpdate, "Check for updates", updateText(update, container.updater.currentVersion)) {
                    if (update is UpdateState.ReadyToInstall) container.updater.update() else container.updater.check()
                },
                Row(Icons.Outlined.NewReleases, "Changelog", "What changed in each version") { nav.open(ChangelogRoute) },
                Row(Icons.Outlined.OpenInNew, "Source code", "On GitHub") {
                    runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, "https://github.com/hassanaziz0012/phantom-android".toUri())) }
                },
            )
            SectionHeader("Google account", Modifier.padding(top = 16.dp))
            Rows(
                Row(Icons.AutoMirrored.Outlined.Logout, "Sign out", settings.account ?: if (settings.sampleData) "Using sample data" else null) { leaving = Leaving.Account },
            )
        }
    }

    leaving?.let { what ->
        AlertDialog(
            onDismissRequest = { leaving = null },
            title = { Text(if (what == Leaving.Sheet) "Use another sheet?" else "Sign out?") },
            text = {
                Text(leavingText(waiting + conflicts.size, unsaved.size))
            },
            confirmButton = {
                TextButton({
                    leaving = null
                    // The app's scope: this screen goes away as soon as the settings change.
                    container.scope.launch {
                        if (what == Leaving.Account) container.signOut()
                        else container.forgetSheet { it.copy(sheetId = null, sheetTitle = null, sampleData = false) }
                    }
                }) { Text(if (what == Leaving.Sheet) "Continue" else "Sign out") }
            },
            dismissButton = { TextButton({ leaving = null }) { Text("Cancel") } },
        )
    }
}

/** What signing out or changing sheets does, naming everything that exists only on this phone. */
internal fun leavingText(unsentEdits: Int, unsavedPosts: Int): String {
    val lost = listOfNotNull(
        when (unsentEdits) { 0 -> null; 1 -> "1 edit that hasn't been sent"; else -> "$unsentEdits edits that haven't been sent" },
        when (unsavedPosts) { 0 -> null; 1 -> "1 post draft you haven't saved"; else -> "$unsavedPosts post drafts you haven't saved" },
    )
    val warning = if (lost.isEmpty()) "" else "\n\nThis will be lost: " + lost.joinToString(" and ") + "."
    return "The phone's copy of the sheet is removed. The sheet itself isn't touched.$warning"
}

private class Row(val icon: ImageVector, val title: String, val text: String?, val checked: Boolean? = null, val onClick: () -> Unit)

@Composable
private fun Rows(vararg rows: Row) = Column(verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap)) {
    rows.forEachIndexed { i, row ->
        SegmentedListItem(
            onClick = row.onClick,
            shapes = ListItemDefaults.segmentedShapes(i, rows.size),
            colors = ListItemDefaults.segmentedColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
            leadingContent = { Icon(row.icon, null) },
            modifier = if (row.checked == null) Modifier else Modifier.semantics { role = Role.Switch; toggleableState = ToggleableState(row.checked) },
            trailingContent = row.checked?.let { { Switch(it, null) } },
            supportingContent = row.text?.let { { Text(it) } },
        ) { Text(row.title) }
    }
}

/** The time in it refreshes whenever [now] changes. */
@Composable
internal fun syncText(status: SyncStatus, waiting: Int, now: Any? = null): String {
    val last = status.lastSyncAt
    val time = remember(last, status.syncing, now) { last?.let {
            val now = System.currentTimeMillis()
            if (now - it < DateUtils.MINUTE_IN_MILLIS) "just now" else DateUtils.getRelativeTimeSpanString(it, now, DateUtils.MINUTE_IN_MILLIS)
        }
    }
    return when {
        status.syncing -> "Syncing…"
        status.error != null -> status.error
        time == null -> "Not synced yet"
        else -> "Last synced $time"
    } + when (waiting) { 0 -> ""; 1 -> " · 1 edit waiting"; else -> " · $waiting edits waiting" }
}

private fun updateText(state: UpdateState, current: String) = when (state) {
    UpdateState.Idle -> "Version $current"
    UpdateState.Checking -> "Checking…"
    UpdateState.UpToDate -> "Version $current is the latest"
    is UpdateState.Available -> "Version ${state.version} is available"
    is UpdateState.Downloading -> "Downloading ${state.version}" + state.progress?.let { " · ${(it * 100).toInt()}%" }.orEmpty()
    is UpdateState.ReadyToInstall -> "Version ${state.version} is ready. Tap to install."
    is UpdateState.Failed -> state.message
}
