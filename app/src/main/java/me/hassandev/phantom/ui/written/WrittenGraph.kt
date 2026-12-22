package me.hassandev.phantom.ui.written

import androidx.compose.ui.platform.LocalContext
import androidx.navigation.NavGraphBuilder
import androidx.navigation.compose.composable
import androidx.navigation.toRoute
import kotlinx.serialization.Serializable
import me.hassandev.phantom.container
import me.hassandev.phantom.data.PhantomRepository
import me.hassandev.phantom.ui.Nav

@Serializable
object WrittenRoute

/** [id] is a WrittenPost's id. */
@Serializable
data class PostRoute(val id: Long)

/** Edits the post with [id], or starts a new draft without one. */
@Serializable
data class PostEditorRoute(val id: Long = DraftStore.NEW)

/** This feature's destinations. Add detail screens here, with their routes above. */
fun NavGraphBuilder.writtenGraph(nav: Nav, repo: PhantomRepository) {
    composable<WrittenRoute> { WrittenScreen(nav, repo, LocalContext.current.container.drafts) }
    composable<PostRoute> { PostScreen(it.toRoute<PostRoute>().id, nav, repo, LocalContext.current.container.drafts) }
    composable<PostEditorRoute> { PostEditorScreen(it.toRoute<PostEditorRoute>().id, nav, repo, LocalContext.current.container.drafts) }
}
