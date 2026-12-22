package me.hassandev.phantom.ui.ideas

import me.hassandev.phantom.data.model.Idea
import me.hassandev.phantom.data.model.IdeaDecision

/** The Source cell in its two parts. phantom writes "comment - url", and a comment can hold dashes and links of its own. */
data class IdeaSource(val comment: String, val url: String?) {
    val isYouTube: Boolean get() = url != null && Regex("""https?://([\w-]+\.)?(youtube\.com|youtu\.be)/.*""").matches(url)

    companion object {
        private val lastUrl = Regex("""^(.*?)(?:(?:^|\s+)[-–—]\s+|\s+|^)(https?://\S+)\s*$""", RegexOption.DOT_MATCHES_ALL)

        fun of(idea: Idea): IdeaSource {
            val match = lastUrl.find(idea.source) ?: return IdeaSource(idea.sourceText, idea.sourceUrl)
            return IdeaSource(match.groupValues[1].trim(), match.groupValues[2])
        }
    }
}

/** What another app shared: its link goes to the idea's source, the rest is the start of the idea. */
data class SharedIdea(val text: String, val link: String) {
    companion object {
        private val url = Regex("""https?://\S+""")

        fun of(shared: String): SharedIdea {
            // With several links there's no telling which one is the source, so the text stays as it is.
            val link = url.findAll(shared).map { it.value }.distinct().singleOrNull() ?: return SharedIdea(shared.trim(), "")
            val text = shared.replace(link, " ").lines().joinToString("\n") { it.replace(Regex("[ \t]+"), " ").trim() }
            return SharedIdea(text.trim().trim('-', '–', '|', ':').trim(), link)
        }
    }
}

enum class ListFilter(val label: String, val decision: IdeaDecision? = null) {
    Undecided("Undecided"), Yes("Yes", IdeaDecision.Yes), No("No", IdeaDecision.No), Maybe("Maybe", IdeaDecision.Maybe), Archive("Archive")
}

enum class IdeaSort(val label: String) { Score("Highest score"), Sheet("Sheet order") }

data class ListQuery(
    val filter: ListFilter = ListFilter.Undecided,
    val format: String? = null,
    val sourceType: String? = null,
    val sort: IdeaSort = IdeaSort.Score,
) {
    private fun rows(ideas: List<Idea>, archive: List<Idea>) = when (filter) {
        ListFilter.Archive -> archive
        ListFilter.Undecided -> ideas.filter { it.needsReview }
        else -> ideas.filter { it.decision == filter.decision }
    }

    fun apply(ideas: List<Idea>, archive: List<Idea>): List<Idea> {
        val found = rows(ideas, archive).filter { idea ->
            (format == null || idea.formats.any { it.equals(format, ignoreCase = true) }) &&
                (sourceType == null || idea.sourceType.equals(sourceType, ignoreCase = true))
        }
        return if (sort == IdeaSort.Score) found.byScore() else found
    }
}

/** Highest first, unscored ones last, ties in sheet order. */
fun List<Idea>.byScore(): List<Idea> = sortedByDescending { it.score ?: Double.NEGATIVE_INFINITY }

/** The options of the sheet's Best Formats dropdown, as phantom sets them up. */
private val sheetFormats = listOf("YT video", "YT short", "LinkedIn post", "Twitter thread", "IG carousel", "Substack newsletter", "Reddit post")

/** Formats to offer for a new idea: the ones in use, most used first, then the rest of the sheet's own. */
fun formatOptions(ideas: List<Idea>): List<String> = (formatsIn(ideas) + sheetFormats).distinctBy { it.lowercase() }

fun formatsIn(ideas: List<Idea>): List<String> = mostUsed(ideas.flatMap { it.formats })
fun sourceTypesIn(ideas: List<Idea>): List<String> = mostUsed(ideas.map { it.sourceType }.filter { it.isNotBlank() })

private fun mostUsed(values: List<String>) = values.groupBy { it.lowercase() }.values.sortedByDescending { it.size }.map { it.first() }
