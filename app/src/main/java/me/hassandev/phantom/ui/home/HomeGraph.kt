package me.hassandev.phantom.ui.home

import androidx.navigation.NavGraphBuilder
import androidx.navigation.compose.composable
import kotlinx.serialization.Serializable
import me.hassandev.phantom.data.PhantomRepository
import me.hassandev.phantom.ui.Nav

@Serializable
object HomeRoute

/** This feature's destinations. Add detail screens here, with their routes above. */
fun NavGraphBuilder.homeGraph(nav: Nav, repo: PhantomRepository) {
    composable<HomeRoute> { HomeScreen(nav, repo) }
}
