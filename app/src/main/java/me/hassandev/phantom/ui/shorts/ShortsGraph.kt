package me.hassandev.phantom.ui.shorts

import androidx.navigation.NavGraphBuilder
import androidx.navigation.compose.composable
import kotlinx.serialization.Serializable
import me.hassandev.phantom.data.PhantomRepository
import me.hassandev.phantom.ui.Nav

@Serializable
object ShortsRoute

/** This feature's destinations. Add detail screens here, with their routes above. */
fun NavGraphBuilder.shortsGraph(nav: Nav, repo: PhantomRepository) {
    composable<ShortsRoute> { ShortsScreen(nav, repo) }
}
