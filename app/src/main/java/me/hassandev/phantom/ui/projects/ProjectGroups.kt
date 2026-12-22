package me.hassandev.phantom.ui.projects

import java.time.LocalDate
import me.hassandev.phantom.data.model.Project
import me.hassandev.phantom.data.model.ProjectStage
import me.hassandev.phantom.data.model.ShortClip
import me.hassandev.phantom.data.model.ShortStatus
import me.hassandev.phantom.data.model.ClipVerdict

/** The pipeline ends at Uploaded; the two flags after it and Archived aren't steps of their own. */
const val PIPELINE_STEPS = 8

/** How many of the [PIPELINE_STEPS] a project has reached. Null when it can't be said: archived, or a stage this version doesn't know. */
val ProjectStage?.step: Int?
    get() = when (this) {
        null, ProjectStage.Archived -> null
        ProjectStage.NeedsRepackaging, ProjectStage.Repurpose -> PIPELINE_STEPS
        else -> ordinal + 1
    }

/** Uploaded, but phantom wants something more done with it. */
val ProjectStage?.isFollowUp: Boolean get() = this == ProjectStage.NeedsRepackaging || this == ProjectStage.Repurpose

val Project.stageLabel: String get() = stage?.label ?: status.ifBlank { "No stage" }

/** Follow-ups first, then whatever is closest to going out. Unknown stages (null) may need work, so they come before the finished ones. */
private val order: List<ProjectStage?> = listOf(
    ProjectStage.NeedsRepackaging, ProjectStage.Repurpose,
    ProjectStage.ReadyToSchedule, ProjectStage.Reviewed, ProjectStage.Recorded, ProjectStage.AddedThumbnail, ProjectStage.Scripted, ProjectStage.New,
    null,
    ProjectStage.Scheduled, ProjectStage.Uploaded, ProjectStage.Archived,
)

enum class ProjectFilter(val label: String) {
    Active("Active"), InProgress("In progress"), Published("Published"), Archived("Archived");

    fun accepts(project: Project) = when (this) {
        Active -> !project.isArchived
        InProgress -> !project.isPublished
        Published -> project.isPublished && !project.isArchived
        Archived -> project.isArchived
    }
}

data class ProjectGroup(val label: String, val projects: List<Project>)

fun groupProjects(projects: List<Project>, filter: ProjectFilter, query: String = ""): List<ProjectGroup> =
    projects.filter { filter.accepts(it) && it.matches(query) }
        .groupBy { it.stageLabel.lowercase() }.values
        .sortedBy { order.indexOf(it.first().stage) }
        .map { ProjectGroup(it.first().stageLabel, it.inOrder()) }

private fun List<Project>.inOrder(): List<Project> = when {
    first().stage == ProjectStage.Scheduled -> sortedBy { it.publishDate ?: LocalDate.MAX }
    first().isPublished -> sortedByDescending { it.publishDate ?: LocalDate.MIN }
    else -> this
}

/** Every word has to appear somewhere in what the list shows. */
private fun Project.matches(query: String): Boolean {
    val text = listOf(title, project, status, nextStep).joinToString("\n")
    return query.split(Regex("\\s+")).all { text.contains(it, ignoreCase = true) }
}

/** What happened to a clip so far. A candidate that's been decided on says so. */
val ShortClip.progressLabel: String
    get() = if (stage == null || stage == ShortStatus.Candidate) decision?.label ?: status.ifBlank { ShortStatus.Candidate.label } else stage!!.label

private val shortsOrder = listOf("Rendered", "Approved", "Scheduled", "Posted", "Selected", "Candidate", "Rejected", "Discarded")

/** A project's clips by [progressLabel], most relevant first. Clips replaced by a newer plan are out. */
fun shortsOf(project: Project, clips: List<ShortClip>): Map<String, List<ShortClip>> =
    clips.filter { it.project.equals(project.project, ignoreCase = true) && it.verdict != ClipVerdict.Replaced }
        .sortedBy { it.rank ?: Int.MAX_VALUE }
        .groupBy { it.progressLabel }
        .toSortedMap(compareBy<String> { shortsOrder.indexOf(it).let { i -> if (i < 0) shortsOrder.size else i } }.thenBy { it })
