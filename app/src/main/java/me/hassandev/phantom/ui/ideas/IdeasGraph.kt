package me.hassandev.phantom.ui.ideas

import androidx.navigation.NavGraphBuilder
import androidx.navigation.compose.composable
import androidx.navigation.toRoute
import kotlinx.serialization.Serializable
import me.hassandev.phantom.data.PhantomRepository
import me.hassandev.phantom.ui.Nav

@Serializable
object IdeasRoute

/** Quick add. [text] is prefilled, for example with what another app shared. */
@Serializable
data class AddIdeaRoute(val text: String = "")

/** This feature's destinations. Add detail screens here, with their routes above. */
fun NavGraphBuilder.ideasGraph(nav: Nav, repo: PhantomRepository) {
    composable<IdeasRoute> { IdeasScreen(nav, repo) }
    composable<AddIdeaRoute> { AddIdeaScreen(it.toRoute<AddIdeaRoute>().text, nav, repo) }
}
