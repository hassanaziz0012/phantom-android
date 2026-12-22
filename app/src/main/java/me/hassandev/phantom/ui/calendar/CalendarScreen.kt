package me.hassandev.phantom.ui.calendar

import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CalendarMonth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.tooling.preview.Preview
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.compose.rememberNavController
import me.hassandev.phantom.data.PhantomRepository
import me.hassandev.phantom.data.fake.FakePhantomRepository
import me.hassandev.phantom.ui.Nav
import me.hassandev.phantom.ui.components.EmptyState
import me.hassandev.phantom.ui.components.ScreenScaffold
import me.hassandev.phantom.ui.theme.PhantomTheme

/** Placeholder: shows that the data arrives. */
@Composable
fun CalendarScreen(nav: Nav, repo: PhantomRepository) {
    val items by repo.clips.collectAsStateWithLifecycle(emptyList())
    ScreenScaffold(
        "Calendar",
        onBack = nav::back,
        onRefresh = repo::refresh,
    ) { padding ->
        EmptyState(Icons.Outlined.CalendarMonth, "Calendar", "${items.count { it.publishAt != null }} dated Shorts", Modifier.padding(padding))
    }
}

@Preview
@Composable
private fun CalendarPreview() = PhantomTheme { CalendarScreen(Nav(rememberNavController()), FakePhantomRepository()) }
