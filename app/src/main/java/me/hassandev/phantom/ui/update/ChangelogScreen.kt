package me.hassandev.phantom.ui.update

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.NewReleases
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import me.hassandev.phantom.ui.Nav
import me.hassandev.phantom.ui.components.EmptyState
import me.hassandev.phantom.ui.components.ScreenScaffold
import me.hassandev.phantom.update.ChangelogEntry
import me.hassandev.phantom.update.Updater
import me.hassandev.phantom.update.changelog

/** Every release's notes, from GitHub or, offline, from the last time they were read. */
@Composable
fun ChangelogScreen(nav: Nav, updater: Updater) {
    val entries by produceState<List<ChangelogEntry>?>(null) {
        val saved = withContext(Dispatchers.IO) { changelog(updater.cachedReleases()) }
        if (saved.isNotEmpty()) value = saved
        value = try {
            changelog(updater.fetchReleases())
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            saved
        }
    }
    ScreenScaffold("Changelog", onBack = nav::back) { padding ->
        when {
            entries == null -> Unit
            entries!!.isEmpty() -> EmptyState(Icons.Outlined.NewReleases, "No releases yet", "Notes for each new version will show up here.", Modifier.padding(padding))
            else -> Column(
                Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(padding).padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(24.dp),
            ) { ReleaseNotes(entries!!) }
        }
    }
}

internal fun formatDate(date: LocalDate): String = date.format(DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM))
