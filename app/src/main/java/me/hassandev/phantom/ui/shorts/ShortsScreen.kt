package me.hassandev.phantom.ui.shorts

import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.SmartDisplay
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
fun ShortsScreen(nav: Nav, repo: PhantomRepository) {
    val items by repo.clips.collectAsStateWithLifecycle(emptyList())
    ScreenScaffold(
        "Shorts",
        onRefresh = repo::refresh,
    ) { padding ->
        EmptyState(Icons.Outlined.SmartDisplay, "Shorts", "${items.count { it.needsPick }} to pick, ${items.count { it.needsApproval }} to approve", Modifier.padding(padding))
    }
}

@Preview
@Composable
private fun ShortsPreview() = PhantomTheme { ShortsScreen(Nav(rememberNavController()), FakePhantomRepository()) }
