package me.hassandev.phantom.ui.projects

import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.VideoLibrary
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
fun ProjectsScreen(nav: Nav, repo: PhantomRepository) {
    val items by repo.projects.collectAsStateWithLifecycle(emptyList())
    ScreenScaffold(
        "Projects",
        onRefresh = repo::refresh,
    ) { padding ->
        EmptyState(Icons.Outlined.VideoLibrary, "Projects", "${items.count { !it.isArchived }} active projects", Modifier.padding(padding))
    }
}

@Preview
@Composable
private fun ProjectsPreview() = PhantomTheme { ProjectsScreen(Nav(rememberNavController()), FakePhantomRepository()) }
