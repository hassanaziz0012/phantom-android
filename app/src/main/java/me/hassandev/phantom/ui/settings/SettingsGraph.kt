package me.hassandev.phantom.ui.settings

import androidx.compose.ui.platform.LocalContext
import androidx.navigation.NavGraphBuilder
import androidx.navigation.compose.composable
import kotlinx.serialization.Serializable
import me.hassandev.phantom.container
import me.hassandev.phantom.data.PhantomRepository
import me.hassandev.phantom.ui.Nav
import me.hassandev.phantom.ui.update.ChangelogScreen

@Serializable
object SettingsRoute

@Serializable
object ChangelogRoute

fun NavGraphBuilder.settingsGraph(nav: Nav, repo: PhantomRepository) {
    composable<SettingsRoute> { SettingsScreen(nav, repo) }
    composable<ChangelogRoute> { ChangelogScreen(nav, LocalContext.current.container.updater) }
}
