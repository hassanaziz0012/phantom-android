package me.hassandev.phantom.ui.written

import androidx.navigation.NavGraphBuilder
import androidx.navigation.compose.composable
import kotlinx.serialization.Serializable
import me.hassandev.phantom.data.PhantomRepository
import me.hassandev.phantom.ui.Nav

@Serializable
object WrittenRoute

/** This feature's destinations. Add detail screens here, with their routes above. */
fun NavGraphBuilder.writtenGraph(nav: Nav, repo: PhantomRepository) {
    composable<WrittenRoute> { WrittenScreen(nav, repo) }
}
