package me.hassandev.phantom.ui.projects

import androidx.navigation.NavGraphBuilder
import androidx.navigation.compose.composable
import androidx.navigation.toRoute
import kotlinx.serialization.Serializable
import me.hassandev.phantom.data.PhantomRepository
import me.hassandev.phantom.ui.Nav

@Serializable
object ProjectsRoute

/** [id] is a Project's id. */
@Serializable
data class ProjectRoute(val id: Long)

/** This feature's destinations. Add detail screens here, with their routes above. */
fun NavGraphBuilder.projectsGraph(nav: Nav, repo: PhantomRepository) {
    composable<ProjectsRoute> { ProjectsScreen(nav, repo) }
    composable<ProjectRoute> { ProjectScreen(it.toRoute<ProjectRoute>().id, nav, repo) }
}
