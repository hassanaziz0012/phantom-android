package me.hassandev.phantom.ui.shorts

import androidx.navigation.NavGraphBuilder
import androidx.navigation.compose.composable
import androidx.navigation.toRoute
import kotlinx.serialization.Serializable
import me.hassandev.phantom.data.PhantomRepository
import me.hassandev.phantom.ui.Nav

@Serializable
object ShortsRoute

/** Everything about one clip. */
@Serializable
data class ClipRoute(val id: Long)

/** Watch and approve rendered Shorts, from [id] or from the first one waiting. */
@Serializable
data class ReviewShortsRoute(val id: Long? = null)

/** This feature's destinations. Add detail screens here, with their routes above. */
fun NavGraphBuilder.shortsGraph(nav: Nav, repo: PhantomRepository) {
    composable<ShortsRoute> { ShortsScreen(nav, repo) }
    composable<ClipRoute> { ClipScreen(nav, repo, it.toRoute<ClipRoute>().id) }
    composable<ReviewShortsRoute> { ReviewScreen(nav, repo, it.toRoute<ReviewShortsRoute>().id) }
}
