package me.hassandev.phantom.ui.home

import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CalendarMonth
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.tooling.preview.Preview
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.compose.rememberNavController
import me.hassandev.phantom.data.PhantomRepository
import me.hassandev.phantom.data.fake.FakePhantomRepository
import me.hassandev.phantom.ui.Nav
import me.hassandev.phantom.ui.calendar.CalendarRoute
import me.hassandev.phantom.ui.components.EmptyState
import me.hassandev.phantom.ui.components.ScreenScaffold
import me.hassandev.phantom.ui.settings.SettingsRoute
import me.hassandev.phantom.ui.theme.PhantomTheme

/** Placeholder: shows that the data arrives. */
@Composable
fun HomeScreen(nav: Nav, repo: PhantomRepository) {
    val items by repo.ideas.collectAsStateWithLifecycle(emptyList())
    ScreenScaffold(
        "Home",
        onRefresh = repo::refresh,
        actions = {
            IconButton({ nav.open(CalendarRoute) }) { Icon(Icons.Outlined.CalendarMonth, "Publishing calendar") }
            IconButton({ nav.open(SettingsRoute) }) { Icon(Icons.Outlined.Settings, "Settings") }
        },
    ) { padding ->
        EmptyState(Icons.Outlined.Home, "Home", "${items.count { it.needsReview }} ideas need you", Modifier.padding(padding))
    }
}

@Preview
@Composable
private fun HomePreview() = PhantomTheme { HomeScreen(Nav(rememberNavController()), FakePhantomRepository()) }
