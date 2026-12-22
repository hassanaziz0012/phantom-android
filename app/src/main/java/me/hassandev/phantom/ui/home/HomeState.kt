package me.hassandev.phantom.ui.home

import me.hassandev.phantom.data.model.Idea
import me.hassandev.phantom.data.model.SheetTab
import me.hassandev.phantom.data.model.ShortClip
import me.hassandev.phantom.data.model.WrittenPost

/** What can wait for the user, closest to being published first: that order decides what stands out. */
enum class Review(val tab: SheetTab, private val one: String, private val many: String, /** For the line of finished ones. */ val short: String) {
    Shorts(SheetTab.Shorts, "Short to approve", "Shorts to approve", "Shorts"),
    Drafts(SheetTab.Written, "draft to read", "drafts to read", "drafts"),
    Clips(SheetTab.Shorts, "clip to pick", "clips to pick", "clips"),
    Ideas(SheetTab.Ideas, "idea to review", "ideas to review", "ideas");

    fun label(count: Int) = if (count == 1) one else many
}

/** [next] is the first one waiting. */
data class Waiting(val review: Review, val count: Int, val next: String)

/** [waiting] is never zero-count, and in [Review] order; [done] has the rest. */
data class HomeState(val waiting: List<Waiting>, val done: List<Review>)

fun homeState(ideas: List<Idea>, clips: List<ShortClip>, posts: List<WrittenPost>): HomeState {
    val all = Review.entries.map { review ->
        val titles = when (review) {
            Review.Shorts -> clips.filter { it.needsApproval }.map { it.displayTitle }
            Review.Drafts -> posts.filter { it.isDraft }.map { it.cleanText.trim().lineSequence().first() }
            Review.Clips -> clips.filter { it.needsPick }.map { it.displayTitle }
            Review.Ideas -> ideas.filter { it.needsReview }.map { it.idea }
        }
        Waiting(review, titles.size, titles.firstOrNull().orEmpty())
    }
    return HomeState(all.filter { it.count > 0 }, all.filter { it.count == 0 }.map { it.review })
}

/** "Ideas, clips and drafts are done", or null when nothing is. */
fun doneText(done: List<Review>): String? {
    if (done.isEmpty()) return null
    val names = done.map { it.short }
    val list = if (names.size == 1) names[0] else names.dropLast(1).joinToString() + " and " + names.last()
    return list.replaceFirstChar { it.uppercase() } + " are done"
}
