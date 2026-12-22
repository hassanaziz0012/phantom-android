package me.hassandev.phantom.ui.projects

import androidx.navigation.NavGraphBuilder
import androidx.navigation.compose.composable
import kotlinx.serialization.Serializable
import me.hassandev.phantom.data.PhantomRepository
import me.hassandev.phantom.ui.Nav

@Serializable
object ProjectsRoute

/** This feature's destinations. Add detail screens here, with their routes above. */
fun NavGraphBuilder.projectsGraph(nav: Nav, repo: PhantomRepository) {
    composable<ProjectsRoute> { ProjectsScreen(nav, repo) }
}
