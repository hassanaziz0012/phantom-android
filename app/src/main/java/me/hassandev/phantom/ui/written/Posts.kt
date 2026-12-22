package me.hassandev.phantom.ui.written

import java.net.URI
import me.hassandev.phantom.data.model.PostStatus
import me.hassandev.phantom.data.model.WrittenPost

/** What phantom writes for, spelled as the sheet's dropdown has them. */
private val platforms = listOf("LinkedIn", "Substack", "Twitter", "Threads")

/** The platforms a new draft can have: the usual ones, then any other the sheet already uses. */
fun platformChoices(posts: List<WrittenPost>): List<String> =
    (platforms + posts.map { it.platform }.filter { it.isNotBlank() }).distinctBy { it.lowercase() }

/** The longest post a platform takes. Null where there's no limit, or where it depends on the account (X). */
fun characterLimit(platform: String): Int? = when (platform.trim().lowercase()) {
    "linkedin" -> 3_000
    "threads" -> 500
    else -> null
}

/** A post without a status is a draft. */
val WrittenPost.statusLabel: String get() = stage?.label ?: status.ifBlank { PostStatus.Draft.label }

data class PostGroup(val status: String, val posts: List<WrittenPost>)

private fun rank(status: String) = when (status) {
    PostStatus.Draft.label -> 0
    PostStatus.Reviewed.label -> 1
    PostStatus.Posted.label -> 3
    else -> 2
}

/** Unfinished posts first, newest first in each group (phantom adds rows at the bottom). */
fun groupPosts(posts: List<WrittenPost>): List<PostGroup> =
    posts.asReversed().groupBy { it.statusLabel.lowercase() }.values
        .map { PostGroup(it.first().statusLabel, it) }
        .sortedBy { rank(it.status) }

/** The first line of a post, and the rest run together, for a list. */
fun excerpt(cleanText: String): Pair<String, String> {
    val lines = cleanText.lineSequence().map { it.trim() }.filter { it.isNotEmpty() }.toList()
    return lines.firstOrNull().orEmpty() to lines.drop(1).joinToString(" ").take(300)
}

/**
 * The web address in [input], or null if there isn't a usable one. Takes what apps put on the
 * clipboard: an address without https://, or one inside a sentence.
 */
fun parsePostLink(input: String): String? {
    val text = input.trim()
    val found = Regex("""https?://\S+""", RegexOption.IGNORE_CASE).find(text)?.value?.trimEnd('.', ',', ';', '!', '?', '"', '\'')
        ?: "https://$text".takeIf { text.isNotEmpty() && "://" !in text && text.none(Char::isWhitespace) }
        ?: return null
    val uri = runCatching { URI(found) }.getOrNull() ?: return null
    val host = uri.host ?: return null
    val validHost = host.substringBeforeLast('.', "").isNotEmpty() && host.substringAfterLast('.').let { end -> end.length >= 2 && end.any(Char::isLetter) }
    return found.takeIf { validHost && uri.userInfo == null }
}
